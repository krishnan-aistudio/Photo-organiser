/*
  FILE OVERVIEW
  Swipe left or right to move to the next or previous item of the list a photo or video was opened from.
*/

package com.promptphotos.app.ui.components

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/** Where [current] sits in [list], and its neighbours (null at either end, or when it isn't in the list). */
data class Neighbours(val previous: String?, val next: String?, val index: Int, val size: Int)

fun neighbours(list: List<String>, current: String): Neighbours {
    val i = list.indexOf(current)
    if (i < 0) return Neighbours(null, null, -1, list.size)
    return Neighbours(list.getOrNull(i - 1), list.getOrNull(i + 1), i, list.size)
}

/**
 * A horizontal swipe: right to left goes to the next item, left to right to the previous one.
 * A short quick flick counts as well as a long drag. [onDrag] reports how far the finger has moved
 * (0 when let go), so the content can follow it.
 */
@Composable
fun Modifier.swipeToNeighbour(
    hasPrevious: Boolean,
    hasNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onDrag: (Float) -> Unit = {},
): Modifier {
    val distance = with(LocalDensity.current) { 72.dp.toPx() }
    val flick = with(LocalDensity.current) { 600.dp.toPx() }
    var dx by remember { mutableFloatStateOf(0f) }
    val state = rememberDraggableState { d ->
        // Resist dragging towards an end with nothing there.
        val v = dx + d
        dx = when { v > 0 && !hasPrevious -> v.coerceAtMost(distance / 3); v < 0 && !hasNext -> v.coerceAtLeast(-distance / 3); else -> v }
        onDrag(dx)
    }
    return draggable(
        state, Orientation.Horizontal, enabled = hasPrevious || hasNext,
        onDragStarted = { dx = 0f },
        onDragStopped = { velocity ->
            when {
                hasNext && (dx < -distance || velocity < -flick) -> onNext()
                hasPrevious && (dx > distance || velocity > flick) -> onPrevious()
            }
            dx = 0f; onDrag(0f)
        },
    )
}
