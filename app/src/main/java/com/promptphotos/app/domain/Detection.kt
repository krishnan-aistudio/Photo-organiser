/*
  FILE OVERVIEW
  Duplicate and look-alike detection, pure Kotlin (no Android), so it is fully unit-tested.
  Exact copies: same size + same SHA-256. Look-alikes: close in time, same shape, similar dHash fingerprint.
*/

package com.promptphotos.app.domain

import kotlin.math.abs
import kotlin.math.max

/** How sure a group is: identical bytes, very similar fingerprints, or possibly similar. */
enum class Confidence(val label: String) { EXACT("Identical"), HIGH("Very similar"), POSSIBLE("Possibly similar") }

/**
 * A set of files that are byte-identical copies ([exact]) or look-alikes.
 * [keep] is only a suggestion; [keepReason] explains it to the user.
 */
data class DupGroup(
    /** Stable id used by the Compare screen (prefix "x" = exact, "s" = similar). */
    val id: String,
    /** true = byte-identical copies, false = look-alikes. */
    val exact: Boolean,
    /** Every photo in the group, including the suggested keeper. */
    val items: List<Photo>,
    val keep: Photo,
    val keepReason: String,
    val confidence: Confidence,
) {
    /** Total size of all items in the group. */
    val totalBytes: Long get() = items.sumOf { it.media.size }
    /** Space freed if every item except [keep] is removed. */
    val reclaimableBytes: Long get() = totalBytes - keep.media.size
}

/** Exact copies and look-alikes. Pure Kotlin so it can be unit-tested without a phone. */
object Detection {

    /** Photos taken within this window of each other are compared for look-alikes. */
    const val SIMILAR_WINDOW_MS = 30 * 60 * 1000L
    /** Max differing bits (out of 64) to count as a look-alike. Conservative on purpose. */
    const val SIMILAR_MAX_DISTANCE = 8
    /** At or below this distance a group is labelled "Very similar". */
    const val HIGH_CONFIDENCE_DISTANCE = 4
    /** Two photos must have nearly the same shape (aspect ratio) to be look-alikes. */
    const val MAX_ASPECT_DIFF = 0.08
    /** Bumped when the fingerprint method changes, so old fingerprints are recomputed. */
    const val ALGORITHM_VERSION = 3

    /**
     * Files that could be copies: same byte size (and more than one of them).
     * Only these need a content hash, which keeps disk reads low.
     */
    fun hashCandidates(items: List<MediaItem>): List<MediaItem> =
        items.filter { it.size > 0 }.groupBy { it.size }.values.filter { it.size > 1 }.flatten()

    /**
     * Exact copies. Grouped by size first, then by SHA-256 of the actual bytes.
     * Name, date and size alone are never treated as proof.
     * Files whose hash is not known yet are left out (the scan fills them in).
     */
    fun exactGroups(photos: List<Photo>, sha: (MediaItem) -> String?): List<DupGroup> {
        val out = ArrayList<DupGroup>()
        // Group by byte size first: files of different sizes can never be identical.
        photos.filter { it.media.size > 0 }.groupBy { it.media.size }.values.filter { it.size > 1 }.forEach { sameSize ->
            // Only items whose hash is already known take part; then group them by hash.
            sameSize.mapNotNull { p -> sha(p.media)?.let { it to p } }
                .groupBy({ it.first }, { it.second })
                .forEach { (hash, list) ->
                    if (list.size > 1) {
                        val (keep, why) = bestCopy(list)
                        out += DupGroup("x$hash", true, list, keep, why, Confidence.EXACT)
                    }
                }
        }
        return out.sortedByDescending { it.reclaimableBytes }
    }

    /**
     * Look-alike photos (bursts, retakes). Compares photos taken close together in time
     * whose fingerprints differ in few bits and whose shapes match. Builds groups, not pairs.
     */
    fun similarGroups(photos: List<Photo>, skipUris: Set<String>): List<DupGroup> {
        /** Only analysed photos with a fingerprint, sorted by time so the time window can be scanned quickly. */
        val list = photos.filter { !it.media.isVideo && it.info?.dhash != null && it.media.uri !in skipUris }
            .sortedBy { it.media.dateTaken }
        /** Union-find ("disjoint set") so chains of look-alikes end up in one group. */
        val parent = IntArray(list.size) { it }
        /** Finds a group's root, compressing the path as it goes (keeps it fast). */
        fun find(i: Int): Int {
            var x = i
            while (parent[x] != x) { parent[x] = parent[parent[x]]; x = parent[x] }
            return x
        }
        // Compare each photo with the later ones inside the time window only.
        for (i in list.indices) {
            var j = i + 1
            while (j < list.size && list[j].media.dateTaken - list[i].media.dateTaken <= SIMILAR_WINDOW_MS) {
                if (sameShape(list[i].media, list[j].media) &&
                    distance(list[i].info!!.dhash!!, list[j].info!!.dhash!!) <= SIMILAR_MAX_DISTANCE
                ) parent[find(j)] = find(i)
                j++
            }
        }
        // Turn union-find roots into groups of 2+ photos and pick the recommended one.
        return list.indices.groupBy { find(it) }.values.filter { it.size > 1 }.map { idx ->
            val items = idx.map { list[it] }
            val (keep, why) = bestShot(items)
            /** The group's confidence comes from its least similar member. */
            val worst = items.maxOf { distance(it.info!!.dhash!!, keep.info!!.dhash!!) }
            val conf = if (worst <= HIGH_CONFIDENCE_DISTANCE) Confidence.HIGH else Confidence.POSSIBLE
            DupGroup("s" + items.first().media.uri, false, items, keep, why, conf)
        }.sortedByDescending { it.items.first().media.dateTaken }
    }

    /** 0.0 = unrelated, 1.0 = identical fingerprint. Shown as "similarity". */
    fun similarity(a: Long, b: Long): Double = 1.0 - distance(a, b) / 64.0

    /** Number of differing bits between two 64-bit fingerprints (Hamming distance). */
    fun distance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    /** True if two items have nearly the same aspect ratio (unknown sizes never block a match). */
    fun sameShape(a: MediaItem, b: MediaItem): Boolean {
        if (a.width <= 0 || a.height <= 0 || b.width <= 0 || b.height <= 0) return true // unknown: don't block
        val ra = a.width.toDouble() / a.height
        val rb = b.width.toDouble() / b.height
        return abs(ra - rb) / max(ra, rb) <= MAX_ASPECT_DIFF
    }

    /** For exact copies keep the original: camera folder first, then the oldest. */
    fun bestCopy(list: List<Photo>): Pair<Photo, String> {
        val best = list.minWith(compareBy<Photo>({ if (it.media.relPath.startsWith("DCIM", true)) 0 else 1 }, { it.media.dateTaken }))
        val why = if (best.media.relPath.startsWith("DCIM", true) && list.any { !it.media.relPath.startsWith("DCIM", true) })
            "In your camera folder" else "Oldest copy, likely the original"
        return best to why
    }

    /**
     * For look-alikes recommend the best-looking one: highest quality score (sharpness,
     * exposure, resolution), then sharpest, most pixels, biggest file. The reason compares
     * it with the others, e.g. "Recommended because this photo is sharper and better exposed."
     */
    fun bestShot(list: List<Photo>): Pair<Photo, String> {
        val best = list.maxWith(
            compareBy<Photo>({ it.quality?.score ?: -1 }, { it.info?.sharpness ?: 0.0 }, { it.media.pixels }, { it.media.size })
        )
        return best to BestPhoto.reason(best, list.filter { it !== best })
    }

    /**
     * Difference hash on an 9x8 grid of grey values (row-major, 72 values):
     * one bit per pixel, set when it is brighter than its right-hand neighbour.
     */
    fun dHash(grey9x8: IntArray): Long {
        require(grey9x8.size == 72)
        var hash = 0L
        var bit = 0
        for (y in 0 until 8) for (x in 0 until 8) {
            if (grey9x8[y * 9 + x] > grey9x8[y * 9 + x + 1]) hash = hash or (1L shl bit)
            bit++
        }
        return hash
    }

    /** Grey value (0-255) of a colour pixel, using the standard 0.299/0.587/0.114 weights. */
    fun luminance(argb: Int): Int =
        ((argb shr 16 and 255) * 299 + (argb shr 8 and 255) * 587 + (argb and 255) * 114) / 1000
}
