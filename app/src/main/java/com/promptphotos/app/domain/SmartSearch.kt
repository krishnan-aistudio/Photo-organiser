/*
  FILE OVERVIEW
  Search: turns everyday phrases ("car photos", "screenshots containing payment details",
  "photos from December 2023") into structured conditions, and finds matching photos by keywords.
  This is keyword matching; PhotoSearch.kt adds what the photos show, when Smart sorting has looked at them.
*/

package com.promptphotos.app.domain

import com.promptphotos.app.security.IdText
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Photos/videos filter chips on the search screen. */
enum class MediaFilter(val label: String) { ALL("All"), PHOTOS("Photos"), VIDEOS("Videos") }

/** Date filter chips on the search screen. */
enum class DateFilter(val label: String) { ANY("Any time"), WEEK("Last 7 days"), MONTH("Last 30 days"), YEAR("This year"), OLDER("Older than a year") }

/** Filters picked on the search screen, applied on top of whatever the typed query asks for. */
data class SearchFilters(
    /** Photos, videos or both. */
    val media: MediaFilter = MediaFilter.ALL,
    /** Time range chip. */
    val date: DateFilter = DateFilter.ANY,
    /** Optional category chip. */
    val category: Category? = null,
)

/**
 * A typed query turned into structured conditions. Everything here comes from matching
 * words against fixed lists, so [explain] can say exactly what is being searched.
 */
data class SearchQuery(
    /** What the user typed. */
    val raw: String,
    /** Categories named in the query ("car", "receipts"...). */
    val categories: Set<Category> = emptySet(),
    /** Screenshot type named in the query ("payment"...). */
    val screenshotType: ScreenshotType? = null,
    /** Document collection named in the query ("train ticket"...). */
    val docCollection: DocCollection? = null,
    /** "videos" in the query. */
    val media: MediaFilter = MediaFilter.ALL,
    /** Month numbers named in the query. */
    val months: Set<Int> = emptySet(),
    /** A year named in the query. */
    val year: Int? = null,
    /** Absolute range in ms (inclusive start, exclusive end). */
    val from: Long? = null,
    val until: Long? = null,
    /** "large", "big"... in the query. */
    val largeOnly: Boolean = false,
    /** Remaining words; each must appear in the labels, the text in the picture, or the file or folder name. */
    val terms: List<String> = emptyList(),
    /** Set by the parser for relative dates ("last month"). */
    val rangeLabel: String? = null,
    /** The words that can describe what a photo shows, in the order typed ("red", "car"). */
    val look: List<String> = emptyList(),
    /** True if photos were matched by how they look; set by the search screen. */
    val pictured: Boolean = false,
) {
    /** True if nothing was recognised and there are no words to match. */
    val isEmpty: Boolean
        get() = categories.isEmpty() && screenshotType == null && docCollection == null && media == MediaFilter.ALL &&
            months.isEmpty() && year == null && from == null && until == null && !largeOnly && terms.isEmpty()

    /** Plain-language list of what is being matched, shown above the results. */
    fun explain(): List<String> = buildList {
        if (pictured) add("Looks like \"${look.joinToString(" ")}\"")
        else categories.forEach { add(it.title) }
        screenshotType?.let { add("Screenshots: ${it.title}") }
        docCollection?.let { add(it.title) }
        if (media != MediaFilter.ALL) add(media.label)
        if (months.isNotEmpty()) add(months.sorted().joinToString(", ") { MONTH_NAMES[it - 1] } + if (year == null) " (any year)" else "")
        year?.let { add("Year $it") }
        if (from != null || until != null) add(rangeLabel ?: "Date range")
        if (largeOnly) add("Large files")
        if (!pictured) terms.forEach { add("\"$it\" in labels, text or file name") }
    }

    companion object {
        val MONTH_NAMES = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
    }
}

/**
 * Turns everyday phrases such as "find my car photos", "screenshots containing payment
 * details" or "photos from December 2023" into a [SearchQuery]. This is keyword matching,
 * not language understanding; the screen says so.
 */
object QueryParser {
    /** Filler words that are ignored. */
    private val STOP = setOf(
        "find", "show", "me", "my", "all", "of", "from", "with", "the", "a", "an", "in", "on", "at", "containing", "contain",
        "contains", "that", "have", "has", "having", "any", "some", "please", "i", "took", "taken", "which", "where", "and", "or",
        "for", "to", "search", "get", "give", "list", "pictures", "picture", "pics", "pic", "photos", "photo", "images", "image",
        "details", "detail", "info", "information", "shots", "is", "are", "was", "were", "about", "related", "like", "them",
    )

    /** Word -> category. */
    private val CATEGORY_WORDS: Map<String, Category> = buildMap {
        fun put(c: Category, vararg w: String) = w.forEach { put(it, c) }
        put(Category.VEHICLES, "car", "cars", "vehicle", "vehicles", "bike", "bikes", "motorcycle", "motorbike", "scooter", "bus", "truck", "auto", "jeep")
        put(Category.FOOD, "food", "foods", "meal", "meals", "dinner", "lunch", "breakfast", "restaurant", "restaurants", "dish", "dishes", "cake", "dessert", "snacks")
        put(Category.PETS, "dog", "dogs", "cat", "cats", "pet", "pets", "animal", "animals", "puppy", "kitten", "bird", "birds")
        put(Category.NATURE, "nature", "landscape", "landscapes", "mountain", "mountains", "tree", "trees", "flower", "flowers", "sunset", "sunsets", "garden")
        put(Category.TRAVEL, "travel", "trip", "trips", "vacation", "holiday", "holidays", "tour", "journey", "sightseeing")
        put(Category.PEOPLE, "people", "family", "friends", "selfie", "selfies", "person", "group", "kids", "baby")
        put(Category.SCREENSHOTS, "screenshot", "screenshots", "screengrab", "screenshotted")
        put(Category.DOCUMENTS, "document", "documents", "doc", "docs", "paper", "papers", "scan", "scans", "page", "pages", "notes")
        put(Category.RECEIPTS, "receipt", "receipts", "invoice", "invoices", "bill", "bills")
        put(Category.MEMES, "meme", "memes")
        put(Category.PRODUCTS, "product", "products", "shopping")
        put(Category.SOCIAL, "whatsapp", "instagram", "social", "telegram", "facebook")
    }

    /** Word -> screenshot type. */
    private val SCREENSHOT_WORDS: Map<String, ScreenshotType> = buildMap {
        fun put(t: ScreenshotType, vararg w: String) = w.forEach { put(it, t) }
        put(ScreenshotType.PAYMENT, "payment", "payments", "paid", "upi", "transaction", "transactions", "gpay", "phonepe", "paytm")
        put(ScreenshotType.CHAT, "chat", "chats", "conversation", "conversations", "messages")
        put(ScreenshotType.SHOPPING, "order", "orders", "cart")
        put(ScreenshotType.TRAVEL, "booking", "bookings", "ticket", "tickets", "pnr", "boarding")
    }

    /** Words that add nothing once a category or type is known. */
    private val SOFT_WORDS = setOf("confirmation", "confirmed", "successful", "success", "complete", "completed", "done", "proof", "details", "booked")
    /** Words that mean "videos". */
    private val VIDEO_WORDS = setOf("video", "videos", "clip", "clips", "movie", "movies", "recording", "recordings")
    /** Words that mean "large files". */
    private val LARGE_WORDS = setOf("large", "big", "huge", "biggest", "largest", "heavy")
    /** Words that mean "photos only". */
    private val PHOTO_ONLY_WORDS = setOf("photos", "photo", "pictures", "picture", "pics", "images")

    /** Parses the typed text. [now] and [zone] are parameters so tests can fix the date. */
    fun parse(text: String, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): SearchQuery {
        val raw = text.trim()
        /** Lower-case words without punctuation. */
        val words = raw.lowercase().replace(Regex("[^\\p{L}\\p{N}\\s'-]"), " ").split(Regex("\\s+")).filter { it.isNotBlank() }
        val categories = LinkedHashSet<Category>()
        var shot: ScreenshotType? = null
        var collection: DocCollection? = null
        var media = MediaFilter.ALL
        val months = LinkedHashSet<Int>()
        var year: Int? = null
        var from: Long? = null
        var until: Long? = null
        var rangeLabel: String? = null
        var large = false
        val terms = ArrayList<String>()
        /** Words about the photo itself, for the picture search. */
        val look = ArrayList<String>()
        /** Today's date, the base for "last week", "this month"... */
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        /** Start of a day in milliseconds. */
        fun ms(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()

        var i = 0
        while (i < words.size) {
            val w = words[i]
            val next = words.getOrNull(i + 1)
            // Two-word phrases first.
            val pair = if (next != null) "$w $next" else null
            when (pair) {
                "last week", "past week" -> { from = ms(today.minusDays(7)); until = ms(today.plusDays(1)); rangeLabel = "Last 7 days"; i += 2; continue }
                "this week" -> { from = ms(today.minusDays(today.dayOfWeek.value - 1L)); until = ms(today.plusDays(1)); rangeLabel = "This week"; i += 2; continue }
                "last month", "past month" -> {
                    val first = today.withDayOfMonth(1).minusMonths(1)
                    from = ms(first); until = ms(first.plusMonths(1)); rangeLabel = SearchQuery.MONTH_NAMES[first.monthValue - 1] + " ${first.year}"; i += 2; continue
                }
                "this month" -> { val first = today.withDayOfMonth(1); from = ms(first); until = ms(first.plusMonths(1)); rangeLabel = "This month"; i += 2; continue }
                "last year", "past year" -> { year = today.year - 1; i += 2; continue }
                "this year" -> { year = today.year; i += 2; continue }
                "boarding pass", "train ticket", "flight ticket", "bus ticket" -> { collection = DocCollection.TICKETS; i += 2; continue }
                "electricity bill", "phone bill", "water bill", "gas bill", "mobile bill" -> {
                    collection = DocCollection.BILLS; terms += w; i += 2; continue
                }
                "order id", "order number" -> { terms += "order"; i += 2; continue }
                "phone number", "mobile number" -> { terms += "#phone"; i += 2; continue }
            }
            // Single words.
            when {
                w == "today" -> { from = ms(today); until = ms(today.plusDays(1)); rangeLabel = "Today" }
                w == "yesterday" -> { from = ms(today.minusDays(1)); until = ms(today); rangeLabel = "Yesterday" }
                w in VIDEO_WORDS -> media = MediaFilter.VIDEOS
                w in LARGE_WORDS -> large = true
                DocumentIntel.month(w) != null && (w.length > 3 || w in setOf("jan", "feb", "mar", "apr", "jun", "jul", "aug", "sep", "oct", "nov", "dec")) ->
                    months += DocumentIntel.month(w)!!
                w.length == 4 && w.all(Char::isDigit) && w.toInt() in 1990..2100 -> year = w.toInt()
                w in CATEGORY_WORDS -> {
                    val c = CATEGORY_WORDS.getValue(w)
                    // "ticket"/"bill" style words also narrow to a document collection.
                    if (c == Category.RECEIPTS && (w.startsWith("bill"))) collection = collection ?: DocCollection.BILLS
                    categories += c
                    look += w
                }
                w in SCREENSHOT_WORDS -> shot = SCREENSHOT_WORDS.getValue(w)
                w in STOP -> {}
                w.length >= 2 -> { terms += w; look += w }
            }
            i++
        }
        // A screenshot type without the word "screenshot" still means screenshots ("payment details"),
        // except tickets and bookings, which can be photos of paper tickets too.
        if (shot != null && shot != ScreenshotType.TRAVEL) categories += Category.SCREENSHOTS
        if (shot == ScreenshotType.TRAVEL && Category.SCREENSHOTS !in categories) {
            collection = collection ?: DocCollection.TICKETS
            shot = null
        }
        // "photos" alone (with nothing else) means photos only.
        if (media == MediaFilter.ALL && words.any { it in PHOTO_ONLY_WORDS } && categories.isEmpty() && terms.isEmpty() &&
            months.isEmpty() && year == null && from == null
        ) media = MediaFilter.PHOTOS
        // Words like "confirmation" add nothing once we know it's e.g. a payment screenshot.
        if (categories.isNotEmpty() || shot != null || collection != null) terms.removeAll(SOFT_WORDS)
        return SearchQuery(raw, categories, shot, collection, media, months, year, from, until, large, terms.distinct(), rangeLabel, look)
    }
}

/** Anything that can answer a search: [KeywordSearcher], or [PictureSearcher] on top of it. */
interface PhotoSearcher {
    /** True only for searchers that compare picture content, so the screen never over-claims. */
    val understandsImages: Boolean
    /** True if this search is (also) answered by how the photos look. */
    fun looksFor(q: SearchQuery): Boolean = false
    fun search(q: SearchQuery, photos: List<Photo>, filters: SearchFilters, largeThreshold: Long, now: Long = System.currentTimeMillis()): List<Photo>
}

/** Keyword search over labels, OCR text, file/folder names and categories. */
object KeywordSearcher : PhotoSearcher {
    override val understandsImages = false
    private const val DAY = 24 * 60 * 60 * 1000L
    /** A phone number in the text (for "phone number" queries). */
    private val PHONE = Regex("""(?:\+?\d[\d\s-]{8,14}\d)""")

    /** Applies the screen filters, then the typed query, newest first. */
    override fun search(q: SearchQuery, photos: List<Photo>, filters: SearchFilters, largeThreshold: Long, now: Long): List<Photo> {
        val zone = ZoneId.systemDefault()
        val thisYear = Instant.ofEpochMilli(now).atZone(zone).year
        return photos.filter { p ->
            val m = p.media
            // ---- screen filters
            when (filters.media) {
                MediaFilter.PHOTOS -> if (m.isVideo) return@filter false
                MediaFilter.VIDEOS -> if (!m.isVideo) return@filter false
                MediaFilter.ALL -> {}
            }
            when (filters.date) {
                DateFilter.WEEK -> if (now - m.dateTaken > 7 * DAY) return@filter false
                DateFilter.MONTH -> if (now - m.dateTaken > 30 * DAY) return@filter false
                DateFilter.YEAR -> if (Instant.ofEpochMilli(m.dateTaken).atZone(zone).year != thisYear) return@filter false
                DateFilter.OLDER -> if (now - m.dateTaken <= 365 * DAY) return@filter false
                DateFilter.ANY -> {}
            }
            if (filters.category != null && !p.inCategory(filters.category)) return@filter false
            // ---- the typed query
            matches(q, p, largeThreshold, zone)
        }.sortedByDescending { it.media.dateTaken }
    }

    /** True if one photo meets every condition of the query. */
    fun matches(q: SearchQuery, p: Photo, largeThreshold: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val m = p.media
        if (q.media == MediaFilter.VIDEOS && !m.isVideo) return false
        if (q.media == MediaFilter.PHOTOS && m.isVideo) return false
        if (q.largeOnly && m.size < largeThreshold) return false
        if (q.categories.isNotEmpty() && q.categories.none { p.inCategory(it) }) return false
        if (q.screenshotType != null && p.screenshotType != q.screenshotType) return false
        if (q.docCollection != null && p.docType?.collection != q.docCollection) return false
        if (q.months.isNotEmpty() || q.year != null) {
            val d = Instant.ofEpochMilli(m.dateTaken).atZone(zone)
            if (q.months.isNotEmpty() && d.monthValue !in q.months) return false
            if (q.year != null && d.year != q.year) return false
        }
        if (q.from != null && m.dateTaken < q.from) return false
        if (q.until != null && m.dateTaken >= q.until) return false
        // Every remaining word must be found somewhere in the photo's words.
        if (q.terms.isNotEmpty()) {
            val words = wordsOf(p)
            val text = p.info?.text.orEmpty()
            for (t in q.terms) {
                val ok = if (t == "#phone") PHONE.containsMatchIn(text) else termMatches(t, words)
                if (!ok) return false
            }
        }
        return true
    }

    /** All searchable words of a photo: labels (if fairly confident), text in the picture, file and folder names. */
    fun wordsOf(p: Photo): Set<String> {
        val sb = StringBuilder()
        p.info?.labels?.forEach { (l, c) -> if (c >= 0.6f) sb.append(l).append(' ') }
        // ID numbers are left out of search, so they can't be found without unlocking.
        sb.append(IdText.mask(p.info?.text.orEmpty())).append(' ')
        sb.append(p.media.name.substringBeforeLast('.')).append(' ').append(p.media.relPath).append(' ')
        p.doc?.merchant?.let { sb.append(it).append(' ') }
        return tokenize(sb.toString())
    }

    /** Splits text into lower-case words of 2+ characters. */
    fun tokenize(s: String): Set<String> =
        s.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 2 }.toSet()

    /** A term matches a word that starts with it, ignoring a plural "s" ("ticket" finds "tickets"). */
    fun termMatches(term: String, words: Set<String>): Boolean {
        val t = term.lowercase().removeSuffix("s").ifEmpty { term }
        if (t.length <= 2) return words.contains(t)
        return words.any { it.startsWith(t) }
    }
}
