/*
  FILE OVERVIEW
  Reads the text of one document file on the device. PDFs: Android's own PdfRenderer draws the first
  pages and the ML Kit text reader the app already ships reads them (works for scanned PDFs too), plus
  the Indian-language packs the user turned on. Office files and text: DocText. Nothing leaves the phone.
*/

package com.promptphotos.app.docs

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.promptphotos.app.domain.IndicText
import com.promptphotos.app.work.IndicOcr
import kotlinx.coroutines.tasks.await
import java.io.File
import java.io.InputStream

/**
 * Reads document text for DocScanWorker. One reader is made per scan and closed at the end, so the
 * ML Kit recognisers are created once. The Indian-language reader is made only when a PDF needs it.
 */
class DocReader(private val ctx: Context) : AutoCloseable {
    /** ML Kit Latin-script text reader (bundled with the app). */
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    /** Readers for the Indian-language packs the user turned on; null if none are on. */
    private val indicLazy = lazy { IndicOcr.reader(ctx) }

    /** Text of the document at [path], a file path or a picked content:// uri ("" if unreadable). */
    suspend fun read(path: String, name: String): String = try {
        when {
            // PDFs need a file descriptor for PdfRenderer; the rest are read as a stream.
            DocText.ext(name) == "pdf" -> openFd(path)?.let { readPdf(it) }.orEmpty()
            DocText.isZipOffice(name) -> openStream(path)?.buffered()?.use { DocText.readZipOffice(name, it) }.orEmpty()
            DocText.isPlain(name) -> openStream(path)?.use { DocText.readPlain(it) }.orEmpty()
            else -> ""
        }
    } catch (e: Exception) {
        // A stopped scan must stop: cancellation is passed on, every other failure means "no text".
        if (e is kotlinx.coroutines.CancellationException) throw e
        ""
    } catch (_: OutOfMemoryError) {
        // A huge page or file: skip it rather than crash the scan.
        ""
    }

    /** Opens [path] as a stream: a picked content:// uri or a plain file path. */
    private fun openStream(path: String): InputStream? =
        if (DocFinder.isUri(path)) ctx.contentResolver.openInputStream(Uri.parse(path)) else File(path).inputStream()

    /** Opens [path] read-only as a file descriptor, for PdfRenderer. */
    private fun openFd(path: String): ParcelFileDescriptor? =
        if (DocFinder.isUri(path)) ctx.contentResolver.openFileDescriptor(Uri.parse(path), "r")
        else ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY)

    /** First [PDF_PAGES] pages drawn on white and read. Password-protected PDFs throw and give "". */
    private suspend fun readPdf(descriptor: ParcelFileDescriptor): String {
        val out = StringBuilder()
        descriptor.use { fd ->
            PdfRenderer(fd).use { pdf ->
                for (i in 0 until minOf(PDF_PAGES, pdf.pageCount)) {
                    val bmp = pdf.openPage(i).use { page ->
                        val w = PAGE_WIDTH
                        // Keep the page's shape; cap very tall pages at twice the width.
                        val h = (w.toFloat() * page.height / page.width.coerceAtLeast(1)).toInt().coerceIn(1, w * 2)
                        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
                            it.eraseColor(Color.WHITE) // PDF pages are transparent; OCR needs dark text on white
                            page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        }
                    }
                    try {
                        // English (Latin script) text, then the Indian-language packs, merged without repeats.
                        val latin = recognizer.process(InputImage.fromBitmap(bmp, 0)).await().text
                        val packs = indicLazy.value?.read(bmp).orEmpty()
                        if (out.isNotEmpty()) out.append('\n')
                        out.append(IndicText.merge(latin, packs))
                    } finally {
                        bmp.recycle() // free the page bitmap before drawing the next one
                    }
                }
            }
        }
        return DocText.tidy(out.toString())
    }

    /** Closes the ML Kit readers; the Indian-language ones only if they were made. */
    override fun close() {
        try { recognizer.close() } catch (_: Exception) {}
        if (indicLazy.isInitialized()) indicLazy.value?.close()
    }

    companion object {
        /** Bump when reading changes: every document is read again. */
        const val VERSION = 1
        /** PDF pages read per file: enough to sort it. */
        const val PDF_PAGES = 2
        /** Width a PDF page is drawn at (about 150 dpi for A4). */
        const val PAGE_WIDTH = 1240
    }
}
