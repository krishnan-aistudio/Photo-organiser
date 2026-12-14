/*
  FILE OVERVIEW
  End-to-end video test on a real Android system: real MP4 files in MediaStore -> the existing scan
  -> VideoWorker (MediaMetadataRetriever + metadata boxes) -> Room. Checks metadata, categories
  (camera folder, AI from XMP provenance, no false categories), a damaged file flagged as unreadable,
  re-encoded copy found for review, no repeated work, resume positions, and that deleted videos are
  forgotten.
*/
package com.promptphotos.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.ListenableWorker
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import com.promptphotos.app.data.Library
import com.promptphotos.app.data.MediaRepo
import com.promptphotos.app.smartcat.SmartCatalog
import com.promptphotos.app.smartcat.SmartCategoryStore
import com.promptphotos.app.smartcat.SmartCategoryWorker
import com.promptphotos.app.video.VideoClassifier
import com.promptphotos.app.video.VideoReview
import com.promptphotos.app.video.VideoStore
import com.promptphotos.app.video.VideoWorker
import com.promptphotos.app.work.ScanWorker
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VideoE2ETest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val media = SampleMedia(ctx)
    private val videos = VideoStore.get(ctx)
    private val smart = SmartCategoryStore.get(ctx)

    @After fun tearDown() {
        val uris = media.uris.map { it.toString() }
        media.deleteAll()
        Library.get(ctx).forget(uris)
        smart.forget(uris)
        videos.forget(uris)
    }

    /** Stops the real background jobs a scan queues, so only this test's runs write. */
    private suspend fun quiesce() {
        val wm = WorkManager.getInstance(ctx)
        for (name in listOf(SmartCategoryWorker.NAME, VideoWorker.NAME)) {
            wm.cancelUniqueWork(name)
            for (i in 0 until 100) {
                if (wm.getWorkInfosForUniqueWorkFlow(name).first().all { it.state.isFinished }) break
                delay(100)
            }
        }
    }

    private fun scanAndIndex() = runBlocking {
        assertEquals(ListenableWorker.Result.success(), TestListenableWorkerBuilder<ScanWorker>(ctx).build().doWork())
        quiesce()
        assertEquals(ListenableWorker.Result.success(), TestListenableWorkerBuilder<VideoWorker>(ctx).build().doWork())
    }

    /** Effective video categories, as the screens show them (stored + live Large/Long/Recent). */
    private fun cats(uri: String): Set<String> {
        val m = MediaRepo.query(ctx, includeVideos = true).first { it.uri == uri }
        return smart.effectiveWith(uri, VideoClassifier.dynamicHits(m, videos.facts(uri), System.currentTimeMillis()))
    }

    @Test fun realVideosAreIndexedSortedAndReviewed() {
        val cam = media.saveVideo("po_cam.mp4", "PO_TEST_cam.mp4", "DCIM/Camera/").toString()
        val copy = media.saveVideo("po_cam_reencoded.mp4", "po_test_copy.mp4", "Movies/PO-Test/").toString()
        val ai = media.saveVideo("po_ai.mp4", "po_test_ai.mp4", "Movies/PO-Test/").toString()
        val broken = media.saveVideo("po_broken.mp4", "po_test_broken.mp4", "Movies/PO-Test/").toString()
        scanAndIndex()

        // Metadata read from the file itself.
        val f = videos.facts(cam)
        assertNotNull(f)
        assertTrue(f!!.readable)
        assertTrue("duration ${f.durationMs}", f.durationMs in 3_500..4_500)
        assertEquals(320, f.width); assertEquals(240, f.height)
        assertTrue(f.hasAudio)
        assertEquals(3, f.frames.size)
        // Damaged file: flagged, never crashes the job.
        assertFalse(videos.facts(broken)!!.readable)

        // Categories: camera folder, AI from provenance, and nothing guessed for the rest.
        assertTrue(SmartCatalog.VID_CAMERA in cats(cam))
        assertFalse(SmartCatalog.VID_AI in cats(cam))
        assertTrue(SmartCatalog.VID_AI in cats(ai))
        assertFalse(SmartCatalog.VID_CAMERA in cats(copy))
        assertFalse(SmartCatalog.VID_AI in cats(copy))
        assertTrue(SmartCatalog.VID_RECENT in cats(cam))
        assertFalse(SmartCatalog.VID_LARGE in cats(cam))

        // Review Centre: the re-encoded copy is offered next to the original, the damaged file is listed.
        val lib = Library.get(ctx)
        val all = MediaRepo.query(ctx, includeVideos = true).filter { it.isVideo }.map { lib.photo(it) }
        val r = VideoReview.compute(all, videos.allFacts(), emptyList(), System.currentTimeMillis())
        val grouped = (r.possible + r.similar).any { g -> g.items.any { it.media.uri == cam } && g.items.any { it.media.uri == copy } }
        assertTrue("re-encoded copy grouped with the original", grouped)
        assertTrue(r.unreadable.any { it.media.uri == broken })
        // Nothing is ever deleted by the analysis.
        assertEquals(4, MediaRepo.query(ctx, includeVideos = true).count { it.uri in setOf(cam, copy, ai, broken) })

        // No repeated work: a second run leaves the saved rows untouched.
        val stamp = videos.row(cam)!!.analysedAt
        runBlocking { assertEquals(ListenableWorker.Result.success(), TestListenableWorkerBuilder<VideoWorker>(ctx).build().doWork()) }
        assertEquals(stamp, videos.row(cam)!!.analysedAt)

        // Resume positions.
        videos.savePosition(cam, 2_500, 4_000) // barely started: not kept
        assertEquals(0L, videos.resumePosition(cam))
        videos.savePosition(cam, 30_000, 120_000)
        assertEquals(28_000L, videos.resumePosition(cam))

        // A deleted video is forgotten on the next run (with its resume point).
        ctx.contentResolver.delete(android.net.Uri.parse(ai), null, null)
        runBlocking { assertEquals(ListenableWorker.Result.success(), TestListenableWorkerBuilder<VideoWorker>(ctx).build().doWork()) }
        assertNull(videos.facts(ai))
        assertNotNull(videos.facts(cam))
    }
}
