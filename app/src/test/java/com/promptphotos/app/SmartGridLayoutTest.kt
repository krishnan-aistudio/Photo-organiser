/*
  FILE OVERVIEW
  JVM unit test for the column rule of the compact Smart Categories grid.
*/
package com.promptphotos.app

import com.promptphotos.app.ui.screens.SmartGridLayout
import org.junit.Assert.assertEquals
import org.junit.Test

/** Tests for SmartGridLayout. */
class SmartGridLayoutTest {
    // Test: Narrow screens get two columns, regular and large phones three.
    @Test fun columnsByWidth() {
        // Available width = screen width minus 32 dp side padding.
        assertEquals(2, SmartGridLayout.columns(320f - 32f))
        assertEquals(2, SmartGridLayout.columns(340f - 32f))
        assertEquals(3, SmartGridLayout.columns(360f - 32f))
        assertEquals(3, SmartGridLayout.columns(411f - 32f))
        assertEquals(3, SmartGridLayout.columns(600f - 32f))
    }
}
