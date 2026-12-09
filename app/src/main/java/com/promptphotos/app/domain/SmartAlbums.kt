package com.promptphotos.app.domain

/** What smart albums need besides the photos themselves. */
data class AlbumContext(
    val analysis: Analysis = Analysis(),
    /** Photos opened inside this app: uri → time viewed. */
    val viewed: Map<String, Long> = emptyMap(),
    /** Favourites marked in this app (the gallery's own favourites come with each item). */
    val favourites: Set<String> = emptySet(),
    val now: Long = System.currentTimeMillis(),
)

enum class AlbumGroup { SMART, CATEGORY, DOCUMENTS }

/**
 * An automatically maintained album. It is a query over the scan results: nothing is
 * copied or moved, so it updates whenever the library or the scan changes.
 */
data class SmartAlbum(
    val key: String,
    val name: String,
    val description: String,
    /** Empty until photos are analysed. */
    val needsScan: Boolean,
    val group: AlbumGroup,
    /** Order the album uses before the user picks a sort; null = newest first. */
    val naturalOrder: Boolean = false,
    val build: (List<Photo>, AlbumContext) -> List<Photo>,
)

enum class AlbumSort(val label: String) {
    NEWEST("Newest first"), OLDEST("Oldest first"), LARGEST("Largest first"), NAME("Name A–Z");

    fun apply(items: List<Photo>): List<Photo> = when (this) {
        NEWEST -> items.sortedByDescending { it.media.dateTaken }
        OLDEST -> items.sortedBy { it.media.dateTaken }
        LARGEST -> items.sortedByDescending { it.media.size }
        NAME -> items.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.media.name })
    }
}

object SmartAlbums {
    const val RECENT_DAYS = 30
    const val RECENT_LIMIT = 500
    const val VIEWED_LIMIT = 200
    /** Best photos: at least this quality score, sharp and well exposed. */
    const val BEST_MIN_SCORE = 75

    private const val DAY = 24 * 60 * 60 * 1000L

    private fun cat(c: Category): (List<Photo>, AlbumContext) -> List<Photo> = { ps, _ -> ps.filter { it.inCategory(c) } }

    private fun docs(col: DocCollection): (List<Photo>, AlbumContext) -> List<Photo> = { ps, _ ->
        ps.filter { p ->
            val t = p.docType ?: return@filter false
            t.collection == col && (p.inCategory(Category.DOCUMENTS) || p.inCategory(Category.RECEIPTS) ||
                (t != DocType.GENERAL && p.inCategory(Category.SCREENSHOTS)))
        }
    }

    fun addedAt(m: MediaItem) = if (m.dateAdded > 0) m.dateAdded else m.dateTaken

    val ALL: List<SmartAlbum> = listOf(
        SmartAlbum("recent", "Recently Added", "Added to your phone in the last $RECENT_DAYS days.", false, AlbumGroup.SMART, naturalOrder = true) { ps, c ->
            ps.filter { c.now - addedAt(it.media) <= RECENT_DAYS * DAY }.sortedByDescending { addedAt(it.media) }.take(RECENT_LIMIT)
        },
        SmartAlbum(
            "viewed", "Recently Viewed",
            "Photos you opened in Photo-Organiser. Views in other gallery apps can't be seen by this app.", false, AlbumGroup.SMART,
            naturalOrder = true,
        ) { ps, c ->
            if (c.viewed.isEmpty()) emptyList()
            else ps.filter { it.media.uri in c.viewed }.sortedByDescending { c.viewed[it.media.uri] }.take(VIEWED_LIMIT)
        },
        SmartAlbum("screenshots", "Screenshots", Category.SCREENSHOTS.description, false, AlbumGroup.SMART, build = cat(Category.SCREENSHOTS)),
        SmartAlbum("documents", "Documents", Category.DOCUMENTS.description, true, AlbumGroup.SMART, build = cat(Category.DOCUMENTS)),
        SmartAlbum("receipts", "Receipts", Category.RECEIPTS.description, true, AlbumGroup.SMART, build = cat(Category.RECEIPTS)),
        SmartAlbum("travel", "Travel", Category.TRAVEL.description, true, AlbumGroup.SMART, build = cat(Category.TRAVEL)),
        SmartAlbum("food", "Food", Category.FOOD.description, true, AlbumGroup.SMART, build = cat(Category.FOOD)),
        SmartAlbum("family", "Family", Category.PEOPLE.description, true, AlbumGroup.SMART, build = cat(Category.PEOPLE)),
        SmartAlbum("videos", "Videos", "Every video in the chosen folders.", false, AlbumGroup.SMART) { ps, _ -> ps.filter { it.media.isVideo } },
        SmartAlbum("large", "Large Files", "Files at or above the size set in Settings, biggest first.", false, AlbumGroup.SMART, naturalOrder = true) { _, c ->
            c.analysis.large
        },
        SmartAlbum("favourites", "Favourites", "Favourites from your gallery app (Android 11+) and ones you mark here.", false, AlbumGroup.SMART) { ps, c ->
            ps.filter { it.media.isFavorite || it.media.uri in c.favourites }
        },
        SmartAlbum("blurry", "Blurry Photos", "Sharpness estimate says potentially blurred. Plain scenes can be flagged too.", true, AlbumGroup.SMART, naturalOrder = true) { _, c ->
            c.analysis.blurred
        },
        SmartAlbum("similar", "Similar Photos", "Look-alike shots taken close together, grouped.", true, AlbumGroup.SMART, naturalOrder = true) { _, c ->
            c.analysis.similar.flatMap { g -> listOf(g.keep) + g.items.filter { it !== g.keep } }
        },
        SmartAlbum(
            "best", "Best Photos",
            "Sharp, well-exposed photos with a quality score of $BEST_MIN_SCORE or more; from look-alike groups only the recommended one.",
            true, AlbumGroup.SMART,
        ) { ps, c -> best(ps, c.analysis) },

        SmartAlbum("nature", Category.NATURE.title, Category.NATURE.description, true, AlbumGroup.CATEGORY, build = cat(Category.NATURE)),
        SmartAlbum("pets", Category.PETS.title, Category.PETS.description, true, AlbumGroup.CATEGORY, build = cat(Category.PETS)),
        SmartAlbum("vehicles", Category.VEHICLES.title, Category.VEHICLES.description, true, AlbumGroup.CATEGORY, build = cat(Category.VEHICLES)),
        SmartAlbum("products", Category.PRODUCTS.title, Category.PRODUCTS.description, true, AlbumGroup.CATEGORY, build = cat(Category.PRODUCTS)),
        SmartAlbum("social", Category.SOCIAL.title, Category.SOCIAL.description, false, AlbumGroup.CATEGORY, build = cat(Category.SOCIAL)),
        SmartAlbum("memes", Category.MEMES.title, Category.MEMES.description, true, AlbumGroup.CATEGORY, build = cat(Category.MEMES)),
        SmartAlbum("other", Category.OTHER.title, Category.OTHER.description, true, AlbumGroup.CATEGORY, build = cat(Category.OTHER)),

        SmartAlbum("doc_bills", DocCollection.BILLS.title, DocCollection.BILLS.description, true, AlbumGroup.DOCUMENTS, build = docs(DocCollection.BILLS)),
        SmartAlbum("doc_invoices", DocCollection.INVOICES.title, DocCollection.INVOICES.description, true, AlbumGroup.DOCUMENTS, build = docs(DocCollection.INVOICES)),
        SmartAlbum("doc_tickets", DocCollection.TICKETS.title, DocCollection.TICKETS.description, true, AlbumGroup.DOCUMENTS, build = docs(DocCollection.TICKETS)),
        SmartAlbum("doc_identity", DocCollection.IDENTITY.title, DocCollection.IDENTITY.description, true, AlbumGroup.DOCUMENTS, build = docs(DocCollection.IDENTITY)),
        SmartAlbum("doc_scanned", DocCollection.SCANNED.title, DocCollection.SCANNED.description, true, AlbumGroup.DOCUMENTS, build = docs(DocCollection.SCANNED)),
    ) + ScreenshotType.entries.map { t ->
        SmartAlbum("shot_${t.key}", "Screenshots: ${t.title}", "Screenshots sorted by their text and file name.", true, AlbumGroup.DOCUMENTS) { ps, _ ->
            ps.filter { it.inCategory(Category.SCREENSHOTS) && it.screenshotType == t }
        }
    }

    fun byKey(key: String) = ALL.firstOrNull { it.key == key }

    fun buildAll(photos: List<Photo>, ctx: AlbumContext): Map<String, List<Photo>> {
        val byDate = photos.sortedByDescending { it.media.dateTaken }
        return ALL.associate { a -> a.key to a.build(byDate, ctx) }
    }

    /** High-quality photos, keeping only the recommended shot from each look-alike group. */
    fun best(photos: List<Photo>, a: Analysis): List<Photo> {
        val notKept = a.similar.flatMap { g -> g.items.filter { it !== g.keep } }.map { it.media.uri }.toSet()
        return photos.filter { p ->
            val q = p.quality ?: return@filter false
            p.media.uri !in notKept && q.score >= BEST_MIN_SCORE && q.sharpness == Sharpness.CLEAR &&
                q.exposure != Exposure.DARK && q.exposure != Exposure.BRIGHT &&
                !p.inCategory(Category.SCREENSHOTS) && !p.inCategory(Category.DOCUMENTS)
        }
    }
}
