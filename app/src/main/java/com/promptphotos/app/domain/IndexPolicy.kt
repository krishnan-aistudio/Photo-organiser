package com.promptphotos.app.domain

/** What the database already knows about one item, as far as deciding what to redo. */
data class StoredState(
    val indexedAt: Long,
    val dateModified: Long,
    val hasFingerprint: Boolean,
    val hasSharpness: Boolean,
    val hasBrightness: Boolean,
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
    /** At least this much text from the quick pass makes a photo worth a full-size text read. */
    const val DEEP_TEXT_MIN_CHARS = 40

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
    fun needsDeepText(s: StoredState?, m: MediaItem, quickText: String): Boolean {
        if (m.isVideo || s == null || s.deepTextAt > 0) return false
        return ScreenshotIntel.confidence(m, quickText) >= 0.5f || quickText.length >= DEEP_TEXT_MIN_CHARS
    }
}
