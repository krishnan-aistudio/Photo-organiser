/*
  FILE OVERVIEW
  JVM unit tests for video support: the MP4/MOV metadata walker (BmffParser), the video category
  rules (VideoClassifier, including "no evidence, no category"), the live Large/Long/Recent
  categories, and the Video Review Centre analysis (large, old, very long, exact copies, possible
  duplicates, similar videos, unreadable files), including a 20,000-video timing check.
*/
package com.promptphotos.app

import com.promptphotos.app.domain.DupGroup
import com.promptphotos.app.domain.IndexInfo
import com.promptphotos.app.domain.MediaItem
import com.promptphotos.app.domain.Photo
import com.promptphotos.app.smartcat.CustomRule
import com.promptphotos.app.smartcat.OriginResult
import com.promptphotos.app.smartcat.OriginType
import com.promptphotos.app.smartcat.ProvenanceStatus
import com.promptphotos.app.smartcat.SmartCatalog
import com.promptphotos.app.smartcat.Source
import com.promptphotos.app.video.BmffParser
import com.promptphotos.app.video.VideoClassifier
import com.promptphotos.app.video.VideoFacts
import com.promptphotos.app.video.VideoGroup
import com.promptphotos.app.video.VideoReview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class VideoTest {
    private val now = 1_800_000_000_000L
    private val day = 24L * 60 * 60 * 1000

    private fun video(
        id: Long = 1, name: String = "VID_20250101_120000.mp4", path: String = "DCIM/Camera/", bucket: String = path.trimEnd('/').substringAfterLast('/'),
        size: Long = 20_000_000, durationMs: Long = 30_000, w: Int = 1920, h: Int = 1080, taken: Long = now - 100 * day, added: Long = taken,
    ) = Photo(MediaItem(id, "content://media/external/video/media/$id", name, path, bucket, taken, "video/mp4", w, h, size, 0, durationMs, added), null)

    private fun keys(v: Photo, facts: VideoFacts? = null, origin: OriginResult = OriginResult.UNKNOWN) =
        VideoClassifier.classify(v.media, facts, origin).hits.filter { it.confidence >= 0.6f }.map { it.key }.toSet()

    // ------------------------------------------------------------------ categories

    // Test: Camera folder videos are camera videos and nothing else.
    @Test fun cameraFolder() {
        assertEquals(setOf(SmartCatalog.VID_CAMERA), keys(video()))
    }

    // Test: A camera-style name outside the camera folder is not called a camera video.
    @Test fun cameraNameAloneIsNotEnough() {
        assertFalse(SmartCatalog.VID_CAMERA in keys(video(path = "Download/")))
        assertTrue(SmartCatalog.VID_DOWNLOADS in keys(video(path = "Download/")))
    }

    // Test: WhatsApp, social apps, screen recordings and downloads come from their folders.
    @Test fun sourcesFromFolders() {
        assertEquals(setOf(SmartCatalog.VID_WHATSAPP), keys(video(name = "VID-20250101-WA0003.mp4", path = "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video/")))
        assertEquals(setOf(SmartCatalog.VID_SOCIAL), keys(video(name = "reel.mp4", path = "Movies/Instagram/")))
        assertEquals(setOf(SmartCatalog.VID_SOCIAL), keys(video(name = "clip.mp4", path = "Pictures/Telegram/")))
        assertEquals(setOf(SmartCatalog.VID_SCREEN), keys(video(name = "Screen_Recording_20250101.mp4", path = "DCIM/Screen recordings/")))
        assertTrue(SmartCatalog.VID_SCREEN in keys(video(name = "screen-record-1.mp4", path = "Movies/")))
        // A screen recording saved in the camera folder is not a camera video.
        assertFalse(SmartCatalog.VID_CAMERA in keys(video(name = "screenrecord_1.mp4", path = "DCIM/Camera/")))
    }

    // Test: Movies need length plus a film location or name, and are never personal recordings.
    @Test fun moviesNeedEvidence() {
        val film = video(name = "Some.Film.2019.1080p.x264.mkv", path = "Movies/", durationMs = 2 * 60 * 60_000L, size = 2_000_000_000)
        assertTrue(SmartCatalog.VID_MOVIES in keys(film))
        // An hour-long camera video is not a movie.
        assertFalse(SmartCatalog.VID_MOVIES in keys(video(durationMs = 2 * 60 * 60_000L)))
        // A short file in Movies is not a movie.
        assertFalse(SmartCatalog.VID_MOVIES in keys(video(name = "clip.mp4", path = "Movies/", durationMs = 5 * 60_000L)))
        // 45 minutes with a film-style name anywhere (not personal) counts.
        assertTrue(SmartCatalog.VID_MOVIES in keys(video(name = "Documentary.2021.720p.mp4", path = "Videos/", durationMs = 45 * 60_000L)))
    }

    // Test: AI videos come from provenance or a known AI tool, never from the camera folder.
    @Test fun aiVideos() {
        val confirmed = OriginResult(OriginType.AI_GENERATED, ProvenanceStatus.CONFIRMED_AI, 0.97f, listOf("C2PA"))
        val r = VideoClassifier.classify(video(name = "clip.mp4", path = "Download/").media, null, confirmed)
        assertEquals(Source.PROVENANCE, r.hits.first { it.key == SmartCatalog.VID_AI }.source)
        assertTrue(SmartCatalog.VID_AI in keys(video(name = "sora_beach_sunset.mp4", path = "Download/")))
        assertTrue(SmartCatalog.VID_AI in keys(video(name = "clip.mp4", path = "Movies/Kling/")))
        assertFalse(SmartCatalog.VID_AI in keys(video(name = "sora_beach.mp4", path = "DCIM/Camera/")))
        // "Soraya" or "pikachu" are not AI tools.
        assertFalse(SmartCatalog.VID_AI in keys(video(name = "soraya_birthday.mp4", path = "Download/")))
        assertFalse(SmartCatalog.VID_AI in keys(video(name = "pikachu.mp4", path = "Download/")))
    }

    // Test: A video with no evidence gets no category.
    @Test fun noEvidenceNoCategory() {
        assertTrue(keys(video(name = "clip.mp4", path = "Movies/", durationMs = 60_000)).isEmpty())
    }

    // Test: The user's video categories match labels, file names and folders.
    @Test fun customVideoCategories() {
        val rule = CustomRule("custom_vid_1", listOf("kathakali", "dog"))
        val r = VideoClassifier.classify(video(name = "kathakali_show.mp4").media, null, OriginResult.UNKNOWN, labels = listOf("Dog" to 0.8f), custom = listOf(rule))
        assertTrue(r.hits.any { it.key == "custom_vid_1" && it.source == Source.CUSTOM })
    }

    // Test: Large, long and recent categories are worked out live.
    @Test fun dynamicCategories() {
        val v = video(size = 300_000_000, durationMs = 15 * 60_000L, added = now - 3 * day)
        assertEquals(setOf(SmartCatalog.VID_LARGE, SmartCatalog.VID_LONG, SmartCatalog.VID_RECENT), VideoClassifier.dynamicHits(v.media, null, now).map { it.key }.toSet())
        assertTrue(VideoClassifier.dynamicHits(video(added = now - 90 * day).media, null, now).isEmpty())
        // The file's own duration wins over MediaStore's.
        assertTrue(VideoClassifier.dynamicHits(video(durationMs = 0).media, VideoFacts(durationMs = 11 * 60_000L), now).any { it.key == SmartCatalog.VID_LONG })
    }

    // Test: Photos are never given video categories.
    @Test fun photosAreIgnored() {
        val p = MediaItem(9, "content://media/external/images/media/9", "a.jpg", "DCIM/Camera/", "Camera", now, "image/jpeg", 10, 10, 10)
        assertTrue(VideoClassifier.classify(p, null, OriginResult.UNKNOWN).hits.isEmpty())
        assertTrue(VideoClassifier.dynamicHits(p, null, now).isEmpty())
    }

    // Test: Video categories are in the catalog and recognised as video keys.
    @Test fun catalogHasTenVideoCategories() {
        assertEquals(10, SmartCatalog.VIDEO.size)
        assertTrue(SmartCatalog.VIDEO.all { SmartCatalog.isVideoKey(it.key) && SmartCatalog.def(it.key) != null })
        assertFalse(SmartCatalog.TOP.any { SmartCatalog.isVideoKey(it.key) })
        assertTrue(SmartCatalog.isVideoKey("custom_vid_123"))
        assertFalse(SmartCatalog.isVideoKey("custom_123"))
    }

    // ------------------------------------------------------------------ MP4 metadata walker

    private fun box(type: String, body: ByteArray): ByteArray {
        val n = body.size + 8
        return byteArrayOf((n ushr 24).toByte(), (n ushr 16).toByte(), (n ushr 8).toByte(), n.toByte()) + type.toByteArray(Charsets.ISO_8859_1) + body
    }

    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    private fun mp4(vararg boxes: ByteArray, mdat: Int = 200_000): ByteArray {
        val o = ByteArrayOutputStream()
        o.write(box("ftyp", "isom\u0000\u0000\u0002\u0000isommp41".toByteArray(Charsets.ISO_8859_1)))
        boxes.forEach { o.write(it) }
        o.write(box("mdat", ByteArray(mdat) { 7 }))
        return o.toByteArray()
    }

    // Test: XMP uuid box with an AI source type is found and the media data is skipped.
    @Test fun bmffXmpUuid() {
        val xmp = hex("be7acfcb97a942e89c71999491e3afac") +
            """<x:xmpmeta><rdf:Description Iptc4xmpExt:DigitalSourceType="http://cv.iptc.org/newscodes/digitalsourcetype/trainedAlgorithmicMedia" xmp:CreatorTool="Veo"/></x:xmpmeta>""".toByteArray()
        val r = BmffParser.parse(ByteArrayInputStream(mp4(box("uuid", xmp), mdat = 1_000_000)))
        assertTrue(r.isBmff)
        assertEquals(setOf("trainedAlgorithmicMedia"), r.signals.sourceTypes)
        assertEquals("Veo", r.signals.creatorTool)
        assertTrue("read ${r.bytesRead}", r.bytesRead < 2000)
    }

    // Test: C2PA uuid box is detected, also when it comes after the media data.
    @Test fun bmffC2paAfterMdat() {
        val c2pa = hex("d8fec3d61b0e483c92975828877ec481") + "jumbc2pa digitalsourcetype/trainedAlgorithmicMedia".toByteArray()
        val o = ByteArrayOutputStream()
        o.write(mp4(mdat = 50_000)); o.write(box("uuid", c2pa))
        val r = BmffParser.parse(ByteArrayInputStream(o.toByteArray()))
        assertTrue(r.signals.c2paManifest)
        assertEquals(setOf("trainedAlgorithmicMedia"), r.signals.sourceTypes)
    }

    // Test: Encoder tag in a small moov box is read.
    @Test fun bmffEncoderTag() {
        val too = box("©too", box("data", byteArrayOf(0, 0, 0, 1, 0, 0, 0, 0) + "Lavf60.3.100".toByteArray()))
        val moov = box("moov", box("udta", box("meta", too)))
        assertEquals("Lavf60.3.100", BmffParser.parse(ByteArrayInputStream(mp4(moov))).encoder)
    }

    // Test: Non-MP4 and corrupted bytes give empty results without errors.
    @Test fun bmffGarbage() {
        val r = BmffParser.parse(ByteArrayInputStream("this is not a video at all".toByteArray()))
        assertFalse(r.isBmff)
        assertTrue(r.signals.sourceTypes.isEmpty())
        val cut = mp4().copyOf(30)
        assertTrue(BmffParser.parse(ByteArrayInputStream(cut)).signals.sourceTypes.isEmpty())
        assertNull(BmffParser.parse(ByteArrayInputStream(ByteArray(0))).encoder)
    }

    // ------------------------------------------------------------------ review centre

    // Test: Large, old, very long, unreadable lists.
    @Test fun reviewLists() {
        val big = video(1, size = 500_000_000)
        val old = video(2, taken = now - 900 * day)
        val long = video(3, durationMs = 30 * 60_000L)
        val broken = video(4)
        val facts = mapOf(broken.media.uri to VideoFacts(readable = false))
        val r = VideoReview.compute(listOf(big, old, long, broken), facts, emptyList(), now)
        assertEquals(listOf(big), r.large)
        assertEquals(listOf(old), r.old)
        assertEquals(listOf(long), r.veryLong)
        assertEquals(listOf(broken), r.unreadable)
        assertEquals(4, r.videos)
    }

    // Test: Exact copies, possible duplicates and similar videos are separate groups with a keeper.
    @Test fun reviewGroups() {
        val a = video(1, path = "DCIM/Camera/"); val b = video(2, path = "Download/")
        val exact = listOf(DupGroup("g1", true, listOf(a, b), a, "", com.promptphotos.app.domain.Confidence.EXACT))
        // A re-encoded copy: same length and size, slightly different frames, lower bit rate.
        val c = video(3, durationMs = 61_000); val d = video(4, durationMs = 61_200, path = "Android/media/com.whatsapp/")
        // A similar clip: a little longer, more different frames.
        val e = video(5, durationMs = 120_000); val f = video(6, durationMs = 122_000)
        val g = video(7, durationMs = 300_000) // unrelated
        val facts = mapOf(
            c.media.uri to VideoFacts(61_000, 1920, 1080, 16_000_000, frames = listOf(0x0FL, 0xF0L, 0xFF00L)),
            d.media.uri to VideoFacts(61_200, 1920, 1080, 2_000_000, frames = listOf(0x0EL, 0xF1L, 0xFF01L)),
            e.media.uri to VideoFacts(120_000, 1280, 720, frames = listOf(0L, 0L, 0L)),
            f.media.uri to VideoFacts(122_000, 1920, 1080, frames = listOf(0xFFL, 0L, 0L)),
            g.media.uri to VideoFacts(300_000, 1280, 720, frames = listOf(0L, 0L, 0L)),
        )
        val r = VideoReview.compute(listOf(a, b, c, d, e, f, g), facts, exact, now)
        assertEquals(1, r.exact.size); assertEquals(a, r.exact[0].keep) // camera folder wins a tie
        assertEquals(1, r.possible.size); assertEquals(c, r.possible[0].keep) // higher bit rate
        assertEquals(VideoGroup.Kind.SIMILAR, r.similar.single().kind)
        assertEquals(setOf(e, f), r.similar.single().items.toSet())
        assertEquals(f, r.similar.single().keep) // higher resolution
        assertEquals(c.media.size, r.possible[0].reclaimable)
    }

    // Test: 20,000 videos are reviewed quickly.
    @Test fun twentyThousandVideos() {
        val vids = (0 until 20_000).map { video(it.toLong(), durationMs = 5_000L + (it % 5000) * 1000L) }
        val facts = vids.associate { it.media.uri to VideoFacts(it.media.durationMs, 1920, 1080, frames = listOf(it.media.id * 7919, it.media.id * 31, it.media.id)) }
        val t = System.nanoTime()
        val r = VideoReview.compute(vids, facts, emptyList(), now)
        val ms = (System.nanoTime() - t) / 1_000_000
        println("20k video review: $ms ms, ${r.possible.size} possible, ${r.similar.size} similar")
        assertTrue("took $ms ms", ms < 20_000)
    }

    // ------------------------------------------------------------------ the instrumented-test assets

    /** The files used on the emulator: the AI one is found from its XMP box, the others are not AI. */
    @Test fun assetFilesParseAsExpected() {
        val dir = listOf(java.io.File("src/androidTest/assets"), java.io.File("app/src/androidTest/assets"), java.io.File("/home/claude/photo-organiser/app/src/androidTest/assets")).firstOrNull { it.isDirectory } ?: return
        fun origin(name: String): OriginResult {
            val prov = java.io.File(dir, name).inputStream().buffered().use { BmffParser.parse(it) }
            return com.promptphotos.app.smartcat.OriginAnalyser.analyse(prov.signals, com.promptphotos.app.smartcat.ExifFacts(software = prov.encoder), name, "Movies/PO-Test")
        }
        assertTrue(origin("po_ai.mp4").isAi)
        assertFalse(origin("po_cam.mp4").isAi)
        assertFalse(origin("po_broken.mp4").isAi)
        val ai = video(name = "po_ai.mp4", path = "Movies/PO-Test/")
        assertTrue(SmartCatalog.VID_AI in keys(ai, origin = origin("po_ai.mp4")))
    }
}
