package com.promptphotos.app

import com.promptphotos.app.work.ScanStep
import com.promptphotos.app.work.ScanTimer
import com.promptphotos.app.work.ScanTimingReport
import com.promptphotos.app.work.timed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Scan speed details: timing, slowest-first order and the stored text form. */
class ScanTimingTest {
    @Test
    fun timesAddUpPerStepSlowestFirst() {
        val t = ScanTimer()
        t.add(ScanStep.LABELS, 40_000_000)
        t.add(ScanStep.MODEL, 90_000_000)
        t.add(ScanStep.MODEL, 110_000_000)
        val totals = t.totals()
        assertEquals(ScanStep.MODEL, totals[0].first)
        assertEquals(200L, totals[0].second)
        assertEquals(2L, totals[0].third)
        assertEquals(ScanStep.LABELS, totals[1].first)
    }

    @Test
    fun timedRunsBlockWithOrWithoutTimer() {
        val none: ScanTimer? = null
        assertEquals(3, none.timed(ScanStep.THUMB) { 3 })
        val t = ScanTimer()
        assertEquals("x", t.timed(ScanStep.THUMB) { "x" })
        assertEquals(1L, t.totals().single().third)
    }

    @Test
    fun timeIsKeptWhenTheStepFails() {
        val t = ScanTimer()
        try { t.time(ScanStep.LARGE_TEXT) { error("read failed") } } catch (_: IllegalStateException) {}
        assertEquals(ScanStep.LARGE_TEXT, t.totals().single().first)
    }

    @Test
    fun reportRoundTripsAndDescribesSteps() {
        val r = ScanTimingReport(
            scanId = 7, analysed = 100, analyseMs = 30_000, totalMs = 45_000, workers = 4, cores = 8, visual = true,
            steps = listOf(Triple(ScanStep.MODEL, 9_000L, 100L), Triple(ScanStep.LABELS, 3_000L, 100L)),
        )
        val back = ScanTimingReport.decode(r.encode())
        assertEquals(r, back)
        assertEquals(300L, r.perItemMs)
        assertTrue(r.lines()[0].startsWith("Picture model · 90 ms each × 100 · 75%"))
    }

    @Test
    fun junkIsNotAReport() {
        assertNull(ScanTimingReport.decode("hello"))
        assertNull(ScanTimingReport.decode(""))
    }
}
