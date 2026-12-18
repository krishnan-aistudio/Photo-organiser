/*
  FILE OVERVIEW
  Smart Categories: which categories an image is shown in (manual choices win, removed ones never
  return, confidence threshold, disabled categories hidden) and which rows a manual change writes.
*/

package com.promptphotos.app.smartcat

/** One saved classification of an image, as far as deciding what to show. */
data class StoredHit(val key: String, val confidence: Float, val source: String, val createdAt: Long = 0L)

/**
 * Which categories an image is shown in. Pure, so it can be tested.
 *
 * - The user's choices win: a category added by hand is always shown; one the user removed
 *   is never shown again, even if a later scan finds it.
 * - Automatic results are shown only at or above [SmartClassifier.SHOW_AT].
 * - An image in a subcategory is also in its parent. Removing the parent removes its subcategories.
 * - Disabled categories (and subcategories of a disabled parent) are hidden, not deleted.
 * - An image in ID & Personal Documents is shown only there (it is locked away); only categories
 *   the user added by hand are shown with it.
 */
object SmartMembership {
    /** Effective categories of one image. */
    fun effective(stored: List<StoredHit>, enabled: (String) -> Boolean = { true }): Set<String> {
        if (stored.isEmpty()) return emptySet()
        /** Categories the user removed. */
        val removed = stored.filter { it.source == Source.REMOVED }.mapTo(HashSet()) { it.key }
        /** Result. */
        val out = HashSet<String>()
        for (h in stored) {
            val show = when {
                h.source == Source.MANUAL -> true
                h.source == Source.REMOVED -> false
                else -> h.confidence >= SmartClassifier.SHOW_AT && h.key !in removed
            }
            if (!show) continue
            val parent = SmartCatalog.parentOf(h.key)
            if (parent != null && parent in removed && stored.none { it.key == h.key && it.source == Source.MANUAL }) continue
            out += h.key
            if (parent != null && parent !in removed) out += parent
        }
        val shown = out.filterTo(HashSet()) { k -> enabled(k) && (SmartCatalog.parentOf(k)?.let(enabled) ?: true) }
        return if (SmartCatalog.PERSONAL in shown) idOnly(shown, stored) else shown
    }

    /** ID & Personal Documents and its subcategories, plus anything the user added by hand. */
    private fun idOnly(shown: Set<String>, stored: List<StoredHit>): Set<String> {
        val manual = stored.filter { it.source == Source.MANUAL }.mapTo(HashSet()) { it.key }
        return shown.filterTo(HashSet()) { it == SmartCatalog.PERSONAL || SmartCatalog.parentOf(it) == SmartCatalog.PERSONAL || it in manual }
    }

    /**
     * True if an image belongs in Unclassified: it has been sorted, is in no Smart Category, and
     * is not already in one of the album categories (Food, Screenshots, Receipts...; the
     * catch-all "Other photos" doesn't count). An image that is in a category somewhere is
     * never also shown as unclassified.
     */
    fun isUnclassified(effective: Set<String>, processed: Boolean, inAlbumCategory: () -> Boolean): Boolean =
        processed && effective.isEmpty() && !inAlbumCategory()

    /**
     * Rows to write when the user sets categories on images by hand: [add] keys become manual,
     * [remove] keys become "removed" (and so do their subcategories, so nothing stays half-assigned).
     */
    fun manualChanges(add: Set<String>, remove: Set<String>, subsOf: (String) -> List<String>): List<Pair<String, String>> {
        /** key -> source to write. */
        val rows = LinkedHashMap<String, String>()
        for (k in remove) {
            rows[k] = Source.REMOVED
            for (s in subsOf(k)) if (s !in add) rows[s] = Source.REMOVED
        }
        for (k in add) {
            rows[k] = Source.MANUAL
            // Adding a subcategory by hand also adds its parent.
            SmartCatalog.parentOf(k)?.let { p -> if (p !in remove) rows.putIfAbsent(p, Source.MANUAL) }
        }
        return rows.map { it.key to it.value }
    }
}
