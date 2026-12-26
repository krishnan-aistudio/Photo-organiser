/*
  FILE OVERVIEW
  Reads the words and their places from real pictures with the real text readers (ML Kit, and Tesseract
  with a downloaded language pack), as "Select text" does.
*/

package com.promptphotos.app

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.promptphotos.app.data.MediaRepo
import com.promptphotos.app.domain.IndicText
import com.promptphotos.app.domain.PhotoText
import com.promptphotos.app.work.Analyzer
import com.promptphotos.app.work.IndicOcr
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SelectTextE2ETest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val media = SampleMedia(ctx)

    @After fun tearDown() = media.deleteAll()

    private fun wordsOn(bmp: Bitmap): PhotoText {
        val uri = media.save("po_test_select.png", "Pictures/PO-Test/", bmp, png = true).toString()
        val item = MediaRepo.query(ctx, false).first { it.uri == uri }
        val reader = Analyzer(ctx)
        return try { runBlocking { reader.words(item) }!! } finally { reader.close() }
    }

    // Test: Every word is where it was drawn, on a picture larger than the copy that is read.
    @Test fun englishWordsAreWhereTheyWereDrawn() {
        val text = wordsOn(media.textImage(2400, 3200, listOf("Invoice total", "Thank you"), size = 120f))
        assertEquals("Invoice total\nThank you", text.textOf(text.words.indices))
        assertEquals("the read copy keeps the photo's shape", 2400f / 3200, text.width.toFloat() / text.height, 0.01f)
        val k = text.width / 2400f
        // Line 1 is drawn on y = 240, line 2 on y = 432; both start at x = 120.
        assertEquals("Invoice", text.words[text.wordAt(200 * k, 200 * k, 0f)!!].text)
        assertEquals("Thank", text.words[text.wordAt(200 * k, 395 * k, 0f)!!].text)
    }

    // Test: With a language pack on, Malayalam words can be selected too.
    @Test fun malayalamWordsComeFromThePack() {
        assumeTrue("this Android image has no Malayalam font", android.graphics.Paint().hasGlyph("മ"))
        val had = "mal" in IndicOcr.installed(ctx)
        assumeTrue("no network for the language pack", IndicOcr.download(ctx, IndicText.of("mal")!!) {})
        try {
            val text = wordsOn(media.textImage(1200, 800, listOf("കേരളം മലയാളം", "Kerala news"), size = 90f))
            val all = text.textOf(text.words.indices)
            val i = text.words.indexOfFirst { it.text.contains("മലയാളം") }
            assertTrue("read: $all", i >= 0)
            assertTrue("English stays: $all", all.contains("Kerala news"))
            assertTrue("on the first line: ${text.words[i]}", text.words[i].centreY in 90f..220f && text.words[i].left > 200f)
        } finally {
            if (!had) IndicOcr.remove(ctx, "mal")
        }
    }
}
