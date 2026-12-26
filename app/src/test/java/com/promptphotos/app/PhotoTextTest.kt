/*
  FILE OVERVIEW
  Tests for selecting text on a photo (PhotoText): the word under a finger, the text of a selection, and
  joining English and Indian-language words.
*/

package com.promptphotos.app

import com.promptphotos.app.domain.PhotoText
import com.promptphotos.app.domain.ReadLine
import com.promptphotos.app.domain.TextWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhotoTextTest {
    /** Words 90 px wide and 40 px high, 100 px apart, on the line starting at [y]. */
    private fun line(y: Int, vararg words: String, x: Int = 0) =
        words.mapIndexed { i, w -> TextWord.box(w, x + i * 100f, y.toFloat(), x + i * 100f + 90f, y + 40f) }

    private val bill = PhotoText(400, 300, listOf(line(0, "Cafe", "Mocha"), emptyList(), line(100, "Grand", "Total", "567")))

    @Test fun findsTheWordUnderOrNearTheFinger() {
        assertEquals(1, bill.wordAt(150f, 20f, reach = 0f))
        assertEquals("just below a word", 0, bill.wordAt(40f, 50f, reach = 20f))
        assertNull("an empty part of the photo", bill.wordAt(390f, 290f, reach = 20f))
        assertEquals("a drag past the end of a line takes its last word", 4, bill.wordAt(395f, 125f))
        assertNull(PhotoText(10, 10, emptyList()).wordAt(5f, 5f))
    }

    @Test fun textKeepsTheLinesOfThePhoto() {
        assertEquals("Mocha\nGrand Total", bill.textOf(1..3))
        assertEquals("Total", bill.textOf(3..3))
        assertEquals("Cafe Mocha\nGrand Total 567", bill.textOf(bill.words.indices))
        assertEquals(listOf(1..1, 2..3), bill.linesIn(1..3))
    }

    @Test fun tiltedWordIsFoundInsideItsOutline() {
        val w = TextWord("tilt", listOf(0f, 20f, 100f, 0f, 104f, 20f, 4f, 40f))
        assertEquals(listOf(0f, 0f, 104f, 40f), listOf(w.left, w.top, w.right, w.bottom))
        assertEquals(0f, w.distance(50f, 20f))
        assertEquals(5f, w.distance(107f, 44f))
    }

    @Test fun indianWordsReplaceTheUnclearOnesInPlace() {
        val latin = listOf(
            ReadLine(line(0, "News", "today")),
            ReadLine(line(100, "aeoo6", "g)o", "2024"), clear = false),
            ReadLine(line(200, "Page", "one")),
        )
        val merged = PhotoText.merge(400, 300, latin, listOf(line(100, "മിൽമ", "വില")))
        assertEquals("News today\nമിൽമ വില 2024\nPage one", merged.textOf(merged.words.indices))
    }

    @Test fun indianWordsOnAClearEnglishLineAreDropped() {
        val merged = PhotoText.merge(400, 300, listOf(ReadLine(line(0, "News", "today"))), listOf(line(0, "വില")))
        assertEquals("News today", merged.textOf(merged.words.indices))
    }

    @Test fun linesOnlyThePacksSawGoWhereTheyAreOnThePhoto() {
        val latin = listOf(ReadLine(line(0, "News")), ReadLine(line(200, "Page")))
        val merged = PhotoText.merge(400, 300, latin, listOf(line(100, "വില"), line(250, "മിൽമ")))
        assertEquals("News\nവില\nPage\nമിൽമ", merged.textOf(merged.words.indices))
    }

    @Test fun urduLinesReadFromTheRight() {
        val latin = listOf(ReadLine(line(0, "xx", "yy"), clear = false))
        val merged = PhotoText.merge(400, 300, latin, listOf(line(0, "دنیا", "سلام")))
        assertEquals("سلام دنیا", merged.textOf(merged.words.indices))
    }
}
