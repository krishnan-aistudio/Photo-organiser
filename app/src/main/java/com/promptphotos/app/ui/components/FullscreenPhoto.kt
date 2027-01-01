/*
  FILE OVERVIEW
  Full-screen photo viewer shared by the photo screen, Clean up and Compare. Swipe left/right moves
  through the list it was opened from. "Select text" (SelectText.kt) marks the words on the photo.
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.promptphotos.app.domain.PhotoText
import coil.request.ImageRequest

/**
 * The photo on a black screen. Swipe left or right for the next or previous photo of [uris] (the list it
 * was opened from). Pinch or double-tap to zoom, drag to move when zoomed. Leave with the close button,
 * the back gesture, or a swipe down. [onPage] tells which photo is showing after a swipe.
 * With [readWords] there is a "Select text" button: hold a word on the photo, drag to select more, and
 * copy or share it. Swiping between photos and swiping down are off meanwhile; Back or Done ends it.
 * [selectPro] shows the PRO badge on that button; [useSelect] gets each tap on it and runs it when allowed.
 */
@Composable
fun FullscreenPhoto(
    uris: List<String>,
    start: String,
    nameOf: (String) -> String,
    onPage: (String) -> Unit = {},
    readWords: (suspend (String) -> PhotoText?)? = null,
    selectPro: Boolean = false,
    useSelect: (() -> Unit) -> Unit = { it() },
    onClose: () -> Unit,
) {
    val list = remember(uris, start) { if (start in uris) uris else listOf(start) }
    val pager = rememberPagerState(initialPage = list.indexOf(start).coerceAtLeast(0)) { list.size }
    // Swiping between photos is off while the shown one is zoomed in (a drag moves the photo instead).
    var zoomed by remember { mutableStateOf(false) }
    var dragY by remember { mutableFloatStateOf(0f) }
    val select = remember { SelectTextState() }
    // Another photo: its text hasn't been looked for yet.
    LaunchedEffect(pager.currentPage) { select.reset() }
    LaunchedEffect(pager.settledPage) { list.getOrNull(pager.settledPage)?.let(onPage) }
    Dialog(
        onDismissRequest = { if (select.active) select.stop() else onClose() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val dismissPx = with(LocalDensity.current) { 120.dp.toPx() }
        // Fades as it is swiped down.
        val fade = (1f - dragY / (dismissPx * 3)).coerceIn(0.3f, 1f)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = fade)).testTag("fullscreenPhoto")) {
            HorizontalPager(
                pager,
                modifier = Modifier.fillMaxSize().testTag("fullscreenPager"),
                userScrollEnabled = !zoomed && !select.active,
                key = { list[it] },
                pageSpacing = 16.dp,
            ) { i ->
                ZoomablePhoto(
                    list[i], nameOf(list[i]),
                    current = i == pager.currentPage,
                    select = select.takeIf { i == pager.currentPage },
                    onZoomed = { if (i == pager.currentPage) zoomed = it },
                    onDragDown = { dragY = it },
                    onClose = onClose,
                )
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(8.dp)
                    .background(Color.Black.copy(alpha = 0.45f), CircleShape).testTag("fullscreenClose"),
            ) { Icon(Icons.Filled.Close, contentDescription = "Close full screen", tint = Color.White) }
            if (list.size > 1) Text(
                "${pager.currentPage + 1} of ${list.size}",
                color = Color.White, fontSize = 12.sp,
                modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(16.dp)
                    .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp).testTag("fullscreenPosition"),
            )
            if (readWords != null) SelectTextBar(
                select, list[pager.currentPage], readWords,
                pro = selectPro, use = useSelect,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 12.dp, vertical = 24.dp),
            )
        }
    }
}

/** One page of the viewer: the photo with its own zoom, which resets when another page is shown. */
@OptIn(ExperimentalFoundationApi::class) // transformable(canPan = …)
@Composable
private fun ZoomablePhoto(
    uriString: String,
    name: String,
    current: Boolean,
    select: SelectTextState?,
    onZoomed: (Boolean) -> Unit,
    onDragDown: (Float) -> Unit,
    onClose: () -> Unit,
) {
    val ctx = LocalContext.current
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var dragY by remember { mutableFloatStateOf(0f) }
    val dismissPx = with(LocalDensity.current) { 120.dp.toPx() }
    fun setScale(s: Float) { scale = s; if (s == 1f) offset = Offset.Zero; onZoomed(s > 1f) }
    // Swiped away to another photo: back to normal size.
    LaunchedEffect(current) { if (!current) { setScale(1f); dragY = 0f } }
    val zoom = rememberTransformableState { z, pan, _ ->
        setScale((scale * z).coerceIn(1f, 5f))
        if (scale > 1f) offset += pan
    }
    val swipe = rememberDraggableState { dragY = (dragY + it).coerceAtLeast(0f); onDragDown(dragY) }
    val selecting = select?.active == true
    Box(
        Modifier.fillMaxSize()
            .pointerInput(selecting) {
                // While selecting text a tap picks a word instead.
                if (!selecting) detectTapGestures(onDoubleTap = { setScale(if (scale > 1f) 1f else 2.5f) })
            }
            .transformable(zoom, canPan = { scale > 1f })
            .draggable(
                swipe, Orientation.Vertical, enabled = scale == 1f && !selecting,
                onDragStopped = { if (dragY > dismissPx) onClose() else { dragY = 0f; onDragDown(0f) } },
            )
            // Last, so a drag that selects text is taken before it can move the zoomed photo.
            .then(if (selecting && select != null) Modifier.selectTextGestures(select, scaleOf = { scale }, offsetOf = { offset }) else Modifier)
            .graphicsLayer {
                scaleX = scale; scaleY = scale
                translationX = offset.x; translationY = offset.y + dragY
            },
    ) {
        AsyncImage(
            model = ImageRequest.Builder(ctx).data(Uri.parse(uriString)).size(4096).build(),
            contentDescription = "$name, full screen",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
        if (selecting && select != null) SelectedTextOverlay(select, scaleOf = { scale })
    }
}
