/*
  FILE OVERVIEW
  On-device test of the categories the scan makes by itself: nine real cat photos, the real picture model
  (downloaded by the scan) and the real background jobs, up to the "Cats" tile on the screen; then the user
  deletes the category and it stays away. The photo is "Chelsea" from scikit-image (CC0, Stefan van der Walt).
*/

package com.promptphotos.app

import android.Manifest
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import androidx.work.ListenableWorker
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import com.promptphotos.app.data.Library
import com.promptphotos.app.data.MediaRepo
import com.promptphotos.app.data.Prefs
import com.promptphotos.app.domain.ScanSetup
import com.promptphotos.app.domain.VisualSort
import com.promptphotos.app.smartcat.SmartCategoryStore
import com.promptphotos.app.smartcat.SmartCategoryWorker
import com.promptphotos.app.work.ScanScheduler
import com.promptphotos.app.work.ScanWorker
import com.promptphotos.app.work.VisualSorter
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** New categories, from photos on the phone to the Smart Categories screen. */
@RunWith(AndroidJUnit4::class)
class NewCategoriesE2ETest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext
    private val media = SampleMedia(ctx)
    private val prefs = Prefs(ctx)
    private val store = SmartCategoryStore.get(ctx)
    private val key = "found_cats"

    @get:Rule val rule = createEmptyComposeRule()

    @get:Rule val perms: GrantPermissionRule = GrantPermissionRule.grant(
        *(if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.POST_NOTIFICATIONS)
        else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)),
    )

    @Before fun setUp() {
        prefs.onboarded = true
        prefs.scanSetupDone = true
        Library.get(ctx).ensureLoaded()
        store.ensureLoaded()
        reset()
    }

    @After fun tearDown() {
        ScanScheduler.stop(ctx)
        val uris = media.uris.map { it.toString() }
        media.deleteAll()
        Library.get(ctx).forget(uris)
        store.forget(uris)
        reset()
    }

    private fun reset() {
        store.categories.filter { it.isFound }.forEach { store.deleteCustom(it.key) }
        prefs.deletedFound = emptySet()
        prefs.newCategories = true
        prefs.visualSort = false
        prefs.pendingDownloads = emptySet()
        VisualSorter.remove(ctx)
    }

    /** Nine crops of the cat photo, as nine photos. */
    private fun saveCats(): List<String> {
        val cat = inst.context.assets.open("po_cat.jpg").use { BitmapFactory.decodeStream(it) }
        // From 1: an uncropped createBitmap returns the same bitmap, and save() recycles what it saved.
        return (1..9).map { i ->
            val crop = Bitmap.createBitmap(cat, i * 8, i * 4, cat.width - i * 11, cat.height - i * 4)
            media.save("po_test_cat_$i.jpg", "Pictures/PO-Test/", crop, png = false).toString()
        }
    }

    /** One scan, then one sorting run (the one the scan queues is stopped, so only this one writes). */
    private fun scanAndSort() = runBlocking {
        assertEquals(ListenableWorker.Result.success(), TestListenableWorkerBuilder<ScanWorker>(ctx).build().doWork())
        val wm = WorkManager.getInstance(ctx)
        wm.cancelUniqueWork(SmartCategoryWorker.NAME)
        for (i in 1..100) {
            if (wm.getWorkInfosForUniqueWorkFlow(SmartCategoryWorker.NAME).first().all { it.state.isFinished }) break
            delay(100)
        }
        assertEquals(ListenableWorker.Result.success(), TestListenableWorkerBuilder<SmartCategoryWorker>(ctx).build().doWork())
    }

    private fun deviceShot(name: String) {
        rule.waitForIdle()
        Thread.sleep(1000)
        val dir = File(ctx.getExternalFilesDir(null), "screenshots").apply { mkdirs() }
        val bmp = inst.uiAutomation.takeScreenshot()
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    // Test: Nine cat photos make a "Cats" category; it shows on the screens; deleting it keeps the photos and is final.
    @Test fun scanMakesACategoryAndDeletingItIsFinal() {
        val cats = saveCats()
        prefs.pendingDownloads = setOf(ScanSetup.SMART_SORTING)

        // With the setting off, the photos are sorted but no category is made.
        prefs.newCategories = false
        scanAndSort()
        assertTrue("model downloaded", VisualSorter.installed(ctx))
        val seen = cats.map { VisualSort.subject(Library.get(ctx)[it]?.visual.orEmpty()) }
        assertTrue("subjects $seen", seen.all { it?.first == "cats" })
        assertNull(store.category(key))
        assertTrue(cats.all { store.isProcessed(it) })
        assertTrue("no homes either", store.categories.none { it.isFound })

        // Turned on: photos that were already sorted go into the new category.
        prefs.newCategories = true
        scanAndSort()
        assertEquals("Cats", store.category(key)?.name)
        cats.forEach { assertTrue("$it in ${store.effective(it)}", key in store.effective(it)) }

        ActivityScenario.launch(MainActivity::class.java).use {
            rule.waitUntil(15_000) { rule.onAllNodesWithTag("tab_0").fetchSemanticsNodes().isNotEmpty() }
            Thread.sleep(3000) // the library loads
            rule.onNodeWithTag("tab_${Tabs.ORGANISE}").performClick()
            rule.onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(hasTestTag("smartCategoriesEntry"))
            rule.onNodeWithTag("smartCategoriesEntry").performClick()
            rule.waitUntil(15_000) { rule.onAllNodesWithTag("cat_$key").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithTag("cat_$key").assertTextContains("9 images")
            deviceShot("50_new_category")
            rule.onNodeWithTag("manageCategories").performClick()
            rule.onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(hasText("Auto-created categories"))
            rule.onNodeWithText("Cats").assertExists()
            rule.onNodeWithText("9 images").assertExists()
            deviceShot("51_manage_found")
        }

        // Deleted by the user: the photos stay, and the next scan doesn't make it again.
        store.deleteCustom(key)
        cats.forEach { assertFalse(key in store.effective(it)); assertNotNull(Library.get(ctx)[it]) }
        scanAndSort()
        assertNull(store.category(key))
        // Without "Cats" they fit no category, so they are at home in "Animals", not in Unclassified.
        assertEquals("Animals", store.category("found_home_animals")?.name)
        cats.forEach { assertEquals(setOf("found_home_animals"), homeOf(it)) }

        // Deleting that home too sends them to where they came from, their folder.
        store.deleteCustom("found_home_animals")
        scanAndSort()
        cats.forEach { assertEquals(setOf("found_from_folder_po-test"), homeOf(it)) }
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.waitUntil(15_000) { rule.onAllNodesWithTag("tab_0").fetchSemanticsNodes().isNotEmpty() }
            Thread.sleep(3000)
            rule.onNodeWithTag("tab_${Tabs.ORGANISE}").performClick()
            rule.onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(hasTestTag("smartCategoriesEntry"))
            rule.onNodeWithTag("smartCategoriesEntry").performClick()
            rule.waitUntil(15_000) { rule.onAllNodesWithTag("cat_found_from_folder_po-test").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithTag("cat_found_from_folder_po-test").assertTextContains("9 images")
            deviceShot("52_homes")
        }
    }

    // Test: A single clear photo is enough for a category.
    @Test fun onePhotoMakesACategory() {
        val cat = inst.context.assets.open("po_cat.jpg").use { BitmapFactory.decodeStream(it) }
        val uri = media.save("po_test_cat_one.jpg", "Pictures/PO-Test/", cat, png = false).toString()
        prefs.pendingDownloads = setOf(ScanSetup.SMART_SORTING)
        scanAndSort()
        assertTrue("$uri in ${store.effective(uri)}", key in store.effective(uri))
    }

    // Test: Without Smart sorting, photos that fit no category still go by where they came from.
    @Test fun withoutTheModelPhotosGoBySource() {
        val plain = (1..2).map { i ->
            val bmp = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF708090.toInt() + i) }
            media.save("po_test_plain_$i.jpg", "Pictures/PO-Test/", bmp, png = false).toString()
        }
        scanAndSort()
        assertFalse(VisualSorter.installed(ctx))
        plain.forEach { if (store.effective(it).isEmpty()) assertEquals(setOf("found_from_folder_po-test"), homeOf(it)) }
        assertTrue("some photo needed a home", plain.any { store.effective(it).isEmpty() })
    }

    /** What the screens show a photo in. */
    private fun homeOf(uri: String): Set<String> {
        val m = runBlocking { MediaRepo.query(ctx, includeVideos = false) }.first { it.uri == uri }
        return store.effective(Library.get(ctx).photo(m))
    }

    // Test: Clear scan data removes a category the scan made, but not one the user renamed.
    @Test fun clearingScanDataRemovesOnlyUntouchedOnes() {
        val cats = com.promptphotos.app.domain.NewCategories.of(key)!!
        store.createFound(mapOf(cats to emptyList()))
        store.updateCustom(key, "Our cats", emptyList())
        store.clearAuto()
        assertEquals("Our cats", store.category(key)?.name)
        store.updateCustom(key, cats.name, emptyList())
        store.clearAuto()
        assertNull(store.category(key))
        assertFalse("not remembered as deleted by the user", key in prefs.deletedFound)
    }
}
