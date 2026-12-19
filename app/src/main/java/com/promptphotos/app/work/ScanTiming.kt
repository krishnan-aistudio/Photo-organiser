/*
  FILE OVERVIEW
  Time spent in each step of the photo analysis (loading the picture, labels, picture model, text),
  added up by all scan workers, so the slowest step can be seen on the phone after a scan.
*/

package com.promptphotos.app.work

import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/** Adds up the time of each analysis step across the scan's workers. Thread-safe. */
class ScanTiming {
    /** Steps that are timed, in the order they are shown. */
    enum class Step(val label: String) { LOAD("loading"), LABELS("labels"), MODEL("picture model"), TEXT("text"), PACKS("language packs") }

    private val nanos = Step.entries.associateWith { AtomicLong() }
    /** Photos this scan looked at (any step). */
    val photos = AtomicInteger()

    /** Runs [block] and adds its time to [step]. */
    inline fun <T> time(step: Step, block: () -> T): T {
        val start = System.nanoTime()
        try { return block() } finally { add(step, System.nanoTime() - start) }
    }

    /** Adds [ns] nanoseconds to [step]. */
    fun add(step: Step, ns: Long) { nanos.getValue(step).addAndGet(ns) }

    /** Milliseconds per photo for each step that ran. */
    fun perPhotoMs(): Map<Step, Long> {
        val n = photos.get().coerceAtLeast(1)
        return Step.entries.mapNotNull { s -> nanos.getValue(s).get().takeIf { it > 0 }?.let { s to it / 1_000_000 / n } }.toMap()
    }

    /** One line for the scan card, e.g. "15000 photos in 45 min · per photo: loading 20 ms, labels 80 ms". */
    fun summary(elapsedMs: Long, workers: Int): String {
        val n = photos.get()
        val per = perPhotoMs().entries.joinToString(", ") { "${it.key.label} ${it.value} ms" }
        return "$n photos in ${duration(elapsedMs)} · $workers at a time" + if (per.isEmpty()) "" else " · each: $per"
    }

    companion object {
        /** "45 min", "1 h 5 min" or "40 s". */
        fun duration(ms: Long): String {
            val s = ms / 1000
            return when {
                s < 60 -> "$s s"
                s < 3600 -> "${s / 60} min"
                else -> "${s / 3600} h ${s % 3600 / 60} min"
            }
        }
    }
}
