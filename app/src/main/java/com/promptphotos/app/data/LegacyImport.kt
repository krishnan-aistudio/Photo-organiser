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

    fun run(ctx: Context): List<MediaItemEntity> {
        val rows = HashMap<String, MediaItemEntity>()
        try {
            val f = File(ctx.filesDir, "index.json")
            if (f.exists()) {
                val items = JSONObject(f.readText()).getJSONObject("items")
                items.keys().forEach { uri ->
                    val o = items.getJSONObject(uri)
                    val la = o.optJSONArray("l")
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

    fun cleanUp(ctx: Context) {
        File(ctx.filesDir, "index.json").delete()
        File(ctx.filesDir, "sha.json").delete()
    }

    private fun blank(uri: String) = MediaItemEntity(
        uri = uri,
        mediaStoreId = uri.substringAfterLast('/').toLongOrNull() ?: 0L,
        displayName = "", mimeType = "", mediaType = if (uri.contains("/video/")) 1 else 0,
        sizeBytes = 0, width = 0, height = 0, dateTaken = 0, dateModified = 0, durationMs = 0,
    )
}
