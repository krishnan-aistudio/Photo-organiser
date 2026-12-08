package com.promptphotos.app.organise

import com.promptphotos.app.domain.*

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Applies a plan to the photos in memory and returns virtual albums. Files are untouched. */
object Organizer {

    fun apply(prompt: String, plan: Plan, photos: List<Photo>): OrganizeResult {
        val scoped = plan.scope?.let { s -> photos.filter { s.matches(it) } } ?: photos
        val taken = HashSet<String>()
        val albums = ArrayList<Album>()

        for (rule in plan.albums) {
            val items = scoped.filter { (plan.allowOverlap || it.media.uri !in taken) && rule.match.matches(it) }
            if (items.isNotEmpty()) {
                albums += Album(rule.name, rule.description, items)
                items.forEach { taken += it.media.uri }
            }
        }

        var rest = scoped.filter { it.media.uri !in taken }
        if (plan.groupBy != null && rest.isNotEmpty()) {
            albums += group(rest, plan.groupBy)
            rest = emptyList()
        }
        if (plan.includeLeftover && rest.isNotEmpty()) {
            albums += Album("Everything else", "Photos that did not fit the request.", rest)
        }

        val unscanned = photos.count { it.info == null }
        val note = if (unscanned > 0) "$unscanned items are not scanned yet, so only their folder, name and date were used." else ""
        return OrganizeResult(prompt, plan.title, plan.summary, albums, note)
    }

    private fun fmt(p: String) = SimpleDateFormat(p, Locale.getDefault())

    fun group(items: List<Photo>, by: String): List<Album> = when (by) {
        "year" -> byKey(items, { fmt("yyyy").format(Date(it.media.dateTaken)) }, sortByDateDesc = true)
        "month" -> byKey(items, { fmt("MMMM yyyy").format(Date(it.media.dateTaken)) }, sortByDateDesc = true)
        "day" -> byKey(items, { fmt("EEE, d MMM yyyy").format(Date(it.media.dateTaken)) }, sortByDateDesc = true)
        "folder" -> byKey(items, { it.media.folderLabel }, sortByDateDesc = false)
        "kind" -> byKey(items, { it.kind.replaceFirstChar { c -> c.uppercase() } + "s" }, sortByDateDesc = false)
        "label" -> byLabel(items)
        else -> byEvent(items)
    }

    private fun byKey(items: List<Photo>, key: (Photo) -> String, sortByDateDesc: Boolean): List<Album> {
        val groups = items.groupBy(key)
        val ordered = if (sortByDateDesc) groups.entries.sortedByDescending { e -> e.value.maxOf { it.media.dateTaken } }
        else groups.entries.sortedByDescending { it.value.size }
        return ordered.map { Album(it.key, "", it.value.sortedByDescending { p -> p.media.dateTaken }) }
    }

    private fun byLabel(items: List<Photo>): List<Album> {
        val top = items.groupBy { p ->
            p.info?.labels?.maxByOrNull { it.second }?.first ?: "Not scanned"
        }
        val big = top.filter { it.value.size >= 3 }.entries.sortedByDescending { it.value.size }
        val small = top.filter { it.value.size < 3 }.values.flatten()
        val out = big.map { Album(it.key, "", it.value) }.toMutableList()
        if (small.isNotEmpty()) out += Album("Other", "Smaller groups.", small)
        return out
    }

    /** Splits photos into events wherever there is a gap of more than 6 hours. */
    private fun byEvent(items: List<Photo>): List<Album> {
        val sorted = items.sortedBy { it.media.dateTaken }
        val events = ArrayList<MutableList<Photo>>()
        var last = Long.MIN_VALUE
        for (p in sorted) {
            if (events.isEmpty() || p.media.dateTaken - last > 6 * 3_600_000L) events.add(mutableListOf())
            events.last().add(p)
            last = p.media.dateTaken
        }
        val big = events.filter { it.size >= 3 }
        val small = events.filter { it.size < 3 }.flatten()
        val out = big.reversed().map { ev ->
            val labels = ev.flatMap { it.labelSet(0.7f) }
                .filter { it !in setOf("person", "people", "smile", "fun", "event", "selfie", "jacket", "sky") }
                .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(2)
                .joinToString(", ") { it.key.replaceFirstChar { c -> c.uppercase() } }
            Album(dateRange(ev.first().media.dateTaken, ev.last().media.dateTaken), labels, ev.reversed())
        }.toMutableList()
        if (small.isNotEmpty()) out += Album("Other moments", "Single photos and pairs.", small.sortedByDescending { it.media.dateTaken })
        return out
    }

    private fun dateRange(a: Long, b: Long): String {
        val ca = Calendar.getInstance().apply { timeInMillis = a }
        val cb = Calendar.getInstance().apply { timeInMillis = b }
        val sameDay = ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR) && ca.get(Calendar.DAY_OF_YEAR) == cb.get(Calendar.DAY_OF_YEAR)
        return if (sameDay) fmt("d MMM yyyy").format(Date(a))
        else if (ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR)) fmt("d MMM").format(Date(a)) + " – " + fmt("d MMM yyyy").format(Date(b))
        else fmt("d MMM yyyy").format(Date(a)) + " – " + fmt("d MMM yyyy").format(Date(b))
    }
}
