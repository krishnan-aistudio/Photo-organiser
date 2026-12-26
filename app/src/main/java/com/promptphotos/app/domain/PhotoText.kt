/*
  FILE OVERVIEW
  Words found on a photo and where they are, for "Select text" in the full-screen viewer: which word is
  under a finger, the text of a selection, and joining the English reader's words with those of the
  Indian-language packs. Pure Kotlin, so it is unit-tested on the JVM.
*/

package com.promptphotos.app.domain

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * One word on the photo. [quad] is its outline as x, y pairs (top left, top right, bottom right,
 * bottom left), so words on a tilted page are marked along the tilt.
 */
data class TextWord(val text: String, val quad: List<Float>) {
    val left: Float get() = min(min(quad[0], quad[2]), min(quad[4], quad[6]))
    val right: Float get() = max(max(quad[0], quad[2]), max(quad[4], quad[6]))
    val top: Float get() = min(min(quad[1], quad[3]), min(quad[5], quad[7]))
    val bottom: Float get() = max(max(quad[1], quad[3]), max(quad[5], quad[7]))
    val centreX: Float get() = (left + right) / 2
    val centreY: Float get() = (top + bottom) / 2

    /** True if the point is inside the word's upright box. */
    fun contains(x: Float, y: Float) = x in left..right && y in top..bottom

    /** How far the point is from the word's upright box (0 inside it). */
    fun distance(x: Float, y: Float): Float = hypot(max(max(left - x, x - right), 0f), max(max(top - y, y - bottom), 0f))

    companion object {
        /** A word with an upright box. */
        fun box(text: String, left: Float, top: Float, right: Float, bottom: Float) =
            TextWord(text, listOf(left, top, right, top, right, bottom, left, bottom))
    }
}

/** A line as one reader saw it. [clear] is false for a line the English reader couldn't read well. */
data class ReadLine(val words: List<TextWord>, val clear: Boolean = true)

/**
 * The text on one photo: its [lines] in reading order, in pixels of a [width] × [height] copy of the
 * photo. A selection is a range of positions in [words].
 */
class PhotoText(val width: Int, val height: Int, lines: List<List<TextWord>>) {
    val lines: List<List<TextWord>> = lines.filter { it.isNotEmpty() }
    /** Every word, in reading order. */
    val words: List<TextWord> = this.lines.flatten()
    /** The line number of each word. */
    private val lineOf: IntArray = this.lines.flatMapIndexed { i, l -> l.map { i } }.toIntArray()

    /** Position of the word nearest to the point, or null if none is within [reach] pixels. */
    fun wordAt(x: Float, y: Float, reach: Float = Float.MAX_VALUE): Int? =
        words.indices.minByOrNull { words[it].distance(x, y) }?.takeIf { words[it].distance(x, y) <= reach }

    /** The selected words: spaces between words, a new line for each line of the photo. */
    fun textOf(range: IntRange): String = buildString {
        for (i in range) {
            if (i > range.first) append(if (lineOf[i] == lineOf[i - 1]) ' ' else '\n')
            append(words[i].text)
        }
    }

    /** The selected part of each line: the positions of its first and last word. */
    fun linesIn(range: IntRange): List<IntRange> =
        range.groupBy { lineOf[it] }.values.map { it.first()..it.last() }

    companion object {
        /**
         * Joins the English reader's lines ([latin]) with the lines of the Indian-language packs ([indic]).
         * The English reader turns Indian scripts into wrong letters in the same place, so an Indian word
         * replaces the words it covers on an unclear line, and is dropped where the English line is clear.
         */
        fun merge(width: Int, height: Int, latin: List<ReadLine>, indic: List<List<TextWord>>): PhotoText {
            if (indic.isEmpty()) return PhotoText(width, height, latin.map { it.words })
            fun covers(a: TextWord, b: TextWord) = a.contains(b.centreX, b.centreY) || b.contains(a.centreX, a.centreY)
            val clearWords = latin.filter { it.clear }.flatMap { it.words }
            val added = indic.map { l -> l.filter { w -> clearWords.none { covers(it, w) } } }.filter { it.isNotEmpty() }
            val addedWords = added.flatten()
            val out = latin.map { l ->
                if (l.clear) l.words.toMutableList() else l.words.filterTo(ArrayList()) { w -> addedWords.none { covers(it, w) } }
            }.toMutableList<MutableList<TextWord>>()
            /** Lines only the packs saw. */
            val own = ArrayList<List<TextWord>>()
            for (line in added) {
                // Part of a line that is already there (mixed English and Indian text), or a line of its own.
                val home = latin.indices.firstOrNull { i -> !latin[i].clear && latin[i].words.any { w -> line.any { covers(it, w) } } }
                if (home == null) own += line else {
                    out[home].addAll(line)
                    val rightToLeft = out[home].count { w -> w.text.any(::isArabic) } * 2 > out[home].size
                    if (rightToLeft) out[home].sortByDescending { it.centreX } else out[home].sortBy { it.centreX }
                }
            }
            for (line in own) {
                val at = out.indexOfFirst { l -> l.isNotEmpty() && l.first().centreY > line.first().centreY }
                out.add(if (at < 0) out.size else at, line.toMutableList())
            }
            return PhotoText(width, height, out)
        }

        private fun isArabic(c: Char) = c.code in 0x0600..0x06FF || c.code in 0x0750..0x077F
    }
}
