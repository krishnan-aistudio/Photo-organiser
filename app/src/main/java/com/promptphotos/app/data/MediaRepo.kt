/*
  FILE OVERVIEW
  Read-only access to Android's media library (MediaStore): lists photos/videos, items in the recycle
  bin, checks which files still exist, and groups items by folder. Never modifies anything.
*/

package com.promptphotos.app.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import com.promptphotos.app.domain.MediaItem

/**
 * Reads the phone's media library (MediaStore). Read-only: this class never
 * inserts, updates, moves or deletes anything. Rows are streamed from a cursor,
 * so even 50,000 items are read without loading any image data.
 */
object MediaRepo {
    /** Content URIs of the image and video collections on shared storage. */
    private val IMAGES: Uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    private val VIDEOS: Uri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI

    /** Columns read for each item. The order matters: the cursor is read by index below. */
    private val BASE_PROJECTION = arrayOf(
        MediaStore.MediaColumns._ID,
        MediaStore.MediaColumns.DISPLAY_NAME,
        MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
        MediaStore.MediaColumns.DATE_TAKEN,
        MediaStore.MediaColumns.DATE_MODIFIED,
        MediaStore.MediaColumns.MIME_TYPE,
        MediaStore.MediaColumns.WIDTH,
        MediaStore.MediaColumns.HEIGHT,
        MediaStore.MediaColumns.SIZE,
        MediaStore.MediaColumns.RELATIVE_PATH,
        MediaStore.MediaColumns.DURATION,
        MediaStore.MediaColumns.DATE_ADDED,
    )

    /** Android 11+ also reports the gallery's favourite flag. */
    private val PROJECTION: Array<String> =
        if (Build.VERSION.SDK_INT >= 30) BASE_PROJECTION + MediaStore.MediaColumns.IS_FAVORITE else BASE_PROJECTION

    /** Every photo (and optionally video) the app can see, newest first. */
    fun query(ctx: Context, includeVideos: Boolean): List<MediaItem> {
        val out = ArrayList<MediaItem>()
        queryCollection(ctx, IMAGES, out, null, null, null)
        if (includeVideos) queryCollection(ctx, VIDEOS, out, null, null, null)
        out.sortByDescending { it.dateTaken }
        return out
    }

    /** Items in the system recycle bin (Android 11+). Android deletes them for good after about 30 days. */
    fun queryTrashed(ctx: Context): List<MediaItem> {
        if (Build.VERSION.SDK_INT < 30) return emptyList()
        val out = ArrayList<MediaItem>()
        val args = Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY) }
        queryCollection(ctx, IMAGES, out, args, null, null)
        queryCollection(ctx, VIDEOS, out, args, null, null)
        out.sortByDescending { it.dateTaken }
        return out
    }

    /**
     * Which of these items can still be seen in the library (not deleted, not in the bin).
     * Used before deleting (to skip files already gone) and afterwards (to report what really happened).
     */
    fun stillPresent(ctx: Context, uris: Collection<String>): Set<String> {
        val present = HashSet<String>()
        // Group URIs by collection (images/videos) and query their ids in chunks of 400 (SQLite limits).
        uris.groupBy { it.substringBeforeLast('/') }.forEach { (base, list) ->
            val baseUri = Uri.parse(base)
            list.mapNotNull { it.substringAfterLast('/').toLongOrNull() }.chunked(400).forEach { ids ->
                val sel = "${MediaStore.MediaColumns._ID} IN (${ids.joinToString(",")})"
                val found = ArrayList<MediaItem>()
                queryCollection(ctx, baseUri, found, null, sel, null)
                found.forEach { present += it.uri }
            }
        }
        return present
    }

    /**
     * Which of these items were created by this app ([pkg]), so they can be removed without asking.
     * Uses MediaStore's OWNER_PACKAGE_NAME column (Android 10+). Anything unknown counts as not owned,
     * so the user is asked; Android's consent rules are never bypassed.
     */
    fun ownedBy(ctx: Context, uris: Collection<String>, pkg: String): Set<String> {
        val owned = HashSet<String>()
        uris.groupBy { it.substringBeforeLast('/') }.forEach { (base, list) ->
            val baseUri = Uri.parse(base)
            list.mapNotNull { it.substringAfterLast('/').toLongOrNull() }.chunked(400).forEach { ids ->
                try {
                    ctx.contentResolver.query(
                        baseUri, arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.OWNER_PACKAGE_NAME),
                        "${MediaStore.MediaColumns._ID} IN (${ids.joinToString(",")})", null, null,
                    )?.use { c ->
                        while (c.moveToNext()) {
                            if (!c.isNull(1) && c.getString(1) == pkg) owned += ContentUris.withAppendedId(baseUri, c.getLong(0)).toString()
                        }
                    }
                } catch (_: Exception) {
                    // Column unknown or permission missing: treat as not owned (Android will ask).
                }
            }
        }
        return owned
    }

    /** Shared cursor loop: runs one query and converts each row into a MediaItem. */
    private fun queryCollection(
        ctx: Context, base: Uri, out: MutableList<MediaItem>, args: Bundle?, selection: String?, order: String?,
    ) {
        try {
            val cursor = if (args != null && Build.VERSION.SDK_INT >= 30) ctx.contentResolver.query(base, PROJECTION, args, null)
            else ctx.contentResolver.query(base, PROJECTION, selection, null, order)
            cursor?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val modified = c.getLong(4)
                    /** Some files have no "date taken"; fall back to the modified date (seconds -> milliseconds). */
                    var date = c.getLong(3)
                    if (date <= 0L) date = modified * 1000L
                    val rel = c.getString(9) ?: ""
                    out += MediaItem(
                        id = id,
                        uri = ContentUris.withAppendedId(base, id).toString(),
                        name = c.getString(1) ?: "",
                        // Make sure folder paths always end with "/" so prefix matching works.
                        relPath = if (rel.isEmpty() || rel.endsWith("/")) rel else "$rel/",
                        bucket = c.getString(2) ?: "",
                        dateTaken = date,
                        mime = c.getString(5) ?: "",
                        width = c.getInt(6),
                        height = c.getInt(7),
                        size = c.getLong(8),
                        dateModified = modified,
                        durationMs = if (c.isNull(10)) 0L else c.getLong(10),
                        dateAdded = if (c.isNull(11)) 0L else c.getLong(11) * 1000L,
                        isFavorite = c.columnCount > 12 && !c.isNull(12) && c.getInt(12) == 1,
                    )
                }
            }
        } catch (_: SecurityException) {
            // Permission missing or revoked: return what we have.
        } catch (_: IllegalArgumentException) {
            // A column this phone's media provider doesn't know: return what we have.
        }
    }

    /** All folders that contain media, with item counts, most items first. */
    fun folders(items: List<MediaItem>): List<Pair<String, Int>> =
        items.groupingBy { it.relPath }.eachCount().toList().sortedByDescending { it.second }
}
