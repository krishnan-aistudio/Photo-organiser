/*
  FILE OVERVIEW
  Pure filtering and sorting for the unified Gallery: media type, date range, Smart Category, typed
  search (reusing the app's existing QueryParser + KeywordSearcher) and sort by date, size, duration
  or name. Unit-tested.
*/
package com.promptphotos.app.video

import com.promptphotos.app.domain.DateFilter
import com.promptphotos.app.domain.KeywordSearcher
import com.promptphotos.app.domain.MediaFilter
import com.promptphotos.app.domain.Photo
import com.promptphotos.app.domain.QueryParser
import com.promptphotos.app.domain.SearchFilters

/** Sort orders offered in the Gallery. Duration orders put photos (no length) last. */
enum class GallerySort(val label: String) {
    NEWEST("Newest first"),
    OLDEST("Oldest first"),
    LARGEST("Largest first"),
    SMALLEST("Smallest first"),
    LONGEST("Longest first"),
    SHORTEST("Shortest first"),
    NAME("Name"),
}

object GalleryRules {
    /**
     * Applies the Gallery's controls to [items]: [media] type, [date] range, an optional Smart
     * Category ([inCategory] holds its URIs), the typed [query], then [sort]. [durationOf] gives a
     * video's length (from its metadata when known).
     */
    fun apply(
        items: List<Photo>, media: MediaFilter, date: DateFilter, inCategory: Set<String>?, query: String, sort: GallerySort,
        largeThreshold: Long, now: Long = System.currentTimeMillis(), durationOf: (Photo) -> Long = { it.media.durationMs },
    ): List<Photo> {
        val q = QueryParser.parse(query.trim(), now)
        val filtered = KeywordSearcher.search(q, items, SearchFilters(media = media, date = date), largeThreshold, now)
            .let { list -> if (inCategory == null) list else list.filter { it.media.uri in inCategory } }
        return sort(filtered, sort, durationOf)
    }

    /** Sorts [list] the chosen way. */
    fun sort(list: List<Photo>, sort: GallerySort, durationOf: (Photo) -> Long = { it.media.durationMs }): List<Photo> = when (sort) {
        GallerySort.NEWEST -> list.sortedByDescending { it.media.dateTaken }
        GallerySort.OLDEST -> list.sortedBy { it.media.dateTaken }
        GallerySort.LARGEST -> list.sortedByDescending { it.media.size }
        GallerySort.SMALLEST -> list.sortedBy { it.media.size }
        GallerySort.LONGEST -> list.sortedWith(compareByDescending<Photo> { if (it.media.isVideo) durationOf(it) else -1L }.thenByDescending { it.media.dateTaken })
        GallerySort.SHORTEST -> list.sortedWith(compareBy<Photo> { if (it.media.isVideo) durationOf(it) else Long.MAX_VALUE }.thenByDescending { it.media.dateTaken })
        GallerySort.NAME -> list.sortedBy { it.media.name.lowercase() }
    }
}
