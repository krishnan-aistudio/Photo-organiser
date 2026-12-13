/*
  FILE OVERVIEW
  JVM unit tests for the Smart Categories metadata parser: XMP source types and creator tools, C2PA in
  JPEG APP11 and PNG caBX, edit history, Stable Diffusion / ComfyUI / NovelAI settings, WebP XMP,
  stopping at image data, and safety on truncated or garbage files. Test files are built in memory.
*/

package com.promptphotos.app

import com.promptphotos.app.smartcat.ProvenanceParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.CRC32
import java.util.zip.Deflater

/** Builds tiny JPEG, PNG and WebP files with metadata blocks and checks what the parser reads. */
class ProvenanceParserTest {
    private fun jpeg(vararg segments: Pair<Int, ByteArray>, imageBytes: Int = 50_000): ByteArray {
        val o = ByteArrayOutputStream()
        o.write(byteArrayOf(0xFF.toByte(), 0xD8.toByte()))
        for ((marker, data) in segments) {
            o.write(0xFF); o.write(marker)
            val len = data.size + 2
            o.write(len shr 8); o.write(len and 0xFF)
            o.write(data)
        }
        o.write(0xFF); o.write(0xDA) // start of scan: image data follows
        o.write(ByteArray(imageBytes) { 0x55 })
        // Metadata after the image data must never be read.
        o.write("digitalsourcetype/trainedAlgorithmicMedia".toByteArray())
        return o.toByteArray()
    }

    private fun xmp(body: String) = ("http://ns.adobe.com/xap/1.0/\u0000<x:xmpmeta><rdf:Description $body/></x:xmpmeta>").toByteArray(Charsets.ISO_8859_1)

    private fun pngChunk(type: String, data: ByteArray): ByteArray {
        val o = ByteArrayOutputStream()
        val n = data.size
        o.write(byteArrayOf((n ushr 24).toByte(), (n ushr 16).toByte(), (n ushr 8).toByte(), n.toByte()))
        val td = type.toByteArray(Charsets.ISO_8859_1) + data
        o.write(td)
        val crc = CRC32().apply { update(td) }.value
        o.write(byteArrayOf((crc ushr 24).toByte(), (crc ushr 16).toByte(), (crc ushr 8).toByte(), crc.toByte()))
        return o.toByteArray()
    }

    private fun png(vararg chunks: ByteArray): ByteArray {
        val o = ByteArrayOutputStream()
        o.write(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 0x0D, 0x0A, 0x1A, 0x0A))
        o.write(pngChunk("IHDR", ByteArray(13)))
        chunks.forEach { o.write(it) }
        o.write(pngChunk("IDAT", ByteArray(1000)))
        o.write(pngChunk("tEXt", "parameters\u0000Steps: 20, Sampler: Euler".toByteArray()))
        o.write(pngChunk("IEND", ByteArray(0)))
        return o.toByteArray()
    }

    private fun text(key: String, value: String) = pngChunk("tEXt", "$key\u0000$value".toByteArray(Charsets.ISO_8859_1))

    // Test: Jpeg xmp digital source type and creator tool.
    @Test fun jpegXmpDigitalSourceTypeAndCreatorTool() {
        val f = jpeg(0xE1 to xmp("""Iptc4xmpExt:DigitalSourceType="http://cv.iptc.org/newscodes/digitalsourcetype/trainedAlgorithmicMedia" xmp:CreatorTool="Google Imagen""""))
        val s = ProvenanceParser.parse(ByteArrayInputStream(f))
        assertEquals(setOf("trainedAlgorithmicMedia"), s.sourceTypes)
        assertEquals("Google Imagen", s.creatorTool)
        assertFalse(s.c2paManifest)
    }

    // Test: Jpeg stops at image data and skips it.
    @Test fun jpegStopsAtImageDataAndSkipsIt() {
        val f = jpeg(0xE0 to ByteArray(14), imageBytes = 1_000_000)
        val counting = CountingStream(ByteArrayInputStream(f))
        val s = ProvenanceParser.parse(counting)
        assertTrue(s.sourceTypes.isEmpty()) // the text after SOS was not read
        assertTrue("read ${counting.read} bytes", counting.read < 100)
    }

    // Test: Jpeg c2pa in app11.
    @Test fun jpegC2paInApp11() {
        val jumbf = "JP\u0000\u0001jumbc2pa\u0000claim_generatorx\u0010ChatGPT image gen digitalsourcetype/trainedAlgorithmicMedia".toByteArray(Charsets.ISO_8859_1)
        val s = ProvenanceParser.parse(ByteArrayInputStream(jpeg(0xEB to jumbf)))
        assertTrue(s.c2paManifest)
        assertEquals(setOf("trainedAlgorithmicMedia"), s.sourceTypes)
        assertTrue(s.claimGenerator!!.startsWith("ChatGPT"))
    }

    // Test: Jpeg edit history.
    @Test fun jpegEditHistory() {
        val s = ProvenanceParser.parse(ByteArrayInputStream(jpeg(0xE1 to xmp("""xmpMM:History="x" xmp:CreatorTool="Adobe Photoshop 25.0""""))))
        assertTrue(s.editHistory)
        assertEquals("Adobe Photoshop 25.0", s.creatorTool)
    }

    // Test: Png stable diffusion parameters before image data.
    @Test fun pngStableDiffusionParametersBeforeImageData() {
        val s = ProvenanceParser.parse(ByteArrayInputStream(png(text("parameters", "a cat\nSteps: 30, Sampler: DPM++ 2M, CFG scale: 7"))))
        assertEquals("Stable Diffusion", s.embeddedGenerator)
    }

    // Test: Png text after image data is ignored.
    @Test fun pngTextAfterImageDataIsIgnored() {
        // png() always appends SD parameters after IDAT; with nothing before it there is no generator.
        val s = ProvenanceParser.parse(ByteArrayInputStream(png()))
        assertNull(s.embeddedGenerator)
    }

    // Test: Png comfy ui compressed and c2pa.
    @Test fun pngComfyUiCompressedAndC2pa() {
        val deflater = Deflater().apply { setInput("""{"3":{"class_type":"KSampler"}}""".toByteArray()); finish() }
        val buf = ByteArray(256); val n = deflater.deflate(buf)
        val ztxt = pngChunk("zTXt", "prompt\u0000\u0000".toByteArray() + buf.copyOf(n))
        val s = ProvenanceParser.parse(ByteArrayInputStream(png(ztxt, pngChunk("caBX", "c2pa".toByteArray()))))
        assertEquals("ComfyUI", s.embeddedGenerator)
        assertTrue(s.c2paManifest)
    }

    // Test: Png software text.
    @Test fun pngSoftwareText() {
        val s = ProvenanceParser.parse(ByteArrayInputStream(png(text("Software", "NovelAI"))))
        assertEquals("NovelAI", s.software)
        assertEquals("NovelAI", s.embeddedGenerator)
    }

    // Test: Webp xmp chunk after image data.
    @Test fun webpXmpChunkAfterImageData() {
        val o = ByteArrayOutputStream()
        fun chunk(fourcc: String, data: ByteArray) {
            o.write(fourcc.toByteArray(Charsets.ISO_8859_1))
            val n = data.size
            o.write(byteArrayOf(n.toByte(), (n ushr 8).toByte(), (n ushr 16).toByte(), (n ushr 24).toByte()))
            o.write(data); if (n % 2 == 1) o.write(0)
        }
        chunk("VP8X", ByteArray(10))
        chunk("VP8 ", ByteArray(20_001))
        chunk("XMP ", """<x:xmpmeta Iptc4xmpExt:DigitalSourceType="http://cv.iptc.org/newscodes/digitalsourcetype/compositeWithTrainedAlgorithmicMedia"/>""".toByteArray())
        val body = o.toByteArray()
        val file = "RIFF".toByteArray() + byteArrayOf(0, 0, 0, 0) + "WEBP".toByteArray() + body
        val s = ProvenanceParser.parse(ByteArrayInputStream(file))
        assertEquals(setOf("compositeWithTrainedAlgorithmicMedia"), s.sourceTypes)
    }

    // Test: Garbage and truncated files are safe.
    @Test fun garbageAndTruncatedFilesAreSafe() {
        assertTrue(ProvenanceParser.parse(ByteArrayInputStream(ByteArray(0))).sourceTypes.isEmpty())
        assertTrue(ProvenanceParser.parse(ByteArrayInputStream("hello world".toByteArray())).sourceTypes.isEmpty())
        val cut = jpeg(0xE1 to xmp("""xmp:CreatorTool="X"""")).copyOf(10)
        assertTrue(ProvenanceParser.parse(ByteArrayInputStream(cut)).sourceTypes.isEmpty())
    }

    private class CountingStream(private val inner: InputStream) : InputStream() {
        var read = 0L
        override fun read(): Int = inner.read().also { if (it >= 0) read++ }
        override fun read(b: ByteArray, off: Int, len: Int): Int = inner.read(b, off, len).also { if (it > 0) read += it }
        override fun skip(n: Long): Long = inner.skip(n)
    }
}
