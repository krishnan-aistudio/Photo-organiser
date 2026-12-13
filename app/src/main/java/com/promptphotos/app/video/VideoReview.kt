/*
  FILE OVERVIEW
  The Video Review Centre's analysis, in pure Kotlin. Finds large, old and very long videos,
  byte-identical copies (from the scan's SHA-256 groups), possible duplicates (same length, same
  resolution, nearly identical frames: re-encoded or forwarded copies) and similar videos
  (similar length and frames). Nothing is ever selected or deleted here; it only lists.
*/
package com.promptphotos.app.video

import com.promptphotos.app.domain.Detection
import com.promptphotos.app.domain.DupGroup
import com.promptphotos.app.domain.Photo
import kotlin.math.abs
import kotlin.math.max

/** A group of videos that are copies of, or look like, each other. [keep] is the suggested one to keep. */
data class VideoGroup(val id: String, val items: List<Photo>, val keep: Photo, val kind: Kind) {
    enum class Kind(val title: String) {
        EXACT("Exact copies"),
        POSSIBLE("Possible duplicates"),
        SIMILAR("Similar videos"),
    }

    /** Space freed by removing every video except [keep]. */
    val reclaimable: Long get() = items.filter { it !== keep }.sumOf { it.media.size }
}

/** Everything the Video Review Centre shows. */
data class VideoReviewReport(
    val videos: Int,
    val totalBytes: Long,
    val large: List<Photo>,
    val old: List<Photo>,
    val veryLong: List<Photo>,
    val exact: List<VideoGroup>,
    val possible: List<VideoGroup>,
    val similar: List<VideoGroup>,
    val unreadable: List<Photo>,
) {
    companion object {
        val EMPTY = VideoReviewReport(0, 0, emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
    }
}

object VideoReview {
    /** "Large" from this size (same as the Large Videos category). */
    const val LARGE_BYTES = VideoClassifier.LARGE_BYTES
    /** "Very long" from this length. */
    const val VERY_LONG_MS = 20L * 60 * 1000
    /** "Old" when taken more than this many days ago. */
    const val OLD_DAYS = 365L * 2
    /** Possible duplicates: lengths within this many ms. */
    const val DUP_DURATION_MS = 500L
    /** Possible duplicates: average frame fingerprint distance at most this (out of 64 bits). */
    const val DUP_DISTANCE = 4
    /** Similar videos: lengths within 3% (at least 1 s). */
    const val SIMILAR_DURATION_SHARE = 0.03
    /** Similar videos: average frame distance at most this. */
    const val SIMILAR_DISTANCE = 10

    private const val DAY = 24L * 60 * 60 * 1000

    /**
     * Builds the report. [videos] are the videos in scope, [facts] the metadata by URI, [exactGroups]
     * the scan's byte-identical groups (only those made of videos are used), [now] the current time.
     */
    fun compute(videos: List<Photo>, facts: Map<String, VideoFacts>, exactGroups: List<DupGroup>, now: Long): VideoReviewReport {
        val vids = videos.filter { it.media.isVideo }
        fun dur(p: Photo) = facts[p.media.uri]?.durationMs?.takeIf { it > 0 } ?: p.media.durationMs
        val large = vids.filter { it.media.size >= LARGE_BYTES }.sortedByDescending { it.media.size }
        val old = vids.filter { it.media.dateTaken in 1 until now - OLD_DAYS * DAY }.sortedBy { it.media.dateTaken }
        val veryLong = vids.filter { dur(it) >= VERY_LONG_MS }.sortedByDescending { dur(it) }
        val unreadable = vids.filter { facts[it.media.uri]?.readable == false }

        // Byte-identical copies come from the scan's SHA-256 groups.
        val byUri = vids.associateBy { it.media.uri }
        val exact = exactGroups.mapNotNull { g ->
            val items = g.items.mapNotNull { byUri[it.media.uri] }
            if (items.size < 2) null else VideoGroup("vx:" + g.id, items, keeper(items, facts), VideoGroup.Kind.EXACT)
        }
        val inExact = exact.flatMap { g -> g.items.map { it.media.uri } }.toHashSet()

        // Fingerprinted, readable videos sorted by length, so only neighbours need comparing.
        val cands = vids.filter { it.media.uri !in inExact && (facts[it.media.uri]?.frames?.size ?: 0) > 0 && facts[it.media.uri]?.readable != false }
            .sortedBy { dur(it) }
        val possible = groups(cands, facts, VideoGroup.Kind.POSSIBLE) { a, b ->
            abs(dur(a) - dur(b)) <= DUP_DURATION_MS && sameShape(a, b, facts) && distance(a, b, facts) <= DUP_DISTANCE
        }
        val inPossible = possible.flatMap { g -> g.items.map { it.media.uri } }.toHashSet()
        val similar = groups(cands.filter { it.media.uri !in inPossible }, facts, VideoGroup.Kind.SIMILAR) { a, b ->
            abs(dur(a) - dur(b)) <= max(1000L, (max(dur(a), dur(b)) * SIMILAR_DURATION_SHARE).toLong()) && distance(a, b, facts) <= SIMILAR_DISTANCE
        }
        return VideoReviewReport(vids.size, vids.sumOf { it.media.size }, large, old, veryLong, exact, possible, similar, unreadable)
    }

    /** Joins matching neighbours (by length) into groups of 2+ with union-find. */
    private fun groups(sorted: List<Photo>, facts: Map<String, VideoFacts>, kind: VideoGroup.Kind, match: (Photo, Photo) -> Boolean): List<VideoGroup> {
        val parent = IntArray(sorted.size) { it }
        fun find(x: Int): Int { var r = x; while (parent[r] != r) { parent[r] = parent[parent[r]]; r = parent[r] }; return r }
        fun dur(p: Photo) = facts[p.media.uri]?.durationMs?.takeIf { it > 0 } ?: p.media.durationMs
        for (i in sorted.indices) {
            var j = i + 1
            // Lengths are sorted: stop once the next video is clearly longer (3% or 1 s).
            while (j < sorted.size && dur(sorted[j]) - dur(sorted[i]) <= max(1000L, (dur(sorted[j]) * SIMILAR_DURATION_SHARE).toLong())) {
                if (match(sorted[i], sorted[j])) parent[find(j)] = find(i)
                j++
            }
        }
        return sorted.indices.groupBy { find(it) }.values.filter { it.size > 1 }.map { idx ->
            val items = idx.map { sorted[it] }
            VideoGroup((if (kind == VideoGroup.Kind.POSSIBLE) "vp:" else "vs:") + items.first().media.id, items, keeper(items, facts), kind)
        }
    }

    /** Suggested keeper: highest resolution, then highest bit rate, then the camera folder, then the oldest. */
    fun keeper(items: List<Photo>, facts: Map<String, VideoFacts>): Photo = items.sortedWith(
        compareByDescending<Photo> { p -> facts[p.media.uri]?.let { it.width.toLong() * it.height } ?: (p.media.width.toLong() * p.media.height) }
            .thenByDescending { facts[it.media.uri]?.bitrate ?: 0L }
            .thenByDescending { it.media.relPath.startsWith("DCIM", ignoreCase = true) }
            .thenBy { it.media.dateTaken },
    ).first()

    /** Average fingerprint distance of the frames both videos have (64 if none). */
    fun distance(a: Photo, b: Photo, facts: Map<String, VideoFacts>): Int {
        val fa = facts[a.media.uri]?.frames.orEmpty()
        val fb = facts[b.media.uri]?.frames.orEmpty()
        val n = minOf(fa.size, fb.size)
        if (n == 0) return 64
        return (0 until n).sumOf { Detection.distance(fa[it], fb[it]) } / n
    }

    /** Same resolution, ignoring orientation (unknown sizes never block a match). */
    private fun sameShape(a: Photo, b: Photo, facts: Map<String, VideoFacts>): Boolean {
        val (aw, ah) = facts[a.media.uri]?.let { it.width to it.height } ?: (a.media.width to a.media.height)
        val (bw, bh) = facts[b.media.uri]?.let { it.width to it.height } ?: (b.media.width to b.media.height)
        if (aw == 0 || bw == 0) return true
        return (aw == bw && ah == bh) || (aw == bh && ah == bw)
    }
}
