/*
  FILE OVERVIEW
  "Select text" in the full-screen photo viewer: finds the words on the photo, marks them, and lets the
  user hold a word and drag (or move the two handles) to select more, then copy or share the selection.
  The words are kept only while the photo is open.
*/

package com.promptphotos.app.ui.components

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.promptphotos.app.domain.PhotoText
import com.promptphotos.app.domain.TextWord
import com.promptphotos.app.security.IdText
import com.promptphotos.app.security.IdUnlock
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlin.math.max
import kotlin.math.min

/** What "Select text" is doing on the photo that is showing. */
@Stable
class SelectTextState {
    /** True while the words are being looked for. */
    var finding by mutableStateOf(false)
        private set
    /** True while words can be selected. */
    var active by mutableStateOf(false)
        private set
    /** Shown for a moment when there is nothing to select. */
    var note by mutableStateOf<String?>(null)
    /** The words of this photo, once found. */
    var text by mutableStateOf<PhotoText?>(null)
        private set
    /** Where the selection was started, and the end that follows the finger (positions in [PhotoText.words]). */
    private var anchor by mutableStateOf(0)
    private var focus by mutableStateOf<Int?>(null)

    /** The selected words, or null. */
    val range: IntRange? get() = focus?.let { min(anchor, it)..max(anchor, it) }
    /** The selected text, or "". */
    val selected: String get() = range?.let { text?.textOf(it) }.orEmpty()

    /** The button was tapped: use the words already found, or look for them. */
    fun start() { note = null; if (text != null) active = true else finding = true }

    /** The search ended: null means the photo couldn't be read. */
    fun found(result: PhotoText?) {
        finding = false
        when {
            result == null -> note = "Couldn't read this photo"
            result.words.isEmpty() -> note = "No text found"
            else -> { text = result; active = true }
        }
    }

    /** Selects from word [from] to word [to]; [to] is the end that moves. */
    fun select(from: Int, to: Int) { anchor = from; focus = to }
    fun moveTo(word: Int) { focus = word }
    fun clear() { focus = null }
    fun selectAll() { text?.let { select(0, it.words.lastIndex) } }

    /** Leaves selecting; the words stay known for this photo. */
    fun stop() { active = false; clear() }
    /** Another photo is showing. */
    fun reset() { stop(); finding = false; note = null; text = null }
}

/** Where a [text]'s photo sits when it is fitted into [size], as the photo itself is: the scale and the top left corner. */
private fun fit(text: PhotoText, size: Size): Pair<Float, Offset> {
    val k = min(size.width / text.width, size.height / text.height)
    return k to Offset((size.width - text.width * k) / 2, (size.height - text.height * k) / 2)
}

/** The bottom corner of the selection where a handle hangs: left of the first word, or right of the last. */
private fun handlePoint(text: PhotoText, range: IntRange, first: Boolean): Offset =
    if (first) text.words[range.first].quad.let { Offset(it[6], it[7]) } else text.words[range.last].quad.let { Offset(it[4], it[5]) }

/**
 * Hold a word and drag to select; tap a word to select just that one, or an empty spot to clear; drag a
 * handle to move that end. Touches are turned back from the zoomed ([scaleOf]) and moved ([offsetOf])
 * photo to the photo's own pixels.
 */
fun Modifier.selectTextGestures(state: SelectTextState, scaleOf: () -> Float, offsetOf: () -> Offset): Modifier = composed {
    val haptics = LocalHapticFeedback.current
    pointerInput(state, state.text) {
        val text = state.text ?: return@pointerInput
        val whole = Size(size.width.toFloat(), size.height.toFloat())
        val (k, corner) = fit(text, whole)
        fun toPhoto(p: Offset): Offset =
            ((p - whole.centre() - offsetOf()) / scaleOf() + whole.centre() - corner) / k
        /** A distance on the screen, in photo pixels. */
        fun reach(px: Float) = px / (k * scaleOf())
        /** Selects just the word at [p], or nothing if it is an empty spot. */
        fun tap(p: Offset) {
            val word = text.wordAt(p.x, p.y, reach(12.dp.toPx()))
            if (word != null) state.select(word, word) else state.clear()
        }
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val at = toPhoto(down.position)
            // A handle under the finger? The nearer one, if both are.
            val range = state.range
            val handle = range?.let { r ->
                listOf(true, false).map { first -> first to handlePoint(text, r, first) }
                    // The knob hangs below the corner it marks.
                    .map { (first, p) -> Triple(first, p, (p + Offset(0f, reach(HANDLE.toPx())) - at).getDistance()) }
                    .filter { it.third <= reach(24.dp.toPx()) }.minByOrNull { it.third }
            }
            if (handle != null) {
                down.consume()
                val (first, point) = handle
                // Aim at the middle of the line the handle belongs to, however low the finger holds it.
                val word = text.words[if (first) range.first else range.last]
                val aim = Offset(point.x, word.centreY) - at
                if (first) state.select(range.last, range.first) else state.select(range.first, range.last)
                var moved = false
                val lifted = drag(down.id) { c ->
                    c.consume()
                    if ((c.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                    val p = toPhoto(c.position) + aim
                    if (moved) text.wordAt(p.x, p.y)?.let(state::moveTo)
                }
                // Handles reach over the words beside them: a tap there still picks the word.
                if (lifted && !moved) tap(at)
                return@awaitEachGesture
            }
            val held = awaitLongPressOrCancellation(down.id)
            if (held != null) {
                val p = toPhoto(held.position)
                val word = text.wordAt(p.x, p.y, reach(24.dp.toPx())) ?: return@awaitEachGesture
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                state.select(word, word)
                drag(down.id) { c ->
                    if (c.positionChanged()) c.consume()
                    val q = toPhoto(c.position)
                    text.wordAt(q.x, q.y)?.let(state::moveTo)
                }
            } else {
                // Let go early without moving: a tap. (Moving or a second finger zooms and moves the photo.)
                val up = currentEvent.changes.singleOrNull { it.id == down.id } ?: return@awaitEachGesture
                if (!up.pressed && !up.isConsumed && (up.position - down.position).getDistance() < viewConfiguration.touchSlop) tap(at)
            }
        }
    }
}

private fun Size.centre() = Offset(width / 2, height / 2)

/** Radius of the handles' knobs. */
private val HANDLE = 9.dp
/** Selection colour: readable on light paper and dark screens. */
private val SelectBlue = Color(0xFF2F80FF)

/** The photo darkened except for its words, with the selection and its two handles. Drawn over the photo and zoomed with it. */
@Composable
fun SelectedTextOverlay(state: SelectTextState, scaleOf: () -> Float) {
    val text = state.text ?: return
    val words = remember(text) { Path().apply { text.linesIn(text.words.indices).forEach { addOutline(text.words[it.first], text.words[it.last]) } } }
    Canvas(
        Modifier.fillMaxSize().testTag("textOverlay")
            .semantics { contentDescription = state.selected.ifEmpty { "No text selected" } },
    ) {
        val (k, corner) = fit(text, size)
        translate(corner.x, corner.y) {
            scale(k, k, pivot = Offset.Zero) {
                clipPath(words, ClipOp.Difference) {
                    drawRect(Color.Black.copy(alpha = 0.4f), size = Size(text.width.toFloat(), text.height.toFloat()))
                }
                val range = state.range ?: return@scale
                val marked = Path().apply { text.linesIn(range).forEach { addOutline(text.words[it.first], text.words[it.last]) } }
                drawPath(marked, SelectBlue.copy(alpha = 0.4f))
                // The handles keep their size on the screen however far the photo is zoomed.
                val r = HANDLE.toPx() / (k * scaleOf())
                for (first in listOf(true, false)) {
                    val p = handlePoint(text, range, first)
                    val word = text.words[if (first) range.first else range.last].quad
                    val top = if (first) Offset(word[0], word[1]) else Offset(word[2], word[3])
                    drawLine(SelectBlue, top, p, strokeWidth = r / 4)
                    drawCircle(SelectBlue, r, p + Offset(0f, r))
                }
            }
        }
    }
}

/** Adds the outline that runs from the left edge of [first] to the right edge of [last]. */
private fun Path.addOutline(first: TextWord, last: TextWord) {
    // Right-to-left lines start at the right.
    val (l, r) = if (first.centreX <= last.centreX) first.quad to last.quad else last.quad to first.quad
    moveTo(l[0], l[1]); lineTo(r[2], r[3]); lineTo(r[4], r[5]); lineTo(l[6], l[7]); close()
}

/** The bar at the bottom of the viewer: the "Select text" button (starts only when [allowed]), then Copy, Select all, Share and Done. */
@Composable
fun SelectTextBar(
    state: SelectTextState, uri: String, readWords: suspend (String) -> PhotoText?, modifier: Modifier = Modifier,
    pro: Boolean = false, allowed: () -> Boolean = { true },
) {
    val ctx = LocalContext.current
    LaunchedEffect(state.finding, uri) {
        if (state.finding) {
            val words = readWords(uri)
            // Swiped to another photo meanwhile: these words aren't for the one showing.
            ensureActive()
            state.found(words)
        }
    }
    LaunchedEffect(state.note) { if (state.note != null) { delay(2500); state.note = null } }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        if (state.active && state.range == null) Text(
            "Hold a word, then drag", color = Color.White,
            modifier = Modifier.padding(bottom = 8.dp).background(Color(0xE6202124), RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 6.dp),
        )
        Surface(shape = RoundedCornerShape(28.dp), color = Color(0xE6202124), contentColor = Color.White) {
            if (state.active) Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp).testTag("selectTextBar"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val any = state.range != null
                BarButton("Copy", "textCopy", any) {
                    val text = state.selected
                    IdUnlock.copy(ctx, text, IdText.isSensitive(text))
                    Toast.makeText(ctx, "Text copied", Toast.LENGTH_SHORT).show()
                }
                BarButton("Select all", "textSelectAll") { state.selectAll() }
                BarButton("Share", "textShare", any) {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, state.selected)
                    ctx.startActivity(Intent.createChooser(send, "Share"))
                }
                BarButton("Done", "textDone") { state.stop() }
            } else TextButton(
                onClick = { if (allowed()) state.start() }, enabled = !state.finding, modifier = Modifier.testTag("selectText"),
                colors = ButtonDefaults.textButtonColors(contentColor = Color.White, disabledContentColor = Color.White),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
            ) {
                if (state.finding) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                else Icon(Icons.Filled.TextFields, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (state.finding) "Finding text…" else state.note ?: "Select text")
                if (pro) ProBadge(Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
private fun BarButton(label: String, tag: String, enabled: Boolean = true, onClick: () -> Unit) = TextButton(
    onClick = onClick, enabled = enabled, modifier = Modifier.testTag(tag),
    colors = ButtonDefaults.textButtonColors(contentColor = Color.White, disabledContentColor = Color.White.copy(alpha = 0.4f)),
    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
) { Text(label, maxLines = 1) }
