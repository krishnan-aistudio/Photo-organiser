package com.promptphotos.app

import java.util.Locale

/** One photo or video as Android's media library knows it. */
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
) {
    val isVideo: Boolean get() = mime.startsWith("video/")
    val isScreenshot: Boolean
        get() = relPath.contains("screenshot", true) || name.contains("screenshot", true)
    val folderLabel: String get() = relPath.trimEnd('/').ifEmpty { bucket.ifEmpty { "Phone storage" } }
}

/** What the on-device scan found in a photo. */
data class IndexInfo(
    val labels: List<Pair<String, Float>>,
    val text: String,
    val indexedAt: Long,
    /** 64-bit difference hash used to spot look-alike photos. Null for videos or old scans. */
    val dhash: Long? = null,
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

/** Which items the user has chosen to work with. Shared by the screen and the background scan. */
object Scope {
    fun filter(media: List<MediaItem>, prefs: Prefs): List<MediaItem> =
        filter(media, prefs.allFolders, prefs.folders, prefs.includeVideos)

    fun filter(media: List<MediaItem>, all: Boolean, folders: Set<String>, videos: Boolean): List<MediaItem> =
        media.filter { m ->
            (videos || !m.isVideo) &&
                (all || folders.isEmpty() || folders.any { f -> m.relPath.startsWith(f, ignoreCase = true) })
        }
}

fun formatBytes(bytes: Long): String {
    val kb = 1024.0
    return when {
        bytes >= kb * kb * kb -> String.format(Locale.US, "%.2f GB", bytes / (kb * kb * kb))
        bytes >= kb * kb -> String.format(Locale.US, "%.1f MB", bytes / (kb * kb))
        bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}
