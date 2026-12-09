package com.promptphotos.app.domain

/** Splits the accessible media into categories. Only counts media this app can see. */
data class MediaBreakdown(
    val photoCount: Int,
    val videoCount: Int,
    val screenshotCount: Int,
    val photoBytes: Long,
    val videoBytes: Long,
    val screenshotBytes: Long,
) {
    val totalBytes: Long get() = photoBytes + videoBytes + screenshotBytes
    val totalCount: Int get() = photoCount + videoCount + screenshotCount

    companion object {
        fun of(items: List<MediaItem>): MediaBreakdown {
            var pc = 0; var vc = 0; var sc = 0
            var pb = 0L; var vb = 0L; var sb = 0L
            for (m in items) when {
                m.isVideo -> { vc++; vb += m.size }
                m.isScreenshot -> { sc++; sb += m.size }
                else -> { pc++; pb += m.size }
            }
            return MediaBreakdown(pc, vc, sc, pb, vb, sb)
        }
    }
}

/** Phone storage from the system (StatFs). Null fields mean it could not be read. */
data class DeviceStorage(val totalBytes: Long, val freeBytes: Long) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0)
    val usedFraction: Float get() = if (totalBytes <= 0) 0f else usedBytes / totalBytes.toFloat()

    /** Used space that is not media this app can see: apps, system and other files. */
    fun otherUsed(media: MediaBreakdown): Long = (usedBytes - media.totalBytes).coerceAtLeast(0)
}

/** Everything the dashboard, clean-up and insights screens show, worked out in one pass. */
data class Analysis(
    val breakdown: MediaBreakdown = MediaBreakdown(0, 0, 0, 0, 0, 0),
    val exact: List<DupGroup> = emptyList(),
    val similar: List<DupGroup> = emptyList(),
    val large: List<Photo> = emptyList(),
    val blurred: List<Photo> = emptyList(),
    val lowSharpness: List<Photo> = emptyList(),
    val clearCount: Int = 0,
    val screenshots: List<Photo> = emptyList(),
    /** Same-size files whose content hash is not known yet. */
    val pendingHash: Int = 0,
    /** Photos not yet fingerprinted for similarity and sharpness. */
    val pendingScan: Int = 0,
    val ready: Boolean = false,
) {
    val exactFiles: Int get() = exact.sumOf { it.items.size - 1 }
    val exactBytes: Long get() = exact.sumOf { it.reclaimableBytes }
    val similarFiles: Int get() = similar.sumOf { it.items.size }
    val similarBytes: Long get() = similar.sumOf { it.reclaimableBytes }
    val largeBytes: Long get() = large.sumOf { it.media.size }
    val blurredBytes: Long get() = blurred.sumOf { it.media.size }

    companion object {
        fun compute(photos: List<Photo>, sha: (MediaItem) -> String?, largeThreshold: Long): Analysis {
            val exact = Detection.exactGroups(photos, sha)
            val inExact = exact.flatMap { g -> g.items.map { it.media.uri } }.toSet()
            val similar = Detection.similarGroups(photos, inExact)
            val blurred = ArrayList<Photo>()
            val low = ArrayList<Photo>()
            var clear = 0
            for (p in photos) {
                if (p.media.isVideo || p.media.isScreenshot) continue
                when (ImageQuality.classify(p.info?.sharpness)) {
                    Sharpness.BLURRED -> blurred += p
                    Sharpness.LOW -> low += p
                    Sharpness.CLEAR -> clear++
                    null -> {}
                }
            }
            val pendingHash = Detection.hashCandidates(photos.map { it.media }).count { sha(it) == null }
            return Analysis(
                breakdown = MediaBreakdown.of(photos.map { it.media }),
                exact = exact,
                similar = similar,
                large = photos.filter { it.media.size >= largeThreshold }.sortedByDescending { it.media.size },
                blurred = blurred.sortedBy { it.info?.sharpness },
                lowSharpness = low.sortedBy { it.info?.sharpness },
                clearCount = clear,
                screenshots = photos.filter { it.media.isScreenshot }.sortedByDescending { it.media.dateTaken },
                pendingHash = pendingHash,
                pendingScan = photos.count { !it.media.isVideo && (it.info?.dhash == null || it.info.sharpness == null) },
                ready = true,
            )
        }
    }
}

/** Safety rules for deletion. */
object DeleteGuard {
    /** Groups in which every item is selected, so nothing would be left. */
    fun fullyDeletedGroups(selection: Set<String>, groups: List<DupGroup>): List<DupGroup> =
        groups.filter { g -> g.items.isNotEmpty() && g.items.all { it.media.uri in selection } }

    /** Everything in the group except the suggested keeper. */
    fun allButBest(g: DupGroup): Set<String> = g.items.filter { it !== g.keep }.map { it.media.uri }.toSet()
}

/** One clean-up suggestion. Nothing is ever deleted without the user picking and confirming. */
data class Recommendation(
    val key: String,
    val title: String,
    val detail: String,
    val uris: Set<String>,
    val bytes: Long,
) {
    val count: Int get() = uris.size
}

/**
 * Storage figures for the insights dashboard. Category sizes can overlap (a screenshot can
 * also be a document), so [recoverableBytes] is worked out over the union of all suggested
 * files: each file is counted once however many suggestions it appears in.
 */
data class StorageReport(
    val photoBytes: Long,
    val videoBytes: Long,
    val screenshotBytes: Long,
    val duplicateBytes: Long,
    val similarBytes: Long,
    val largeBytes: Long,
    val documentBytes: Long,
    val recommendations: List<Recommendation>,
    val recoverableBytes: Long,
    val recoverableCount: Int,
)

object StorageInsights {
    const val OLD_SCREENSHOT_DAYS = 90
    private const val DAY = 24 * 60 * 60 * 1000L

    fun compute(photos: List<Photo>, a: Analysis, largeThreshold: Long, now: Long = System.currentTimeMillis()): StorageReport {
        val size = HashMap<String, Long>(photos.size * 2)
        photos.forEach { size[it.media.uri] = it.media.size }
        fun bytes(uris: Set<String>) = uris.sumOf { size[it] ?: 0L }

        val dupExtras = a.exact.flatMap { g -> g.items.filter { it !== g.keep } }.map { it.media.uri }.toSet()
        val similarExtras = a.similar.flatMap { g -> g.items.filter { it !== g.keep } }.map { it.media.uri }.toSet()
        val largeVideos = photos.filter { it.media.isVideo && it.media.size >= largeThreshold }.map { it.media.uri }.toSet()
        val oldShots = photos.filter { it.inCategory(Category.SCREENSHOTS) && now - it.media.dateTaken > OLD_SCREENSHOT_DAYS * DAY }
            .map { it.media.uri }.toSet()
        val blurry = a.blurred.map { it.media.uri }.toSet()

        val recs = listOf(
            Recommendation("duplicates", "Review duplicate photos", "Extra identical copies; one of each is kept.", dupExtras, bytes(dupExtras)),
            Recommendation("large_videos", "Review large videos", "Videos of ${formatBytes(largeThreshold)} or more.", largeVideos, bytes(largeVideos)),
            Recommendation("old_screenshots", "Review old screenshots", "Screenshots older than $OLD_SCREENSHOT_DAYS days.", oldShots, bytes(oldShots)),
            Recommendation("blurry", "Review blurry photos", "Photos the sharpness estimate flags as potentially blurred.", blurry, bytes(blurry)),
            Recommendation("similar", "Review similar images", "Look-alike shots other than the recommended one.", similarExtras, bytes(similarExtras)),
        ).filter { it.count > 0 }

        val union = HashSet<String>()
        recs.forEach { union += it.uris }
        val docs = photos.filter { !it.media.isVideo && (it.inCategory(Category.DOCUMENTS) || it.inCategory(Category.RECEIPTS)) }
        return StorageReport(
            photoBytes = a.breakdown.photoBytes,
            videoBytes = a.breakdown.videoBytes,
            screenshotBytes = photos.filter { it.inCategory(Category.SCREENSHOTS) }.sumOf { it.media.size },
            duplicateBytes = bytes(dupExtras),
            similarBytes = bytes(similarExtras),
            largeBytes = a.largeBytes,
            documentBytes = docs.sumOf { it.media.size },
            recommendations = recs,
            recoverableBytes = bytes(union),
            recoverableCount = union.size,
        )
    }
}
