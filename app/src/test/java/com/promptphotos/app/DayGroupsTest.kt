/*
  FILE OVERVIEW
  JVM unit tests for DayGroups: the day headers of the Photos and Videos grids (Today, Yesterday,
  this year without the year, other years with it) and splitting a sorted list into days.
*/
package com.promptphotos.app

import com.promptphotos.app.domain.DayGroups
import com.promptphotos.app.domain.MediaItem
import com.promptphotos.app.domain.Photo
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class DayGroupsTest {
    private val zone = TimeZone.getTimeZone("Asia/Kolkata")
    private val locale = Locale.UK

    private fun at(y: Int, m: Int, d: Int, h: Int = 12): Long =
        Calendar.getInstance(zone).apply { clear(); set(y, m - 1, d, h, 0, 0) }.timeInMillis

    private fun photo(id: Long, date: Long) = Photo(
        MediaItem(id, "content://media/external/images/media/$id", "F$id.jpg", "DCIM/Camera/", "Camera", date, "image/jpeg", 100, 100, 1000), null,
    )

    private val now = at(2026, 12, 14, 10)

    // Test: labels for today, yesterday, this year and an earlier year.
    @Test fun labels() {
        assertEquals("Today", DayGroups.label(at(2026, 12, 14, 0), now, zone, locale))
        assertEquals("Yesterday", DayGroups.label(at(2026, 12, 13, 23), now, zone, locale))
        assertEquals("12 Dec", DayGroups.label(at(2026, 12, 12), now, zone, locale))
        assertEquals("6 Dec 2024", DayGroups.label(at(2024, 12, 6), now, zone, locale))
    }

    // Test: a newest-first list splits into runs of the same day, keeping the order.
    @Test fun groupsConsecutiveDays() {
        val items = listOf(
            photo(1, at(2026, 12, 14, 9)), photo(2, at(2026, 12, 14, 8)),
            photo(3, at(2026, 12, 12, 20)),
            photo(4, at(2026, 12, 11, 23)), photo(5, at(2026, 12, 11, 1)),
        )
        val g = DayGroups.group(items, now, zone, locale)
        assertEquals(listOf("Today", "12 Dec", "11 Dec"), g.map { it.label })
        assertEquals(listOf(listOf(1L, 2L), listOf(3L), listOf(4L, 5L)), g.map { d -> d.items.map { it.media.id } })
    }

    // Test: an empty list has no groups.
    @Test fun empty() {
        assertEquals(0, DayGroups.group(emptyList(), now, zone, locale).size)
    }
}
