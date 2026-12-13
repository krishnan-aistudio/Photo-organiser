/*
  FILE OVERVIEW
  Shared store of video metadata (video_info) and playback positions (video_playback), with a small
  in-memory copy of the metadata so the gallery, review centre and player are instant. Used by the
  background VideoWorker and the screens; one instance per process.
*/
package com.promptphotos.app.video

import android.content.Context
import com.promptphotos.app.data.db.AppDatabase
import com.promptphotos.app.video.data.VideoInfoEntity
import com.promptphotos.app.video.data.VideoPlaybackEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap

class VideoStore private constructor(ctx: Context) {
    /** Video queries. */
    private val dao = AppDatabase.get(ctx.applicationContext).videos()
    /** Saved rows by URI. */
    private val rows = ConcurrentHashMap<String, VideoInfoEntity>()
    /** Facts by URI, built from the rows. */
    private val facts = ConcurrentHashMap<String, VideoFacts>()
    private val _version = MutableStateFlow(0)
    @Volatile private var loaded = false

    /** Changes whenever the metadata changes, so screens refresh. */
    val version: StateFlow<Int> = _version.asStateFlow()

    /** Loads the table once. Call from a background thread. */
    fun ensureLoaded() {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            dao.infos().forEach { rows[it.mediaUri] = it; facts[it.mediaUri] = it.toFacts() }
            loaded = true
        }
        _version.update { it + 1 }
    }

    /** Saved row of one video. */
    fun row(uri: String): VideoInfoEntity? = rows[uri]
    /** Facts of one video, if analysed. */
    fun facts(uri: String): VideoFacts? = facts[uri]
    /** A snapshot of all facts (for the review centre). */
    fun allFacts(): Map<String, VideoFacts> = HashMap(facts)
    /** Every video with saved metadata. */
    fun knownUris(): Set<String> = HashSet(rows.keys)

    /** Saves analysed videos. */
    fun put(list: List<VideoInfoEntity>) {
        if (list.isEmpty()) return
        dao.putInfos(list)
        list.forEach { rows[it.mediaUri] = it; facts[it.mediaUri] = it.toFacts() }
        _version.update { it + 1 }
    }

    /** Forgets videos that no longer exist (metadata and playback positions). */
    fun forget(uris: Collection<String>) {
        if (uris.isEmpty()) return
        uris.toList().chunked(500).forEach { dao.deleteInfos(it); dao.deletePlaybacks(it) }
        uris.forEach { rows.remove(it); facts.remove(it) }
        _version.update { it + 1 }
    }

    /** Privacy: forget all video metadata (it is rebuilt by the next run). */
    fun clear() {
        dao.clearInfos()
        rows.clear(); facts.clear()
        _version.update { it + 1 }
    }

    // ---------------------------------------------------------------- playback positions

    /** Where to resume [uri], or 0 to start from the beginning. Call from a background thread. */
    fun resumePosition(uri: String): Long = dao.playback(uri)?.let { PlaybackRules.resumeFrom(it.positionMs, it.durationMs) } ?: 0L

    /** Saves (or clears, when watched to the end or barely started) the position of [uri]. */
    fun savePosition(uri: String, positionMs: Long, durationMs: Long) {
        if (PlaybackRules.shouldRemember(positionMs, durationMs)) {
            dao.putPlayback(VideoPlaybackEntity(uri, positionMs, durationMs, System.currentTimeMillis()))
        } else dao.deletePlayback(uri)
    }

    companion object {
        @Volatile private var instance: VideoStore? = null

        /** The one shared store. */
        fun get(ctx: Context): VideoStore = instance ?: synchronized(this) { instance ?: VideoStore(ctx.applicationContext).also { instance = it } }

        /** Database row -> facts. */
        fun VideoInfoEntity.toFacts() = VideoFacts(
            durationMs, width, height, bitrate, frameRate, hasAudio,
            frameHashes.split(',').mapNotNull { it.trim().takeIf { s -> s.isNotEmpty() }?.toULongOrNull(16)?.toLong() },
            readable, encoder,
        )
    }
}
