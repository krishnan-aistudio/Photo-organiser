/*
  FILE OVERVIEW
  "Organise with a prompt", step 1: turns the user's request into a JSON Plan. With a Claude API key it
  sends the prompt plus a TEXT summary of the library (labels, folder names, dates, counts; never
  photos) to Anthropic's API; without one it builds a simple keyword plan on the phone.
*/

package com.promptphotos.app.organise

import com.promptphotos.app.domain.*

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A rule for picking photos.
 * "Any" lists are alternatives (a photo needs to hit at least one of them, if any are given).
 * The other fields are requirements (all must hold).
 */
data class Match(
    /** Matches if the photo has any of these labels. */
    val labelsAny: List<String> = emptyList(),
    /** ...or any of these words in its text or file name. */
    val textAny: List<String> = emptyList(),
    /** ...or is in a folder containing any of these. */
    val foldersAny: List<String> = emptyList(),
    /** ...or its file name contains any of these. */
    val nameAny: List<String> = emptyList(),
    /** The photo must have all of these labels. */
    val labelsAll: List<String> = emptyList(),
    /** The photo must have none of these labels. */
    val excludeLabels: List<String> = emptyList(),
    /** Allowed kinds: photo, video, screenshot, document. */
    val kinds: List<String> = emptyList(),
    /** Earliest date taken (ms). */
    val dateFrom: Long? = null,
    /** Latest date taken (ms). */
    val dateTo: Long? = null,
    /** Labels below this confidence are ignored. */
    val minConfidence: Float = 0.6f,
) {
    /** True if the photo meets the requirements and (if any alternatives are given) at least one of them. */
    fun matches(p: Photo): Boolean {
        val labels = p.labelSet(minConfidence)
        if (kinds.isNotEmpty() && p.kind !in kinds) return false
        if (dateFrom != null && p.media.dateTaken < dateFrom) return false
        if (dateTo != null && p.media.dateTaken > dateTo) return false
        if (labelsAll.isNotEmpty() && !labelsAll.all { it in labels }) return false
        if (excludeLabels.any { it in labels }) return false
        /** With no alternatives, the requirements alone decide. */
        val hasAny = labelsAny.isNotEmpty() || textAny.isNotEmpty() || foldersAny.isNotEmpty() || nameAny.isNotEmpty()
        if (!hasAny) return true
        if (labelsAny.any { it in labels }) return true
        val text = (p.info?.text ?: "").lowercase()
        val name = p.media.name.lowercase()
        if (textAny.any { text.contains(it) || name.contains(it) }) return true
        val folder = p.media.relPath.lowercase()
        if (foldersAny.any { folder.contains(it) }) return true
        if (nameAny.any { name.contains(it) }) return true
        return false
    }
}

/** One album the plan asks for: name, description and which photos belong in it. */
data class AlbumRule(val name: String, val description: String, val match: Match)

/** A parsed plan: title, summary, optional scope, albums, optional grouping and options. */
data class Plan(
    /** Title shown above the results. */
    val title: String,
    /** One-line explanation shown under the title. */
    val summary: String,
    /** Optional filter applied before anything else. */
    val scope: Match?,
    /** Named albums, in order. */
    val albums: List<AlbumRule>,
    /** Optional grouping for the rest: event, day, month, year, folder, kind, label. */
    val groupBy: String?,
    /** true = a photo may appear in several albums. */
    val allowOverlap: Boolean,
    /** true = add an "Everything else" album. */
    val includeLeftover: Boolean,
)

/** Builds plans (online with Claude, or offline) and parses them. */
object Planner {

    /** Date format used in plans and the summary. */
    private val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    // ---------- parsing ----------

    /** Parses and validates plan JSON (from Claude or the offline planner). */
    fun parsePlan(json: String): Plan {
        val o = JSONObject(json)
        return Plan(
            title = o.optString("title", "Your albums"),
            summary = o.optString("summary", ""),
            scope = o.optJSONObject("scope")?.let { parseMatch(it) },
            albums = (o.optJSONArray("albums") ?: JSONArray()).let { a ->
                (0 until a.length()).mapNotNull { i ->
                    val ao = a.optJSONObject(i) ?: return@mapNotNull null
                    AlbumRule(
                        ao.optString("name", "Album ${i + 1}").take(60),
                        ao.optString("description", "").take(240),
                        parseMatch(ao.optJSONObject("match") ?: JSONObject()),
                    )
                }
            },
            groupBy = o.optString("groupBy", "").lowercase().takeIf {
                it in setOf("event", "day", "month", "year", "folder", "label", "kind")
            },
            allowOverlap = o.optBoolean("allowOverlap", false),
            includeLeftover = o.optBoolean("includeLeftover", true),
        )
    }

    /** Parses one "match" object. */
    private fun parseMatch(o: JSONObject): Match {
        /** A JSON array of strings as a lower-case list. */
        fun list(k: String) = (o.optJSONArray(k) ?: JSONArray()).let { a ->
            (0 until a.length()).map { a.optString(it).lowercase().trim() }.filter { it.isNotEmpty() }
        }
        /** A "yyyy-MM-dd" date as ms (end of day for the upper bound). */
        fun date(k: String, endOfDay: Boolean): Long? {
            val s = o.optString(k, "")
            if (s.length < 10) return null
            return try {
                dayFmt.parse(s.take(10))!!.time + if (endOfDay) 86_399_999L else 0L
            } catch (_: Exception) { null }
        }
        return Match(
            labelsAny = list("labelsAny"),
            textAny = list("textAny"),
            foldersAny = list("foldersAny"),
            nameAny = list("nameAny"),
            labelsAll = list("labelsAll"),
            excludeLabels = list("excludeLabels"),
            kinds = list("kinds"),
            dateFrom = date("dateFrom", false),
            dateTo = date("dateTo", true),
            minConfidence = o.optDouble("minConfidence", 0.6).toFloat().coerceIn(0.5f, 0.95f),
        )
    }

    // ---------- library summary sent to Claude (text only, no images) ----------

    /** The text summary sent to Claude: counts, date range, top folders, top labels and common words. */
    fun librarySummary(photos: List<Photo>): String {
        /** Built as plain text. */
        val sb = StringBuilder()
        sb.append("Today: ").append(dayFmt.format(Date())).append('\n')
        sb.append("Items: ").append(photos.size).append(" (")
        sb.append(photos.groupingBy { it.kind }.eachCount().entries.joinToString { "${it.key}: ${it.value}" })
        sb.append(")\n")
        /** How many items have scan results. */
        val scanned = photos.count { it.info != null }
        sb.append("Scanned for labels: ").append(scanned).append(" of ").append(photos.size).append('\n')
        if (photos.isNotEmpty()) {
            sb.append("Date range: ").append(dayFmt.format(Date(photos.minOf { it.media.dateTaken })))
                .append(" to ").append(dayFmt.format(Date(photos.maxOf { it.media.dateTaken }))).append('\n')
        }
        sb.append("\nFolders (path: count):\n")
        photos.groupingBy { it.media.relPath }.eachCount().entries.sortedByDescending { it.value }.take(80)
            .forEach { sb.append("- ").append(it.key.ifEmpty { "(root)" }).append(": ").append(it.value).append('\n') }
        sb.append("\nLabels found by the on-device scanner (label: count):\n")
        photos.flatMap { p -> p.labelSet(0.6f) }.groupingBy { it }.eachCount().entries
            .sortedByDescending { it.value }.take(300)
            .joinTo(sb, ", ") { "${it.key}: ${it.value}" }
        sb.append("\n\nCommon words found in photo text (word: count):\n")
        photos.flatMap { p ->
            (p.info?.text ?: "").lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length in 4..20 }.distinct()
        }.groupingBy { it }.eachCount().entries.filter { it.value >= 2 }.sortedByDescending { it.value }.take(100)
            .joinTo(sb, ", ") { "${it.key}: ${it.value}" }
        sb.append('\n')
        return sb.toString()
    }

    private const val SYSTEM = """You turn a person's request about organising their phone photos into a JSON plan that an app applies on the phone.
You cannot see the photos. You get a summary: folders, labels found by an on-device image labeller (Google ML Kit, about 400 generic labels such as dog, food, beach, sky, selfie, paper, smile, plant), common words found in photo text, kinds and dates.
Photos are never moved; your albums are only views.

Reply with JSON only, no prose, in this shape:
{
 "title": "short title for this organisation",
 "summary": "one sentence explaining how the photos are organised",
 "scope": MATCH or null,            // optional: limit everything to these photos first
 "albums": [ {"name": "1-4 words", "description": "one short sentence", "match": MATCH} ],
 "groupBy": null | "event" | "day" | "month" | "year" | "folder" | "label" | "kind",
 "allowOverlap": false,
 "includeLeftover": true
}
MATCH = {
 "labelsAny": [], "textAny": [], "foldersAny": [], "nameAny": [],      // alternatives: a photo needs at least one hit, if any are given
 "labelsAll": [], "excludeLabels": [], "kinds": [],                     // requirements
 "dateFrom": "YYYY-MM-DD", "dateTo": "YYYY-MM-DD", "minConfidence": 0.6
}
kinds are: photo, screenshot, document, video.
Rules:
- Use only labels that appear in the summary, written in lowercase. Use several related labels to catch a theme (e.g. food: food, cuisine, dish, fast food, bread, dessert, pizza).
- Folder and text terms are lowercase substrings.
- Albums are checked in order; each photo goes to the first album it matches unless allowOverlap is true. Put specific albums before broad ones.
- For "group by trip / event / outing" use groupBy "event". For time-based requests use day, month or year. For "by folder" use folder.
- groupBy with no albums groups everything in scope; with albums it groups only what the albums did not take.
- For a search ("find", "show me"), make one album of matches and set includeLeftover false.
- If the request cannot be done with labels, text, folders, names, kinds or dates, do the closest useful thing and say so in the summary."""

    // ---------- calling Claude ----------

    /** Returns the raw JSON plan text. Throws with a readable message on failure. */
    fun askClaude(apiKey: String, model: String, prompt: String, photos: List<Photo>): String {
        /** Request body for Anthropic's Messages API. */
        val body = JSONObject()
            .put("model", model)
            .put("max_tokens", 2500)
            .put("system", SYSTEM)
            .put(
                "messages", JSONArray().put(
                    JSONObject().put("role", "user").put(
                        "content",
                        "Request: \"$prompt\"\n\nLibrary summary:\n${librarySummary(photos)}"
                    )
                )
            )
        /** HTTPS request with the user's own API key. */
        val conn = (URL("https://api.anthropic.com/v1/messages").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 90_000
            doOutput = true
            setRequestProperty("content-type", "application/json")
            setRequestProperty("x-api-key", apiKey)
            setRequestProperty("anthropic-version", "2023-06-01")
        }
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                val msg = try { JSONObject(text).getJSONObject("error").getString("message") } catch (_: Exception) { text.take(200) }
                throw IllegalStateException(
                    when (code) {
                        401 -> "Your Claude API key was not accepted. Check it in Settings."
                        429 -> "Too many requests. Wait a minute and try again."
                        else -> "Claude error ($code): $msg"
                    }
                )
            }
            val content = JSONObject(text).getJSONArray("content")
            val out = StringBuilder()
            for (i in 0 until content.length()) {
                val c = content.getJSONObject(i)
                if (c.optString("type") == "text") out.append(c.getString("text"))
            }
            val s = out.toString()
            val start = s.indexOf('{')
            val end = s.lastIndexOf('}')
            if (start < 0 || end <= start) throw IllegalStateException("Claude did not return a plan. Try rewording.")
            val json = s.substring(start, end + 1)
            parsePlan(json) // validate
            return json
        } finally {
            conn.disconnect()
        }
    }

    // ---------- offline fallback ----------

    /** Words ignored by the offline planner. */
    private val stop = setOf(
        "the", "and", "for", "with", "all", "my", "me", "show", "find", "photos", "photo", "pictures", "picture",
        "pics", "images", "group", "sort", "organise", "organize", "into", "from", "that", "this", "have", "are",
        "of", "by", "in", "on", "to", "a", "an", "put", "make", "albums", "album", "keep", "separate", "only",
        "which", "where", "some", "any", "every", "each", "please", "them", "these", "those", "like"
    )

    /** Simple keyword plan used when no API key is set. Returns JSON. */
    fun offlinePlan(prompt: String, photos: List<Photo>): String {
        /** The prompt in lower case. */
        val q = prompt.lowercase()
        /** Guess a grouping from words like "trip", "month", "folder". */
        val groupBy = when {
            "trip" in q || "event" in q || "outing" in q -> "event"
            "month" in q -> "month"
            "year" in q -> "year"
            "folder" in q -> "folder"
            "day" in q || "date" in q -> "day"
            "type" in q || "kind" in q -> "kind"
            else -> null
        }
        /** Remaining meaningful words (singular). */
        val words = q.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 3 && it !in stop }.map { it.trimEnd('s') }
        /** All labels the scan found in this library. */
        val vocab = photos.flatMap { it.labelSet(0.5f) }.toSet()
        /** Labels that match words of the prompt. */
        val labels = vocab.filter { l -> words.any { w -> l.contains(w) || w.contains(l) } }
        /** The plan, built as JSON so it goes through the same parser as Claude's plans. */
        val o = JSONObject()
            .put("title", prompt.take(60))
            .put("includeLeftover", groupBy != null)
        if (groupBy != null) o.put("groupBy", groupBy)
        /** At most one "Matches" album. */
        val albums = JSONArray()
        /** Words that ask for a kind of item. */
        val kindWords = mapOf("screenshot" to "screenshot", "video" to "video", "document" to "document")
        /** Kinds named in the prompt. */
        val kinds = kindWords.filterKeys { k -> words.any { it.startsWith(k.take(5)) } }.values.toList()
        if (words.isNotEmpty() && (groupBy == null || labels.isNotEmpty() || kinds.isNotEmpty())) {
            val m = JSONObject()
                .put("labelsAny", JSONArray(labels))
                .put("textAny", JSONArray(words))
                .put("foldersAny", JSONArray(words))
                .put("nameAny", JSONArray(words))
                .put("minConfidence", 0.55)
            if (kinds.isNotEmpty() && labels.isEmpty()) {
                m.remove("labelsAny"); m.remove("textAny"); m.remove("foldersAny"); m.remove("nameAny")
                m.put("kinds", JSONArray(kinds))
            }
            albums.put(JSONObject().put("name", "Matches").put("description", "Photos matching: ${words.joinToString(", ")}").put("match", m))
        }
        o.put("albums", albums)
        o.put("summary", "Matched by keywords on the phone (add a Claude API key in Settings for smarter results).")
        return o.toString()
    }
}
