package com.promptphotos.app

import com.promptphotos.app.security.LockMethod
import com.promptphotos.app.security.LockSecret
import com.promptphotos.app.ui.components.PatternGrid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The app's own lock pattern/password: hashing, rules, waits, and pattern drawing. */
class LockSecretTest {
    // Test: a hash matches only its own secret, and two hashes of one secret differ (fresh salt).
    @Test fun hashMatchesOnlyItsSecret() {
        val h = LockSecret.hash("1234")
        assertTrue(LockSecret.matches("1234", h))
        assertFalse(LockSecret.matches("1235", h))
        assertFalse(LockSecret.matches("", h))
        assertFalse(h.contains("1234"))
        assertNotEquals(h, LockSecret.hash("1234"))
        assertFalse(LockSecret.matches("1234", "garbage"))
        assertFalse(LockSecret.matches("1234", "a:b:c"))
        assertFalse(LockSecret.matches("1234", "!!:!!"))
    }

    // Test: patterns need 4 different dots; passwords 4 characters.
    @Test fun rules() {
        assertNotNull(LockSecret.patternProblem(listOf(0, 1, 2)))
        assertNull(LockSecret.patternProblem(listOf(0, 1, 2, 5)))
        assertNotNull(LockSecret.patternProblem(listOf(0, 1, 1, 2)))
        assertNotNull(LockSecret.patternProblem(listOf(0, 1, 2, 9)))
        assertEquals("0-4-8-5", LockSecret.patternText(listOf(0, 4, 8, 5)))
        assertNotNull(LockSecret.passwordProblem("123"))
        assertNotNull(LockSecret.passwordProblem("    "))
        assertNull(LockSecret.passwordProblem("1234"))
    }

    // Test: 5 free tries, then 30 s, doubling, at most 15 minutes.
    @Test fun waits() {
        assertEquals(0L, LockSecret.waitAfter(4))
        assertEquals(30_000L, LockSecret.waitAfter(5))
        assertEquals(60_000L, LockSecret.waitAfter(6))
        assertEquals(LockSecret.MAX_WAIT_MS, LockSecret.waitAfter(50))
    }

    // Test: saved method ids map back; unknown ids fall back to fingerprint.
    @Test fun methods() {
        assertEquals(LockMethod.PATTERN, LockMethod.of(1))
        assertEquals(LockMethod.PASSWORD, LockMethod.of(2))
        assertEquals(LockMethod.FINGERPRINT, LockMethod.of(7))
    }

    // Test: passing straight over an unused dot picks it, as on Android's lock screen.
    @Test fun patternPassesOverDots() {
        assertEquals(1, PatternGrid.between(0, 2))
        assertEquals(4, PatternGrid.between(0, 8))
        assertEquals(4, PatternGrid.between(1, 7))
        assertNull(PatternGrid.between(0, 1))
        assertNull(PatternGrid.between(0, 5))
        assertEquals(listOf(0, 1, 2), PatternGrid.add(listOf(0), 2))
        assertEquals(listOf(1, 0, 2), PatternGrid.add(listOf(1, 0), 2))
        assertEquals(listOf(0), PatternGrid.add(listOf(0), 0))
    }
}
