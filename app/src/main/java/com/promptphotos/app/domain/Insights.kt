package com.promptphotos.app.domain

/**
 * Smart albums built from on-device labels (Google ML Kit) and media metadata.
 * There is no face recognition or location lookup: "People" means photos whose labels
 * suggest people (selfie, smile, crowd…), not recognised individuals.
 */
data class SmartAlbum(
    val key: String,
    val name: String,
    val description: String,
    val needsScan: Boolean,
    val matches: (Photo) -> Boolean,
)

object SmartAlbums {
    private fun labels(vararg words: String): (Photo) -> Boolean {
        val set = words.toSet()
        return { p -> !p.media.isVideo && p.labelSet(0.6f).any { it in set } }
    }

    val ALL: List<SmartAlbum> = listOf(
        SmartAlbum(
            "people", "People", "Photos labelled selfie, smile, crowd and similar. No face recognition.", true,
            labels("selfie", "smile", "crowd", "team", "baby", "bride", "child", "person", "people", "dance", "fun", "event", "party"),
        ),
        SmartAlbum(
            "nature", "Nature", "Plants, flowers, sky, mountains, water.", true,
            labels("plant", "flower", "tree", "sky", "mountain", "lake", "river", "forest", "garden", "waterfall", "sunset", "cloud", "grass", "leaf", "petal", "rock", "field", "jungle", "flora"),
        ),
        SmartAlbum(
            "food", "Food", "Meals, drinks and desserts.", true,
            labels("food", "cuisine", "dessert", "cake", "pizza", "bread", "fruit", "vegetable", "coffee", "drink", "juice", "meal", "sushi", "noodle", "cookie", "dish", "tableware", "cutlery", "pasta", "sandwich", "salad", "soup", "icing", "chocolate", "wine", "beer", "cup"),
        ),
        SmartAlbum(
            "travel", "Travel", "Beaches, landmarks, cities and journeys.", true,
            labels("beach", "sea", "ocean", "bridge", "monument", "skyscraper", "tower", "temple", "castle", "building", "airplane", "boat", "train", "road", "city", "church", "palace", "statue", "ruins", "mountain", "lighthouse", "harbor", "pier", "desert", "snow", "waterfall"),
        ),
        SmartAlbum(
            "pets", "Pets & animals", "Dogs, cats, birds and other animals.", true,
            labels("dog", "cat", "bird", "pet", "horse", "fish", "rabbit", "butterfly", "insect", "cattle", "duck", "bear", "zoo", "turtle", "monkey"),
        ),
        SmartAlbum(
            "documents", "Documents", "Photos with a lot of readable text: receipts, notes, pages.", true,
        ) { p ->
            !p.media.isVideo && !p.media.isScreenshot &&
                (p.kind == "document" || p.labelSet(0.6f).any { it in setOf("receipt", "paper", "menu", "poster") })
        },
        SmartAlbum("screenshots", "Screenshots", "Found from the folder and file name.", false) { it.media.isScreenshot },
        SmartAlbum("videos", "Videos", "Every video in the chosen folders.", false) { it.media.isVideo },
    )

    fun byKey(key: String) = ALL.firstOrNull { it.key == key }
}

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
