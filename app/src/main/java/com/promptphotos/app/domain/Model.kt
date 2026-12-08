package com.promptphotos.app.domain

import java.util.Locale

/** One photo or video as Android's media library (MediaStore) reports it. */
data class MediaItem(
    val id: Long,
    val uri: String,
    val name: String,
    /** Folder path inside the phone storage, e.g. "DCIM/Camera/" */
    val relPath: String,
    val bucket: String,
    val dateTaken: Long,
    val mime: String,
    val width: Int,
    val height: Int,
    val size: Long,
    /** MediaStore's last-modified time, in seconds. Used to notice edited files. */
    val dateModified: Long = 0L,
    /** Video length in milliseconds; 0 for photos. */
    val durationMs: Long = 0L,
) {
    val isVideo: Boolean get() = mime.startsWith("video/")
    val isScreenshot: Boolean
        get() = !isVideo && (relPath.contains("screenshot", true) || name.contains("screenshot", true))
    val folderLabel: String get() = relPath.trimEnd('/').ifEmpty { bucket.ifEmpty { "Phone storage" } }
    val pixels: Long get() = width.toLong() * height
    /** Stamp that changes when the file content may have changed. */
    val contentStamp: String get() = "$size|$dateModified"
}

/** What the on-device scan found in a photo. Never contains the photo itself. */
data class IndexInfo(
    val labels: List<Pair<String, Float>>,
    val text: String,
    val indexedAt: Long,
    /** 64-bit difference hash used to spot look-alike photos. Null for videos or old scans. */
    val dhash: Long? = null,
    /** Laplacian variance of a 360 px grey copy. Higher = sharper. Null for videos or old scans. */
    val sharpness: Double? = null,
)

data class Photo(val media: MediaItem, val info: IndexInfo?) {
    val kind: String
        get() = when {
            media.isVideo -> "video"
            media.isScreenshot -> "screenshot"
            (info?.text?.length ?: 0) > 120 -> "document"
            else -> "photo"
        }

    fun labelSet(minConfidence: Float): Set<String> =
        info?.labels?.filter { it.second >= minConfidence }?.map { it.first.lowercase() }?.toSet() ?: emptySet()
}

/** A virtual album: a list of photos shown together. Nothing is copied or moved. */
data class Album(val name: String, val description: String, val items: List<Photo>)

data class OrganizeResult(
    val prompt: String,
    val title: String,
    val summary: String,
    val albums: List<Album>,
    val note: String = "",
)

data class SavedView(val prompt: String, val planJson: String, val createdAt: Long)

/** Which items the user has chosen to work with. Shared by the screens and the background scan. */
object Scope {
    fun filter(media: List<MediaItem>, all: Boolean, folders: Set<String>, videos: Boolean): List<MediaItem> =
        media.filter { m ->
            (videos || !m.isVideo) &&
                (all || folders.isEmpty() || folders.any { f -> m.relPath.startsWith(f, ignoreCase = true) })
        }
}

fun formatBytes(bytes: Long): String {
    val kb = 1024.0
    return when {
        bytes >= kb * kb * kb -> String.format(Locale.US, "%.1f GB", bytes / (kb * kb * kb))
        bytes >= kb * kb -> String.format(Locale.US, "%.1f MB", bytes / (kb * kb))
        bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}

fun formatDuration(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
    else String.format(Locale.US, "%d:%02d", s / 60, s % 60)
}

fun plural(n: Int, one: String, many: String = one + "s") = "$n ${if (n == 1) one else many}"
