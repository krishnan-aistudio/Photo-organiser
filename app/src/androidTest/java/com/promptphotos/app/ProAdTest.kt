/*
  FILE OVERVIEW
  On-device tests of the ad asked for each time a Pro feature is opened.
*/

package com.promptphotos.app

import android.Manifest
import android.graphics.Bitmap
import android.os.Build
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.work.testing.TestListenableWorkerBuilder
import com.promptphotos.app.ads.AdEnd
import com.promptphotos.app.ads.RewardedAds
import com.promptphotos.app.data.Library
import com.promptphotos.app.data.Prefs
import com.promptphotos.app.smartcat.SmartCategoryWorker
import com.promptphotos.app.work.ScanScheduler
import com.promptphotos.app.work.ScanWorker
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ProAdTest {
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
        RewardedAds.standIn = null
        RewardedAds.off = true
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

    private fun back() {
        inst.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        rule.waitForIdle()
        Thread.sleep(500)
    }

    private fun open(then: () -> Unit) {
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.waitUntil(15_000) { count("tab_0") > 0 }
            Thread.sleep(3000) // the library loads
            then()
        }
    }

    private fun tab(i: Int) { rule.onNodeWithTag("tab_$i").performClick(); rule.waitForIdle() }

    private fun tap(tag: String) { rule.onNodeWithTag(tag).performClick(); rule.waitForIdle() }

    private fun asks() = rule.onNodeWithTag("proAdDialog").assertIsDisplayed()

    // Test: Each opening of a Pro feature asks; free features don't; only a finished ad opens it.
    @Test fun eachOpeningAsksForAnAd() {
        RewardedAds.standIn = AdEnd.REWARDED
        open {
            tab(Tabs.CLEANUP)
            tap("clean_duplicates")
            assertEquals("free features don't ask", 0, count("proAdDialog"))
            rule.waitUntil(5_000) { count("clean_similar") == 0 }
            back()
            tap("clean_similar")
            asks()
            shot("60_ad_question")
            tap("proAdNotNow")
            assertEquals("stays closed", 1, count("clean_similar"))

            RewardedAds.standIn = AdEnd.CLOSED_EARLY
            tap("clean_similar"); tap("proWatchAd")
            assertEquals("closed early", 1, count("clean_similar"))
            shot("61_ad_closed_early")

            RewardedAds.standIn = AdEnd.REWARDED
            tap("clean_similar"); tap("proWatchAd")
            rule.waitUntil(5_000) { count("clean_similar") == 0 }
            back()
            tap("clean_similar")
            asks() // again, every time
            // No ad to show: the feature opens anyway.
            RewardedAds.standIn = AdEnd.NO_AD
            tap("proWatchAd")
            rule.waitUntil(5_000) { count("clean_similar") == 0 }
            back()
        }
    }

    // Test: The other kinds of Pro features ask too, and moving around inside one doesn't ask again.
    @Test fun actionsAskAndInsideAFeatureItDoesNot() {
        RewardedAds.standIn = AdEnd.REWARDED
        open {
            tab(Tabs.ORGANISE)
            rule.onNodeWithTag("promptField").performTextInput("receipts")
            tap("promptGo")
            asks()
            shot("62_ad_question_prompt")
            tap("proWatchAd")
            rule.waitUntil(10_000) { count("promptField") == 0 }
            back()
            tap("smartCategoriesEntry")
            asks()
            tap("proWatchAd")
            rule.waitUntil(5_000) { count("manageCategories") > 0 }
            tap("manageCategories")
            assertEquals("already inside Smart Categories", 0, count("proAdDialog"))
            back(); back()

            tap("settingsButton")
            tap("set_readText")
            assertEquals("settings of text reading stay free", 0, count("proAdDialog"))
            back(); back()

            tab(Tabs.PHOTOS)
            rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("po_test_receipt.jpg").fetchSemanticsNodes().isNotEmpty() }
            rule.onAllNodesWithContentDescription("po_test_receipt.jpg")[0].performClick()
            rule.waitUntil(10_000) { count("photoPreview") > 0 }
            listOf("photoCategories", "readText").forEach { tap(it); asks(); tap("proAdNotNow") }
            tap("photoPreview")
            rule.waitUntil(10_000) { count("selectText") > 0 }
            tap("selectText")
            asks()
            shot("63_ad_question_select_text")
            tap("proWatchAd")
            rule.waitUntil(30_000) { count("selectTextBar") > 0 }
        }
    }

    // Test: Google's own test ad plays, and closing it before the end doesn't open the feature. Skipped when no ad arrives.
    @Test fun googlesTestAdPlays() {
        RewardedAds.off = false
        open {
            assumeTrue("ads are not ready here", runCatching { rule.waitUntil(20_000) { RewardedAds.available } }.isSuccess)
            tab(Tabs.CLEANUP)
            tap("clean_similar")
            rule.onNodeWithTag("proWatchAd").performClick()
            fun adScreen(): android.app.Activity? {
                var found: android.app.Activity? = null
                inst.runOnMainSync {
                    found = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).firstOrNull { it !is MainActivity }
                }
                return found
            }
            val end = System.currentTimeMillis() + 15_000
            while (adScreen() == null && System.currentTimeMillis() < end) Thread.sleep(300)
            val ad = adScreen()
            assumeTrue("no test ad arrived", ad != null)
            Thread.sleep(2500)
            val dir = File(ctx.getExternalFilesDir(null), "screenshots").apply { mkdirs() }
            File(dir, "64_google_test_ad.png").outputStream().use { inst.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it) }
            inst.runOnMainSync { ad!!.finish() }
            rule.waitUntil(10_000) { count("proAdDialog") == 0 }
            assertTrue("closed early: not opened", count("clean_similar") > 0)
        }
    }
}
