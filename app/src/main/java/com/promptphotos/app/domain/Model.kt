/*
  FILE OVERVIEW
  Core data types shared by the whole app (MediaItem, IndexInfo, Photo, Album, results), the folder
  scope filter, and formatting helpers for sizes, durations and plurals.
*/

package com.promptphotos.app.domain

import java.util.Locale

/** One photo or video as Android's media library (MediaStore) reports it. */
data class MediaItem(
    /** MediaStore row id. */
    val id: Long,
    /** Content URI ("content://media/..."), the key used everywhere in the app's database. */
    val uri: String,
    /** File name shown to the user. */
    val name: String,
    /** Folder path inside the phone storage, e.g. "DCIM/Camera/" */
    val relPath: String,
    /** Album/bucket name Android gives the folder. */
    val bucket: String,
    /** When the photo was taken, in milliseconds (falls back to modified time). */
    val dateTaken: Long,
    /** MIME type, e.g. image/jpeg or video/mp4. */
    val mime: String,
    /** Width in pixels (0 if unknown). */
    val width: Int,
    /** Height in pixels (0 if unknown). */
    val height: Int,
    /** File size in bytes. */
    val size: Long,
    /** MediaStore's last-modified time, in seconds. Used to notice edited files. */
    val dateModified: Long = 0L,
    /** Video length in milliseconds; 0 for photos. */
    val durationMs: Long = 0L,
    /** When the file was added to the phone's library, in milliseconds (0 if unknown). */
    val dateAdded: Long = 0L,
    /** Marked as a favourite in the phone's gallery (Android 11+). Read-only here. */
    val isFavorite: Boolean = false,
) {
    /** True for videos. */
    val isVideo: Boolean get() = mime.startsWith("video/")
    /** True when the folder or file name says "screenshot". */
    val isScreenshot: Boolean
        get() = !isVideo && (relPath.contains("screenshot", true) || name.contains("screenshot", true))
    /** Folder name for display. */
    val folderLabel: String get() = relPath.trimEnd('/').ifEmpty { bucket.ifEmpty { "Phone storage" } }
    /** Total pixel count, used for resolution comparisons. */
    val pixels: Long get() = width.toLong() * height
    /** Stamp that changes when the file content may have changed. */
    val contentStamp: String get() = "$size|$dateModified"
}

/** What the on-device scan found in a photo. Never contains the photo itself. */
data class IndexInfo(
    /** ML Kit labels with their confidence. */
    val labels: List<Pair<String, Float>>,
    /** Text read from the picture (OCR). */
    val text: String,
    /** When the analysis ran (0 = never). */
    val indexedAt: Long,
    /** 64-bit difference hash used to spot look-alike photos. Null for videos or old scans. */
    val dhash: Long? = null,
    /** Laplacian variance of a 360 px grey copy. Higher = sharper. Null for videos or old scans. */
    val sharpness: Double? = null,
    /** Average brightness 0–255 of the same grey copy. Null for videos or old scans. */
    val brightness: Double? = null,
    /** Share of pixels that are nearly black or nearly white (0–1): lost detail from bad exposure. */
    val clipped: Double? = null,
    /** "Smart sorting" scores (VisualSort, "@" names); empty if the picture model hasn't looked at it. */
    val visual: List<Pair<String, Float>> = emptyList(),
    /** What the picture model saw, for search by description and "More like this"; null until it has looked. */
    val picture: PictureVector? = null,
)

/**
 * One item with what the scan found. [stored] are the categories saved in the database
 * (automatic and manual); when they aren't there yet, they are worked out on the fly from
 * the labels so screens never wait for the database.
 */
data class Photo(
    /** The MediaStore item. */
    val media: MediaItem,
    /** Scan results, or null if not analysed yet. */
    val info: IndexInfo?,
    /** Saved categories (automatic and manual), if any. */
    val stored: List<CategoryHit>? = null,
    /** Saved document details, if any. */
    val doc: DocInfo? = null,
) {
    /** The categories to show, with confidence. Guesses below [Categoriser.SHOW_AT] are left out. */
    val categories: List<CategoryHit> by lazy {
        Categoriser.effective(stored ?: Categoriser.categorise(media, info, doc))
    }

    /** True if the photo is shown in category [c]. */
    fun inCategory(c: Category): Boolean = categories.any { it.category == c }

    /** Quality estimate, worked out once on first use. */
    val quality: QualityReport? by lazy { ImageQuality.report(media, info) }

    /** Document type: as saved by the scan (or corrected by the user), else worked out from the text. */
    val docType: DocType? by lazy {
        doc?.type ?: info?.text?.takeIf { !media.isVideo && it.length >= DocumentIntel.MIN_DOC_TEXT / 2 }?.let { DocumentIntel.classify(it) }
    }

    /** For screenshots: what it shows (payment, chat…), saved by the scan or worked out from the text. */
    val screenshotType: ScreenshotType? by lazy {
        doc?.screenshotType ?: if (inCategory(Category.SCREENSHOTS)) ScreenshotIntel.classify(media, info?.text.orEmpty()) else null
    }

    /** A coarse kind used by the prompt organiser: video, screenshot, document or photo. */
    val kind: String
        get() = when {
            media.isVideo -> "video"
            media.isScreenshot -> "screenshot"
            (info?.text?.length ?: 0) > 120 -> "document"
            else -> "photo"
        }

    /** Lower-case label names at or above a confidence. */
    fun labelSet(minConfidence: Float): Set<String> =
        info?.labels?.filter { it.second >= minConfidence }?.map { it.first.lowercase() }?.toSet() ?: emptySet()
}

/** A virtual album: a list of photos shown together. Nothing is copied or moved. */
data class Album(val name: String, val description: String, val items: List<Photo>)

/** The result of "Organise with a prompt": a title, a summary and the virtual albums it made. */
data class OrganizeResult(
    val prompt: String,
    val title: String,
    val summary: String,
    val albums: List<Album>,
    val note: String = "",
)

/** A saved prompt result (the prompt and its plan as JSON), shown under "Saved views". */
data class SavedView(val prompt: String, val planJson: String, val createdAt: Long)

/** Which items the user has chosen to work with. Shared by the screens and the background scan. */
object Scope {
    /** Keeps items in the chosen folders (or all), dropping videos if they are switched off. */
    fun filter(media: List<MediaItem>, all: Boolean, folders: Set<String>, videos: Boolean): List<MediaItem> =
        media.filter { m ->
            (videos || !m.isVideo) &&
                (all || folders.isEmpty() || folders.any { f -> m.relPath.startsWith(f, ignoreCase = true) })
        }
}

/** Human-readable size: "1.2 GB", "340 MB", "12 KB". */
fun formatBytes(bytes: Long): String {
    val kb = 1024.0
    return when {
        bytes >= kb * kb * kb -> String.format(Locale.US, "%.1f GB", bytes / (kb * kb * kb))
        bytes >= kb * kb -> String.format(Locale.US, "%.1f MB", bytes / (kb * kb))
        bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}

/** Human-readable length: "1:05" or "1:02:03". */
fun formatDuration(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
    else String.format(Locale.US, "%d:%02d", s / 60, s % 60)
}

/** "1 photo" / "3 photos". */
fun plural(n: Int, one: String, many: String = one + "s") = "$n ${if (n == 1) one else many}"
