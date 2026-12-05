package com.promptphotos.app

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/**
 * Reads the phone's media library (MediaStore). Read-only: this class never
 * inserts, updates, moves or deletes anything.
 */
object MediaRepo {

    fun query(ctx: Context, includeVideos: Boolean): List<MediaItem> {
        val out = ArrayList<MediaItem>()
        queryCollection(ctx, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, out)
        if (includeVideos) queryCollection(ctx, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, out)
        out.sortByDescending { it.dateTaken }
        return out
    }

    /** Items in the system recycle bin (Android 11+). They are deleted for good after about 30 days. */
    fun queryTrashed(ctx: Context): List<MediaItem> {
        if (Build.VERSION.SDK_INT < 30) return emptyList()
        val out = ArrayList<MediaItem>()
        val args = Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY) }
        queryCollection(ctx, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, out, args)
        queryCollection(ctx, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, out, args)
        out.sortByDescending { it.dateTaken }
        return out
    }

    private fun queryCollection(ctx: Context, base: Uri, out: MutableList<MediaItem>, args: Bundle? = null) {
        val modern = Build.VERSION.SDK_INT >= 29
        val projection = arrayOf(
            "_id", "_display_name", "bucket_display_name", "datetaken", "date_modified",
            "mime_type", "width", "height", "_size",
            if (modern) "relative_path" else "_data",
        )
        val root = Environment.getExternalStorageDirectory().absolutePath.trimEnd('/') + "/"
        try {
            val cursor = if (args != null && Build.VERSION.SDK_INT >= 30) ctx.contentResolver.query(base, projection, args, null)
            else ctx.contentResolver.query(base, projection, null, null, "datetaken DESC")
            cursor?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val name = c.getString(1) ?: ""
                    val bucket = c.getString(2) ?: ""
                    var date = c.getLong(3)
                    if (date <= 0L) date = c.getLong(4) * 1000L
                    val mime = c.getString(5) ?: ""
                    val pathCol = c.getString(9) ?: ""
                    val rel = if (modern) {
                        pathCol
                    } else {
                        val parent = File(pathCol).parent ?: ""
                        (if (parent.startsWith(root)) parent.removePrefix(root) else parent.trimStart('/')) + "/"
                    }
                    out += MediaItem(
                        id = id,
                        uri = ContentUris.withAppendedId(base, id).toString(),
                        name = name,
                        relPath = if (rel.isEmpty() || rel.endsWith("/")) rel else "$rel/",
                        bucket = bucket,
                        dateTaken = date,
                        mime = mime,
                        width = c.getInt(6),
                        height = c.getInt(7),
                        size = c.getLong(8),
                    )
                }
            }
        } catch (_: SecurityException) {
            // Permission not granted yet; return what we have.
        }
    }

    /** All folders that contain media, with item counts, most items first. */
    fun folders(items: List<MediaItem>): List<Pair<String, Int>> =
        items.groupingBy { it.relPath }.eachCount().toList().sortedByDescending { it.second }
}
