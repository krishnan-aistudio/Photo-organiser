/*
  FILE OVERVIEW
  One-time migration of scan results saved by app version 1.x (two JSON files) into the Room database,
  so users upgrading from 1.x don't have to rescan. The JSON files are deleted afterwards.
*/

package com.promptphotos.app.data

import android.content.Context
import com.promptphotos.app.data.db.MediaItemEntity
import org.json.JSONObject
import java.io.File

/**
 * Version 1.x kept scan results in two JSON files. On first start of 2.0 they are
 * imported into the database once, so nobody has to rescan, and then removed.
 */
object LegacyImport {
    /** v1 fingerprints were keyed by size only; accepted until the file is re-checked. */
    fun legacyStamp(size: Long) = "$size|legacy"

    /**
     * Reads index.json (labels/text/fingerprints) and sha.json (copy hashes) and returns database rows.
     * Any unreadable file is skipped; the next scan simply recomputes the data.
     */
    fun run(ctx: Context): List<MediaItemEntity> {
        val rows = HashMap<String, MediaItemEntity>()
        try {
            /** v1 analysis results, keyed by content URI. */
            val f = File(ctx.filesDir, "index.json")
            if (f.exists()) {
                val items = JSONObject(f.readText()).getJSONObject("items")
                items.keys().forEach { uri ->
                    val o = items.getJSONObject(uri)
                    val la = o.optJSONArray("l")
                    /** Labels were stored as [name, confidence] pairs. */
                    val labels = if (la == null) emptyList() else (0 until la.length()).map {
                        val p = la.getJSONArray(it)
                        p.getString(0) to p.getDouble(1).toFloat()
                    }
                    rows[uri] = blank(uri).copy(
                        labels = LabelCodec.encode(labels),
                        ocrText = o.optString("t"),
                        indexedAt = o.optLong("a").coerceAtLeast(1L),
                        perceptualHash = if (o.has("h")) o.optLong("h") else null,
                    )
                }
            }
        } catch (_: Exception) { /* unreadable: the scan simply runs again */ }
        try {
            /** v1 copy hashes, keyed by "uri|size". */
            val f = File(ctx.filesDir, "sha.json")
            if (f.exists()) {
                val o = JSONObject(f.readText())
                o.keys().forEach { key ->
                    val uri = key.substringBeforeLast('|')
                    val size = key.substringAfterLast('|').toLongOrNull() ?: return@forEach
                    val row = rows[uri] ?: blank(uri)
                    rows[uri] = row.copy(sizeBytes = size, contentHash = o.getString(key), hashStamp = legacyStamp(size))
                }
            }
        } catch (_: Exception) { }
        return rows.values.toList()
    }

    /** Removes the v1 files once their contents are safely in the database. */
    fun cleanUp(ctx: Context) {
        File(ctx.filesDir, "index.json").delete()
        File(ctx.filesDir, "sha.json").delete()
    }

    /** An empty database row for a URI, filled in later by the import and the next scan. */
    private fun blank(uri: String) = MediaItemEntity(
        uri = uri,
        mediaStoreId = uri.substringAfterLast('/').toLongOrNull() ?: 0L,
        displayName = "", mimeType = "", mediaType = if (uri.contains("/video/")) 1 else 0,
        sizeBytes = 0, width = 0, height = 0, dateTaken = 0, dateModified = 0, durationMs = 0,
    )
}
