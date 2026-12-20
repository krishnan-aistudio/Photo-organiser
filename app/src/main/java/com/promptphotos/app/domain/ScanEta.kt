/*
  FILE OVERVIEW
  Estimates when the current scan step will finish, from how fast it has gone so far on this phone,
  and words the estimate for the scan card ("About 25 min left · done around 7:45 PM").
*/

package com.promptphotos.app.domain

import kotlin.math.roundToLong

/**
 * Time left in the current scan step. Speed depends on the phone and on the photos, so the estimate
 * is measured, not guessed: items done since the step was first seen, divided by the time taken.
 * Each stage starts its own measurement because stages run at very different speeds.
 */
class ScanEta {
    /** Stage being measured, or -1 before the first update. */
    private var stage = -1
    /** When the measurement of this stage started (ms). */
    private var startMs = 0L
    /** Items already done when the measurement started. */
    private var startDone = 0

    /**
     * Feeds one progress update and returns the estimated milliseconds left in this stage, or null
     * while there is too little to go on (the first [MIN_WAIT_MS], or fewer than [MIN_ITEMS] items).
     */
    fun update(stage: Int, done: Int, total: Int, nowMs: Long): Long? {
        // A new stage (or a counter that went backwards, e.g. a new scan) restarts the measurement.
        if (stage != this.stage || done < startDone) {
            this.stage = stage
            startMs = nowMs
            startDone = done
        }
        if (total <= 0) return null
        if (done >= total) return 0L
        /** Items done while measuring. */
        val items = done - startDone
        /** Time taken for them. */
        val elapsed = nowMs - startMs
        if (items < MIN_ITEMS || elapsed < MIN_WAIT_MS) return null
        return (elapsed.toDouble() / items * (total - done)).roundToLong()
    }

    /** Forgets the measurement (scan ended). */
    fun reset() {
        stage = -1
    }

    companion object {
        /** Time to watch a stage before giving an estimate. */
        const val MIN_WAIT_MS = 10_000L
        /** Items to watch before giving an estimate. */
        const val MIN_ITEMS = 5

        /** "Less than a minute left", "About 25 min left", "About 1 h 20 min left". */
        fun leftLabel(ms: Long): String {
            val min = ((ms + 30_000) / 60_000)
            return when {
                min < 1 -> "Less than a minute left"
                min < 60 -> "About $min min left"
                min % 60 == 0L -> "About ${min / 60} h left"
                else -> "About ${min / 60} h ${min % 60} min left"
            }
        }
    }
}
