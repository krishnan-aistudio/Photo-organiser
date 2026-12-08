package com.promptphotos.app.work

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Size
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.promptphotos.app.domain.Detection
import com.promptphotos.app.domain.ImageQuality
import com.promptphotos.app.domain.IndexInfo
import com.promptphotos.app.domain.MediaItem
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest

/**
 * Looks at each photo on the phone itself, using one 720 px thumbnail from Android
 * (never the full-size file): ML Kit labels and text (offline, free), a look-alike
 * fingerprint and a sharpness estimate. Photos never leave the phone.
 */
class Analyzer(ctx: Context) {
    private val app = ctx.applicationContext
    private val labeler = ImageLabeling.getClient(
        ImageLabelerOptions.Builder().setConfidenceThreshold(0.5f).build()
    )
    private val textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    /** Full analysis. Returns null if the file could not be read (deleted, corrupt, no access). */
    suspend fun analyse(item: MediaItem): IndexInfo? {
        val bmp = loadThumbnail(item) ?: return null
        return try {
            val image = InputImage.fromBitmap(bmp, 0)
            val labels = try {
                labeler.process(image).await().map { it.text to it.confidence }
            } catch (_: Exception) { emptyList() }
            val text = if (item.isVideo) "" else try {
                textRecognizer.process(image).await().text.replace(Regex("\\s+"), " ").trim().take(400)
            } catch (_: Exception) { "" }
            IndexInfo(
                labels, text, System.currentTimeMillis(),
                dhash = if (item.isVideo) null else dHash(bmp),
                sharpness = if (item.isVideo) null else sharpness(bmp),
            )
        } finally {
            bmp.recycle()
        }
    }

    /** For items scanned by an older version: add only the fingerprints, keep labels and text. */
    fun addFingerprints(item: MediaItem, old: IndexInfo): IndexInfo? {
        if (item.isVideo) return old
        val bmp = loadThumbnail(item) ?: return null
        return try { old.copy(dhash = dHash(bmp), sharpness = sharpness(bmp)) } finally { bmp.recycle() }
    }

    fun close() {
        labeler.close()
        textRecognizer.close()
    }

    private fun loadThumbnail(item: MediaItem): Bitmap? = try {
        val raw = app.contentResolver.loadThumbnail(Uri.parse(item.uri), Size(720, 720), null)
        if (raw.config == Bitmap.Config.HARDWARE) raw.copy(Bitmap.Config.ARGB_8888, false).also { raw.recycle() } else raw
    } catch (_: Throwable) {
        null // deleted, corrupt, or access revoked: skipped and counted as an error
    }

    companion object {
        fun dHash(src: Bitmap): Long {
            val s = Bitmap.createScaledBitmap(src, 9, 8, true)
            val px = IntArray(72)
            s.getPixels(px, 0, 9, 0, 0, 9, 8)
            if (s !== src) s.recycle()
            return Detection.dHash(IntArray(72) { Detection.luminance(px[it]) })
        }

        fun sharpness(src: Bitmap): Double {
            val w = ImageQuality.SAMPLE_WIDTH
            val h = (src.height * w.toFloat() / src.width).toInt().coerceIn(3, w * 3)
            val s = Bitmap.createScaledBitmap(src, w, h, true)
            val px = IntArray(w * h)
            s.getPixels(px, 0, w, 0, 0, w, h)
            if (s !== src) s.recycle()
            for (i in px.indices) px[i] = Detection.luminance(px[i])
            return ImageQuality.laplacianVariance(px, w, h)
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
