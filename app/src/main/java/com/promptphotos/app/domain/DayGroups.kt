/*
  FILE OVERVIEW
  Groups a date-sorted list of photos or videos into days for the Photos and Videos grids, with
  headers such as "Today", "Yesterday", "12 Dec" (this year) or "12 Dec 2024" (other years).
*/

package com.promptphotos.app.domain

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** One day's header and its items, in the order they came in. */
data class DayGroup(val key: Long, val label: String, val items: List<Photo>)

/** Day grouping and day labels for the date-sorted grids. */
object DayGroups {
    /** Start of the local day that holds [ms]. */
    fun dayStart(ms: Long, zone: TimeZone = TimeZone.getDefault()): Long =
        Calendar.getInstance(zone).apply {
            timeInMillis = ms
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    /** "Today", "Yesterday", "12 Dec" in the current year, otherwise "12 Dec 2024". */
    fun label(ms: Long, now: Long, zone: TimeZone = TimeZone.getDefault(), locale: Locale = Locale.getDefault()): String {
        val day = dayStart(ms, zone)
        val today = dayStart(now, zone)
        // Half a day before today's midnight is always inside yesterday, even on a daylight-saving change.
        val yesterday = dayStart(today - 12 * 60 * 60 * 1000L, zone)
        if (day == today) return "Today"
        if (day == yesterday) return "Yesterday"
        val year = { t: Long -> Calendar.getInstance(zone).apply { timeInMillis = t }.get(Calendar.YEAR) }
        // The year is left out for dates in the current year.
        val pattern = if (year(ms) == year(now)) "d MMM" else "d MMM yyyy"
        return SimpleDateFormat(pattern, locale).apply { timeZone = zone }.format(Date(ms))
    }

    /** Splits [items] (already sorted by date) into consecutive runs of the same day. */
    fun group(items: List<Photo>, now: Long, zone: TimeZone = TimeZone.getDefault(), locale: Locale = Locale.getDefault()): List<DayGroup> {
        val out = ArrayList<DayGroup>()
        var key = Long.MIN_VALUE // day of the run being built
        var run = ArrayList<Photo>() // items of that day so far
        for (p in items) {
            val d = dayStart(p.media.dateTaken, zone)
            // A new day starts: close the current run as a group.
            if (d != key && run.isNotEmpty()) {
                out += DayGroup(key, label(key, now, zone, locale), run)
                run = ArrayList()
            }
            key = d
            run += p
        }
        // The last day's run.
        if (run.isNotEmpty()) out += DayGroup(key, label(key, now, zone, locale), run)
        return out
    }
}
