/*
  FILE OVERVIEW
  "Smart scan" on the phone: opens the picture model packed in the app and runs it with TensorFlow Lite
  on the scan's 720 px thumbnail. Nothing is downloaded and no photo leaves the phone.
*/

package com.promptphotos.app.work

import android.content.Context
import android.graphics.Bitmap
import com.promptphotos.app.domain.PictureFinder
import com.promptphotos.app.domain.PictureVector
import com.promptphotos.app.domain.PromptTable
import com.promptphotos.app.domain.SearchWords
import com.promptphotos.app.domain.VisualSort
import org.tensorflow.lite.Interpreter
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/** Matching pictures with the picture model. */
object VisualSorter {
    /** The model, mapped from the installed app: nothing is copied to storage, and the scan's workers share the same memory. */
    private fun model(ctx: Context): ByteBuffer =
        ctx.applicationContext.assets.openFd(VisualSort.MODEL_ASSET).use { fd ->
            FileInputStream(fd.fileDescriptor).use { it.channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength) }
        }

    /** Deletes the 41 MB copy that versions before the model was packed in the app downloaded. */
    fun removeDownloaded(ctx: Context) { File(ctx.applicationContext.filesDir, "visual").deleteRecursively() }

    /** The prompt tables from the app's assets (each read once). */
    @Volatile private var prompts: PromptTable? = null
    @Volatile private var subjects: PromptTable? = null
    @Volatile private var homes: PromptTable? = null
    private fun table(ctx: Context, asset: String): PromptTable? = try {
        ctx.applicationContext.assets.open(asset).use { PromptTable.parse(it.readBytes()) }
    } catch (_: Exception) { null }

    /** Search by description and likeness, from the app's assets (read once, about 2 MB). */
    @Volatile private var finder: PictureFinder? = null

    /** Finds photos by how they look; null only if the assets can't be read. Call from a background thread. */
    fun finder(ctx: Context): PictureFinder? = finder ?: synchronized(this) {
        finder ?: try {
            val words = ctx.applicationContext.assets.open(PictureFinder.WORDS_ASSET).use { SearchWords.parse(it.readBytes()) }
            val background = subjects ?: table(ctx, VisualSort.SUBJECTS_ASSET)?.also { subjects = it }
            if (words == null || background == null) null else PictureFinder(words, background).also { finder = it }
        } catch (_: Exception) { null }
    }

    /**
     * A matcher for one scan worker, or null if the model can't start.
     * Not thread-safe: one per worker, closed with [Matcher.close].
     */
    fun matcher(ctx: Context): Matcher? {
        val table = prompts ?: table(ctx, VisualSort.PROMPTS_ASSET)?.also { prompts = it } ?: return null
        val subj = subjects ?: table(ctx, VisualSort.SUBJECTS_ASSET)?.also { subjects = it } ?: return null
        val home = homes ?: table(ctx, VisualSort.HOMES_ASSET)?.also { homes = it } ?: return null
        return try {
            // One thread each: the scan already runs 2 to 4 workers side by side.
            Matcher(Interpreter(model(ctx), Interpreter.Options().setNumThreads(1)), table, subj, home)
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * The scores again from the vector kept for a photo, when only the word tables changed in an update:
     * the photo isn't opened and the model isn't run. Null if the tables can't be read. A new model file
     * makes kept vectors useless: clear them (photo_vectors) in the same update.
     */
    fun rescore(ctx: Context, picture: PictureVector): List<Pair<String, Float>>? {
        val table = prompts ?: table(ctx, VisualSort.PROMPTS_ASSET)?.also { prompts = it } ?: return null
        val subj = subjects ?: table(ctx, VisualSort.SUBJECTS_ASSET)?.also { subjects = it } ?: return null
        val home = homes ?: table(ctx, VisualSort.HOMES_ASSET)?.also { homes = it } ?: return null
        if (picture.bytes.size != table.dim) return null
        return VisualSort.stored(picture.embedding(), table, subj, home)
    }

    /** What the model saw in one picture: the scores to store ([VisualSort.toStored]) and the picture's vector. */
    class Seen(val scores: List<Pair<String, Float>>, val picture: PictureVector)

    /** Matches one picture at a time. */
    class Matcher internal constructor(private val tflite: Interpreter, private val table: PromptTable, private val subjects: PromptTable, private val homes: PromptTable) {
        private val side = VisualSort.INPUT
        /** Input: 1 x 224 x 224 x 3 floats, RGB 0..255 (the model does its own normalising). */
        private val input = ByteBuffer.allocateDirect(side * side * 3 * 4).order(ByteOrder.nativeOrder())
        private val output = Array(1) { FloatArray(table.dim) }
        private val pixels = IntArray(side * side)
        private val rgb = FloatArray(side * side * 3)

        /** What the model sees in this picture; null if it failed. */
        fun match(bmp: Bitmap): Seen? = try {
            val crop = centreCrop(bmp)
            crop.getPixels(pixels, 0, side, 0, 0, side, side)
            if (crop !== bmp) crop.recycle()
            // Filled as one array and copied in one go (150,000 single writes into the buffer were slow).
            var j = 0
            for (p in pixels) {
                rgb[j++] = ((p shr 16) and 0xFF).toFloat()
                rgb[j++] = ((p shr 8) and 0xFF).toFloat()
                rgb[j++] = (p and 0xFF).toFloat()
            }
            input.rewind()
            input.asFloatBuffer().put(rgb)
            input.rewind()
            tflite.run(input, output)
            val picture = VisualSort.normalise(output[0])
            Seen(
                VisualSort.stored(picture, table, subjects, homes),
                PictureVector.of(picture),
            )
        } catch (_: Throwable) {
            null
        }

        /** Shorter side scaled to 224, then the middle 224 x 224 square (as the model was trained). */
        private fun centreCrop(src: Bitmap): Bitmap {
            val scale = side.toFloat() / minOf(src.width, src.height)
            val w = maxOf(side, Math.round(src.width * scale))
            val h = maxOf(side, Math.round(src.height * scale))
            val scaled = Bitmap.createScaledBitmap(src, w, h, true)
            val out = Bitmap.createBitmap(scaled, (w - side) / 2, (h - side) / 2, side, side)
            if (scaled !== src && scaled !== out) scaled.recycle()
            return out
        }

        /** Frees the native interpreter. */
        fun close() = try { tflite.close() } catch (_: Throwable) {}
    }
}
