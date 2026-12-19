/*
  FILE OVERVIEW
  The built-in video player screen (Media3 ExoPlayer via PlayerModel). Play/pause, seek back/forward
  10 s (buttons or double-tap), a seek bar, next/previous in the list it was opened from (buttons or a swipe left/right), playback
  speed, a volume control and volume gestures (drag on the right half), brightness gestures (drag on
  the left half), fullscreen (hides system bars), landscape/portrait switching, resume from the last
  position, and a details sheet with the video's metadata. Pauses when the app goes to the
  background, and releases the player when the screen closes (but not on rotation).
*/
package com.promptphotos.app.ui.screens

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.text.format.Formatter
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.promptphotos.app.ui.components.swipeToNeighbour
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.domain.formatDuration
import com.promptphotos.app.ui.findActivity
import com.promptphotos.app.video.PlayerModel
import com.promptphotos.app.video.VideoStore
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

/** Plays [uri]; next/previous move through [playlist] (the list it was opened from). */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun VideoPlayerScreen(vm: AppViewModel, uri: String, playlist: List<String>) {
    /** The shared player (survives rotation). */
    val pm: PlayerModel = viewModel()
    val ctx = LocalContext.current
    val activity = ctx.findActivity()
    val view = LocalView.current
    val audio = remember { ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    /** Controls visible? They hide after a few seconds of playback. */
    var controls by remember { mutableStateOf(true) }
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    var speedMenu by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }
    var showVolume by remember { mutableStateOf(false) }
    /** Gesture feedback ("Volume 60%" / "Brightness 40%") and when it was last changed. */
    var gestureText by remember { mutableStateOf<String?>(null) }
    var gestureAt by remember { mutableStateOf(0L) }
    /** Current window brightness (0..1) for the gesture; starts from the system level. */
    var brightness by remember { mutableFloatStateOf(activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0 } ?: 0.5f) }
    val maxVol = remember { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var volume by remember { mutableFloatStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol) }

    LaunchedEffect(uri, playlist) { pm.open(playlist, uri) }

    // Pause when the app goes to the background; keep paused when it comes back.
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) pm.pause() }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    // Leaving the screen: release the player and restore the window. Rotating: keep everything.
    DisposableEffect(Unit) {
        onDispose {
            if (activity?.isChangingConfigurations != true) {
                pm.release()
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                activity?.window?.let { w ->
                    w.attributes = w.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
                    WindowCompat.getInsetsController(w, view).show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }
    }

    // Fullscreen hides the status and navigation bars (swipe from an edge shows them briefly).
    LaunchedEffect(fullscreen) {
        activity?.window?.let { w ->
            val c = WindowCompat.getInsetsController(w, view)
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (fullscreen) c.hide(WindowInsetsCompat.Type.systemBars()) else c.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // Auto-hide the controls while playing.
    LaunchedEffect(controls, pm.isPlaying) {
        if (controls && pm.isPlaying) { delay(3500); controls = false }
    }
    // Hide the gesture feedback a moment after the last change.
    LaunchedEffect(gestureAt) { if (gestureText != null) { delay(900); gestureText = null } }

    val current = pm.current
    val photo = current?.let { vm.photoByUri(it) }

    // After the playing video is deleted (from this screen or elsewhere): play the next one in the
    // list, or close the player when nothing is left. Only reacts to files known to be gone.
    LaunchedEffect(vm.media, current) {
        val now = current ?: return@LaunchedEffect
        val byUri = vm.mediaByUri()
        if (vm.media.isNotEmpty() && now !in byUri) {
            val left = pm.playlist.filter { it in byUri }
            val next = pm.playlist.drop(pm.index + 1).firstOrNull { it in byUri } ?: left.lastOrNull()
            if (next != null) pm.open(left, next) else vm.pop()
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black).testTag("videoPlayer")) {
        // The video surface (ExoPlayer's PlayerView without its own controls).
        AndroidView(
            factory = { c -> PlayerView(c).apply { useController = false; keepScreenOn = true; resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT } },
            update = { it.player = pm.player },
            modifier = Modifier.fillMaxSize(),
        )

        // Gestures: tap = show/hide controls; double-tap left/right = back/forward 10 s;
        // vertical drag on the left = brightness, on the right = volume; swipe left/right = next/previous video.
        Box(
            Modifier.fillMaxSize()
                .swipeToNeighbour(pm.hasPrevious, pm.hasNext, onPrevious = { pm.previous() }, onNext = { pm.next() })
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { controls = !controls },
                        onDoubleTap = { o -> if (o.x < size.width / 2) pm.seekBy(-PlayerModel.SEEK_MS) else pm.seekBy(PlayerModel.SEEK_MS) },
                    )
                }
                .pointerInput(Unit) {
                    var left = true
                    detectVerticalDragGestures(
                        onDragStart = { o -> left = o.x < size.width / 2 },
                        onVerticalDrag = { _, dy ->
                            val delta = -dy / (size.height * 0.8f)
                            if (left) {
                                brightness = (brightness + delta).coerceIn(0.01f, 1f)
                                activity?.window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = brightness } }
                                gestureText = "Brightness ${(brightness * 100).roundToInt()}%"
                            } else {
                                volume = (volume + delta).coerceIn(0f, 1f)
                                audio.setStreamVolume(AudioManager.STREAM_MUSIC, (volume * maxVol).roundToInt(), 0)
                                gestureText = "Volume ${(volume * 100).roundToInt()}%"
                            }
                            gestureAt = System.currentTimeMillis()
                        },
                    )
                }
                .testTag("playerGestures"),
        )

        if (pm.buffering && pm.error == null) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)

        gestureText?.let {
            Row(
                Modifier.align(Alignment.Center).background(Color(0xAA000000), RoundedCornerShape(12.dp)).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (it.startsWith("Volume")) Icons.AutoMirrored.Filled.VolumeUp else Icons.Filled.BrightnessMedium, null, tint = Color.White)
                Text(it, color = Color.White, modifier = Modifier.padding(start = 8.dp))
            }
        }

        pm.error?.let { msg ->
            Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(msg, color = Color.White, fontSize = 15.sp, modifier = Modifier.testTag("playerError"))
                Row {
                    if (pm.hasNext) TextButton(onClick = { pm.next() }) { Text("Next video") }
                    TextButton(onClick = { vm.pop() }) { Text("Close") }
                }
            }
        }

        if (controls || pm.error != null) {
            // ---- top bar: back, title, details, speed, rotate, fullscreen
            Row(
                Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Color(0x88000000)).safeDrawingPadding().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { vm.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
                Text(
                    photo?.media?.name ?: "Video", color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { showInfo = true }, modifier = Modifier.testTag("playerInfo")) { Icon(Icons.Filled.Info, "Video details", tint = Color.White) }
                IconButton(onClick = { current?.let { pm.pause(); vm.askDelete(listOf(it)) } }, enabled = current != null, modifier = Modifier.testTag("playerDelete")) {
                    Icon(Icons.Filled.Delete, "Delete video", tint = Color.White)
                }
                Box {
                    IconButton(onClick = { speedMenu = true }, modifier = Modifier.testTag("playerSpeed")) { Icon(Icons.Filled.Speed, "Playback speed", tint = Color.White) }
                    DropdownMenu(expanded = speedMenu, onDismissRequest = { speedMenu = false }) {
                        PlayerModel.SPEEDS.forEach { s ->
                            DropdownMenuItem(text = { Text("${s}x" + if (s == pm.speed) "  ✓" else "") }, onClick = { pm.setPlaybackSpeed(s); speedMenu = false })
                        }
                    }
                }
                IconButton(onClick = {
                    activity?.let { a ->
                        a.requestedOrientation = if (a.isLandscape()) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    }
                }, modifier = Modifier.testTag("playerRotate")) { Icon(Icons.Filled.ScreenRotation, "Switch landscape / portrait", tint = Color.White) }
                IconButton(onClick = { fullscreen = !fullscreen }, modifier = Modifier.testTag("playerFullscreen")) {
                    Icon(if (fullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen, if (fullscreen) "Exit fullscreen" else "Fullscreen", tint = Color.White)
                }
            }

            // ---- centre: previous, back 10 s, play/pause, forward 10 s, next
            if (pm.error == null) Row(
                Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { pm.previous() }, enabled = pm.hasPrevious) { Icon(Icons.Filled.SkipPrevious, "Previous video", tint = if (pm.hasPrevious) Color.White else Color.Gray) }
                IconButton(onClick = { pm.seekBy(-PlayerModel.SEEK_MS) }) { Icon(Icons.Filled.Replay10, "Back 10 seconds", tint = Color.White) }
                IconButton(onClick = { pm.toggle(); controls = true }, modifier = Modifier.size(64.dp).background(Color(0x66000000), RoundedCornerShape(32.dp)).testTag("playPause")) {
                    Icon(if (pm.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (pm.isPlaying) "Pause" else "Play", tint = Color.White, modifier = Modifier.size(40.dp))
                }
                IconButton(onClick = { pm.seekBy(PlayerModel.SEEK_MS) }) { Icon(Icons.Filled.Forward10, "Forward 10 seconds", tint = Color.White) }
                IconButton(onClick = { pm.next() }, enabled = pm.hasNext) { Icon(Icons.Filled.SkipNext, "Next video", tint = if (pm.hasNext) Color.White else Color.Gray) }
            }

            // ---- bottom: time, seek bar, length, volume
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0x88000000)).safeDrawingPadding().padding(horizontal = 12.dp, vertical = 4.dp)) {
                if (showVolume) Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Slider(
                        value = volume, onValueChange = { v -> volume = v; audio.setStreamVolume(AudioManager.STREAM_MUSIC, (v * maxVol).roundToInt(), 0) },
                        modifier = Modifier.weight(1f).padding(start = 8.dp).testTag("volumeSlider"),
                        colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(formatDuration(pm.positionMs), color = Color.White, fontSize = 12.sp)
                    Slider(
                        value = if (pm.durationMs > 0) (pm.positionMs.toFloat() / pm.durationMs).coerceIn(0f, 1f) else 0f,
                        onValueChange = { f -> if (pm.durationMs > 0) pm.seekTo((f * pm.durationMs).toLong()); controls = true },
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp).testTag("seekBar"),
                        colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White),
                    )
                    Text(formatDuration(pm.durationMs), color = Color.White, fontSize = 12.sp)
                    IconButton(onClick = { showVolume = !showVolume }, modifier = Modifier.testTag("playerVolume")) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, "Volume", tint = Color.White)
                    }
                }
                if (pm.playlist.size > 1) Text("${pm.index + 1} of ${pm.playlist.size}", color = Color.LightGray, fontSize = 11.sp)
            }
        }
    }

    if (showInfo && current != null) VideoDetailsDialog(ctx, vm, current) { showInfo = false }
}

/** True if the Activity is currently laid out in landscape. */
private fun Activity.isLandscape(): Boolean = resources.displayMetrics.widthPixels > resources.displayMetrics.heightPixels

/** The video's metadata: name, folder, size, length, resolution, frame rate, bit rate, audio, type, dates. */
@Composable
private fun VideoDetailsDialog(ctx: Context, vm: AppViewModel, uri: String, onDismiss: () -> Unit) {
    val p = vm.photoByUri(uri)
    val f = remember(uri) { VideoStore.get(ctx).facts(uri) }
    val df = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Video details") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                fun line(k: String, v: String?) = v?.takeIf { it.isNotBlank() }?.let { k to it }
                listOfNotNull(
                    line("Name", p?.media?.name),
                    line("Folder", p?.media?.folderLabel),
                    line("Size", p?.media?.size?.let { Formatter.formatFileSize(ctx, it) }),
                    line("Length", formatDuration(f?.durationMs?.takeIf { it > 0 } ?: p?.media?.durationMs ?: 0)),
                    line("Resolution", (f?.width ?: p?.media?.width)?.takeIf { it > 0 }?.let { w -> "$w × ${f?.height ?: p?.media?.height}" }),
                    line("Frame rate", f?.frameRate?.takeIf { it > 0 }?.let { "%.1f fps".format(it) }),
                    line("Bit rate", f?.bitrate?.takeIf { it > 0 }?.let { "%.1f Mbit/s".format(it / 1_000_000.0) }),
                    line("Audio", f?.let { if (it.hasAudio) "Yes" else "No" }),
                    line("Type", p?.media?.mime),
                    line("Taken", p?.media?.dateTaken?.takeIf { it > 0 }?.let { df.format(Date(it)) }),
                    line("Added", p?.media?.dateAdded?.takeIf { it > 0 }?.let { df.format(Date(it)) }),
                    line("Readable", f?.let { if (it.readable) "Yes" else "No: the file may be damaged or unsupported" }),
                ).forEach { (k, v) ->
                    Row { Text("$k: ", fontWeight = FontWeight.SemiBold, fontSize = 14.sp); Text(v, fontSize = 14.sp) }
                }
                if (f == null) Text("More details appear once videos are analysed.", fontSize = 12.sp)
                Spacer(Modifier.height(4.dp).width(1.dp))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
