package com.promptphotos.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await

/**
 * Looks at each photo on the phone itself (Google ML Kit, offline, free) and
 * records labels such as "Dog", "Beach", "Food" plus any readable text.
 * Photos never leave the phone during this step.
 */
class Indexer(ctx: Context) {
    private val app = ctx.applicationContext
    private val labeler = ImageLabeling.getClient(
        ImageLabelerOptions.Builder().setConfidenceThreshold(0.5f).build()
    )
    private val textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    suspend fun index(item: MediaItem): IndexInfo {
        val bmp = loadBitmap(item) ?: return IndexInfo(emptyList(), "", System.currentTimeMillis())
        return try {
            val image = InputImage.fromBitmap(bmp, 0)
            val labels = try {
                labeler.process(image).await().map { it.text to it.confidence }
            } catch (_: Exception) { emptyList() }
            val text = if (item.isVideo) "" else try {
                textRecognizer.process(image).await().text.replace(Regex("\\s+"), " ").trim().take(400)
            } catch (_: Exception) { "" }
            IndexInfo(labels, text, System.currentTimeMillis())
        } finally {
            bmp.recycle()
        }
    }

    fun close() {
        labeler.close()
        textRecognizer.close()
    }

    @Suppress("DEPRECATION")
    private fun loadBitmap(item: MediaItem): Bitmap? = try {
        val uri = Uri.parse(item.uri)
        when {
            Build.VERSION.SDK_INT >= 29 ->
                app.contentResolver.loadThumbnail(uri, Size(720, 720), null)
            item.isVideo ->
                MediaStore.Video.Thumbnails.getThumbnail(
                    app.contentResolver, item.id, MediaStore.Video.Thumbnails.MINI_KIND, null
                )
            else -> decodeSampled(uri, 720)
        }
    } catch (_: Throwable) {
        null
    }

    private fun decodeSampled(uri: Uri, target: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        app.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= target && bounds.outHeight / (sample * 2) >= target) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return app.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }
}
