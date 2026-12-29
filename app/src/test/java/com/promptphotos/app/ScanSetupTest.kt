package com.promptphotos.app

import com.promptphotos.app.domain.IndicText
import com.promptphotos.app.domain.ScanSetup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The first-scan setup's list, sizes and wording. */
class ScanSetupTest {
    @Test
    fun offersEveryLanguage() {
        assertEquals(IndicText.PACKS.map { it.code }, ScanSetup.ITEMS.map { it.id })
    }

    @Test
    fun totalsAndNamesFollowTheChoice() {
        val chosen = setOf("mal", "pan", "no-such-item")
        assertEquals(IndicText.of("mal")!!.bytes + IndicText.of("pan")!!.bytes, ScanSetup.bytes(chosen))
        assertEquals(setOf("Malayalam", "Punjabi"), ScanSetup.names(chosen).split(", ").toSet())
        assertTrue(ScanSetup.of(emptySet()).isEmpty())
    }

    @Test
    fun downloadProgressIsInMegabytes() {
        assertEquals("12.3 of 41.0 MB", ScanSetup.progressLabel(12_300, ScanSetup.kb(41_014_464)))
    }
}
