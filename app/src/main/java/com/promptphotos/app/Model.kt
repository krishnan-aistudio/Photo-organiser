package com.promptphotos.app

/** One photo or video as Android's media library knows it. We only ever read these. */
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
    val folderLabel: String get() = relPath.trimEnd('/').ifEmpty { bucket.ifEmpty { "Phone storage" } }
}

/** What the on-device scan found in a photo. */
data class IndexInfo(
    val labels: List<Pair<String, Float>>,
    val text: String,
    val indexedAt: Long,
)

data class Photo(val media: MediaItem, val info: IndexInfo?) {
    val kind: String
        get() = when {
            media.isVideo -> "video"
            media.relPath.contains("screenshot", true) || media.name.contains("screenshot", true) -> "screenshot"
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
