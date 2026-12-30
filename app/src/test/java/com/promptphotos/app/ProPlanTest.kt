package com.promptphotos.app

import com.promptphotos.app.pro.ProPlan
import com.promptphotos.app.pro.ProState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProPlanTest {
    private val day = 24L * 60 * 60 * 1000
    private val start = 1_000_000_000_000L

    @Test fun freshTrialHasSevenDays() {
        val s = ProPlan.status(0L, paid = false, now = start)
        assertEquals(ProState.TRIAL, s.state); assertEquals(7, s.daysLeft); assertTrue(s.unlocked)
    }

    @Test fun trialCountsDown() {
        assertEquals(7, ProPlan.status(start, false, start + 1).daysLeft)
        assertEquals(6, ProPlan.status(start, false, start + day).daysLeft)
        assertEquals(1, ProPlan.status(start, false, start + 7 * day - 1).daysLeft)
    }

    @Test fun trialEndsAfterSevenDays() {
        val s = ProPlan.status(start, false, start + 7 * day)
        assertEquals(ProState.EXPIRED, s.state); assertFalse(s.unlocked)
        assertEquals(ProState.EXPIRED, ProPlan.status(ProPlan.expiredStart(start), false, start).state)
    }

    @Test fun paidIsAlwaysUnlocked() {
        val s = ProPlan.status(start, paid = true, now = start + 100 * day)
        assertEquals(ProState.PAID, s.state); assertTrue(s.unlocked)
    }

    @Test fun reinstallGoesOnWithTheEarlierTrial() {
        assertEquals(start, ProPlan.earlierStart(start + 9 * day, start))
        assertEquals("nothing kept", start, ProPlan.earlierStart(start, null))
        assertEquals("a later or broken date never extends it", start, ProPlan.earlierStart(start, start + day))
        assertEquals(start, ProPlan.earlierStart(start, 0L))
    }

    @Test fun clockSetBackStaysInTrial() {
        assertEquals(7, ProPlan.status(start, false, start - 5 * day).daysLeft)
    }
}
