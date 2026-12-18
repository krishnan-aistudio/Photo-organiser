/*
  FILE OVERVIEW
  Full-screen photo viewer shared by the photo screen, Clean up and Compare.
*/

package com.promptphotos.app.ui.components

import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest

/**
 * The photo on a black screen. Pinch or double-tap to zoom, drag to move when zoomed.
 * Leave with the close button, the back gesture, or a swipe down.
 */
@OptIn(ExperimentalFoundationApi::class) // transformable(canPan = …)
@Composable
fun FullscreenPhoto(uri: Uri, name: String, onClose: () -> Unit) {
    val ctx = LocalContext.current
    /** Zoom, 1 (fit) to 5. */
    var scale by remember { mutableFloatStateOf(1f) }
    /** Pan while zoomed. */
    var offset by remember { mutableStateOf(Offset.Zero) }
    /** How far the photo has been swiped down (only when not zoomed). */
    var dragY by remember { mutableFloatStateOf(0f) }
    /** A swipe down further than this closes the viewer. */
    val dismissPx = with(LocalDensity.current) { 120.dp.toPx() }
    // Pinch zoom; panning only while zoomed in, and back to centre at 1x.
    val zoom = rememberTransformableState { z, pan, _ ->
        scale = (scale * z).coerceIn(1f, 5f)
        offset = if (scale > 1f) offset + pan else Offset.Zero
    }
    val swipe = rememberDraggableState { dragY = (dragY + it).coerceAtLeast(0f) }
    Dialog(
        onDismissRequest = onClose,
        // Edge to edge: the dialog covers the whole screen, under the status bar.
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // Fades as it is swiped down.
        val fade = (1f - dragY / (dismissPx * 3)).coerceIn(0.3f, 1f)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = fade)).testTag("fullscreenPhoto")) {
            AsyncImage(
                // Decoded at up to 4096 px, sharp enough to zoom in.
                model = ImageRequest.Builder(ctx).data(uri).size(4096).build(),
                contentDescription = "$name, full screen",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
                    .pointerInput(Unit) {
                        // Double-tap: zoom to 2.5x, or back to fit if already zoomed.
                        detectTapGestures(onDoubleTap = { if (scale > 1f) { scale = 1f; offset = Offset.Zero } else scale = 2.5f })
                    }
                    .transformable(zoom, canPan = { scale > 1f })
                    .draggable(
                        swipe, Orientation.Vertical, enabled = scale == 1f,
                        // Far enough: close; otherwise spring back.
                        onDragStopped = { if (dragY > dismissPx) onClose() else dragY = 0f },
                    )
                    .graphicsLayer {
                        scaleX = scale; scaleY = scale
                        translationX = offset.x; translationY = offset.y + dragY
                    },
            )
            IconButton(
                onClick = onClose,
                modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(8.dp)
                    .background(Color.Black.copy(alpha = 0.45f), CircleShape).testTag("fullscreenClose"),
            ) { Icon(Icons.Filled.Close, contentDescription = "Close full screen", tint = Color.White) }
        }
    }
}
