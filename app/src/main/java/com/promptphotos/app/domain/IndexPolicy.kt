/*
  FILE OVERVIEW
  The rules for incremental scanning: when an item must be analysed, re-analysed, categorised or get
  a larger text read. Pure Kotlin so the rules are unit-tested.
*/

package com.promptphotos.app.domain

/** What the database already knows about one item, as far as deciding what to redo. */
data class StoredState(
    /** When it was analysed (0 = never). */
    val indexedAt: Long,
    /** The file's modified time when it was analysed; a different value means the file changed. */
    val dateModified: Long,
    /** A look-alike fingerprint was saved. */
    val hasFingerprint: Boolean,
    /** A sharpness value was saved. */
    val hasSharpness: Boolean,
    /** A brightness value was saved. */
    val hasBrightness: Boolean,
    /** Detection.ALGORITHM_VERSION used for the fingerprints. */
    val algorithmVersion: Int,
    /** [Categoriser.VERSION] when categories were last worked out; 0 = never. */
    val smartVersion: Int,
    /** When the full-size text pass ran; 0 = never. */
    val deepTextAt: Long,
)

/**
 * The rules for incremental scanning, kept pure so they can be tested: an item is only
 * processed again when it is new, its file changed, or a newer method needs data it lacks.
 */
object IndexPolicy {
    /**
     * Any text at all from the quick pass makes a photo worth a larger text read: the quick pass
     * works on Android's small thumbnail, where a receipt's print is often just a few garbled letters.
     */
    const val DEEP_TEXT_MIN_CHARS = 4

    /** ML Kit labels that suggest paper or printed text even when the quick pass read nothing. */
    val TEXT_LABELS = setOf("paper", "receipt", "document", "menu", "poster", "font", "handwriting", "text", "envelope", "book", "publication")

    /** True if the file was modified since it was analysed. */
    fun changed(s: StoredState, m: MediaItem) = s.dateModified > 0 && s.dateModified != m.dateModified

    /** Needs any image work (labels, text, fingerprints). */
    fun needsIndex(s: StoredState?, m: MediaItem): Boolean {
        if (s == null || s.indexedAt == 0L || changed(s, m)) return true
        if (m.isVideo) return false
        return !s.hasFingerprint || !s.hasSharpness || !s.hasBrightness || s.algorithmVersion < Detection.ALGORITHM_VERSION
    }

    /** Labels and text must be read again, not just the fingerprints. */
    fun needsFullIndex(s: StoredState?, m: MediaItem): Boolean = s == null || s.indexedAt == 0L || changed(s, m)

    /** Categories and document details need working out (no image is read for this). */
    fun needsSmart(s: StoredState?, m: MediaItem): Boolean =
        s != null && s.indexedAt > 0 && !changed(s, m) && s.smartVersion < Categoriser.VERSION

    /**
     * Screenshots and photos with text get one extra read at a larger size, so small print
     * is legible for search and receipts. Done once per file version.
     */
    fun needsDeepText(s: StoredState?, m: MediaItem, quickText: String, labels: Collection<String> = emptyList()): Boolean {
        if (m.isVideo || s == null || s.deepTextAt > 0) return false
        return ScreenshotIntel.confidence(m, quickText) >= 0.5f ||
            quickText.count { it.isLetterOrDigit() } >= DEEP_TEXT_MIN_CHARS ||
            labels.any { it.lowercase() in TEXT_LABELS }
    }
}
