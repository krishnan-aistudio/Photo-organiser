package com.promptphotos.app.data

import android.content.Context
import com.promptphotos.app.data.db.AppDatabase
import com.promptphotos.app.data.db.MediaItemEntity
import com.promptphotos.app.domain.Detection
import com.promptphotos.app.domain.IndexInfo
import com.promptphotos.app.domain.MediaItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap

/**
 * One shared copy of everything the app has learned about your files, used by the
 * screens and the background scan so both always agree. Backed by the Room database
 * in the app's private storage, with an in-memory copy for speed. Your photo folders
 * are never written to.
 */
class Library private constructor(ctx: Context) {
    private val app = ctx.applicationContext
    private val db = AppDatabase.get(app)
    private val rows = ConcurrentHashMap<String, MediaItemEntity>()
    private val infos = ConcurrentHashMap<String, IndexInfo>()
    private val dirty: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val _version = MutableStateFlow(0)
    @Volatile private var loaded = false

    /** Changes whenever scan results change, so screens can refresh. */
    val version: StateFlow<Int> = _version.asStateFlow()

    /** Call from a background thread. */
    fun ensureLoaded() {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            var all = db.media().all()
            if (all.isEmpty()) {
                val imported = LegacyImport.run(app)
                if (imported.isNotEmpty()) {
                    imported.chunked(500).forEach { db.media().upsert(it) }
                    LegacyImport.cleanUp(app)
                    all = imported
                }
            }
            all.forEach { e ->
                rows[e.uri] = e
                toInfo(e)?.let { infos[e.uri] = it }
            }
            loaded = true
        }
        bump()
    }

    operator fun get(uri: String): IndexInfo? = infos[uri]
    val indexedCount: Int get() = infos.size

    /** True if the item has never been analysed, has changed, or lacks a newer fingerprint. */
    fun needsIndex(m: MediaItem): Boolean {
        val r = rows[m.uri] ?: return true
        if (r.indexedAt == 0L) return true
        if (r.dateModified > 0 && r.dateModified != m.dateModified) return true
        if (!m.isVideo && (r.perceptualHash == null || r.sharpness == null || r.algorithmVersion < Detection.ALGORITHM_VERSION)) return true
        return false
    }

    /** True if labels and text must be (re)read, not just the fingerprints. */
    fun needsFullIndex(m: MediaItem): Boolean {
        val r = rows[m.uri] ?: return true
        return r.indexedAt == 0L || (r.dateModified > 0 && r.dateModified != m.dateModified)
    }

    fun putIndex(m: MediaItem, info: IndexInfo) {
        val base = withMeta(rows[m.uri], m)
        rows[m.uri] = base.copy(
            labels = LabelCodec.encode(info.labels),
            ocrText = info.text,
            perceptualHash = info.dhash,
            sharpness = info.sharpness,
            indexedAt = info.indexedAt,
            algorithmVersion = Detection.ALGORITHM_VERSION,
        )
        infos[m.uri] = info
        dirty += m.uri
    }

    /** SHA-256 of the file if known and still valid for its current size and date. */
    fun shaFor(m: MediaItem): String? {
        val r = rows[m.uri] ?: return null
        return when (r.hashStamp) {
            m.contentStamp -> r.contentHash
            LegacyImport.legacyStamp(m.size) -> r.contentHash
            else -> null
        }
    }

    fun putSha(m: MediaItem, sha: String) {
        rows[m.uri] = withMeta(rows[m.uri], m).copy(contentHash = sha, hashStamp = m.contentStamp)
        dirty += m.uri
    }

    fun bump() = _version.update { it + 1 }

    /** Writes changed rows to the database. Call from a background thread. */
    fun save() {
        val keys = dirty.toList()
        if (keys.isEmpty()) return
        dirty.removeAll(keys.toSet())
        val list = keys.mapNotNull { rows[it] }
        db.runInTransaction { list.chunked(500).forEach { db.media().upsert(it) } }
        bump()
    }

    /**
     * Forget files that no longer exist on the phone (deleted elsewhere).
     * Skipped when the query came back empty or the user granted only selected photos,
     * so a permission change never wipes the index.
     */
    fun prune(existingUris: Set<String>, limitedAccess: Boolean) {
        if (existingUris.isEmpty() || limitedAccess) return
        val gone = rows.keys.filter { it !in existingUris }
        if (gone.isNotEmpty()) forget(gone)
    }

    fun forget(uris: Collection<String>) {
        uris.forEach { rows.remove(it); infos.remove(it); dirty.remove(it) }
        db.runInTransaction { uris.toList().chunked(500).forEach { db.media().deleteChunk(it) } }
        bump()
    }

    fun clearScans() {
        synchronized(this) {
            rows.clear(); infos.clear(); dirty.clear()
            db.media().clear()
            db.history().clearScans()
        }
        bump()
    }

    private fun withMeta(old: MediaItemEntity?, m: MediaItem): MediaItemEntity {
        val meta = MediaItemEntity(
            uri = m.uri, mediaStoreId = m.id, displayName = m.name, mimeType = m.mime,
            mediaType = if (m.isVideo) 1 else 0, sizeBytes = m.size, width = m.width, height = m.height,
            dateTaken = m.dateTaken, dateModified = m.dateModified, durationMs = m.durationMs,
        )
        return old?.copy(
            mediaStoreId = meta.mediaStoreId, displayName = meta.displayName, mimeType = meta.mimeType,
            mediaType = meta.mediaType, sizeBytes = meta.sizeBytes, width = meta.width, height = meta.height,
            dateTaken = meta.dateTaken, dateModified = meta.dateModified, durationMs = meta.durationMs,
        ) ?: meta
    }

    private fun toInfo(e: MediaItemEntity): IndexInfo? =
        if (e.indexedAt == 0L) null
        else IndexInfo(LabelCodec.decode(e.labels), e.ocrText, e.indexedAt, e.perceptualHash, e.sharpness)

    companion object {
        @Volatile private var instance: Library? = null
        fun get(ctx: Context): Library =
            instance ?: synchronized(this) { instance ?: Library(ctx.applicationContext).also { instance = it } }
    }
}

/** Stores labels as text lines "label<TAB>confidence". */
object LabelCodec {
    fun encode(labels: List<Pair<String, Float>>): String =
        labels.joinToString("\n") { "${it.first.replace('\t', ' ').replace('\n', ' ')}\t${it.second}" }

    fun decode(s: String): List<Pair<String, Float>> =
        if (s.isBlank()) emptyList()
        else s.split('\n').mapNotNull { line ->
            val tab = line.lastIndexOf('\t')
            if (tab <= 0) null else line.substring(0, tab) to (line.substring(tab + 1).toFloatOrNull() ?: return@mapNotNull null)
        }
}
