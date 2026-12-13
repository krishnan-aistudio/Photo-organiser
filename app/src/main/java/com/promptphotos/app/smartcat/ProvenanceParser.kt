/*
  FILE OVERVIEW
  Smart Categories: reads provenance signals (IPTC digital source type, C2PA manifest, XMP creator
  tool, edit history, generator settings) from the metadata blocks of JPEG, PNG and WebP files,
  skipping image data. Pure Kotlin, unit-tested with synthetic files.
*/

package com.promptphotos.app.smartcat

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.Inflater

/** What a file's embedded metadata says about where it came from. Read from metadata blocks only, never pixels. */
data class ProvenanceSignals(
    /** A C2PA (Content Credentials) manifest is embedded. Its signature is NOT verified by this app. */
    val c2paManifest: Boolean = false,
    /** IPTC digital source types found in XMP or a C2PA manifest, e.g. "trainedAlgorithmicMedia". */
    val sourceTypes: Set<String> = emptySet(),
    /** The tool that wrote the C2PA manifest, if readable. */
    val claimGenerator: String? = null,
    /** XMP CreatorTool / softwareAgent. */
    val creatorTool: String? = null,
    /** Generation settings saved by an image generator (Stable Diffusion, ComfyUI, NovelAI, InvokeAI). */
    val embeddedGenerator: String? = null,
    /** PNG "Software" text. */
    val software: String? = null,
    /** XMP edit history is present (saved, converted, derived…). */
    val editHistory: Boolean = false,
    /** How many bytes were actually read (for tests and budgets). */
    val bytesRead: Int = 0,
) {
    /** Combines signals from two sources (first non-null value wins). */
    fun merge(o: ProvenanceSignals) = ProvenanceSignals(
        c2paManifest || o.c2paManifest, sourceTypes + o.sourceTypes, claimGenerator ?: o.claimGenerator,
        creatorTool ?: o.creatorTool, embeddedGenerator ?: o.embeddedGenerator, software ?: o.software,
        editHistory || o.editHistory, bytesRead + o.bytesRead,
    )
}

/**
 * Walks a JPEG, PNG or WebP file's structure and reads only its metadata blocks (EXIF/XMP
 * APP segments, JUMBF/C2PA, PNG text chunks), skipping the image data. Stops at the first
 * image data in JPEG/PNG, and never reads more than [MAX_BYTES] in total, so even a 50,000
 * photo library costs little I/O. Pure Kotlin so it can be unit-tested with byte arrays.
 */
object ProvenanceParser {
    /** Never read more than this from one file. */
    const val MAX_BYTES = 2 * 1024 * 1024
    /** Larger metadata chunks are skipped. */
    private const val MAX_CHUNK = 1024 * 1024

    /** Detects the format from the first 4 bytes and walks it. */
    fun parse(input: InputStream): ProvenanceSignals {
        /** Counting reader with the byte budget. */
        val r = Reader(input)
        return try {
            val head = r.readBytes(4) ?: return ProvenanceSignals()
            val text = when {
                head[0] == 0xFF.toByte() && head[1] == 0xD8.toByte() -> jpeg(r, head)
                head[0] == 0x89.toByte() && head[1] == 'P'.code.toByte() && head[2] == 'N'.code.toByte() -> png(r)
                String(head, Charsets.ISO_8859_1) == "RIFF" -> webp(r)
                else -> return ProvenanceSignals(bytesRead = r.read)
            }
            fromText(text).copy(bytesRead = r.read)
        } catch (_: Exception) {
            ProvenanceSignals(bytesRead = r.read) // truncated or unusual file: nothing known
        }
    }

    /** Reads signals from XMP or other metadata text obtained elsewhere (e.g. HEIF XMP through ExifInterface). */
    fun parseText(text: String): ProvenanceSignals = fromText(Collected().apply { sb.append(text.take(MAX_BYTES)) })

    // ------------------------------------------------------------------ formats

    /** JPEG: segments FFxx + length until the start-of-scan marker (image data). */
    private fun jpeg(r: Reader, head: ByteArray): Collected {
        /** Collected metadata text. */
        val out = Collected()
        // head = FF D8 + first marker (2 bytes)
        var b1 = head[2].toInt() and 0xFF
        /** Second byte of the current marker. */
        var b2 = head[3].toInt() and 0xFF
        while (true) {
            if (b1 != 0xFF) return out
            while (b2 == 0xFF) b2 = r.byte() ?: return out
            if (b2 == 0xDA || b2 == 0xD9) return out // start of image data / end: metadata is over
            if (b2 in 0xD0..0xD7 || b2 == 0x01) {
                b1 = r.byte() ?: return out; b2 = r.byte() ?: return out; continue
            }
            val len = r.u16be() ?: return out
            val size = len - 2
            if (size < 0) return out
            // APP1 (EXIF/XMP), APP11 (JUMBF / C2PA), COM (comments some generators use)
            if (b2 == 0xE1 || b2 == 0xEB || b2 == 0xFE) {
                val data = r.readBytes(size) ?: return out
                if (b2 == 0xEB) out.c2pa = out.c2pa || containsAscii(data, "c2pa")
                out.add(data)
            } else if (!r.skip(size)) return out
            if (r.read >= MAX_BYTES) return out
            b1 = r.byte() ?: return out
            b2 = r.byte() ?: return out
        }
    }

    /** PNG: chunks (length, type, data, CRC) until the first IDAT (image data). */
    private fun png(r: Reader): Collected {
        /** Collected metadata text. */
        val out = Collected()
        r.readBytes(4) ?: return out // rest of the 8-byte signature
        while (r.read < MAX_BYTES) {
            val len = r.u32be() ?: return out
            val type = r.readBytes(4)?.let { String(it, Charsets.ISO_8859_1) } ?: return out
            if (type == "IDAT" || type == "IEND") return out
            val wanted = type == "tEXt" || type == "iTXt" || type == "zTXt" || type == "caBX"
            if (wanted && len in 0L..MAX_CHUNK.toLong()) {
                val data = r.readBytes(len.toInt()) ?: return out
                when (type) {
                    "caBX" -> { out.c2pa = true; out.add(data) }
                    "zTXt" -> out.addPngText(data, compressed = true)
                    "iTXt" -> out.addPngText(data, international = true)
                    else -> out.addPngText(data)
                }
            } else if (!r.skip(len)) return out
            if (!r.skip(4)) return out // CRC
        }
        return out
    }

    /** WebP (RIFF): chunks of fourcc + little-endian size; image chunks are skipped, not read. */
    private fun webp(r: Reader): Collected {
        /** Collected metadata text. */
        val out = Collected()
        r.readBytes(4) ?: return out // file size
        /** Must be a WEBP RIFF file. */
        val form = r.readBytes(4)?.let { String(it, Charsets.ISO_8859_1) } ?: return out
        if (form != "WEBP") return out
        while (r.read < MAX_BYTES) {
            val fourcc = r.readBytes(4)?.let { String(it, Charsets.ISO_8859_1) } ?: return out
            val size = r.u32le() ?: return out
            val padded = size + (size and 1L)
            if ((fourcc == "XMP " || fourcc == "C2PA") && size <= MAX_CHUNK.toLong()) {
                val data = r.readBytes(size.toInt()) ?: return out
                if (fourcc == "C2PA") out.c2pa = true
                out.add(data)
                if (padded > size && !r.skip(1)) return out
            } else if (!r.skip(padded)) return out // image data is skipped, not read
        }
        return out
    }

    // ------------------------------------------------------------------ reading the collected text

    /** Metadata gathered while walking a file. */
    private class Collected {
        /** All metadata as Latin-1 text, searched by the regexes below. */
        val sb = StringBuilder()
        /** True once a C2PA manifest is seen. */
        var c2pa = false
        /** PNG text chunks by keyword. */
        val pngText = LinkedHashMap<String, String>()

        /** Appends one metadata block (bounded). */
        fun add(data: ByteArray) {
            if (sb.length < MAX_BYTES) sb.append(String(data, Charsets.ISO_8859_1)).append('\n')
        }

        /** Decodes a PNG tEXt / zTXt / iTXt chunk into keyword=value. */
        fun addPngText(data: ByteArray, compressed: Boolean = false, international: Boolean = false) {
            val nul = data.indexOf(0)
            if (nul <= 0) return
            val key = String(data, 0, nul, Charsets.ISO_8859_1)
            val value: String = when {
                compressed -> inflate(data.copyOfRange(nul + 2, data.size))?.let { String(it, Charsets.ISO_8859_1) } ?: return
                international -> {
                    // keyword\0 flag method lang\0 translated\0 text
                    if (nul + 2 >= data.size) return
                    val flag = data[nul + 1].toInt()
                    var p = nul + 3
                    repeat(2) { while (p < data.size && data[p] != 0.toByte()) p++; p++ }
                    if (p > data.size) return
                    val body = data.copyOfRange(p, data.size)
                    (if (flag == 1) inflate(body) else body)?.let { String(it, Charsets.UTF_8) } ?: return
                }
                else -> String(data, nul + 1, data.size - nul - 1, Charsets.ISO_8859_1)
            }
            pngText[key] = value.take(64 * 1024)
            if (sb.length < MAX_BYTES) sb.append(key).append('=').append(value.take(64 * 1024)).append('\n')
        }
    }

    /** IPTC digital source type URLs. */
    private val SOURCE_TYPE = Regex("digitalsourcetype/([A-Za-z]+)", RegexOption.IGNORE_CASE)
    /** XMP creator tool as an attribute. */
    private val CREATOR_ATTR = Regex("""(?:xmp:CreatorTool|stEvt:softwareAgent)\s*=\s*"([^"]{1,120})"""")
    /** XMP creator tool as an element. */
    private val CREATOR_ELEM = Regex("""<(?:xmp:CreatorTool|stEvt:softwareAgent)>([^<]{1,120})</""")

    /** Turns the collected text into signals. */
    private fun fromText(c: Collected): ProvenanceSignals {
        /** All collected text. */
        val t = c.sb.toString()
        /** Every digital source type mentioned. */
        val types = SOURCE_TYPE.findAll(t).map { it.groupValues[1] }.toSet()
        /** The creator tool, if any. */
        val creator = (CREATOR_ATTR.find(t) ?: CREATOR_ELEM.find(t))?.groupValues?.get(1)?.trim()
        /** The C2PA claim generator, only when a manifest exists. */
        val claim = if (c.c2pa) claimGenerator(t) else null
        /** Any sign of an editing history. */
        val history = t.contains("xmpMM:History") || t.contains("photoshop:History") || t.contains("stEvt:action")
        return ProvenanceSignals(
            c2paManifest = c.c2pa,
            sourceTypes = types,
            claimGenerator = claim?.takeIf { it.isNotBlank() },
            creatorTool = creator,
            embeddedGenerator = embeddedGenerator(c.pngText, t),
            software = c.pngText["Software"]?.trim()?.take(120),
            editHistory = history,
        )
    }

    /**
     * The tool named in a C2PA claim. Claims are CBOR, where a text value is a header byte
     * (0x60 + length, or 0x78/0x79 followed by the length) and then the text.
     */
    fun claimGenerator(t: String): String? {
        /** Position of the next "claim_generator" key. */
        var i = t.indexOf("claim_generator")
        while (i >= 0) {
            var p = i + "claim_generator".length
            if (t.startsWith("_info", p)) {
                // c2pa 2.x: claim_generator_info: [{ "name": "…", "version": "…" }]
                val n = t.indexOf("name", p)
                if (n in p..p + 40) cborText(t, n + 4)?.let { return it }
            } else {
                cborText(t, p)?.let { return it }
                // JSON-style manifests: "claim_generator":"…"
                if (p < t.length && t[p] == '"') {
                    p = t.indexOf('"', p + 1).takeIf { it > 0 }?.plus(1) ?: p
                }
                Regex("""^\s*:\s*"([^"]{2,120})"""").find(t.substring(p, minOf(t.length, p + 130)))?.let { return it.groupValues[1] }
            }
            i = t.indexOf("claim_generator", i + 1)
        }
        return null
    }

    /** Reads a CBOR text value (header byte + length + UTF-8 text) at a position. */
    private fun cborText(t: String, at: Int): String? {
        if (at >= t.length) return null
        /** CBOR header byte. */
        val h = t[at].code
        /** Length and start of the text. */
        val (len, start) = when (h) {
            in 0x60..0x77 -> (h - 0x60) to at + 1
            0x78 -> (t.getOrNull(at + 1)?.code ?: return null) to at + 2
            0x79 -> ((t.getOrNull(at + 1)?.code ?: return null) shl 8 or (t.getOrNull(at + 2)?.code ?: return null)) to at + 3
            else -> return null
        }
        if (len < 2 || start + len > t.length) return null
        /** The text, decoded as UTF-8. */
        val v = String(t.substring(start, start + len).toByteArray(Charsets.ISO_8859_1), Charsets.UTF_8).trim()
        return v.takeIf { s -> s.isNotEmpty() && s.all { it.code >= 0x20 } }?.take(120)
    }

    /** Recognises the settings image generators save inside their files. */
    fun embeddedGenerator(png: Map<String, String>, all: String): String? {
        /** Automatic1111 / Stable Diffusion WebUI settings. */
        val params = png["parameters"]
        if (params != null && params.contains("Steps:") && (params.contains("Sampler:") || params.contains("CFG scale:"))) return "Stable Diffusion"
        /** ComfyUI workflow JSON. */
        val prompt = png["prompt"] ?: png["workflow"]
        if (prompt != null && prompt.contains("class_type")) return "ComfyUI"
        if (png["Software"]?.contains("NovelAI", ignoreCase = true) == true) return "NovelAI"
        if (png.containsKey("invokeai_metadata") || png.containsKey("sd-metadata")) return "InvokeAI"
        if (png["Dream"] != null) return "Stable Diffusion"
        // Some apps write A1111-style settings into a JPEG comment or EXIF UserComment.
        if (all.contains("Steps: ") && all.contains("Sampler: ") && all.contains("CFG scale: ")) return "Stable Diffusion"
        return null
    }

    /** Decompresses zlib data (PNG zTXt / compressed iTXt), at most 256 KB. */
    private fun inflate(data: ByteArray): ByteArray? = try {
        /** Java's zlib decoder. */
        val inf = Inflater()
        inf.setInput(data)
        /** Decompressed bytes. */
        val out = ByteArrayOutputStream()
        /** Work buffer. */
        val buf = ByteArray(8192)
        while (!inf.finished() && out.size() < 256 * 1024) {
            val n = inf.inflate(buf)
            if (n == 0 && (inf.needsInput() || inf.needsDictionary())) break
            out.write(buf, 0, n)
        }
        inf.end()
        out.toByteArray()
    } catch (_: Exception) { null }

    /** True if the bytes contain an ASCII string. */
    private fun containsAscii(data: ByteArray, s: String): Boolean = String(data, Charsets.ISO_8859_1).contains(s)

    /** Counts bytes and refuses to go past [MAX_BYTES]. */
    private class Reader(private val input: InputStream) {
        /** Bytes read so far. */
        var read = 0

        /** One byte, or null at the end or over budget. */
        fun byte(): Int? {
            if (read >= MAX_BYTES) return null
            val b = input.read()
            if (b < 0) return null
            read++
            return b
        }

        /** Exactly n bytes, or null at the end or over budget. */
        fun readBytes(n: Int): ByteArray? {
            if (n < 0 || read + n > MAX_BYTES) return null
            val buf = ByteArray(n)
            var off = 0
            while (off < n) {
                val k = input.read(buf, off, n - off)
                if (k < 0) { read += off; return null } // end of file: keep what was found so far
                off += k
            }
            read += n
            return buf
        }

        /** Skips without reading into memory. Skipped bytes don't count toward the budget. */
        fun skip(n: Long): Boolean {
            var left = n
            while (left > 0) {
                val k = input.skip(left)
                if (k <= 0) {
                    if (input.read() < 0) return false
                    left--
                } else left -= k
            }
            return true
        }

        /** Int convenience overload of skip. */
        fun skip(n: Int): Boolean = skip(n.toLong())

        /** Big-endian 16-bit number (JPEG lengths). */
        fun u16be(): Int? { val a = byte() ?: return null; val b = byte() ?: return null; return (a shl 8) or b }
        /** Big-endian 32-bit number (PNG lengths). */
        fun u32be(): Long? {
            var v = 0L
            repeat(4) { v = (v shl 8) or (byte() ?: return null).toLong() }
            return v
        }
        /** Little-endian 32-bit number (WebP sizes). */
        fun u32le(): Long? {
            var v = 0L
            for (i in 0 until 4) v = v or ((byte() ?: return null).toLong() shl (8 * i))
            return v
        }
    }
}
