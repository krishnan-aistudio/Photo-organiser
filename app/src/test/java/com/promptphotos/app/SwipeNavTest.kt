/*
  FILE OVERVIEW
  JVM unit tests for swipe navigation (ui/components/SwipeNav.kt): which item a swipe left or right lands on.
*/

package com.promptphotos.app

import com.promptphotos.app.ui.components.neighbours
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Tests for [neighbours]. */
class SwipeNavTest {
    private val list = listOf("a", "b", "c")

    @Test fun middleHasBothSides() {
        val n = neighbours(list, "b")
        assertEquals("a", n.previous); assertEquals("c", n.next); assertEquals(1, n.index); assertEquals(3, n.size)
    }

    @Test fun endsStop() {
        assertNull(neighbours(list, "a").previous)
        assertEquals("b", neighbours(list, "a").next)
        assertNull(neighbours(list, "c").next)
    }

    @Test fun notInListOrEmptyHasNoNeighbours() {
        val n = neighbours(list, "z")
        assertNull(n.previous); assertNull(n.next); assertEquals(-1, n.index)
        assertNull(neighbours(emptyList(), "a").next)
    }
}
