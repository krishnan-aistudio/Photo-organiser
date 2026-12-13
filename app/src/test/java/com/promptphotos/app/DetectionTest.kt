/*
  FILE OVERVIEW
  JVM unit tests for duplicate and look-alike detection (domain/Detection.kt): hash-based copies,
  time window, shape and distance rules, confidence labels, keeper suggestions and dHash.
*/

package com.promptphotos.app

import com.promptphotos.app.domain.Confidence
import com.promptphotos.app.domain.Detection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests for Detection. */
class DetectionTest {

    // Test: Empty library has no groups.
    @Test fun emptyLibraryHasNoGroups() {
        assertTrue(Detection.exactGroups(emptyList()) { null }.isEmpty())
        assertTrue(Detection.similarGroups(emptyList(), emptySet()).isEmpty())
    }

    // Test: One photo has no groups.
    @Test fun onePhotoHasNoGroups() {
        val p = Fx.photo(Fx.media(1), dhash = 5L, sharp = 300.0)
        assertTrue(Detection.exactGroups(listOf(p)) { "abc" }.isEmpty())
        assertTrue(Detection.similarGroups(listOf(p), emptySet()).isEmpty())
    }

    // Test: Exact duplicates need matching content hash.
    @Test fun exactDuplicatesNeedMatchingContentHash() {
        val a = Fx.photo(Fx.media(1, size = 500, path = "DCIM/Camera/"))
        val b = Fx.photo(Fx.media(2, size = 500, path = "WhatsApp/Media/", name = "other-name.jpg"))
        val c = Fx.photo(Fx.media(3, size = 500, path = "Download/"))
        val hashes = mapOf(a.media.uri to "h1", b.media.uri to "h1", c.media.uri to "h2")
        val groups = Detection.exactGroups(listOf(a, b, c)) { hashes[it.uri] }
        assertEquals(1, groups.size)
        assertEquals(setOf(a, b), groups[0].items.toSet())
        assertEquals(Confidence.EXACT, groups[0].confidence)
        assertEquals(500L, groups[0].reclaimableBytes)
    }

    // Test: Same size different bytes are not duplicates.
    @Test fun sameSizeDifferentBytesAreNotDuplicates() {
        val a = Fx.photo(Fx.media(1, size = 500))
        val b = Fx.photo(Fx.media(2, size = 500))
        assertTrue(Detection.exactGroups(listOf(a, b)) { if (it.id == 1L) "x" else "y" }.isEmpty())
    }

    // Test: Same name is never enough.
    @Test fun sameNameIsNeverEnough() {
        val a = Fx.photo(Fx.media(1, size = 500, name = "same.jpg"))
        val b = Fx.photo(Fx.media(2, size = 600, name = "same.jpg"))
        assertTrue(Detection.exactGroups(listOf(a, b)) { "identical" }.isEmpty())
    }

    // Test: Unknown hashes are left out.
    @Test fun unknownHashesAreLeftOut() {
        val a = Fx.photo(Fx.media(1, size = 500))
        val b = Fx.photo(Fx.media(2, size = 500))
        assertTrue(Detection.exactGroups(listOf(a, b)) { null }.isEmpty())
    }

    // Test: Only same size files are hash candidates.
    @Test fun onlySameSizeFilesAreHashCandidates() {
        val list = listOf(Fx.media(1, size = 10), Fx.media(2, size = 10), Fx.media(3, size = 11), Fx.media(4, size = 0), Fx.media(5, size = 0))
        assertEquals(setOf(1L, 2L), Detection.hashCandidates(list).map { it.id }.toSet())
    }

    // Test: Best copy prefers camera folder then oldest.
    @Test fun bestCopyPrefersCameraFolderThenOldest() {
        val newerCamera = Fx.photo(Fx.media(1, date = 2000, path = "DCIM/Camera/"))
        val olderDownload = Fx.photo(Fx.media(2, date = 1000, path = "Download/"))
        assertEquals(newerCamera, Detection.bestCopy(listOf(olderDownload, newerCamera)).first)
    }

    // Test: Similar photos taken close together are grouped.
    @Test fun similarPhotosTakenCloseTogetherAreGrouped() {
        val base = 0b1010_1100_1111_0000L
        val a = Fx.photo(Fx.media(1, date = 0), dhash = base, sharp = 100.0)
        val b = Fx.photo(Fx.media(2, date = 60_000), dhash = base xor 0b111, sharp = 400.0) // 3 bits apart
        val groups = Detection.similarGroups(listOf(a, b), emptySet())
        assertEquals(1, groups.size)
        assertEquals(b, groups[0].keep) // sharper one is suggested
        assertEquals(Confidence.HIGH, groups[0].confidence)
        assertFalse(groups[0].exact)
    }

    // Test: Similar but different photos are not grouped.
    @Test fun similarButDifferentPhotosAreNotGrouped() {
        val a = Fx.photo(Fx.media(1, date = 0), dhash = 0L)
        val b = Fx.photo(Fx.media(2, date = 1000), dhash = 0xFFFFL) // 16 bits apart
        assertTrue(Detection.similarGroups(listOf(a, b), emptySet()).isEmpty())
    }

    // Test: Look alikes far apart in time are not grouped.
    @Test fun lookAlikesFarApartInTimeAreNotGrouped() {
        val a = Fx.photo(Fx.media(1, date = 0), dhash = 1L)
        val b = Fx.photo(Fx.media(2, date = Detection.SIMILAR_WINDOW_MS + 1), dhash = 1L)
        assertTrue(Detection.similarGroups(listOf(a, b), emptySet()).isEmpty())
    }

    // Test: Different shapes are not grouped.
    @Test fun differentShapesAreNotGrouped() {
        val a = Fx.photo(Fx.media(1, date = 0, w = 4000, h = 3000), dhash = 1L)
        val b = Fx.photo(Fx.media(2, date = 10, w = 1080, h = 1920), dhash = 1L)
        assertTrue(Detection.similarGroups(listOf(a, b), emptySet()).isEmpty())
    }

    // Test: Possible confidence for looser matches.
    @Test fun possibleConfidenceForLooserMatches() {
        val a = Fx.photo(Fx.media(1, date = 0), dhash = 0L, sharp = 500.0)
        val b = Fx.photo(Fx.media(2, date = 10), dhash = 0b111_1111L) // 7 bits apart
        assertEquals(Confidence.POSSIBLE, Detection.similarGroups(listOf(a, b), emptySet()).single().confidence)
    }

    // Test: Exact copies are not also similar.
    @Test fun exactCopiesAreNotAlsoSimilar() {
        val a = Fx.photo(Fx.media(1, date = 0), dhash = 1L)
        val b = Fx.photo(Fx.media(2, date = 10), dhash = 1L)
        assertTrue(Detection.similarGroups(listOf(a, b), setOf(a.media.uri)).isEmpty())
    }

    // Test: Videos are not compared for similarity.
    @Test fun videosAreNotComparedForSimilarity() {
        val a = Fx.photo(Fx.media(1, mime = "video/mp4"), dhash = 1L)
        val b = Fx.photo(Fx.media(2, mime = "video/mp4"), dhash = 1L)
        assertTrue(Detection.similarGroups(listOf(a, b), emptySet()).isEmpty())
    }

    // Test: D hash of flat image is zero and distance counts.
    @Test fun dHashOfFlatImageIsZeroAndDistanceCounts() {
        assertEquals(0L, Detection.dHash(IntArray(72) { 100 }))
        val gradient = IntArray(72) { i -> 255 - (i % 9) * 20 } // every pixel brighter than its right neighbour
        assertEquals(-1L, Detection.dHash(gradient))
        assertEquals(64, Detection.distance(0L, -1L))
        assertEquals(1.0, Detection.similarity(42L, 42L), 0.0)
    }
}
