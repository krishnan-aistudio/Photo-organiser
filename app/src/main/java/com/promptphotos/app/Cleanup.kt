package com.promptphotos.app

import android.content.ContentResolver
import android.net.Uri
import java.security.MessageDigest

/** A set of files that are copies or look-alikes. [keep] is the one we suggest keeping. */
data class DupGroup(
    val id: String,
    val exact: Boolean,
    val items: List<Photo>,
    val keep: Photo,
)

object Cleanup {

    /** Photos taken within this window of each other are compared for look-alikes. */
    private const val SIMILAR_WINDOW_MS = 30 * 60 * 1000L
    /** Max differing bits (out of 64) to count as a look-alike. */
    private const val SIMILAR_MAX_DISTANCE = 8

    /**
     * Exact copies. Files are first grouped by byte size (free, from the media library);
     * only files sharing a size are read and fingerprinted, so a scan stays fast.
     * Unlike SnapSort, videos are included.
     */
    fun exactGroups(
        photos: List<Photo>,
        sha: (MediaItem) -> String?,
        onProgress: (Int, Int) -> Unit,
    ): List<DupGroup> {
        val candidates = photos.filter { it.media.size > 0 }.groupBy { it.media.size }.values.filter { it.size > 1 }
        val total = candidates.sumOf { it.size }
        var done = 0
        val out = ArrayList<DupGroup>()
        for (sameSize in candidates) {
            val byHash = HashMap<String, MutableList<Photo>>()
            for (p in sameSize) {
                sha(p.media)?.let { byHash.getOrPut(it) { ArrayList() }.add(p) }
                done++
                if (done % 5 == 0) onProgress(done, total)
            }
            byHash.forEach { (h, list) ->
                if (list.size > 1) out += DupGroup("x$h", true, list, bestCopy(list))
            }
        }
        onProgress(total, total)
        return out.sortedByDescending { g -> g.items.sumOf { it.media.size } - g.keep.media.size }
    }

    /**
     * Look-alike photos (bursts, retakes). Compares photos taken close together in time,
     * so it scales to any library size (SnapSort stopped at 600 photos), and builds
     * groups rather than pairs, so one photo never appears twice.
     */
    fun similarGroups(photos: List<Photo>, skipUris: Set<String>): List<DupGroup> {
        val list = photos.filter { !it.media.isVideo && it.info?.dhash != null && it.media.uri !in skipUris }
            .sortedBy { it.media.dateTaken }
        val parent = IntArray(list.size) { it }
        fun find(i: Int): Int {
            var x = i
            while (parent[x] != x) { parent[x] = parent[parent[x]]; x = parent[x] }
            return x
        }
        for (i in list.indices) {
            var j = i + 1
            while (j < list.size && list[j].media.dateTaken - list[i].media.dateTaken <= SIMILAR_WINDOW_MS) {
                if (Indexer.distance(list[i].info!!.dhash!!, list[j].info!!.dhash!!) <= SIMILAR_MAX_DISTANCE) {
                    parent[find(j)] = find(i)
                }
                j++
            }
        }
        return list.indices.groupBy { find(it) }.values.filter { it.size > 1 }.map { idx ->
            val items = idx.map { list[it] }
            DupGroup("s" + items.first().media.uri, false, items, bestShot(items))
        }.sortedByDescending { it.items.first().media.dateTaken }
    }

    /** For exact copies keep the original: camera folder first, then the oldest. */
    private fun bestCopy(list: List<Photo>): Photo =
        list.minWith(compareBy<Photo>({ if (it.media.relPath.startsWith("DCIM", true)) 0 else 1 }, { it.media.dateTaken }))

    /** For look-alikes keep the sharpest-looking one: most pixels, then biggest file. */
    private fun bestShot(list: List<Photo>): Photo =
        list.maxWith(compareBy<Photo>({ it.media.width.toLong() * it.media.height }, { it.media.size }))

    fun sha256(resolver: ContentResolver, uri: Uri): String? {
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            val input = resolver.openInputStream(uri) ?: return null
            input.use {
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = it.read(buf)
                    if (n < 0) break
                    digest.update(buf, 0, n)
                }
            }
            digest.digest().joinToString("") { b -> "%02x".format(b) }
        } catch (_: Exception) { null }
    }
}
