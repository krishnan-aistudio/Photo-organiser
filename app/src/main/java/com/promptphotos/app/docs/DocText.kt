/*
  FILE OVERVIEW
  Document Organiser: which files count as documents, and reading the text of office files and plain
  text on the device. Word, Excel, PowerPoint and OpenDocument files are zip files of XML, so the text
  is pulled out with Java's zip reader, no extra library. PDFs are read by DocReader (Android only).
  Pure Kotlin, so it is unit tested.
*/

package com.promptphotos.app.docs

import java.io.InputStream
import java.util.zip.ZipInputStream

/** The kinds of document the organiser lists. */
enum class DocKind(val label: String) {
    PDF("PDF"), WORD("Word"), EXCEL("Excel"), SLIDES("Slides"), TEXT("Text");
}

/** File-type rules and text extraction for documents (pure Kotlin). */
object DocText {
    /** Text kept per file: enough to sort it and search it, small enough for the database. */
    const val MAX_TEXT = 6000

    /** Extensions listed, by kind. Old binary .doc/.xls/.ppt are listed but sorted by name only. */
    private val KINDS = mapOf(
        "pdf" to DocKind.PDF,
        "docx" to DocKind.WORD, "doc" to DocKind.WORD, "odt" to DocKind.WORD, "rtf" to DocKind.WORD,
        "xlsx" to DocKind.EXCEL, "xls" to DocKind.EXCEL, "ods" to DocKind.EXCEL, "csv" to DocKind.EXCEL,
        "pptx" to DocKind.SLIDES, "ppt" to DocKind.SLIDES, "odp" to DocKind.SLIDES,
        "txt" to DocKind.TEXT, "md" to DocKind.TEXT,
    )

    /** MIME types for opening and sharing. */
    private val MIME = mapOf(
        "pdf" to "application/pdf",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "doc" to "application/msword",
        "odt" to "application/vnd.oasis.opendocument.text",
        "rtf" to "application/rtf",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "xls" to "application/vnd.ms-excel",
        "ods" to "application/vnd.oasis.opendocument.spreadsheet",
        "csv" to "text/csv",
        "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "ppt" to "application/vnd.ms-powerpoint",
        "odp" to "application/vnd.oasis.opendocument.presentation",
        "txt" to "text/plain",
        "md" to "text/markdown",
    )

    /** Lower-case extension of [name] ("" if none). */
    fun ext(name: String): String = name.substringAfterLast('.', "").lowercase()

    /** The kind of [name], or null if it isn't a document. */
    fun kindOf(name: String): DocKind? = KINDS[ext(name)]

    /** MIME type for [name]. */
    fun mimeOf(name: String): String = MIME[ext(name)] ?: "application/octet-stream"

    /** True if the text of [name] can be read without OCR (office zip files and plain text). */
    fun isZipOffice(name: String): Boolean = ext(name) in setOf("docx", "xlsx", "pptx", "odt", "ods", "odp")

    /** True for plain text files read directly. */
    fun isPlain(name: String): Boolean = ext(name) in setOf("txt", "md", "csv")

    /** Reads up to [MAX_TEXT] characters of a plain text file. */
    fun readPlain(input: InputStream): String {
        // Only the first 64 KB is read: tidy() keeps MAX_TEXT characters anyway.
        val buf = ByteArray(64 * 1024)
        var n = 0
        while (n < buf.size) {
            val r = input.read(buf, n, buf.size - n)
            if (r <= 0) break
            n += r
        }
        return tidy(String(buf, 0, n, Charsets.UTF_8))
    }

    /**
     * Text of a Word, Excel, PowerPoint or OpenDocument file: the body XML parts in the zip, tags
     * removed. Excel's words live in sharedStrings.xml; sheet cells with numbers are left out.
     */
    fun readZipOffice(name: String, input: InputStream): String {
        val e = ext(name)
        val out = StringBuilder()
        ZipInputStream(input).use { zip ->
            while (out.length < MAX_TEXT) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory || !wanted(e, entry.name)) continue
                // Each XML part is capped at 2 MB so a huge spreadsheet can't use up memory.
                val xml = readCapped(zip, 2 * 1024 * 1024)
                if (out.isNotEmpty()) out.append('\n')
                out.append(xmlText(xml))
            }
        }
        return tidy(out.toString())
    }

    /** The zip parts that hold a file's words. */
    private fun wanted(ext: String, part: String): Boolean = when (ext) {
        "docx" -> part == "word/document.xml" || part.startsWith("word/header") || part.startsWith("word/footer")
        "xlsx" -> part == "xl/sharedStrings.xml" || part == "xl/workbook.xml"
        "pptx" -> part.startsWith("ppt/slides/slide") && part.endsWith(".xml")
        "odt", "ods", "odp" -> part == "content.xml"
        else -> false
    }

    /** Reads at most [cap] bytes of the current zip entry as UTF-8. */
    private fun readCapped(input: InputStream, cap: Int): String {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (out.size() < cap) {
            val r = input.read(buf)
            if (r <= 0) break
            out.write(buf, 0, r)
        }
        return out.toString("UTF-8")
    }

    /** Paragraph, row and slide ends that become line breaks. */
    private val BREAKS = Regex("</(w:p|a:p|text:p|text:h|si|table:table-row|row)>|<(w:br|w:tab|text:tab|text:line-break)[^>]*/?>|<sheet [^>]*name=\"([^\"]*)\"[^>]*/>")
    /** Any XML tag, removed after the breaks are put in. */
    private val TAGS = Regex("<[^>]+>")

    /** Words of an XML part: tags out, breaks kept, the five XML entities decoded. Sheet names kept. */
    fun xmlText(xml: String): String {
        val withBreaks = BREAKS.replace(xml) { m -> m.groupValues[3].takeIf { it.isNotEmpty() }?.let { " $it\n" } ?: "\n" }
        return TAGS.replace(withBreaks, "")
            // &amp; last, so "&amp;lt;" becomes "&lt;" and not "<".
            .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")
    }

    /** One space between words, line breaks kept, empty lines dropped, capped at [MAX_TEXT]. */
    fun tidy(raw: String): String =
        raw.lineSequence().map { it.replace(Regex("\\s+"), " ").trim() }.filter { it.isNotEmpty() }
            .joinToString("\n").take(MAX_TEXT)
}
