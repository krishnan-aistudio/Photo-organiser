/*
  FILE OVERVIEW
  Scan speed details: how long each step of a scan took on this phone (thumbnail, labels, picture
  model, text reads, copy check, Smart Categories). Recorded on every scan, kept for the last few
  scans in a small private settings file, and shown under Insights → Scan history, so a slow scan
  can be traced to the step that is actually slow instead of guessed.
*/

package com.promptphotos.app.work

import android.content.Context
import java.util.concurrent.atomic.AtomicLongArray

/** The steps that are timed. Labels are what the Insights screen shows. */
enum class ScanStep(val label: String) {
    THUMB("Thumbnail"),
    LABELS("Labels"),
    MODEL("Picture model"),
    PIXELS("Fingerprint & sharpness"),
    QUICK_TEXT("Quick text check"),
    LARGE_PICTURE("Large picture for text"),
    LARGE_TEXT("Text read"),
    INDIAN_TEXT("Indian-language text"),
    COPIES("Copy check"),
    ORGANISE("Organise"),
    METADATA("Smart Categories: file details"),
    SMART("Smart Categories: sorting"),
}

/**
 * Adds up time per step. Thread-safe: the scan's 2 to 4 workers share one. Times from workers
 * running side by side add up, so the step totals can be larger than the scan's own time.
 */
class ScanTimer {
    private val nanos = AtomicLongArray(ScanStep.entries.size)
    private val counts = AtomicLongArray(ScanStep.entries.size)

    /** Adds one timed run of [step]. */
    fun add(step: ScanStep, ns: Long) {
        nanos.addAndGet(step.ordinal, ns)
        counts.incrementAndGet(step.ordinal)
    }

    /** Runs [block] and adds its time to [step], also when it throws. */
    inline fun <T> time(step: ScanStep, block: () -> T): T {
        val start = System.nanoTime()
        try {
            return block()
        } finally {
            add(step, System.nanoTime() - start)
        }
    }

    /** (step, total ms, times run) for every step that ran, slowest first. */
    fun totals(): List<Triple<ScanStep, Long, Long>> = ScanStep.entries
        .filter { counts[it.ordinal] > 0 }
        .map { Triple(it, nanos[it.ordinal] / 1_000_000, counts[it.ordinal]) }
        .sortedByDescending { it.second }
}

/** Runs [block], timing it under [step] when there is a timer. */
inline fun <T> ScanTimer?.timed(step: ScanStep, block: () -> T): T = if (this == null) block() else time(step, block)

/** One scan's speed details, as stored and shown. */
data class ScanTimingReport(
    /** Scan history row this belongs to. */
    val scanId: Long,
    /** Photos and videos handled in the analysis stage. */
    val analysed: Int,
    /** Wall-clock time of the analysis stage, in ms. */
    val analyseMs: Long,
    /** Wall-clock time of the whole scan, in ms. */
    val totalMs: Long,
    /** Photos analysed at the same time. */
    val workers: Int,
    /** CPU cores on the phone. */
    val cores: Int,
    /** True if "Better photo sorting" was on. */
    val visual: Boolean,
    /** (step, total ms, times run), slowest first. */
    val steps: List<Triple<ScanStep, Long, Long>>,
) {
    /** Average wall-clock time per analysed item, in ms (0 if nothing was analysed). */
    val perItemMs: Long get() = if (analysed > 0) analyseMs / analysed else 0

    /** One line per step for the screen: "Picture model · 92 ms each · 38% of step time". */
    fun lines(): List<String> {
        val sum = steps.sumOf { it.second }.coerceAtLeast(1)
        return steps.map { (step, ms, n) ->
            "${step.label} · ${if (n > 0) ms / n else 0} ms each × $n · ${ms * 100 / sum}%"
        }
    }

    /** Compact text form for storage: header fields, then step=ms:count pairs. */
    fun encode(): String = buildString {
        append("v1;$scanId;$analysed;$analyseMs;$totalMs;$workers;$cores;${if (visual) 1 else 0}")
        steps.forEach { (s, ms, n) -> append(";${s.name}=$ms:$n") }
    }

    /** Reading and keeping the last few reports. */
    companion object {
        /** Private settings file for the reports. */
        private const val FILE = "scan_timing"
        /** Reports kept (same as the scans shown in Insights). */
        private const val KEEP = 5

        /** Parses [encode]'s text; null if it isn't a report. */
        fun decode(s: String): ScanTimingReport? = try {
            val p = s.split(';')
            if (p[0] != "v1") null else ScanTimingReport(
                scanId = p[1].toLong(), analysed = p[2].toInt(), analyseMs = p[3].toLong(), totalMs = p[4].toLong(),
                workers = p[5].toInt(), cores = p[6].toInt(), visual = p[7] == "1",
                steps = p.drop(8).mapNotNull { part ->
                    val (name, rest) = part.split('=', limit = 2)
                    val (ms, n) = rest.split(':', limit = 2)
                    ScanStep.entries.firstOrNull { it.name == name }?.let { Triple(it, ms.toLong(), n.toLong()) }
                },
            )
        } catch (_: Exception) {
            null
        }

        /** Saves [r], keeping only the newest [KEEP] reports. */
        fun save(ctx: Context, r: ScanTimingReport) {
            val p = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            val e = p.edit().putString(r.scanId.toString(), r.encode())
            p.all.keys.mapNotNull { it.toLongOrNull() }.filter { it != r.scanId }
                .sortedDescending().drop(KEEP - 1).forEach { e.remove(it.toString()) }
            e.apply()
        }

        /** Adds Smart Categories steps to the report of the latest scan (they run right after it). */
        fun addToLatest(ctx: Context, timer: ScanTimer) {
            val extra = timer.totals()
            if (extra.isEmpty()) return
            val p = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            val id = p.all.keys.mapNotNull { it.toLongOrNull() }.maxOrNull() ?: return
            val old = p.getString(id.toString(), null)?.let(::decode) ?: return
            val kept = old.steps.filter { s -> extra.none { it.first == s.first } }
            save(ctx, old.copy(steps = (kept + extra).sortedByDescending { it.second }))
        }

        /** The report for one scan, if one was recorded. */
        fun load(ctx: Context, scanId: Long): ScanTimingReport? =
            ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(scanId.toString(), null)?.let(::decode)
    }
}
