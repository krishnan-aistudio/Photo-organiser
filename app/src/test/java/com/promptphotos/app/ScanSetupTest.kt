package com.promptphotos.app

import com.promptphotos.app.domain.IndicText
import com.promptphotos.app.domain.ScanSetup
import com.promptphotos.app.domain.VisualSort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The first-scan setup's list, sizes and wording. */
class ScanSetupTest {
    @Test
    fun offersSmartSortingFirstThenEveryLanguage() {
        assertEquals(ScanSetup.SMART_SORTING, ScanSetup.ITEMS.first().id)
        assertEquals("Smart sorting", ScanSetup.ITEMS.first().title)
        assertEquals(IndicText.PACKS.map { it.code }, ScanSetup.ITEMS.drop(1).map { it.id })
    }

    @Test
    fun totalsAndNamesFollowTheChoice() {
        val chosen = setOf("mal", ScanSetup.SMART_SORTING, "no-such-item")
        assertEquals(VisualSort.MODEL.bytes + IndicText.of("mal")!!.bytes, ScanSetup.bytes(chosen))
        assertEquals("Smart sorting, Malayalam", ScanSetup.names(chosen))
        assertTrue(ScanSetup.of(emptySet()).isEmpty())
    }

    @Test
    fun downloadProgressIsInMegabytes() {
        assertEquals("12.3 of 41.0 MB", ScanSetup.progressLabel(12_300, ScanSetup.kb(VisualSort.MODEL.bytes)))
    }
}
