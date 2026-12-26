/*
  FILE OVERVIEW
  "Smart sorting" on the phone: downloads the optional picture model (only when the user turns
  it on, in the first-scan setup or in Settings; checked against a pinned SHA-256, kept in the app's private files), and runs it
  with TensorFlow Lite on the scan's 720 px thumbnail. Only the model is downloaded; no photo leaves the phone.
*/

package com.promptphotos.app.work

import android.content.Context
import android.graphics.Bitmap
import com.promptphotos.app.domain.PromptTable
import com.promptphotos.app.domain.VisualSort
import org.tensorflow.lite.Interpreter
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

/** The picture model on this phone, and matching pictures with it. */
object VisualSorter {
    /** Where the model is kept. */
    private fun file(ctx: Context) = File(File(ctx.applicationContext.filesDir, "visual"), "model-v${VisualSort.MODEL_VERSION}.tflite")

    /** True if the model is on this phone. */
    fun installed(ctx: Context): Boolean = file(ctx).isFile

    /**
     * Downloads the model, reporting progress from 0 to 1. Written to a temporary file and moved
     * into place only if its SHA-256 matches. Returns false on any failure (no network, wrong file).
     * One download at a time (Settings and the scan can both ask); true at once if it is already here.
     */
    fun download(ctx: Context, progress: (Float) -> Unit): Boolean =
        synchronized(this) { installed(ctx) || fetch(ctx, progress) }

    /** The download itself; see [download]. */
    private fun fetch(ctx: Context, progress: (Float) -> Unit): Boolean {
        val spec = VisualSort.MODEL
        val target = file(ctx)
        val dir = target.parentFile!!.apply { mkdirs() }
        // Older model versions are removed so only one copy takes space.
        dir.listFiles()?.filter { it.name != target.name }?.forEach { it.delete() }
        val tmp = File(dir, "download.part")
        return try {
            val c = URL(spec.url).openConnection() as HttpURLConnection
            c.connectTimeout = 20_000
            c.readTimeout = 30_000
            c.instanceFollowRedirects = true
            try {
                if (c.responseCode != 200) return false
                val md = MessageDigest.getInstance("SHA-256")
                var got = 0L
                c.inputStream.use { input ->
                    tmp.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            md.update(buf, 0, n)
                            got += n
                            progress((got.toFloat() / spec.bytes).coerceAtMost(1f))
                        }
                    }
                }
                val hex = md.digest().joinToString("") { "%02x".format(it) }
                hex == spec.sha256 && tmp.renameTo(target)
            } finally {
                c.disconnect()
            }
        } catch (_: Exception) {
            false
        } finally {
            tmp.delete()
        }
    }

    /** Deletes the model. */
    fun remove(ctx: Context) { file(ctx).parentFile?.deleteRecursively() }

    /** The prompt tables from the app's assets (each read once). */
    @Volatile private var prompts: PromptTable? = null
    @Volatile private var subjects: PromptTable? = null
    @Volatile private var homes: PromptTable? = null
    private fun table(ctx: Context, asset: String): PromptTable? = try {
        ctx.applicationContext.assets.open(asset).use { PromptTable.parse(it.readBytes()) }
    } catch (_: Exception) { null }

    /**
     * A matcher for one scan worker, or null if the model isn't on the phone or can't start.
     * Not thread-safe: one per worker, closed with [Matcher.close].
     */
    fun matcher(ctx: Context): Matcher? {
        val f = file(ctx)
        val table = prompts ?: table(ctx, VisualSort.PROMPTS_ASSET)?.also { prompts = it } ?: return null
        val subj = subjects ?: table(ctx, VisualSort.SUBJECTS_ASSET)?.also { subjects = it } ?: return null
        val home = homes ?: table(ctx, VisualSort.HOMES_ASSET)?.also { homes = it } ?: return null
        if (!f.isFile) return null
        return try {
            // One thread each: the scan already runs 2 to 4 workers side by side.
            Matcher(Interpreter(f, Interpreter.Options().setNumThreads(1)), table, subj, home)
        } catch (_: Throwable) {
            null
        }
    }

    /** Matches one picture at a time. */
    class Matcher internal constructor(private val tflite: Interpreter, private val table: PromptTable, private val subjects: PromptTable, private val homes: PromptTable) {
        private val side = VisualSort.INPUT
        /** Input: 1 x 224 x 224 x 3 floats, RGB 0..255 (the model does its own normalising). */
        private val input = ByteBuffer.allocateDirect(side * side * 3 * 4).order(ByteOrder.nativeOrder())
        private val output = Array(1) { FloatArray(table.dim) }
        private val pixels = IntArray(side * side)
        private val rgb = FloatArray(side * side * 3)

        /** Scores stored for this picture ([VisualSort.toStored]); null if the model failed. */
        fun match(bmp: Bitmap): List<Pair<String, Float>>? = try {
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
            VisualSort.toStored(VisualSort.scores(picture, table), VisualSort.subjectOf(picture, subjects), VisualSort.homeOf(picture, homes))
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
