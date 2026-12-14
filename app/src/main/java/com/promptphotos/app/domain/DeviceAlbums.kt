/*
  FILE OVERVIEW
  Albums made from the folders on the phone, as a gallery app shows them: Camera, Screenshots,
  Downloads, WhatsApp media, then every other folder that holds photos or videos. Each item belongs
  to exactly one folder album. Pure Kotlin, unit-tested; files are never moved.
*/

package com.promptphotos.app.domain

/** One folder album with its items (newest first). */
data class DeviceAlbum(
    /** Stable key: "camera", "screenshots", "downloads", "whatsapp" or "folder:<relative path>". */
    val key: String,
    /** Name to show. */
    val name: String,
    /** Its photos and videos, newest first. */
    val items: List<Photo>,
) {
    /** Number of videos. */
    val videos: Int get() = items.count { it.media.isVideo }
    /** Number of photos. */
    val photos: Int get() = items.size - videos
    /** Total size. */
    val bytes: Long get() = items.sumOf { it.media.size }
}

/** Builds the folder albums. */
object DeviceAlbums {
    /** Fixed albums in display order, with how a file is recognised. */
    private val FIXED: List<Triple<String, String, (MediaItem) -> Boolean>> = listOf(
        Triple("camera", "Camera") { m -> m.relPath.startsWith("DCIM/Camera", true) || m.bucket.equals("Camera", true) },
        Triple("screenshots", "Screenshots") { m -> m.relPath.contains("screenshot", true) || m.relPath.contains("screen recording", true) || m.relPath.contains("screenrecord", true) },
        Triple("whatsapp", "WhatsApp") { m -> m.relPath.contains("whatsapp", true) },
        Triple("downloads", "Downloads") { m -> m.relPath.startsWith("Download", true) },
    )

    /** The key an item belongs to. */
    fun keyOf(m: MediaItem): String = FIXED.firstOrNull { it.third(m) }?.first ?: "folder:${m.relPath}"

    /**
     * Fixed albums first (only when they have items: Camera, Screenshots, WhatsApp, Downloads),
     * then the other folders, largest first.
     */
    fun build(photos: List<Photo>): List<DeviceAlbum> {
        val byKey = LinkedHashMap<String, MutableList<Photo>>()
        for (p in photos.sortedByDescending { it.media.dateTaken }) byKey.getOrPut(keyOf(p.media)) { ArrayList() } += p
        val fixed = FIXED.mapNotNull { (k, name, _) -> byKey[k]?.let { DeviceAlbum(k, name, it) } }
        val others = byKey.filterKeys { it.startsWith("folder:") }.map { (k, list) -> DeviceAlbum(k, nameOf(k, list), list) }
            .sortedWith(compareByDescending<DeviceAlbum> { it.items.size }.thenBy { it.name.lowercase() })
        return fixed + others
    }

    /** Items of the album [key], newest first (empty if it no longer exists). */
    fun items(key: String, photos: List<Photo>): List<Photo> =
        photos.filter { keyOf(it.media) == key }.sortedByDescending { it.media.dateTaken }

    /** Name for album [key] (used by the album screen title). */
    fun name(key: String, photos: List<Photo>): String =
        FIXED.firstOrNull { it.first == key }?.second ?: nameOf(key, photos.filter { keyOf(it.media) == key })

    /** Folder name: Android's bucket name, else the last part of the path. */
    private fun nameOf(key: String, list: List<Photo>): String {
        val path = key.removePrefix("folder:").trimEnd('/')
        return list.firstOrNull()?.media?.bucket?.takeIf { it.isNotBlank() }
            ?: path.substringAfterLast('/').ifBlank { "Phone storage" }
    }
}
