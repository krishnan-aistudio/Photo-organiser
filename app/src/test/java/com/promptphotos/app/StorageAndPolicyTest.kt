/*
  FILE OVERVIEW
  JVM unit tests for incremental-scan rules (IndexPolicy), the folder scope filter and formatting.
*/

package com.promptphotos.app

import com.promptphotos.app.domain.Analysis
import com.promptphotos.app.domain.BestPhoto
import com.promptphotos.app.domain.Categoriser
import com.promptphotos.app.domain.Detection
import com.promptphotos.app.domain.Exposure
import com.promptphotos.app.domain.ImageQuality
import com.promptphotos.app.domain.IndexInfo
import com.promptphotos.app.domain.IndexPolicy
import com.promptphotos.app.domain.Photo
import com.promptphotos.app.domain.QualityScore
import com.promptphotos.app.domain.StorageInsights
import com.promptphotos.app.domain.StoredState
import com.promptphotos.app.domain.VisualSort
import com.promptphotos.app.domain.brightness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests for IndexPolicy, Scope and formatting helpers. */
class StorageAndPolicyTest {
    private val MB = 1024L * 1024
    private val DAY = 24 * 60 * 60 * 1000L

    // ---------------------------------------------------------------- storage

    // Test: Recoverable storage counts each file once.
    @Test fun recoverableStorageCountsEachFileOnce() {
        val now = 1_800_000_000_000L
        // Two old screenshots that are exact copies: one is in two suggestions but counted once.
        val shotA = Photo(Fx.media(1, size = 2 * MB, path = "Pictures/Screenshots/", date = now - 200 * DAY), IndexInfo(emptyList(), "", 1, 0L, 10.0))
        val shotB = Photo(Fx.media(2, size = 2 * MB, path = "Pictures/Screenshots/", date = now - 201 * DAY), IndexInfo(emptyList(), "", 1, 0L, 10.0))
        val video = Photo(Fx.media(3, size = 200 * MB, mime = "video/mp4", date = now), null)
        val blurry = Photo(Fx.media(4, size = 3 * MB, date = now), IndexInfo(emptyList(), "", 1, 0L, 10.0))
        val photos = listOf(shotA, shotB, video, blurry)
        val sha = mapOf(shotA.media.uri to "same", shotB.media.uri to "same")
        val a = Analysis.compute(photos, { sha[it.uri] }, 100 * MB)
        val r = StorageInsights.compute(photos, a, 100 * MB, now)

        val byKey = r.recommendations.associateBy { it.key }
        assertEquals(1, byKey.getValue("duplicates").count)
        assertEquals(2, byKey.getValue("old_screenshots").count)
        assertEquals(1, byKey.getValue("blurry").count) // screenshots are never judged on sharpness
        assertEquals(1, byKey.getValue("large_videos").count)
        // Sum of the suggestions would be 2 + 4 + 3 + 200 MB; the union is 2 + 2 + 3 + 200 MB.
        assertEquals(207 * MB, r.recoverableBytes)
        assertEquals(4, r.recoverableCount)
        assertEquals(4 * MB, r.screenshotBytes)
        assertEquals(2 * MB, r.duplicateBytes)
    }

    // Test: No suggestions means nothing recoverable.
    @Test fun noSuggestionsMeansNothingRecoverable() {
        val p = Photo(Fx.media(1), null)
        val r = StorageInsights.compute(listOf(p), Analysis.compute(listOf(p), { null }, 100 * MB), 100 * MB)
        assertTrue(r.recommendations.isEmpty())
        assertEquals(0L, r.recoverableBytes)
    }

    // ---------------------------------------------------------------- incremental scanning

    private fun state(
        indexed: Long = 5, modified: Long = 1_700_000_001, fp: Boolean = true, sharp: Boolean = true, bright: Boolean = true,
        algo: Int = Detection.ALGORITHM_VERSION, smart: Int = Categoriser.VERSION, deep: Long = 0,
    ) = StoredState(indexed, modified, fp, sharp, bright, algo, smart, deep)

    // Test: After Stop, a new-photo scan only takes files added or changed since.
    @Test fun stoppedScanLeavesOlderFiles() {
        val stop = 1_800_000_000_000L
        val old = Fx.media(1).copy(dateAdded = stop - 60_000, dateModified = stop / 1000 - 60)
        assertTrue(IndexPolicy.sinceStop(old, 0L))
        assertFalse(IndexPolicy.sinceStop(old, stop))
        // Copied to the phone after Stop (keeps its old date), or edited after it.
        assertTrue(IndexPolicy.sinceStop(old.copy(dateAdded = stop + 5_000), stop))
        assertTrue(IndexPolicy.sinceStop(old.copy(dateModified = stop / 1000 + 5), stop))
    }

    // Test: New items are processed once.
    @Test fun newItemsAreProcessedOnce() {
        val m = Fx.media(1) // dateModified = 1_700_000_001
        assertTrue(IndexPolicy.needsIndex(null, m))
        assertTrue(IndexPolicy.needsFullIndex(null, m))
        // After processing, nothing is done again.
        assertFalse(IndexPolicy.needsIndex(state(), m))
        assertFalse(IndexPolicy.needsSmart(state(), m))
    }

    // Test: Changed files are processed again.
    @Test fun changedFilesAreProcessedAgain() {
        val m = Fx.media(1)
        val s = state(modified = 1_600_000_000)
        assertTrue(IndexPolicy.needsIndex(s, m))
        assertTrue(IndexPolicy.needsFullIndex(s, m))
        assertFalse(IndexPolicy.needsSmart(s, m)) // waits for the fresh analysis first
    }

    // Test: Older methods only redo the missing part.
    @Test fun olderMethodsOnlyRedoTheMissingPart() {
        val m = Fx.media(1)
        val old = state(bright = false, algo = 2)
        assertTrue(IndexPolicy.needsIndex(old, m))
        assertFalse(IndexPolicy.needsFullIndex(old, m)) // labels and text are kept
        assertTrue(IndexPolicy.needsSmart(state(smart = 0), m))
    }

    // Test: Videos do not need photo fingerprints.
    @Test fun videosDoNotNeedPhotoFingerprints() {
        val v = Fx.media(1, mime = "video/mp4")
        assertFalse(IndexPolicy.needsIndex(state(fp = false, sharp = false, bright = false), v))
        assertFalse(IndexPolicy.needsDeepText(state(), v, "x".repeat(100)))
    }

    // Test: Deep text only for screenshots and text and only once.
    @Test fun deepTextOnlyForScreenshotsAndTextAndOnlyOnce() {
        assertTrue(IndexPolicy.needsDeepText(state(), Fx.media(1, path = "Pictures/Screenshots/"), ""))
        // Even a few garbled letters from the small thumbnail are worth a larger read.
        assertTrue(IndexPolicy.needsDeepText(state(), Fx.media(2), "4MM PHIILL"))
        assertTrue(IndexPolicy.needsDeepText(state(), Fx.media(4), "", labels = listOf("Paper")))
        assertFalse(IndexPolicy.needsDeepText(state(), Fx.media(3), ""))
        assertFalse(IndexPolicy.needsDeepText(state(), Fx.media(3), "i -"))
        assertFalse(IndexPolicy.needsDeepText(state(deep = 9), Fx.media(1, path = "Pictures/Screenshots/"), ""))
    }

    // Test: The scan reads text only in pictures likely to carry it, once per file version.
    @Test fun scanReadsTextOnlyInTextLikePicturesOnce() {
        assertTrue(IndexPolicy.needsScanText(state(), Fx.media(1, path = "Pictures/Screenshots/"), emptyList()))
        assertTrue(IndexPolicy.needsScanText(state(), Fx.media(1), listOf("Receipt")))
        assertTrue(IndexPolicy.needsScanText(state(), Fx.media(1), listOf("Newspaper")))
        assertTrue(IndexPolicy.needsScanText(state(), Fx.media(1, path = "WhatsApp/Media/WhatsApp Images/"), emptyList()))
        assertTrue(IndexPolicy.needsScanText(state(), Fx.media(1, path = "Download/", name = "Aadhaar_front.jpg"), emptyList()))
        assertTrue(IndexPolicy.needsScanText(state(), Fx.media(1, name = "eticket-PNR.jpg"), emptyList()))
        // A camera photo of people or places is skipped.
        assertFalse(IndexPolicy.needsScanText(state(), Fx.media(1), listOf("Smile", "Sky")))
        assertFalse(IndexPolicy.needsScanText(state(modified = 1), Fx.media(1, path = "Pictures/Screenshots/"), emptyList()))
        // Already read, changed since analysis (above), not analysed yet, or a video: no.
        assertFalse(IndexPolicy.needsScanText(state(deep = 9), Fx.media(1, path = "Pictures/Screenshots/"), emptyList()))
        // Read again once after a text language was added (at time 10), not again after that.
        assertTrue(IndexPolicy.needsScanText(state(deep = 9), Fx.media(1, path = "Pictures/Screenshots/"), emptyList(), readAgainBefore = 10))
        assertFalse(IndexPolicy.needsScanText(state(deep = 11), Fx.media(1, path = "Pictures/Screenshots/"), emptyList(), readAgainBefore = 10))
        // A camera-folder photo whose text was read on request is read again too, once.
        assertTrue(IndexPolicy.needsScanText(state(deep = 9), Fx.media(1), emptyList(), readAgainBefore = 10))
        assertFalse(IndexPolicy.needsScanText(state(), Fx.media(1), emptyList(), readAgainBefore = 10))
        assertFalse(IndexPolicy.needsScanText(null, Fx.media(1, path = "Pictures/Screenshots/"), emptyList()))
        assertFalse(IndexPolicy.needsScanText(state(), Fx.media(1, mime = "video/mp4", path = "Pictures/Screenshots/"), emptyList()))
    }

    // Test: With Smart scan, a WhatsApp or Download picture the model is sure is a plain photo (food,
    // scenery, a selfie) isn't read (user rule 2026-12-19); bills, papers, cards and memes still are, and so are
    // screenshots, paper-like labels and document names, whatever the model says.
    @Test fun plainPhotosInChatFoldersAreNotRead() {
        val wa = Fx.media(1, path = "WhatsApp/Media/WhatsApp Images/")
        val food = VisualSort.toStored(listOf("food" to 0.9f))
        assertFalse(IndexPolicy.needsScanText(state(), wa, emptyList(), visual = food))
        assertFalse(IndexPolicy.needsScanText(state(), Fx.media(1, path = "Download/"), emptyList(), visual = VisualSort.toStored(listOf("nature" to 0.8f))))
        // Not sure enough, or a picture with text by nature: read.
        assertTrue(IndexPolicy.needsScanText(state(), wa, emptyList(), visual = VisualSort.toStored(listOf("food" to 0.6f))))
        for (g in listOf("bills", "documents", "id_cards", "medical", "memes", "wishes", "qr_codes", "other"))
            assertTrue(g, IndexPolicy.needsScanText(state(), wa, emptyList(), visual = VisualSort.toStored(listOf(g to 0.9f))))
        // A bill on a dinner table: the paper label still has it read.
        assertTrue(IndexPolicy.needsScanText(state(), wa, listOf("Receipt"), visual = food))
        assertTrue(IndexPolicy.needsScanText(state(), Fx.media(1, path = "Pictures/Screenshots/"), emptyList(), visual = food))
        assertTrue(IndexPolicy.needsScanText(state(), Fx.media(1, path = "Download/", name = "invoice_march.jpg"), emptyList(), visual = food))
    }

    // Test: Pictures that are only in a WhatsApp/Telegram/Download folder get a quick text check first.
    @Test fun folderOnlyPicturesGetAQuickTextCheckFirst() {
        assertTrue(IndexPolicy.quickCheckFirst(Fx.media(1, path = "WhatsApp/Media/WhatsApp Images/"), emptyList()))
        assertTrue(IndexPolicy.quickCheckFirst(Fx.media(1, path = "Download/"), listOf("Smile")))
        // Screenshots, paper-like labels and document words in the name or folder always get the large read.
        assertFalse(IndexPolicy.quickCheckFirst(Fx.media(1, path = "Pictures/Screenshots/"), emptyList()))
        assertFalse(IndexPolicy.quickCheckFirst(Fx.media(1, path = "WhatsApp/Media/WhatsApp Images/"), listOf("Receipt")))
        assertFalse(IndexPolicy.quickCheckFirst(Fx.media(1, path = "Download/", name = "Aadhaar_front.jpg"), emptyList()))
        assertFalse(IndexPolicy.quickCheckFirst(Fx.media(1, path = "WhatsApp/Media/WhatsApp Documents/"), emptyList()))
        // A camera photo is not read at all, so no check either.
        assertFalse(IndexPolicy.quickCheckFirst(Fx.media(1), emptyList()))
        // A few letters on the thumbnail are enough for the large read.
        assertFalse(IndexPolicy.quickTextFound(""))
        assertFalse(IndexPolicy.quickTextFound("~ ."))
        assertTrue(IndexPolicy.quickTextFound("Total 250"))
    }

    // ---------------------------------------------------------------- quality

    // Test: Brightness and exposure.
    @Test fun brightnessAndExposure() {
        val (mean, clipped) = ImageQuality.brightness(intArrayOf(0, 0, 255, 255))
        assertEquals(127.5, mean, 0.01); assertEquals(1.0, clipped, 0.001)
        assertEquals(Exposure.DARK, QualityScore.exposure(30.0, 0.0))
        assertEquals(Exposure.BRIGHT, QualityScore.exposure(230.0, 0.0))
        assertEquals(Exposure.GOOD, QualityScore.exposure(120.0, 0.05))
        assertEquals(Exposure.BRIGHT, QualityScore.exposure(170.0, 0.4))
    }

    // Test: Score rewards sharp well exposed photos.
    @Test fun scoreRewardsSharpWellExposedPhotos() {
        val good = QualityScore.score(QualityScore.sharpnessPart(900.0), QualityScore.exposurePart(125.0, 0.01), QualityScore.resolutionPart(12_000_000))
        val bad = QualityScore.score(QualityScore.sharpnessPart(30.0), QualityScore.exposurePart(25.0, 0.5), QualityScore.resolutionPart(1_000_000))
        assertTrue(good >= 90); assertTrue(bad <= 20)
    }

    // Test: Best photo reason explains the choice.
    @Test fun bestPhotoReasonExplainsTheChoice() {
        val sharpBright = Photo(Fx.media(1), IndexInfo(emptyList(), "", 1, 0L, 900.0, 128.0, 0.01))
        val blurDark = Photo(Fx.media(2), IndexInfo(emptyList(), "", 1, 0L, 200.0, 45.0, 0.3))
        val (keep, why) = Detection.bestShot(listOf(blurDark, sharpBright))
        assertEquals(sharpBright, keep)
        assertEquals("Recommended because this photo is sharper and better exposed.", why)
        assertEquals("The only photo in the group.", BestPhoto.reason(keep, emptyList()))
    }
}
