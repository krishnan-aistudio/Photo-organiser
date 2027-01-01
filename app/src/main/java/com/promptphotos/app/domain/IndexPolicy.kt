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

    /**
     * ML Kit labels that suggest paper or printed text. The first fourteen are in ML Kit's base label map
     * (checked 2026-12-16); the rest are kept for other label models.
     */
    val TEXT_LABELS = setOf(
        "paper", "receipt", "menu", "poster", "newspaper", "news", "passport", "screenshot", "web page", "whiteboard", "blackboard",
        "presentation", "comics", "money",
        "document", "font", "handwriting", "text", "envelope", "book", "publication",
    )

    /** Folder and file-name words of pictures that usually carry text: saved, shared, downloaded or scanned. */
    val TEXT_PLACES = listOf(
        "screenshot", "whatsapp", "telegram", "download", "document", "scan", "camscanner", "adobe scan", "digilocker",
        "bill", "invoice", "receipt", "ticket", "boarding", "aadhaar", "aadhar", "pan card", "pancard", "passport", "licence", "license",
        "voter", "id card", "certificate", "report", "prescription", "newspaper", "epaper", "news", "kseb", "irctc",
    )

    /**
     * Folders where most pictures are ordinary photos (WhatsApp, Telegram, Downloads). A picture that is
     * there for no other reason isn't read when the picture model sees an ordinary photo ([noTextLikely]),
     * and gets the slow language packs only if the first reader finds some text.
     */
    val WEAK_TEXT_PLACES = setOf("whatsapp", "telegram", "download")

    /**
     * True if a picture needs the scan's text read only because of its folder ([WEAK_TEXT_PLACES]): not a
     * screenshot, no paper-like label, and no document word in its folder or file name.
     */
    fun quickCheckFirst(m: MediaItem, labels: Collection<String>): Boolean {
        if (m.isVideo || ScreenshotIntel.confidence(m, "") >= 0.5f || labels.any { it.lowercase() in TEXT_LABELS }) return false
        val where = (m.relPath + "/" + m.bucket + "/" + m.name).lowercase().replace('_', ' ').replace('-', ' ')
        return TEXT_PLACES.none { it !in WEAK_TEXT_PLACES && where.contains(it) } && WEAK_TEXT_PLACES.any { where.contains(it) }
    }

    /** True if the first reader found enough text to be worth reading further (the language packs). */
    fun quickTextFound(quickText: String): Boolean = quickText.count { it.isLetterOrDigit() } >= DEEP_TEXT_MIN_CHARS

    /** True if the file was modified since it was analysed. */
    fun changed(s: StoredState, m: MediaItem) = s.dateModified > 0 && s.dateModified != m.dateModified

    /** True if the file was added or changed after the user stopped a scan at [stoppedAt] (ms; 0 = not stopped). */
    fun sinceStop(m: MediaItem, stoppedAt: Long) = stoppedAt == 0L || maxOf(m.dateAdded, m.dateModified * 1000) >= stoppedAt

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

    /**
     * The scan reads text (at about 1600 px) for photos likely to carry it, so bills, tickets, ID cards
     * and news screenshots are sorted without asking: screenshots, pictures ML Kit labels as paper,
     * receipt, poster, newspaper and so on, and pictures saved in chat, download or scan folders or
     * named like a document. Camera photos of people and places are skipped. Once per file version,
     * and once more after the user adds a text language ([readAgainBefore], the time it was added).
     */
    fun needsScanText(
        s: StoredState?, m: MediaItem, labels: Collection<String>, readAgainBefore: Long = 0L,
        visual: List<Pair<String, Float>> = emptyList(),
    ): Boolean {
        // Read already, unless a language pack was added since (then it is read again with it).
        if (m.isVideo || s == null || s.indexedAt == 0L || (s.deepTextAt > 0 && s.deepTextAt >= readAgainBefore) || changed(s, m)) return false
        // Any photo whose text was read before the pack was added (also one read on request) is read again.
        if (s.deepTextAt > 0) return true
        if (ScreenshotIntel.confidence(m, "") >= 0.5f) return true
        if (labels.any { it.lowercase() in TEXT_LABELS }) return true
        val where = (m.relPath + "/" + m.bucket + "/" + m.name).lowercase().replace('_', ' ').replace('-', ' ')
        if (TEXT_PLACES.any { it !in WEAK_TEXT_PLACES && where.contains(it) }) return true
        // In a chat or download folder only: skipped when the picture model is sure it is a plain photo.
        return TEXT_PLACES.any { where.contains(it) } && !noTextLikely(visual)
    }

    /**
     * Picture-model groups of photos that need no text read (user rule 2026-12-19: text is read for the
     * categories that depend on it, such as bills, ID cards, tickets and documents, not for all).
     */
    val PICTURE_GROUPS = setOf("food", "nature", "sports", "religious", "events", "travel", "selfies", "tech", "wallpapers")

    /** True if "Smart scan" is sure (share 0.7 or more) this is a plain photo, not paper, a card or a meme. */
    fun plainPhoto(visual: List<Pair<String, Float>>): Boolean =
        VisualSort.best(visual)?.let { (group, share) -> group in PICTURE_GROUPS && share >= PLAIN_PHOTO_AT } == true

    /**
     * True if "Smart scan" sees an ordinary photo that needs no text read: a [plainPhoto], or people, animals,
     * vehicles, rooms or outdoors with no sign of a card, bill, document, meme or other text group.
     */
    fun noTextLikely(visual: List<Pair<String, Float>>): Boolean =
        plainPhoto(visual) || (Homes.everyday(visual) && VisualSort.groups(visual).all { it in PICTURE_GROUPS || it == "other" })

    /** Picture-model share above which a photo counts as plain (99% right on the test photos, docs/VISUAL_SORT.md). */
    const val PLAIN_PHOTO_AT = 0.7f
}
