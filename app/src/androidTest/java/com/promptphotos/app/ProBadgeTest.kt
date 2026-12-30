/*
  FILE OVERVIEW
  On-device test of the PRO badge: Pro features show it, free ones don't, and badged features still open.
*/

package com.promptphotos.app

import android.Manifest
import android.graphics.Bitmap
import android.os.Build
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import androidx.work.testing.TestListenableWorkerBuilder
import com.promptphotos.app.data.Library
import com.promptphotos.app.data.Prefs
import com.promptphotos.app.smartcat.SmartCategoryWorker
import com.promptphotos.app.work.ScanScheduler
import com.promptphotos.app.work.ScanWorker
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ProBadgeTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext
    private val media = SampleMedia(ctx)

    @get:Rule val rule = createEmptyComposeRule()

    @get:Rule val perms: GrantPermissionRule = GrantPermissionRule.grant(
        *(if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.POST_NOTIFICATIONS)
        else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)),
    )

    @Before fun setUp() = runBlocking {
        Prefs(ctx).onboarded = true
        media.createSet()
        TestListenableWorkerBuilder<ScanWorker>(ctx).build().doWork()
        TestListenableWorkerBuilder<SmartCategoryWorker>(ctx).build().doWork()
        Unit
    }

    @After fun tearDown() {
        ScanScheduler.stop(ctx)
        val uris = media.uris.map { it.toString() }
        media.deleteAll()
        Library.get(ctx).forget(uris)
        com.promptphotos.app.video.VideoStore.get(ctx).forget(uris)
    }

    private fun shot(name: String) {
        rule.waitForIdle()
        Thread.sleep(1500)
        val dir = File(ctx.getExternalFilesDir(null), "screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { inst.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun count(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().size

    /** Badges inside the element tagged [tag]. */
    private fun badges(tag: String) =
        rule.onAllNodes(hasTestTag("proBadge") and hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true).fetchSemanticsNodes().size

    private fun back() {
        inst.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        rule.waitForIdle()
        Thread.sleep(500)
    }

    // Test: The badge is on Pro features only, and they work as before.
    @Test fun proFeaturesAreMarkedAndStillOpen() {
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.waitUntil(15_000) { count("tab_0") > 0 }
            Thread.sleep(3000) // the library loads

            rule.onNodeWithTag("tab_${Tabs.CLEANUP}").performClick()
            rule.waitForIdle()
            listOf("clean_similar", "clean_blurred", "clean_insights").forEach { assertEquals(it, 1, badges(it)) }
            listOf("clean_duplicates", "clean_large", "clean_screenshots").forEach { assertEquals(it, 0, badges(it)) }
            shot("40_pro_cleanup")
            rule.onNodeWithTag("clean_similar").performClick()
            rule.waitUntil(10_000) { count("clean_similar") == 0 }
            shot("41_pro_similar")
            back()

            rule.onNodeWithTag("tab_${Tabs.ORGANISE}").performClick()
            rule.waitForIdle()
            assertEquals("prompt box", 1, badges("organiseEntry"))
            shot("42_pro_organise")
            rule.onNodeWithTag("tab_${Tabs.ALBUMS}").performClick()
            shot("43_pro_albums")

            rule.onNodeWithTag("settingsButton").performClick()
            rule.waitForIdle()
            listOf("set_readText", "set_visualSort", "set_locked").forEach { assertEquals(it, 1, badges(it)) }
            listOf("set_folders", "set_newCategories", "set_theme").forEach { assertEquals(it, 0, badges(it)) }
            rule.onNodeWithTag("set_visualSort").performScrollTo()
            shot("44_pro_settings")
            rule.onNodeWithTag("set_locked").performScrollTo().performClick()
            rule.waitUntil(10_000) { count("set_locked") == 0 }
            shot("45_pro_locked_categories")
            back(); back()

            rule.onNodeWithTag("tab_${Tabs.PHOTOS}").performClick()
            rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("po_test_receipt.jpg").fetchSemanticsNodes().isNotEmpty() }
            rule.onAllNodesWithContentDescription("po_test_receipt.jpg")[0].performClick()
            rule.waitUntil(10_000) { count("photoPreview") > 0 }
            listOf("photoCategories", "readText").forEach { assertEquals(it, 1, badges(it)) }
            assertEquals("album", 0, badges("addToAlbum"))
            shot("46_pro_photo")
            rule.onNodeWithTag("photoPreview").performClick()
            rule.waitUntil(10_000) { count("selectText") > 0 }
            assertEquals("select text", 1, badges("selectText"))
            rule.onNodeWithTag("selectText").assertIsDisplayed()
            shot("47_pro_select_text")
        }
    }
}
