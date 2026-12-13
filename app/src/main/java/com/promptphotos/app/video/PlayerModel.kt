/*
  FILE OVERVIEW
  Owns the Media3 ExoPlayer for the built-in video player. Kept in a view model so playback survives
  screen rotation; released when the player screen closes (or the Activity is destroyed). Handles the
  playlist (next / previous), resume positions (saved every few seconds, on pause, on leaving and on
  switching videos), playback speed, audio focus (pauses for calls and other apps), unplugged
  headphones, and playback errors (damaged or unsupported files).
*/
package com.promptphotos.app.video

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlayerModel(app: Application) : AndroidViewModel(app) {
    /** Saved positions. */
    private val store = VideoStore.get(app)
    /** Saves outlive the view model (the last save runs while it is being cleared). */
    private val saveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** The player, or null when no player screen is open. */
    var player: ExoPlayer? by mutableStateOf(null)
        private set
    /** Videos that next / previous move through. */
    var playlist by mutableStateOf<List<String>>(emptyList())
        private set
    /** Position of the current video in [playlist]. */
    var index by mutableIntStateOf(0)
        private set
    /** True while playing. */
    var isPlaying by mutableStateOf(false)
        private set
    /** True while loading data. */
    var buffering by mutableStateOf(false)
        private set
    /** Current position (ms), refreshed a few times a second. */
    var positionMs by mutableLongStateOf(0L)
        private set
    /** Length of the current video (ms, 0 until known). */
    var durationMs by mutableLongStateOf(0L)
        private set
    /** Playback speed (1 = normal). */
    var speed by mutableFloatStateOf(1f)
        private set
    /** A message when the video can't be played. */
    var error by mutableStateOf<String?>(null)
        private set

    /** The video being played. */
    val current: String? get() = playlist.getOrNull(index)

    private var ticker: Job? = null

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(playing: Boolean) {
            isPlaying = playing
            if (!playing) savePosition() // paused, interrupted (call, other app) or finished
        }

        override fun onPlaybackStateChanged(state: Int) {
            buffering = state == Player.STATE_BUFFERING
            player?.duration?.takeIf { it != C.TIME_UNSET && it > 0 }?.let { durationMs = it }
            if (state == Player.STATE_ENDED) {
                // Watched to the end: forget the position so it starts from the beginning next time.
                current?.let { uri -> saveScope.launch { store.savePosition(uri, durationMs, durationMs) } }
            }
        }

        override fun onPlayerError(e: PlaybackException) {
            error = "This video can't be played. The file may be damaged or in a format this phone doesn't support."
            isPlaying = false
        }
    }

    /** Opens [list] at [start] (does nothing if the same video is already open, e.g. after rotation). */
    fun open(list: List<String>, start: String) {
        val l = list.ifEmpty { listOf(start) }
        if (player != null && playlist == l && current == start) return
        val p = player ?: ExoPlayer.Builder(getApplication())
            .setSeekBackIncrementMs(SEEK_MS)
            .setSeekForwardIncrementMs(SEEK_MS)
            .setHandleAudioBecomingNoisy(true) // pause when headphones are unplugged
            .build().also { pl ->
                // Ask for audio focus: other apps, alarms and calls pause playback.
                pl.setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
                pl.addListener(listener)
                player = pl
            }
        playlist = l
        index = l.indexOf(start).coerceAtLeast(0)
        load(p)
        startTicker()
    }

    /** Loads the current video and resumes from its saved position. */
    private fun load(p: ExoPlayer) {
        val uri = current ?: return
        error = null
        positionMs = 0; durationMs = 0
        viewModelScope.launch {
            val resume = withContext(Dispatchers.IO) { store.resumePosition(uri) }
            p.setMediaItem(MediaItem.fromUri(uri))
            p.setPlaybackSpeed(speed)
            p.prepare()
            if (resume > 0) p.seekTo(resume)
            p.playWhenReady = true
        }
    }

    /** True if there is a next / previous video. */
    val hasNext: Boolean get() = index < playlist.size - 1
    val hasPrevious: Boolean get() = index > 0

    /** Next video in the playlist. */
    fun next() { val p = player ?: return; if (!hasNext) return; savePosition(); index++; load(p) }

    /** Previous video in the playlist. */
    fun previous() { val p = player ?: return; if (!hasPrevious) return; savePosition(); index--; load(p) }

    /** Play or pause. */
    fun toggle() { val p = player ?: return; if (p.isPlaying) p.pause() else { if (p.playbackState == Player.STATE_ENDED) p.seekTo(0); p.play() } }

    /** Pauses (screen left, app in background). */
    fun pause() { player?.pause() }

    /** Jumps by [deltaMs] (negative = back). */
    fun seekBy(deltaMs: Long) {
        val p = player ?: return
        val d = if (durationMs > 0) durationMs else Long.MAX_VALUE
        p.seekTo((p.currentPosition + deltaMs).coerceIn(0, d))
        positionMs = p.currentPosition
    }

    /** Jumps to [ms]. */
    fun seekTo(ms: Long) { player?.seekTo(ms); positionMs = ms }

    /** Sets the playback speed. */
    fun setPlaybackSpeed(s: Float) { speed = s; player?.setPlaybackSpeed(s) }

    /** Saves where the current video is, in the background. */
    fun savePosition() {
        val p = player ?: return
        val uri = current ?: return
        val pos = p.currentPosition
        val dur = p.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: durationMs
        saveScope.launch { store.savePosition(uri, pos, dur) }
    }

    /** Refreshes the position a few times a second and saves it every few seconds. */
    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker = viewModelScope.launch {
            var n = 0
            while (isActive) {
                player?.let { p ->
                    positionMs = p.currentPosition
                    p.duration.takeIf { it != C.TIME_UNSET && it > 0 }?.let { durationMs = it }
                    if (++n % 20 == 0 && p.isPlaying) savePosition() // every ~5 s, in case the app is killed
                }
                delay(250)
            }
        }
    }

    /** Saves the position and frees the player (decoders, memory). Called when the player screen closes. */
    fun release() {
        savePosition()
        ticker?.cancel(); ticker = null
        player?.removeListener(listener)
        player?.release()
        player = null
        playlist = emptyList()
        isPlaying = false
    }

    /** The Activity is gone: release everything. */
    override fun onCleared() = release()

    companion object {
        /** Seek step for the back / forward buttons and double-taps. */
        const val SEEK_MS = 10_000L
        /** Speeds offered in the speed menu. */
        val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
    }
}
