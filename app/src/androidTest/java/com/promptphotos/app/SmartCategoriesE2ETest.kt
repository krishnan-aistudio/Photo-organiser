/*
  FILE OVERVIEW
  End-to-end Smart Categories test on a real Android system: real files -> scan -> Smart Categories
  worker -> Room; checks categories, AI provenance, no repeated work, manual choices surviving a full
  rescan, and that deleting a category keeps the photo.
*/

package com.promptphotos.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.ListenableWorker
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import com.promptphotos.app.work.TextReadWorker
import com.promptphotos.app.data.Library
import com.promptphotos.app.data.MediaRepo
import com.promptphotos.app.data.db.AppDatabase
import com.promptphotos.app.smartcat.ProvenanceStatus
import com.promptphotos.app.smartcat.SmartCatalog
import com.promptphotos.app.smartcat.SmartCategoryStore
import com.promptphotos.app.smartcat.SmartCategoryWorker
import com.promptphotos.app.smartcat.Source
import com.promptphotos.app.work.ScanWorker
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Smart Categories end to end on a real Android system: real files in MediaStore → the
 * existing scan (ML Kit labels + OCR) → SmartCategoryWorker (metadata + rules) → Room.
 */
@RunWith(AndroidJUnit4::class)
class SmartCategoriesE2ETest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val media = SampleMedia(ctx)
    private val store = SmartCategoryStore.get(ctx)

    @After fun tearDown() {
        val uris = media.uris.map { it.toString() }
        media.deleteAll()
        Library.get(ctx).forget(uris)
        store.forget(uris)
    }

    private fun scanAndSort() = runBlocking {
        assertEquals(ListenableWorker.Result.success(), TestListenableWorkerBuilder<ScanWorker>(ctx).build().doWork())
        // The scan reads text only in text-like pictures; read it for every test image, as "Read text in all photos" does.
        TestListenableWorkerBuilder<TextReadWorker>(ctx).setInputData(workDataOf(TextReadWorker.KEY_ALL to true)).build().doWork()
        // A finished scan queues the real background job; stop it so only this test's run writes.
        quiesce()
        assertEquals(ListenableWorker.Result.success(), TestListenableWorkerBuilder<SmartCategoryWorker>(ctx).build().doWork())
    }

    private suspend fun quiesce() {
        val wm = WorkManager.getInstance(ctx)
        wm.cancelUniqueWork(SmartCategoryWorker.NAME)
        repeat(100) {
            if (wm.getWorkInfosForUniqueWorkFlow(SmartCategoryWorker.NAME).first().all { it.state.isFinished }) return
            delay(100)
        }
    }

    // Test: Real files are sorted and user choices survive.
    @Test fun realFilesAreSortedAndUserChoicesSurvive() {
        val onam = media.save("po_test_onam.jpg", "Pictures/PO-Test/", media.textImage(1200, 900, listOf("Happy Onam", "to all our customers"), size = 80f), png = false).toString()
        val news = media.save(
            "po_test_news.jpg", "Pictures/PO-Test/",
            media.textImage(1400, 900, listOf("BREAKING NEWS", "Chief Minister announces", "new government scheme"), size = 72f), png = false,
        ).toString()
        val ai = media.saveBytes(
            "po_test_generated.png", "Pictures/PO-Test/",
            media.pngWithText(media.gradient(768, 768), "parameters", "a lighthouse at dusk\nSteps: 30, Sampler: DPM++ 2M Karras, CFG scale: 7, Seed: 1"),
            "image/png",
        ).toString()
        val plain = media.save("po_test_plain.jpg", "Pictures/PO-Test/", media.gradient(1600, 1200), png = false).toString()

        scanAndSort()
        store.ensureLoaded()
        val items = MediaRepo.query(ctx, includeVideos = false).filter { it.uri in setOf(onam, news, ai, plain) }
        assertEquals(4, items.size)
        items.forEach { assertTrue("processed ${it.name}", store.isProcessed(it.uri)) }

        val text = { u: String -> Library.get(ctx)[u]?.text?.replace("\n", " | ") }
        assertTrue("onam: ${text(onam)} → ${store.effective(onam)}", "${SmartCatalog.FESTIVALS}.onam" in store.effective(onam))
        assertTrue("news: ${text(news)} → ${store.effective(news)}", SmartCatalog.NEWS in store.effective(news))
        assertTrue("news: ${store.effective(news)}", SmartCatalog.POLITICS in store.effective(news))

        // The generated PNG declares itself; the plain picture has no provenance and is never called AI.
        assertEquals(ProvenanceStatus.CONFIRMED_AI, store.origin(ai)?.status)
        assertTrue(SmartCatalog.AI in store.effective(ai))
        assertEquals(Source.PROVENANCE, store.hitsFor(ai).first { it.key == SmartCatalog.AI }.source)
        assertEquals(ProvenanceStatus.UNKNOWN, store.origin(plain)?.status)
        assertFalse(store.effective(plain).any { it.startsWith(SmartCatalog.AI) })

        // Classifications record method and model version, one row per image and category.
        val dao = AppDatabase.get(ctx).smartCategories()
        val rows = dao.classifications().filter { it.mediaId == onam }
        assertEquals(rows.size, rows.map { it.categoryId }.toSet().size)
        assertTrue(rows.all { it.modelVersion.isNotBlank() && it.classificationSource.isNotBlank() && it.createdAt > 0 })

        // A second run has nothing to redo.
        val before = items.associate { it.uri to store.state(it.uri)!!.updatedAt }
        scanAndSort()
        assertEquals(before, items.associate { it.uri to store.state(it.uri)!!.updatedAt })

        // Manual choices persist through a full re-sort.
        store.setManual(listOf(plain), setOf(SmartCatalog.SPORTS), emptySet())
        store.setManual(listOf(onam), emptySet(), setOf(SmartCatalog.FESTIVALS))
        store.resetForRescan(origin = true)
        scanAndSort()
        assertTrue(SmartCatalog.SPORTS in store.effective(plain))
        assertFalse(store.effective(onam).any { it.startsWith(SmartCatalog.FESTIVALS) })
        assertTrue(dao.classifications().any { it.mediaId == plain && it.classificationSource == Source.MANUAL })

        // Deleting a custom category removes the category, never the photo.
        val key = store.createCustom("Test category", listOf("lighthouse"))
        store.setManual(listOf(plain), setOf(key), emptySet())
        assertTrue(key in store.effective(plain))
        store.deleteCustom(key)
        assertFalse(key in store.effective(plain))
        assertTrue(MediaRepo.query(ctx, includeVideos = false).any { it.uri == plain })
        assertNotNull(Library.get(ctx)[plain])
    }

    // Test: Built in categories are seeded once.
    @Test fun builtInCategoriesAreSeededOnce() {
        store.ensureLoaded()
        val dao = AppDatabase.get(ctx).smartCategories()
        val rows = dao.categories()
        assertEquals(rows.size, rows.map { it.categoryKey }.toSet().size)
        assertTrue(SmartCatalog.ALL.all { d -> rows.any { it.categoryKey == d.key && it.isSystemCategory } })
        val festivals = rows.first { it.categoryKey == SmartCatalog.FESTIVALS }
        assertEquals(festivals.id, rows.first { it.categoryKey == "${SmartCatalog.FESTIVALS}.onam" }.parentCategoryId)
        // Disabling hides a category but keeps it.
        store.setEnabled(SmartCatalog.MEMES, false)
        assertFalse(store.isEnabled(SmartCatalog.MEMES))
        store.setEnabled(SmartCatalog.MEMES, true)
        assertTrue(store.isEnabled(SmartCatalog.MEMES))
    }
}
