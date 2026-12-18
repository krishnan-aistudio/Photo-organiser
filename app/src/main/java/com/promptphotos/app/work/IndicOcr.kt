/*
  FILE OVERVIEW
  Text in Indian languages (Hindi, Marathi, Malayalam, Tamil, Telugu, Kannada, Bengali, Assamese,
  Gujarati, Punjabi, Odia, Urdu), read on the phone with Tesseract. Language packs are
  downloaded only when the user turns a language on in Settings, checked against a pinned SHA-256,
  and kept in the app's private files. Only the pack is downloaded; no photo or text leaves the phone.
*/

package com.promptphotos.app.work

import android.content.Context
import android.graphics.Bitmap
import com.googlecode.tesseract.android.TessBaseAPI
import com.promptphotos.app.domain.IndicText
import com.promptphotos.app.domain.TextLang
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Language packs on this phone, and reading with them. */
object IndicOcr {
    /** Tesseract's data folder (it must hold a "tessdata" folder with the packs). */
    private fun root(ctx: Context) = File(ctx.applicationContext.filesDir, "tesseract")
    /** Folder with the *.traineddata packs. */
    private fun dir(ctx: Context) = File(root(ctx), "tessdata")
    /** The pack file of one language. */
    private fun file(ctx: Context, code: String) = File(dir(ctx), "$code.traineddata")

    /** Codes of the packs on this phone, in Settings order. */
    fun installed(ctx: Context): List<String> = IndicText.PACKS.map { it.code }.filter { file(ctx, it).isFile }

    /**
     * Downloads one pack, reporting progress from 0 to 1. Written to a temporary file and moved
     * into place only if its SHA-256 matches. Returns false on any failure (no network, wrong file).
     */
    fun download(ctx: Context, lang: TextLang, progress: (Float) -> Unit): Boolean {
        val d = dir(ctx).apply { mkdirs() }
        val tmp = File(d, "${lang.code}.part")
        return try {
            val c = URL(IndicText.url(lang.code)).openConnection() as HttpURLConnection
            c.connectTimeout = 20_000 // ms to connect
            c.readTimeout = 30_000 // ms to wait for each part of the file
            try {
                if (c.responseCode != 200) return false
                // The hash is worked out while the file is written, so the pack is read only once.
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
                            if (lang.bytes > 0) progress((got.toFloat() / lang.bytes).coerceAtMost(1f))
                        }
                    }
                }
                val hex = md.digest().joinToString("") { "%02x".format(it) }
                // Only a pack with the pinned hash is kept; anything else is thrown away below.
                hex == lang.sha256 && tmp.renameTo(file(ctx, lang.code))
            } finally {
                c.disconnect()
            }
        } catch (_: Exception) {
            false
        } finally {
            tmp.delete() // leftover part file (already gone after a successful rename)
        }
    }

    /** Deletes a pack. */
    fun remove(ctx: Context, code: String) { file(ctx, code).delete() }

    /**
     * A Tesseract reader for every pack on the phone, or null if there are none or it can't start.
     * Not thread-safe: one per worker, closed with [Reader.close].
     */
    fun reader(ctx: Context): Reader? {
        val langs = installed(ctx)
        if (langs.isEmpty()) return null
        val tess = TessBaseAPI()
        return try {
            // One reader for all packs at once: "hin+mal+tam". LSTM is the engine the fast packs are made for.
            if (tess.init(root(ctx).absolutePath, langs.joinToString("+"), TessBaseAPI.OEM_LSTM_ONLY)) Reader(tess)
            else { tess.recycle(); null }
        } catch (_: Throwable) {
            tess.recycle()
            null
        }
    }

    /** Reads one picture at a time with the packs it was opened with. */
    class Reader internal constructor(private val tess: TessBaseAPI) {
        /** Words read with at least [MIN_CONFIDENCE]% confidence, Indian scripts only; "" on failure. */
        fun read(bmp: Bitmap): String = try {
            // Tesseract needs ARGB_8888; other bitmaps are copied (and the copy freed below).
            val argb = if (bmp.config == Bitmap.Config.ARGB_8888) bmp else bmp.copy(Bitmap.Config.ARGB_8888, false)
            try {
                tess.setImage(argb)
                tess.getUTF8Text() // runs recognition; the confident words are taken next
                IndicText.keepIndic(tess.getConfidentText(MIN_CONFIDENCE, TessBaseAPI.PageIteratorLevel.RIL_WORD))
            } finally {
                if (argb !== bmp) argb.recycle()
                tess.clear() // forget this picture before the next one
            }
        } catch (_: Throwable) {
            ""
        }

        /** Frees the native reader. */
        fun close() = try { tess.recycle() } catch (_: Throwable) {}
    }

    /** Words below this confidence are usually misreads of pictures or English text. */
    const val MIN_CONFIDENCE = 55
}
