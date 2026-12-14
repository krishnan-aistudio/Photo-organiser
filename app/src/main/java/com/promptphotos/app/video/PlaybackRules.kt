/*
  FILE OVERVIEW
  Pure rules for remembering and resuming where a video was left off (used by PlayerModel and
  VideoStore). Kept free of Android code so it is unit-tested on the JVM.
*/
package com.promptphotos.app.video

/** When to remember and resume a playback position. Pure, so it is unit-tested. */
object PlaybackRules {
    /** Positions in the first few seconds are not worth resuming. */
    const val MIN_MS = 5_000L
    /** Within this much of the end counts as watched. */
    const val END_MARGIN_MS = 5_000L
    /** Resume this much before the saved point, so the viewer gets context back. */
    const val REWIND_MS = 2_000L

    /** True if a position is worth saving (not at the very start, not at the end). */
    fun shouldRemember(positionMs: Long, durationMs: Long): Boolean =
        positionMs >= MIN_MS && (durationMs <= 0 || positionMs < durationMs - END_MARGIN_MS)

    /** The position to start from for a saved position (0 = from the beginning). */
    fun resumeFrom(positionMs: Long, durationMs: Long): Long =
        if (shouldRemember(positionMs, durationMs)) (positionMs - REWIND_MS).coerceAtLeast(0) else 0L
}
