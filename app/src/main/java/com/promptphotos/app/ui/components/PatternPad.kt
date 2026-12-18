/*
  FILE OVERVIEW
  A 3 x 3 dot grid the user draws a pattern on (to set or enter the app's own lock pattern).
  Dots are numbered 0..8 row by row. Passing straight over an unused dot picks it too, as on
  Android's own lock screen. The drawn dots are handed over when the finger lifts.
*/

package com.promptphotos.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/** Pattern helpers that don't need the screen (unit-tested). */
object PatternGrid {
    /** The dot passed over when going straight from [a] to [b] (e.g. 0 to 2 passes 1), or null. */
    fun between(a: Int, b: Int): Int? {
        val (ar, ac) = a / 3 to a % 3
        val (br, bc) = b / 3 to b % 3
        if ((ar + br) % 2 != 0 || (ac + bc) % 2 != 0) return null
        val mid = (ar + br) / 2 * 3 + (ac + bc) / 2
        return if (mid == a || mid == b) null else mid
    }

    /** [dots] with [next] added, plus any unused dot passed over on the way. */
    fun add(dots: List<Int>, next: Int): List<Int> {
        if (next in dots) return dots
        val mid = dots.lastOrNull()?.let { between(it, next) }
        return if (mid != null && mid !in dots) dots + mid + next else dots + next
    }
}

/** Draw a pattern. [onDone] gets the dots when the finger lifts. */
@Composable
fun PatternPad(onDone: (List<Int>) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val dots = remember { mutableStateListOf<Int>() }
    var finger by remember { mutableStateOf<Offset?>(null) }
    val dotColor = MaterialTheme.colorScheme.onSurfaceVariant
    val onColor = MaterialTheme.colorScheme.primary

    Canvas(
        modifier.widthIn(max = 300.dp).aspectRatio(1f).testTag("patternPad")
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val cell = size.width / 3f
                fun hit(p: Offset): Int? {
                    val c = (p.x / cell).toInt(); val r = (p.y / cell).toInt()
                    if (c !in 0..2 || r !in 0..2) return null
                    val centre = Offset((c + 0.5f) * cell, (r + 0.5f) * cell)
                    return if ((p - centre).getDistance() <= cell * 0.32f) r * 3 + c else null
                }
                fun take(p: Offset) {
                    val d = hit(p) ?: return
                    val next = PatternGrid.add(dots.toList(), d)
                    if (next.size != dots.size) { dots.clear(); dots.addAll(next) }
                }
                detectDragGestures(
                    onDragStart = { p -> dots.clear(); finger = p; take(p) },
                    onDrag = { change, _ -> finger = change.position; take(change.position) },
                    onDragEnd = { finger = null; val done = dots.toList(); dots.clear(); if (done.isNotEmpty()) onDone(done) },
                    onDragCancel = { finger = null; dots.clear() },
                )
            },
    ) {
        val cell = size.width / 3f
        fun centre(d: Int) = Offset((d % 3 + 0.5f) * cell, (d / 3 + 0.5f) * cell)
        val line = cell * 0.08f
        dots.zipWithNext().forEach { (a, b) -> drawLine(onColor, centre(a), centre(b), line, StrokeCap.Round) }
        val f = finger
        if (f != null && dots.isNotEmpty()) drawLine(onColor.copy(alpha = 0.5f), centre(dots.last()), f, line, StrokeCap.Round)
        for (d in 0..8) {
            val on = d in dots
            drawCircle(if (on) onColor else dotColor, radius = if (on) cell * 0.11f else cell * 0.07f, center = centre(d))
        }
    }
}
