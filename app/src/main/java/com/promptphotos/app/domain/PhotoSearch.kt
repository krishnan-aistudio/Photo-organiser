/*
  FILE OVERVIEW
  Finding photos by what they show, with what Smart scan's picture model saw (its 512 numbers per
  photo, kept as PictureVector): search by description ("red car", "kids on a beach"), "More like this",
  and shots of the same scene for the Similar photos clean-up. Pure Kotlin, no network; the words search
  understands ship in the app's assets (tools/visual/make_search.py, docs/PHOTO_SEARCH.md).
*/

package com.promptphotos.app.domain

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * What the picture model saw in one photo, one signed byte per number. Only the direction counts, so
 * each photo is scaled to its own largest value. It says what kind of picture it is, not what every pixel was.
 */
class PictureVector(val bytes: ByteArray) {
    /** Length of the stored vector. */
    val length: Float = sqrt(bytes.fold(0f) { a, b -> a + b * b })

    /** The model's output again (length 1), as close as one byte per number allows. */
    fun embedding(): FloatArray = FloatArray(bytes.size) { if (length == 0f) 0f else bytes[it] / length }

    companion object {
        /** Packs the model's output. */
        fun of(embedding: FloatArray): PictureVector {
            val max = embedding.maxOf { abs(it) }.takeIf { it > 0f } ?: 1f
            return PictureVector(ByteArray(embedding.size) { Math.round(embedding[it] / max * 127f).toByte() })
        }
    }
}

/** The words and word pairs search understands, each with the picture model's text vector. */
class SearchWords(
    val dim: Int,
    /** Word, phrase ("red car") or pair ("dog|beach") -> row. */
    private val index: Map<String, Int>,
    /** One row of [dim] bytes per entry. */
    private val rows: ByteArray,
    /** The average photo; taking it away leaves what is special about one photo. */
    val mean: FloatArray,
) {
    val size: Int get() = index.size

    /** True if [key] is known. */
    operator fun contains(key: String) = key in index

    /** Adds the unit-length vector of [key] to [sum]. */
    fun addTo(sum: FloatArray, key: String) {
        val off = index.getValue(key) * dim
        var len = 0f
        for (d in 0 until dim) len += rows[off + d] * rows[off + d]
        len = sqrt(len)
        for (d in 0 until dim) sum[d] += rows[off + d] / len
    }

    companion object {
        /** Reads the file made by tools/visual/make_search.py; null if the bytes aren't one. */
        fun parse(bytes: ByteArray): SearchWords? = try {
            val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val magic = ByteArray(4).also { b.get(it) }
            if (String(magic, Charsets.US_ASCII) != "VSW1") null
            else {
                val dim = b.int
                val n = b.int
                val index = HashMap<String, Int>(n * 2)
                repeat(n) { i -> index[ByteArray(b.get().toInt() and 0xFF).also { b.get(it) }.toString(Charsets.UTF_8)] = i }
                val mean = FloatArray(dim) { b.float }
                SearchWords(dim, index, ByteArray(n * dim).also { b.get(it) }, mean)
            }
        } catch (_: Exception) {
            null
        }
    }
}

/** Compares photos with descriptions and with each other. */
class PictureFinder(private val words: SearchWords, private val background: PromptTable) {

    /**
     * The vector of a description, or null if a word in it isn't known: then the photo's look can't
     * answer the search, and showing half a match would mislead. Numbers and words such as "little" are skipped.
     */
    fun describe(look: List<String>): FloatArray? {
        val parts = split(look) ?: return null
        if (parts.isEmpty()) return null
        val sum = FloatArray(words.dim)
        // Two things together ("dog" and "beach") were described as one picture in advance where possible.
        val heads = parts.map { p -> if (p.substringBefore(' ') in COLOURS && ' ' in p) p.substringAfter(' ') else p }
        val joined = HashSet<Int>()
        for (a in parts.indices) for (b in parts.indices) {
            val pair = "${heads[a]}|${heads[b]}"
            if (a != b && pair in words) { words.addTo(sum, pair); joined += a; joined += b }
        }
        for (i in parts.indices) if (i !in joined || heads[i] != parts[i]) words.addTo(sum, parts[i])
        return VisualSort.normalise(sum)
    }

    /** Splits a search into known words, longest phrases first ("birthday cake" before "cake"); null if one is unknown. */
    fun split(look: List<String>): List<String>? {
        val out = ArrayList<String>()
        var skipped = false
        var i = 0
        while (i < look.size) {
            var taken = 0
            for (n in minOf(MAX_PHRASE, look.size - i) downTo 1) {
                val key = known(look.subList(i, i + n)) ?: continue
                out += key; taken = n
                break
            }
            if (taken == 0) { if (look[i] in SKIPPED) { skipped = true; taken = 1 } else return null }
            i += taken
        }
        return if (out.isEmpty() && skipped) null else out.distinct()
    }

    /** The key of a word or phrase as typed or in the singular. */
    private fun known(typed: List<String>): String? {
        val start = typed.dropLast(1).joinToString("") { "$it " }
        val last = typed.last()
        val forms = listOfNotNull(
            SAME_AS[last], last,
            if (last.endsWith("ies")) last.dropLast(3) + "y" else null,
            if (last.endsWith("s")) last.dropLast(1) else null,
            if (last.endsWith("es")) last.dropLast(2) else null,
        )
        return forms.firstNotNullOfOrNull { f -> (start + f).takeIf { it in words } }
    }

    /** Photos that show [target], best match first. */
    fun matching(target: FloatArray, photos: List<Photo>): List<Photo> {
        // Descriptions that mean nearly the same as the search are no competition for it.
        val rivals = (0 until background.owner.size).filter { r ->
            var dot = 0f
            for (d in 0 until background.dim) dot += background.vectors[r * background.dim + d] * target[d]
            dot < SAME_MEANING
        }.toIntArray()
        return photos.mapNotNull { p -> p.info?.picture?.takeIf { it.bytes.size == words.dim && it.length > 0f }?.let { v -> Scored(p, v, cosine(v, target, 0)) } }
            // The full comparison is slower, so only the closest photos get it.
            .sortedByDescending { it.score }.take(MAX_RESULTS)
            .map { Scored(it.photo, it.picture, it.score * background.scale - rivalry(it.picture, rivals)) }
            .filter { it.score >= SHOWS_IT }
            .sortedByDescending { it.score }.map { it.photo }
    }

    /** One photo while it is being ranked. */
    private class Scored(val photo: Photo, val picture: PictureVector, val score: Float)

    /** How well the other descriptions fit a photo together (log of their summed weights). */
    private fun rivalry(v: PictureVector, rivals: IntArray): Float {
        val fit = FloatArray(rivals.size) { cosine(v, background.vectors, rivals[it] * background.dim) * background.scale }
        val max = fit.maxOrNull() ?: return 0f
        return max + ln(fit.fold(0f) { a, x -> a + exp(x - max) })
    }

    /** Cosine of a photo and the unit-length row at [offset] of [rows]. */
    private fun cosine(v: PictureVector, rows: FloatArray, offset: Int): Float {
        var dot = 0f
        for (d in v.bytes.indices) dot += v.bytes[d] * rows[offset + d]
        return dot / v.length
    }

    /** A photo without what all photos have in common, ready to be compared with others. */
    inner class Look(v: PictureVector) {
        private val special: FloatArray = VisualSort.normalise(FloatArray(v.bytes.size) { v.bytes[it] / v.length - words.mean[it] })

        /** How alike two photos are: 1 = the same, about 0 = nothing in common. */
        fun like(o: Look): Float {
            var dot = 0f
            for (d in special.indices) dot += special[d] * o.special[d]
            return dot
        }
    }

    /** The photo's [Look], or null if the picture model hasn't kept one for it. */
    fun look(p: Photo): Look? = p.info?.picture?.takeIf { it.bytes.size == words.dim && it.length > 0f }?.let { Look(it) }

    /** Photos that look like [p], the most alike first, without [p] itself. */
    fun alike(p: Photo, photos: List<Photo>): List<Photo> {
        val me = look(p) ?: return emptyList()
        return photos.mapNotNull { o -> if (o.media.uri == p.media.uri) null else look(o)?.let { o to me.like(it) } }
            .filter { it.second >= ALIKE }
            .sortedByDescending { it.second }.take(MAX_ALIKE).map { it.first }
    }

    companion object {
        /** Search words in the app's assets. */
        const val WORDS_ASSET = "visual/search-v1.bin"
        /** Most words in one phrase. */
        private const val MAX_PHRASE = 3
        /** Lowest score a search shows (69% right for single things on 2,500 test photos). */
        const val SHOWS_IT = -2f
        /** Descriptions closer than this to the search mean the same. */
        private const val SAME_MEANING = 0.8f
        /** Most photos one search ranks and shows by their look. */
        const val MAX_RESULTS = 1000
        /** Lowest likeness for "More like this". */
        const val ALIKE = 0.45f
        /** Most photos "More like this" shows. */
        const val MAX_ALIKE = 120

        /** The colours search_words.py combines with things. */
        private val COLOURS = setOf("red", "blue", "green", "yellow", "black", "white", "brown", "pink", "orange", "purple", "grey", "golden", "silver")
        /** Everyday words that mean a known one, and plurals that don't just add "s". */
        private val SAME_AS = mapOf(
            "kid" to "child", "kids" to "child", "children" to "child", "men" to "man", "guy" to "man", "guys" to "man", "gents" to "man",
            "women" to "woman", "lady" to "woman", "ladies" to "woman", "babies" to "baby", "persons" to "people", "leaves" to "leaf",
            "knives" to "knife", "wolves" to "wolf", "mice" to "mouse", "geese" to "goose", "feet" to "foot", "teeth" to "tooth",
            "gray" to "grey", "infant" to "baby", "doggy" to "dog", "kitty" to "kitten",
        )
        /** Words that say nothing the model can check; skipped next to a word it knows. */
        private val SKIPPED = setOf(
            "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "many", "several", "few", "lots", "single",
            "little", "small", "tiny", "cute", "beautiful", "nice", "pretty", "lovely", "young", "new", "own", "our", "his", "her", "their",
            "near", "by", "next", "under", "over", "behind", "front", "inside", "outside", "beside", "into", "onto", "while", "wearing",
            "holding", "being", "it", "its", "there", "this", "very", "up", "looking", "colour", "coloured", "color",
        )
    }
}

/**
 * Search that also looks at the photos: those that show what was typed come first, best match first,
 * then everything keyword search finds. Dates, "videos" and the filter chips count for both.
 */
class PictureSearcher(private val finder: PictureFinder) : PhotoSearcher {
    override val understandsImages = true

    /** The description's vector, or null if this search isn't about how a photo looks. */
    private fun target(q: SearchQuery): FloatArray? =
        if (q.look.isEmpty() || q.media == MediaFilter.VIDEOS || q.screenshotType != null || q.docCollection != null || q.categories.any { it in PAPER }) null
        else finder.describe(q.look)

    override fun looksFor(q: SearchQuery): Boolean = target(q) != null

    override fun search(q: SearchQuery, photos: List<Photo>, filters: SearchFilters, largeThreshold: Long, now: Long): List<Photo> {
        val words = KeywordSearcher.search(q, photos, filters, largeThreshold, now)
        val target = target(q) ?: return words
        /** Everything the search says apart from what the photo shows. */
        val rest = q.copy(categories = emptySet(), terms = emptyList())
        val seen = finder.matching(target, KeywordSearcher.search(rest, photos, filters, largeThreshold, now))
        val shown = seen.mapTo(HashSet()) { it.media.uri }
        return seen + words.filter { it.media.uri !in shown }
    }

    private companion object {
        /** Categories found by text, folder or file name; their look says little. */
        val PAPER = setOf(Category.SCREENSHOTS, Category.DOCUMENTS, Category.RECEIPTS, Category.SOCIAL)
    }
}
