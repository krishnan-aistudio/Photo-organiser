package com.promptphotos.app

import com.promptphotos.app.domain.ScanEta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Scan card time-left estimate. */
class ScanEtaTest {
    @Test
    fun noEstimateUntilEnoughIsSeen() {
        val e = ScanEta()
        assertNull(e.update(2, 0, 1000, 0))
        assertNull(e.update(2, 3, 1000, 20_000))
        assertNull(e.update(2, 50, 1000, 5_000))
    }

    @Test
    fun estimateFollowsMeasuredSpeed() {
        val e = ScanEta()
        e.update(2, 100, 1100, 0)
        // 100 items in 50 s = 0.5 s each; 900 left = 450 s.
        assertEquals(450_000L, e.update(2, 200, 1100, 50_000))
    }

    @Test
    fun newStageStartsAFreshMeasurement() {
        val e = ScanEta()
        e.update(2, 0, 100, 0)
        e.update(2, 50, 100, 100_000)
        assertNull(e.update(3, 0, 100, 100_000))
        assertEquals(10_000L, e.update(3, 50, 100, 110_000))
        assertEquals(0L, e.update(3, 100, 100, 111_000))
    }

    @Test
    fun labels() {
        assertEquals("Less than a minute left", ScanEta.leftLabel(20_000))
        assertEquals("About 25 min left", ScanEta.leftLabel(25 * 60_000L))
        assertEquals("About 2 h left", ScanEta.leftLabel(120 * 60_000L))
        assertEquals("About 1 h 20 min left", ScanEta.leftLabel(80 * 60_000L))
    }
}
