/*
  FILE OVERVIEW
  Image analysis on the phone: loads a 720 px thumbnail from Android (never the full photo) and runs
  ML Kit image labelling, computes the look-alike fingerprint, sharpness and brightness. Text
  recognition (OCR) is the larger 1600 px text read (deepText), used by the scan for text-like photos
  and by TextReadWorker: ML Kit for English, plus Tesseract for the Indian-language packs the user
  turned on (IndicOcr). words() reads the same way but also says where each word is, for "Select text"
  in the full-screen viewer. With "Smart sorting" on, the same thumbnail also goes through the
  picture model (VisualSorter). Also streaming SHA-256 for copy detection.
*/

package com.promptphotos.app.work

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Point
import android.os.Bundle
import android.net.Uri
import android.util.Size
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.promptphotos.app.domain.Detection
import com.promptphotos.app.domain.ImageQuality
import com.promptphotos.app.domain.IndicText
import com.promptphotos.app.domain.IndexInfo
import com.promptphotos.app.domain.MediaItem
import com.promptphotos.app.domain.PhotoText
import com.promptphotos.app.domain.ReadLine
import com.promptphotos.app.domain.TextWord
import com.promptphotos.app.domain.VisualSort
import com.promptphotos.app.domain.brightness
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest

/**
 * Looks at each photo on the phone itself, using one 720 px thumbnail from Android
 * (never the full-size file): ML Kit labels and text (offline, free), a look-alike
 * fingerprint and a sharpness estimate. Photos never leave the phone.
 */
class Analyzer(ctx: Context, useVisual: Boolean = false, private val timer: ScanTimer? = null) {
    /** Application context for the content resolver. */
    private val app = ctx.applicationContext
    /** ML Kit image labeller (offline model), keeping labels with at least 50% confidence. */
    private val labeler = ImageLabeling.getClient(
        ImageLabelerOptions.Builder().setConfidenceThreshold(0.5f).build()
    )
    /** ML Kit text recogniser for Latin script (offline). */
    private val textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    /** Tesseract with the Indian-language packs the user downloaded; null if none. Opened on first use. */
    private val indicLazy = lazy { IndicOcr.reader(app) }
    private val indic by indicLazy
    /** The picture model, if "Smart sorting" is on. Opened on first use. */
    private val matcherLazy: Lazy<VisualSorter.Matcher?> = lazy { if (useVisual) VisualSorter.matcher(app) else null }
    private val matcher: VisualSorter.Matcher? by matcherLazy

    /**
     * Full analysis. Text is read only when [readText] is true (the scan leaves it to the user's
     * "Read text" request). Returns null if the file could not be read (deleted, corrupt, no access).
     */
    suspend fun analyse(
        item: MediaItem, readText: Boolean = false,
        readTextIf: (labels: List<String>, visual: List<Pair<String, Float>>) -> Boolean = { _, _ -> false },
    ): IndexInfo? {
        /** Thumbnail first; unreadable files return null and are counted as errors. */
        val bmp = loadThumbnail(item) ?: return null
        return try {
            val image = InputImage.fromBitmap(bmp, 0)
            val labels = timer.timed(ScanStep.LABELS) {
                try {
                    labeler.process(image).await().map { it.text to it.confidence }
                } catch (_: Exception) { emptyList() }
            }
            /** Picture-model scores ("Smart sorting"), before any text is read. */
            val seen = if (item.isVideo) null else timer.timed(ScanStep.MODEL) { matcher?.match(bmp) }
            val visual = seen?.scores.orEmpty()
            /** [readTextIf] decides from the labels (confidence 50% or more) and the picture model, on the same thumbnail. */
            val wantText = readText || readTextIf(labels.filter { it.second >= 0.5f }.map { it.first }, visual)
            val text = if (item.isVideo || !wantText) "" else timer.timed(ScanStep.QUICK_TEXT) {
                try {
                    cleanText(textRecognizer.process(image).await().text)
                } catch (_: Exception) { "" }
            }
            if (item.isVideo) IndexInfo(labels, text, System.currentTimeMillis())
            else timer.timed(ScanStep.PIXELS) {
                val grey = grey(bmp)
                val (bright, clipped) = ImageQuality.brightness(grey.first)
                IndexInfo(
                    labels, text, System.currentTimeMillis(),
                    dhash = dHash(bmp),
                    sharpness = ImageQuality.laplacianVariance(grey.first, grey.second, grey.third),
                    brightness = bright, clipped = clipped, visual = visual, picture = seen?.picture,
                )
            }
        } finally {
            bmp.recycle()
        }
    }

    /**
     * Only the picture model, for photos analysed before "Smart sorting" was turned on or before its vector was kept.
     * Null if the file can't be read or the model isn't available.
     */
    fun visualOnly(item: MediaItem): VisualSorter.Seen? {
        if (item.isVideo) return null
        val m = matcher ?: return null
        // Decoded straight to the model's size: a much smaller picture to decode and scale.
        val bmp = loadThumbnail(item, shortSide = VisualSort.INPUT) ?: return null
        return try { timer.timed(ScanStep.MODEL) { m.match(bmp) } } finally { bmp.recycle() }
    }

    /** For items scanned by an older version: add only the fingerprints, keep labels and text. */
    fun addFingerprints(item: MediaItem, old: IndexInfo): IndexInfo? {
        if (item.isVideo) return old
        /** Thumbnail for fingerprints only. */
        val bmp = loadThumbnail(item) ?: return null
        return try {
            val grey = grey(bmp)
            val (bright, clipped) = ImageQuality.brightness(grey.first)
            old.copy(dhash = dHash(bmp), sharpness = ImageQuality.laplacianVariance(grey.first, grey.second, grey.third), brightness = bright, clipped = clipped)
        } finally { bmp.recycle() }
    }

    /**
     * Quick text check on the small thumbnail, to decide whether the slow large read is worth it.
     * Null if the file or the reader failed (then the large read is done as before).
     */
    suspend fun quickText(item: MediaItem): String? {
        if (item.isVideo) return null
        val bmp = loadThumbnail(item) ?: return null
        return try {
            timer.timed(ScanStep.QUICK_TEXT) { cleanText(textRecognizer.process(InputImage.fromBitmap(bmp, 0)).await().text) }
        } catch (_: Exception) {
            null
        } finally {
            bmp.recycle()
        }
    }

    /**
     * Reads the text again from a larger copy (about 1600 px on the long side), so the small
     * print on screenshots, bills and tickets is legible. Still never the full-size photo.
     * Returns null if the file can't be read.
     */
    suspend fun deepText(item: MediaItem): String? {
        if (item.isVideo) return null
        /** Larger copy for a better text read. */
        val bmp = timer.timed(ScanStep.LARGE_PICTURE) { loadLarge(item) } ?: return null
        return try {
            val image = InputImage.fromBitmap(bmp, 0)
            val read = timer.timed(ScanStep.LARGE_TEXT) { textRecognizer.process(image).await() }
            // The language packs the user turned on; only their Indian-script words are added. Tesseract is
            // the slowest step by far, so it only runs when ML Kit saw a line it couldn't read clearly
            // (ML Kit marks lines of any script, and Indian scripts get a low confidence).
            val lines = read.textBlocks.flatMap { b -> b.lines.map { it.text to it.confidence } }
            val packs = if (indic == null || !IndicText.worthPackRead(lines)) "" else timer.timed(ScanStep.INDIAN_TEXT) { indic?.read(bmp).orEmpty() }
            cleanText(IndicText.merge(read.text, packs))
        } catch (_: Exception) {
            null
        } finally {
            bmp.recycle()
        }
    }

    /**
     * The words on the photo and where they are, read from the same larger copy as [deepText].
     * Nothing is saved. Returns null if the file can't be read.
     */
    suspend fun words(item: MediaItem): PhotoText? {
        if (item.isVideo) return null
        val bmp = loadLarge(item) ?: return null
        return try {
            val read = textRecognizer.process(InputImage.fromBitmap(bmp, 0)).await().textBlocks.flatMap { it.lines }
            val latin = read.map { line ->
                ReadLine(
                    line.elements.mapNotNull { e ->
                        val corners = e.cornerPoints?.takeIf { it.size == 4 } ?: return@mapNotNull null
                        TextWord(e.text, corners.flatMap { listOf(it.x.toFloat(), it.y.toFloat()) })
                    },
                    clear = line.confidence >= IndicText.CLEAR_LATIN,
                )
            }
            // Unlike a scan, always with the packs the user turned on: they asked for this photo, and the
            // English reader sometimes doesn't notice Indian text at all.
            PhotoText.merge(bmp.width, bmp.height, latin, indic?.words(bmp).orEmpty())
        } catch (_: Exception) {
            null
        } finally {
            bmp.recycle()
        }
    }

    /** Decodes the file scaled down to at most LARGE_EDGE px on its long side. */
    private fun loadLarge(item: MediaItem): Bitmap? = try {
        /** ImageDecoder reads the file through the content resolver. */
        val src = ImageDecoder.createSource(app.contentResolver, Uri.parse(item.uri))
        ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val long = maxOf(info.size.width, info.size.height)
            if (long > LARGE_EDGE) {
                val scale = LARGE_EDGE.toFloat() / long
                decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
            }
        }
    } catch (_: Throwable) {
        null
    }

    /** Releases the ML Kit models' resources. */
    fun close() {
        labeler.close()
        textRecognizer.close()
        if (indicLazy.isInitialized()) indic?.close()
        if (matcherLazy.isInitialized()) matcher?.close()
    }

    /**
     * Android's cached thumbnail of the photo (fast; about 720 px, never the full photo), decoded straight
     * into normal memory. Android's own loadThumbnail decodes into graphics memory, and copying that back
     * so the pixels can be read cost time on every photo. With [shortSide] the picture is also scaled down
     * while decoding, so its shorter side is that many pixels (the picture model only needs 224).
     */
    private fun loadThumbnail(item: MediaItem, shortSide: Int = 0): Bitmap? = timer.timed(ScanStep.THUMB) { loadThumbnailUntimed(item, shortSide) }

    /** [loadThumbnail] without timing. */
    private fun loadThumbnailUntimed(item: MediaItem, shortSide: Int): Bitmap? {
        val uri = Uri.parse(item.uri)
        return try {
            decodeThumbnail(uri, shortSide)
        } catch (_: Throwable) {
            null
        } ?: try {
            // Fallback: Android's own call, as before (also returns null for deleted or unreadable files).
            val raw = app.contentResolver.loadThumbnail(uri, Size(THUMB, THUMB), null)
            if (raw.config == Bitmap.Config.HARDWARE) raw.copy(Bitmap.Config.ARGB_8888, false).also { raw.recycle() } else raw
        } catch (_: Throwable) {
            null // deleted, corrupt, or access revoked: skipped and counted as an error
        }
    }

    /** What ContentResolver.loadThumbnail does, with a software bitmap and optional scaling while decoding. */
    private fun decodeThumbnail(uri: Uri, shortSide: Int): Bitmap? {
        val opts = Bundle().apply { putParcelable(ContentResolver.EXTRA_SIZE, Point(THUMB, THUMB)) }
        /** Thumbnails are stored unrotated; Android says how to turn them. */
        var orientation = 0
        val src = ImageDecoder.createSource {
            val afd = app.contentResolver.openTypedAssetFile(uri, "image/*", opts, null)
                ?: throw java.io.FileNotFoundException(uri.toString())
            orientation = afd.extras?.getInt(EXTRA_ORIENTATION, 0) ?: 0
            afd
        }
        val bmp = ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val w = info.size.width
            val h = info.size.height
            if (shortSide > 0 && minOf(w, h) > shortSide) {
                val scale = shortSide.toFloat() / minOf(w, h)
                decoder.setTargetSize(maxOf(shortSide, Math.round(w * scale)), maxOf(shortSide, Math.round(h * scale)))
            } else {
                // Same guard as Android's: if a much larger picture comes back, sample it down.
                val sample = maxOf(w / THUMB, h / THUMB)
                if (sample > 1) decoder.setTargetSampleSize(sample)
            }
        }
        val upright = if (orientation % 360 == 0) bmp else {
            val m = Matrix().apply { setRotate(orientation.toFloat()) }
            Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true).also { if (it !== bmp) bmp.recycle() }
        }
        // ML Kit and the pixel reads expect 8-bit colour (wide-colour files can decode to 16-bit).
        return if (upright.config == Bitmap.Config.ARGB_8888) upright
        else upright.copy(Bitmap.Config.ARGB_8888, false).also { upright.recycle() }
    }

    /** Shared constants and pure helpers. */
    companion object {
        /** Thumbnail size asked from Android. */
        const val THUMB = 720
        /** Extra Android puts on a thumbnail: degrees to turn it upright (ContentResolver.EXTRA_ORIENTATION, hidden). */
        private const val EXTRA_ORIENTATION = "android.content.extra.ORIENTATION"
        /** Long edge in px for the larger text read. */
        const val LARGE_EDGE = 1600
        /** Text kept per item; enough for a long receipt, small enough to keep in memory. */
        const val MAX_TEXT = 4000

        /** Keeps line breaks (needed to find a shop's name or a total), tidies spaces, caps the length. */
        fun cleanText(raw: String): String =
            raw.lines().map { it.replace(Regex("\\s+"), " ").trim() }.filter { it.isNotEmpty() }.joinToString("\n").take(MAX_TEXT)

        /** A grey copy [SAMPLE_WIDTH] wide, used for sharpness and brightness: (pixels, width, height). */
        fun grey(src: Bitmap): Triple<IntArray, Int, Int> {
            val w = ImageQuality.SAMPLE_WIDTH
            val h = (src.height * w.toFloat() / src.width).toInt().coerceIn(3, w * 3)
            val s = Bitmap.createScaledBitmap(src, w, h, true)
            val px = IntArray(w * h)
            s.getPixels(px, 0, w, 0, 0, w, h)
            if (s !== src) s.recycle()
            for (i in px.indices) px[i] = Detection.luminance(px[i])
            return Triple(px, w, h)
        }

        /** 64-bit look-alike fingerprint from a 9x8 grey thumbnail. */
        fun dHash(src: Bitmap): Long {
            val s = Bitmap.createScaledBitmap(src, 9, 8, true)
            val px = IntArray(72)
            s.getPixels(px, 0, 9, 0, 0, 9, 8)
            if (s !== src) s.recycle()
            return Detection.dHash(IntArray(72) { Detection.luminance(px[it]) })
        }

        /** Streams the file in 64 KB chunks; never loads it whole. Null if unreadable. */
        fun sha256(resolver: ContentResolver, uri: Uri): String? = try {
            val digest = MessageDigest.getInstance("SHA-256")
            resolver.openInputStream(uri)?.use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    digest.update(buf, 0, n)
                }
                digest.digest().joinToString("") { b -> "%02x".format(b) }
            }
        } catch (_: Exception) { null }
    }
}
