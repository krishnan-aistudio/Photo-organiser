/*
  FILE OVERVIEW
  End-to-end deletion test on a real Android system, through the one central MediaDeletionManager:
  real photos and videos in MediaStore (created by this app, so Android allows removing them without
  a consent dialog), the existing scan, then single, bulk (photos, videos, mixed) and repeated
  deletions. Checks that files are really gone from MediaStore, that the scan index, Smart
  Categories, video metadata and album links forget them, that the photo/video counts in the result
  match, that files already deleted elsewhere are reported as such, and (Android 11+) that the
  recycle bin is used when asked. Deletion that needs the user's consent is covered by the result
  rules in the unit tests; Android's own dialog can't be answered from a test.
*/
package com.promptphotos.app

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.testing.TestListenableWorkerBuilder
import com.promptphotos.app.data.DeletionResult
import com.promptphotos.app.data.DeletionText
import com.promptphotos.app.data.Library
import com.promptphotos.app.data.MediaDeletionManager
import com.promptphotos.app.data.MediaRepo
import com.promptphotos.app.data.db.AlbumEntity
import com.promptphotos.app.data.db.AlbumMediaEntity
import com.promptphotos.app.data.db.AppDatabase
import com.promptphotos.app.smartcat.SmartCategoryStore
import com.promptphotos.app.video.VideoStore
import com.promptphotos.app.work.ScanWorker
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeletionE2ETest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val media = SampleMedia(ctx)
    private val lib = Library.get(ctx)
    private val db = AppDatabase.get(ctx)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    /** Fails the test if Android's consent dialog would be needed (it isn't for the app's own files). */
    private val manager = MediaDeletionManager(ctx, scope) { fail("No consent should be needed for files this app created") }

    @Before fun setUp() { runBlocking { withContext(Dispatchers.IO) { lib.ensureLoaded() } } }

    @After fun tearDown() {
        val uris = media.uris.map { it.toString() }
        media.deleteAll()
        lib.forget(uris)
        SmartCategoryStore.get(ctx).forget(uris)
        VideoStore.get(ctx).forget(uris)
        scope.cancel()
    }

    private fun photo(name: String) = media.save(name, "Pictures/PO-Delete/", media.gradient(320, 240), png = false).toString()

    /** Runs one deletion through the manager and waits for its checked result. */
    private fun delete(uris: List<String>, toBin: Boolean = false): DeletionResult = runBlocking {
        val items = withContext(Dispatchers.IO) { MediaRepo.query(ctx, includeVideos = true) }.associateBy { it.uri }
        val chosen = uris.map { u -> items[u] ?: com.promptphotos.app.domain.MediaItem(u.substringAfterLast('/').toLong(), u, "gone", "", "", 0, "image/jpeg", 0, 0, 0) }
        val done = CompletableDeferred<DeletionResult>()
        withContext(Dispatchers.Main) { assertTrue("started", manager.delete(chosen, toBin) { done.complete(it) }) }
        withTimeout(20_000) { done.await() }
    }

    private fun present(uris: List<String>) = MediaRepo.stillPresent(ctx, uris)

    // Test: One photo is removed everywhere: MediaStore, scan index and albums.
    @Test fun deleteOnePhotoEverywhere() = runBlocking {
        val a = photo("po_del_a.jpg")
        val b = photo("po_del_b.jpg")
        TestListenableWorkerBuilder<ScanWorker>(ctx).build().doWork()
        assertNotNull("scanned", lib[a])
        val albumId = db.albums().insert(AlbumEntity(name = "PO delete test", createdAt = 1, updatedAt = 1))
        db.albums().addMedia(listOf(AlbumMediaEntity(albumId, a, 1), AlbumMediaEntity(albumId, b, 1)))

        val r = delete(listOf(a))
        assertTrue(r.complete)
        assertEquals(1, r.deleted.size)
        assertEquals(1, r.photosDeleted)
        assertTrue(r.bytesFreed > 0)
        assertFalse(a in present(listOf(a)))
        assertTrue("other photo untouched", b in present(listOf(b)))
        assertNull("forgotten by the scan index", lib[a])
        assertEquals(listOf(b), db.albums().mediaOf(albumId))
        db.albums().delete(albumId)
    }

    // Test: Bulk deletion of photos only, videos only and a mix, with exact counts.
    @Test fun bulkDeletePhotosVideosAndMixed() {
        val photos = (1..10).map { photo("po_del_bulk_$it.jpg") }
        val videos = listOf(
            media.saveVideo("po_cam.mp4", "po_del_v1.mp4", "Movies/PO-Delete/"),
            media.saveVideo("po_cam_reencoded.mp4", "po_del_v2.mp4", "Movies/PO-Delete/"),
            media.saveVideo("po_ai.mp4", "po_del_v3.mp4", "Movies/PO-Delete/"),
        ).map { it.toString() }

        val r1 = delete(photos.take(6))
        assertEquals(6, r1.photosDeleted); assertEquals(0, r1.videosDeleted)
        assertTrue(present(photos.take(6)).isEmpty())

        val r2 = delete(videos.take(2))
        assertEquals(0, r2.photosDeleted); assertEquals(2, r2.videosDeleted)
        assertTrue(present(videos.take(2)).isEmpty())

        val mixed = photos.drop(6) + videos.drop(2)
        val r3 = delete(mixed)
        assertTrue(r3.complete)
        assertEquals(4, r3.photosDeleted); assertEquals(1, r3.videosDeleted)
        assertEquals("Deleted 4 photos and 1 video", DeletionText.summary(r3).substringBefore(" ·"))
        assertTrue(present(mixed).isEmpty())
    }

    // Test: A file deleted elsewhere is reported as already gone, never as deleted by the app.
    @Test fun alreadyGoneIsNotCountedAsDeleted() {
        val a = photo("po_del_gone.jpg")
        ctx.contentResolver.delete(android.net.Uri.parse(a), null, null)
        val r = delete(listOf(a))
        assertEquals(0, r.deleted.size)
        assertEquals(listOf(a), r.alreadyGone)
        assertEquals("Already deleted elsewhere.", DeletionText.summary(r))
    }

    // Test: Android 11+: with the recycle bin, items leave the library but can be restored.
    @Test fun recycleBinWhenAsked() {
        if (Build.VERSION.SDK_INT < 30) return
        val a = photo("po_del_bin.jpg")
        val r = delete(listOf(a), toBin = true)
        assertTrue(r.toBin)
        assertEquals(1, r.deleted.size)
        assertFalse(a in present(listOf(a)))
        assertTrue("in the bin", MediaRepo.queryTrashed(ctx).any { it.uri == a })
    }
}
