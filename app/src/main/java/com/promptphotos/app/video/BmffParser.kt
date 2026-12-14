/*
  FILE OVERVIEW
  Reads provenance metadata from MP4 / MOV / 3GP videos (ISO base media file format) without reading
  the video data. It walks the top-level boxes, collects 'uuid' boxes (where C2PA manifests and XMP
  live) and a small 'moov' header (encoder tags such as ©too / ©swr), and skips 'mdat' (the media).
  The collected text is handed to ProvenanceParser.parseText, so videos and images share one set of
  provenance rules. Pure Kotlin, unit-tested with synthetic files.
*/
package com.promptphotos.app.video

import com.promptphotos.app.smartcat.ProvenanceParser
import com.promptphotos.app.smartcat.ProvenanceSignals
import java.io.InputStream

/** What a video file's metadata says, plus the encoder tag if one was found. */
data class VideoProvenance(val signals: ProvenanceSignals, val encoder: String?, val isBmff: Boolean, val bytesRead: Int)

object BmffParser {
    /** Never read more than this much metadata from one video. */
    const val MAX_BYTES = 2 * 1024 * 1024
    /** A 'uuid' box larger than this is skipped (real C2PA/XMP boxes are far smaller). */
    private const val MAX_UUID = 1024 * 1024
    /** A 'moov' box (the index of the video) is only read when it is this small. */
    private const val MAX_MOOV = 512 * 1024

    /** UUID of a C2PA manifest box in BMFF files (c2pa specification). */
    private val C2PA_UUID = hex("d8fec3d61b0e483c92975828877ec481")
    /** UUID of an XMP box in BMFF files (Adobe XMP specification part 3). */
    private val XMP_UUID = hex("be7acfcb97a942e89c71999491e3afac")

    /** Walks the top-level boxes of [input]. Unknown or broken files give empty signals, never an exception. */
    fun parse(input: InputStream): VideoProvenance {
        val r = Counting(input)
        val text = StringBuilder()
        var c2pa = false
        var bmff = false
        var encoder: String? = null
        try {
            var first = true
            while (r.read < MAX_BYTES) {
                // Box header: 32-bit size + 4-character type; size 1 = 64-bit size follows; size 0 = to end of file.
                val size32 = r.u32() ?: break
                val type = r.bytes(4)?.let { String(it, Charsets.ISO_8859_1) } ?: break
                if (first) {
                    // A BMFF file starts with 'ftyp' (or occasionally a free/skip/wide box, or moov/mdat).
                    if (type !in setOf("ftyp", "free", "skip", "wide", "moov", "mdat", "uuid", "pnot")) break
                    bmff = true; first = false
                }
                var header = 8L
                val size = when (size32) {
                    1L -> { header = 16; r.u64() ?: break }
                    0L -> Long.MAX_VALUE // last box runs to the end of the file
                    else -> size32
                }
                if (size < header) break
                val body = size - header
                when {
                    type == "uuid" && body in 16..MAX_UUID.toLong() -> {
                        val data = r.bytes(body.toInt()) ?: break
                        val id = data.copyOfRange(0, 16)
                        if (id.contentEquals(C2PA_UUID)) c2pa = true
                        if (id.contentEquals(C2PA_UUID) || id.contentEquals(XMP_UUID)) text.append(String(data, 16, data.size - 16, Charsets.ISO_8859_1)).append('\n')
                    }
                    type == "moov" && body <= MAX_MOOV -> {
                        val data = r.bytes(body.toInt()) ?: break
                        val s = String(data, Charsets.ISO_8859_1)
                        encoder = encoderTag(s)
                        // XMP can also sit inside moov/udta/XMP_.
                        val x = s.indexOf("<x:xmpmeta")
                        if (x >= 0) text.append(s.substring(x, minOf(s.length, x + 256 * 1024))).append('\n')
                        if (s.contains("c2pa")) text.append(s.take(64 * 1024)).append('\n')
                    }
                    size == Long.MAX_VALUE -> break // to end of file: nothing after it
                    else -> if (!r.skip(body)) break // 'mdat' and everything else is skipped, not read
                }
            }
        } catch (_: Exception) {
            // Truncated or unusual file: keep what was found.
        }
        val signals = ProvenanceParser.parseText(text.toString()).let { if (c2pa) it.copy(c2paManifest = true) else it }
        return VideoProvenance(signals, encoder, bmff, r.read)
    }

    /** The encoding tool tag (©too or ©swr) inside the moov box, if readable. */
    fun encoderTag(moov: String): String? {
        for (tag in listOf("©too", "©swr")) {
            val i = moov.indexOf(tag)
            if (i < 0) continue
            // iTunes-style: tag box followed by a 'data' box (8-byte header + 8 bytes type/locale) then text.
            val d = moov.indexOf("data", i)
            val start = if (d in i..i + 12) d + 12 else i + 4
            val v = moov.substring(start, minOf(moov.length, start + 80)).takeWhile { it.code in 0x20..0x7E }.trim()
            if (v.length >= 2) return v
        }
        return null
    }

    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    /** Counts bytes read; skipped bytes are not read and don't count. */
    private class Counting(private val input: InputStream) {
        var read = 0

        fun bytes(n: Int): ByteArray? {
            if (n < 0 || read + n > MAX_BYTES) return null
            val buf = ByteArray(n)
            var off = 0
            while (off < n) {
                val k = input.read(buf, off, n - off)
                if (k < 0) return null
                off += k
            }
            read += n
            return buf
        }

        fun skip(n: Long): Boolean {
            var left = n
            while (left > 0) {
                val k = input.skip(left)
                if (k <= 0) { if (input.read() < 0) return false; left-- } else left -= k
            }
            return true
        }

        fun u32(): Long? = bytes(4)?.fold(0L) { acc, b -> (acc shl 8) or (b.toLong() and 0xFF) }
        fun u64(): Long? = bytes(8)?.fold(0L) { acc, b -> (acc shl 8) or (b.toLong() and 0xFF) }
    }
}
