/*
  FILE OVERVIEW
  On-device test of finding photos by how they look: real photos and the real picture model, scanned by the real
  scan, then search by description, "More like this" and the same-scene groups on the screens. The photos are
  "Chelsea" (CC0, Stefan van der Walt), "Coffee" (CC0, Rachel Michetti) and "Rocket" (public domain, SpaceX),
  all from scikit-image. File names say nothing about what the photos show.
*/

package com.promptphotos.app

import kotlinx.coroutines.flow.first
import com.promptphotos.app.smartcat.SmartCategoryStore
import com.promptphotos.app.work.ScanStep
import com.promptphotos.app.work.ScanTimingReport
import com.promptphotos.app.domain.VisualSort
import com.promptphotos.app.work.ScanSaver
import androidx.work.workDataOf
import android.Manifest
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import com.promptphotos.app.data.Library
import com.promptphotos.app.data.MediaRepo
import com.promptphotos.app.data.Prefs
import com.promptphotos.app.data.db.AppDatabase
import com.promptphotos.app.domain.Confidence
import com.promptphotos.app.domain.Detection
import com.promptphotos.app.work.ScanScheduler
import com.promptphotos.app.work.ScanWorker
import com.promptphotos.app.work.VisualSorter
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** From photos on the phone to search results, look-alikes and same-scene groups. */
@RunWith(AndroidJUnit4::class)
class PictureSearchE2ETest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext
    private val media = SampleMedia(ctx)
    private val prefs = Prefs(ctx)
    private val lib = Library.get(ctx)

    @get:Rule val rule = createEmptyComposeRule()

    @get:Rule val perms: GrantPermissionRule = GrantPermissionRule.grant(
        *(if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.POST_NOTIFICATIONS)
        else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)),
    )

    @Before fun setUp() {
        prefs.onboarded = true
        prefs.scanSetupDone = true
        prefs.visualSort = true
        prefs.autoOrganise = false // the tests start their scans themselves
        lib.ensureLoaded()
    }

    @After fun tearDown() {
        ScanScheduler.stop(ctx)
        val uris = media.uris.map { it.toString() }
        media.deleteAll()
        lib.forget(uris)
        prefs.visualSort = false
        prefs.autoOrganise = true
    }

    /** Four different framings of one photo, saved as po_look_[letter]1 to 4. */
    private fun save(asset: String, letter: Char): List<String> {
        val b = inst.context.assets.open(asset).use { BitmapFactory.decodeStream(it) }
        val w = b.width; val h = b.height
        return listOf(
            Bitmap.createBitmap(b, w / 5, h / 10, w - w / 5, h - h / 10),
            Bitmap.createBitmap(b, 0, 0, w * 4 / 5, h * 92 / 100),
            Bitmap.createBitmap(b, w * 12 / 100, h * 12 / 100, w * 76 / 100, h * 76 / 100),
            Bitmap.createBitmap(b, w / 4, 0, h * 3 / 4, h),
        ).mapIndexed { i, crop -> media.save("po_look_$letter${i + 1}.jpg", "Pictures/PO-Test/", crop, png = false).toString() }
    }

    private fun scan() = runBlocking { assertEquals(ListenableWorker.Result.success(), TestListenableWorkerBuilder<ScanWorker>(ctx).build().doWork()) }

    private fun newPhotoScan() = runBlocking {
        val input = workDataOf(ScanWorker.KEY_TYPE to ScanWorker.TYPE_NEW)
        assertEquals(ListenableWorker.Result.success(), TestListenableWorkerBuilder<ScanWorker>(ctx).setInputData(input).build().doWork())
    }

    // Test: After Stop, a new photo doesn't restart the rest of that scan, and nothing new means no scan.
    @Test fun automaticScansOnlyTakeNewPhotos() {
        fun hasNew() = ScanSaver.hasNew(MediaRepo.query(ctx, includeVideos = true), lib, prefs)
        try {
            scan()
            assertFalse("everything was scanned", hasNew())
            val old = save("po_cat.jpg", 'd')
            assertTrue(hasNew())
            prefs.scanStoppedAt = System.currentTimeMillis() + 2_000
            assertFalse("left by a stopped scan", hasNew())
            Thread.sleep(3_000)
            val new = save("po_coffee.jpg", 'e')
            assertTrue(hasNew())
            newPhotoScan()
            new.forEach { assertTrue(lib[it] != null) }
            old.forEach { assertTrue(lib[it] == null) }
            // A scan the user starts takes the rest as well.
            prefs.scanStoppedAt = 0L
            scan()
            old.forEach { assertTrue(lib[it] != null) }
            assertFalse(hasNew())
        } finally { prefs.scanStoppedAt = 0L }
    }

    // Test: After an update to the word tables, scores come from the kept vector, even if the photo can't be opened any more.
    @Test fun olderScoresAreRenewedWithoutOpeningThePhoto() {
        val uri = save("po_rocket.jpg", 'f').first()
        scan()
        val item = runBlocking { MediaRepo.query(ctx, includeVideos = false) }.first { it.uri == uri }
        val seen = lib[uri]!!
        lib.putVisual(item, seen.visual.filter { it.first != VisualSort.DONE }, seen.picture!!)
        assertTrue(lib.needsVisual(item))
        scan()
        assertFalse(lib.needsVisual(item))
        assertEquals(seen.visual.firstOrNull { it.first != VisualSort.DONE }?.first, lib[uri]!!.visual.firstOrNull { it.first != VisualSort.DONE }?.first)
        assertTrue("same vector", lib[uri]!!.picture!!.bytes.contentEquals(seen.picture!!.bytes))
    }

    // Test: An exact copy gets the same results without being opened.
    @Test fun exactCopiesAreAnalysedOnce() {
        val bytes = inst.context.assets.open("po_coffee.jpg").use { it.readBytes() }
        val uris = (1..3).map { media.saveBytes("po_look_g$it.jpg", "Pictures/PO-Test/", bytes, "image/jpeg").toString() }
        scan()
        val found = uris.map { lib[it]!! }
        found.forEach { assertEquals(found[0].labels, it.labels); assertEquals(found[0].visual, it.visual); assertEquals(found[0].dhash, it.dhash) }
        val id = runBlocking { AppDatabase.get(ctx).history().observeScans(1).first().first().id }
        val models = ScanTimingReport.load(ctx, id)!!.steps.first { it.first == ScanStep.MODEL }.third
        assertEquals("the picture model ran once", 1L, models)
    }

    // Test: A new photo is scanned and sorted within seconds, without a tap.
    @Test fun aNewPhotoIsSortedRightAway() {
        save("po_cat.jpg", 'h')
        scan()
        prefs.autoOrganise = true
        val store = SmartCategoryStore.get(ctx)
        fun waitForSorting(uri: String, where: String) {
            val start = System.currentTimeMillis()
            while (System.currentTimeMillis() - start < 60_000 && !store.isProcessed(uri)) Thread.sleep(250)
            assertTrue("scanned, $where", lib[uri] != null)
            assertTrue("sorted, $where", store.isProcessed(uri))
        }
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                Thread.sleep(6_000)
                waitForSorting(save("po_rocket.jpg", 'i').last(), "app open")
            }
            // The same with no screen open, through Android's new-photo signal.
            ScanScheduler.watchNewMedia(ctx, false)
            ScanScheduler.watchNewMedia(ctx, true)
            Thread.sleep(3_000)
            waitForSorting(save("po_coffee.jpg", 'j').last(), "app closed")
        } finally { prefs.autoOrganise = false }
    }

    private fun deviceShot(name: String) {
        rule.waitForIdle()
        Thread.sleep(1000)
        val dir = File(ctx.getExternalFilesDir(null), "screenshots").apply { mkdirs() }
        val bmp = inst.uiAutomation.takeScreenshot()
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun shown(letter: Char) = (1..4).count { rule.onAllNodesWithContentDescription("po_look_$letter$it.jpg").fetchSemanticsNodes().isNotEmpty() }

    // Test: The scan keeps what the model saw (also for photos scanned before this version), and the screens use it.
    @Test fun findPhotosByHowTheyLook() {
        val cats = save("po_cat.jpg", 'a'); val coffee = save("po_coffee.jpg", 'b'); val rocket = save("po_rocket.jpg", 'c')
        val all = cats + coffee + rocket
        scan()
        val stored = AppDatabase.get(ctx).vectors().all().associateBy { it.mediaUri }
        all.forEach { assertEquals(512, stored[it]?.vector?.size); assertTrue(lib[it]!!.picture!!.bytes.contentEquals(stored[it]!!.vector)) }

        // As after an update: scores are there, the vector isn't. The next scan adds it and keeps the scores.
        val items = runBlocking { MediaRepo.query(ctx, includeVideos = false) }.filter { it.uri in all }
        val before = lib[all[0]]!!
        lib.putIndex(items.first { it.uri == all[0] }, before.copy(picture = null)); lib.save()
        assertTrue(AppDatabase.get(ctx).vectors().all().none { it.mediaUri == all[0] })
        assertTrue(lib.needsVisual(items.first { it.uri == all[0] }))
        scan()
        assertEquals(before.visual.map { it.first }, lib[all[0]]!!.visual.map { it.first })
        assertFalse(lib.needsVisual(items.first { it.uri == all[0] }))

        // Every subject is one scene the fingerprint alone doesn't see.
        val photos = items.map { lib.photo(it) }
        val scenes = Detection.sceneGroups(photos, emptySet(), Detection.similarGroups(photos, emptySet()), VisualSorter.finder(ctx)!!)
        assertTrue("scenes ${scenes.map { g -> g.items.map { it.media.name } }}", scenes.size >= 3 && scenes.all { it.confidence == Confidence.SCENE })
        scenes.forEach { g -> assertEquals("one subject per group", 1, g.items.map { it.media.name.dropLast(5) }.toSet().size) }

        ActivityScenario.launch(MainActivity::class.java).use {
            rule.waitUntil(15_000) { rule.onAllNodesWithTag("photosSearch").fetchSemanticsNodes().isNotEmpty() }
            Thread.sleep(3000) // the library loads
            rule.onNodeWithTag("photosSearch").performClick()
            deviceShot("60_search_by_description")
            rule.onNodeWithTag("searchField").performTextReplacement("cup of coffee")
            rule.waitUntil(15_000) { shown('b') == 4 }
            assertEquals("no cats among the coffee", 0, shown('a'))
            rule.onNodeWithTag("resultCount").assertTextContains("4 results")
            deviceShot("61_search_cup_of_coffee")
            rule.onNodeWithTag("searchField").performTextReplacement("rocket")
            rule.waitUntil(15_000) { shown('c') == 4 && shown('b') == 0 }
            rule.onNodeWithTag("searchField").performTextReplacement("cat")
            rule.waitUntil(15_000) { shown('a') == 4 && shown('c') == 0 }
            deviceShot("62_search_cat")

            // The photo's page shows the others like it; "See all" opens them.
            rule.onAllNodesWithContentDescription("po_look_a1.jpg")[0].performClick()
            rule.waitUntil(15_000) { rule.onAllNodesWithTag("moreLikeThis").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithTag("moreLikeThis").performScrollTo()
            deviceShot("63_photo_more_like_this")
            rule.onNodeWithTag("alikeAll").performClick()
            rule.waitUntil(15_000) { rule.onAllNodes(hasContentDescription("po_look_a2.jpg")).fetchSemanticsNodes().isNotEmpty() }
            assertEquals("the other three cats", 3, shown('a'))
            assertEquals(0, shown('b') + shown('c'))
            deviceShot("64_more_like_this")
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.waitUntil(15_000) { rule.onAllNodesWithTag("tab_0").fetchSemanticsNodes().isNotEmpty() }
            Thread.sleep(3000)
            rule.onNodeWithTag("tab_${Tabs.CLEANUP}").performClick()
            rule.onNodeWithTag("clean_similar").performScrollTo().performClick()
            rule.waitUntil(15_000) { rule.onAllNodesWithText("Same scene", substring = true).fetchSemanticsNodes().isNotEmpty() }
            deviceShot("65_same_scene")
        }
    }
}
