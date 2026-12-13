/*
  FILE OVERVIEW
  JVM unit tests for the analysis and storage maths: breakdowns, empty/one-photo libraries, the
  delete guard, recommendations counted once, and the label codec.
*/

package com.promptphotos.app

import com.promptphotos.app.data.LabelCodec
import com.promptphotos.app.domain.AlbumContext
import com.promptphotos.app.domain.Analysis
import com.promptphotos.app.domain.DeleteGuard
import com.promptphotos.app.domain.DeviceStorage
import com.promptphotos.app.domain.MediaBreakdown
import com.promptphotos.app.domain.Scope
import com.promptphotos.app.domain.SmartAlbums
import com.promptphotos.app.domain.formatBytes
import com.promptphotos.app.domain.formatDuration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests for Analysis, StorageInsights, DeleteGuard and LabelCodec. */
class InsightsTest {
    private val MB = 1024L * 1024

    // Test: Storage breakdown adds up.
    @Test fun storageBreakdownAddsUp() {
        val items = listOf(
            Fx.media(1, size = 3 * MB),
            Fx.media(2, size = 50 * MB, mime = "video/mp4"),
            Fx.media(3, size = 1 * MB, path = "Pictures/Screenshots/"),
        )
        val b = MediaBreakdown.of(items)
        assertEquals(1, b.photoCount); assertEquals(1, b.videoCount); assertEquals(1, b.screenshotCount)
        assertEquals(54 * MB, b.totalBytes)
        val d = DeviceStorage(totalBytes = 1000 * MB, freeBytes = 400 * MB)
        assertEquals(600 * MB, d.usedBytes)
        assertEquals(546 * MB, d.otherUsed(b))
        assertEquals(0.6f, d.usedFraction, 0.0001f)
    }

    // Test: Other used never negative.
    @Test fun otherUsedNeverNegative() {
        val b = MediaBreakdown.of(listOf(Fx.media(1, size = 900 * MB)))
        assertEquals(0L, DeviceStorage(1000 * MB, 500 * MB).otherUsed(b))
    }

    // Test: Empty library analysis.
    @Test fun emptyLibraryAnalysis() {
        val a = Analysis.compute(emptyList(), { null }, 10 * MB)
        assertEquals(0, a.exactFiles); assertEquals(0L, a.exactBytes); assertTrue(a.large.isEmpty()); assertTrue(a.ready)
    }

    // Test: Analysis finds large blurred and pending.
    @Test fun analysisFindsLargeBlurredAndPending() {
        val big = Fx.photo(Fx.media(1, size = 20 * MB, mime = "video/mp4"))
        val blurry = Fx.photo(Fx.media(2, size = 2 * MB), dhash = 1L, sharp = 10.0)
        val soft = Fx.photo(Fx.media(3, size = 2 * MB, date = 1_800_000_000_000L), dhash = 99999L, sharp = 100.0)
        val notScanned = Fx.photo(Fx.media(4, size = 2 * MB))
        val a = Analysis.compute(listOf(big, blurry, soft, notScanned), { null }, 10 * MB)
        assertEquals(listOf(big), a.large)
        assertEquals(listOf(blurry), a.blurred)
        assertEquals(listOf(soft), a.lowSharpness)
        assertEquals(1, a.pendingScan)
        assertEquals(3, a.pendingHash) // three 2 MB files share a size and have no hash yet
    }

    // Test: Reclaimable excludes the kept copy.
    @Test fun reclaimableExcludesTheKeptCopy() {
        val a = Fx.photo(Fx.media(1, size = 5 * MB))
        val b = Fx.photo(Fx.media(2, size = 5 * MB))
        val c = Fx.photo(Fx.media(3, size = 5 * MB))
        val an = Analysis.compute(listOf(a, b, c), { "same" }, 100 * MB)
        assertEquals(2, an.exactFiles)
        assertEquals(10 * MB, an.exactBytes)
    }

    // Test: Delete guard spots whole groups.
    @Test fun deleteGuardSpotsWholeGroups() {
        val a = Fx.photo(Fx.media(1, size = 5))
        val b = Fx.photo(Fx.media(2, size = 5))
        val g = Analysis.compute(listOf(a, b), { "h" }, 100).exact.single()
        val keepOne = DeleteGuard.allButBest(g)
        assertEquals(1, keepOne.size)
        assertFalse(g.keep.media.uri in keepOne)
        assertTrue(DeleteGuard.fullyDeletedGroups(keepOne, listOf(g)).isEmpty())
        assertEquals(listOf(g), DeleteGuard.fullyDeletedGroups(setOf(a.media.uri, b.media.uri), listOf(g)))
    }

    // Test: Smart albums use labels and metadata.
    @Test fun smartAlbumsUseLabelsAndMetadata() {
        val food = Fx.photo(Fx.media(1), labels = listOf("Food"))
        val dog = Fx.photo(Fx.media(2), labels = listOf("Dog"))
        val shot = Fx.photo(Fx.media(3, path = "Pictures/Screenshots/"))
        val video = Fx.photo(Fx.media(4, mime = "video/mp4"))
        val doc = Fx.photo(Fx.media(5), text = "x".repeat(200))
        fun inAlbum(key: String) = SmartAlbums.byKey(key)!!.build(listOf(food, dog, shot, video, doc), AlbumContext())
        assertEquals(listOf(food), inAlbum("food"))
        assertEquals(listOf(dog), inAlbum("pets"))
        assertEquals(listOf(shot), inAlbum("screenshots"))
        assertEquals(listOf(video), inAlbum("videos"))
        assertEquals(listOf(doc), inAlbum("documents"))
        assertTrue(inAlbum("family").isEmpty())
    }

    // Test: Scope filters folders and videos.
    @Test fun scopeFiltersFoldersAndVideos() {
        val cam = Fx.media(1, path = "DCIM/Camera/")
        val wa = Fx.media(2, path = "WhatsApp/Media/")
        val vid = Fx.media(3, path = "DCIM/Camera/", mime = "video/mp4")
        assertEquals(listOf(cam, vid), Scope.filter(listOf(cam, wa, vid), false, setOf("DCIM/"), true))
        assertEquals(listOf(cam), Scope.filter(listOf(cam, wa, vid), false, setOf("DCIM/"), false))
        assertEquals(3, Scope.filter(listOf(cam, wa, vid), true, setOf("DCIM/"), true).size)
    }

    // Test: Label codec round trip.
    @Test fun labelCodecRoundTrip() {
        val labels = listOf("Dog" to 0.91f, "Grass" to 0.5f)
        assertEquals(labels, LabelCodec.decode(LabelCodec.encode(labels)))
        assertTrue(LabelCodec.decode("").isEmpty())
    }

    // Test: Formatting.
    @Test fun formatting() {
        assertEquals("1.5 MB", formatBytes(1536 * 1024))
        assertEquals("2.0 GB", formatBytes(2L * 1024 * 1024 * 1024))
        assertEquals("1:05", formatDuration(65_000))
        assertEquals("1:01:01", formatDuration(3_661_000))
    }
}
