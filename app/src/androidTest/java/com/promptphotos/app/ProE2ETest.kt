/*
  FILE OVERVIEW
  On-device tests of FrameSort Pro off (with and without a free trial to offer) and on. The emulator
  has no Google Play payments, so the plans in the Upgrade dialog are samples; buying itself is tested
  by hand with a licence tester (docs/PRO_PAYMENTS.md).
*/

package com.promptphotos.app

import android.Manifest
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import androidx.work.testing.TestListenableWorkerBuilder
import com.promptphotos.app.data.Library
import com.promptphotos.app.data.MediaRepo
import com.promptphotos.app.data.Prefs
import com.promptphotos.app.pro.PlayBilling
import com.promptphotos.app.pro.ProAccess
import com.promptphotos.app.pro.ProOffer
import com.promptphotos.app.pro.ShopState
import com.promptphotos.app.smartcat.SmartCategoryWorker
import com.promptphotos.app.work.ScanScheduler
import com.promptphotos.app.work.ScanWorker
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ProE2ETest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val media = SampleMedia(ctx)
    private val outDir = File(ctx.getExternalFilesDir(null), "screenshots").apply { mkdirs() }

    @get:Rule val rule = createEmptyComposeRule()

    @get:Rule val perms: GrantPermissionRule = GrantPermissionRule.grant(
        *(if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.POST_NOTIFICATIONS)
        else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)),
    )

    @Before fun setUp() = runBlocking {
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("settings put global hide_error_dialogs 1").close()
        Prefs(ctx).onboarded = true
        media.createSet()
        TestListenableWorkerBuilder<ScanWorker>(ctx).build().doWork()
        TestListenableWorkerBuilder<SmartCategoryWorker>(ctx).build().doWork()
        PlayBilling.plans = listOf(
            ProOffer("yearly", "sample", "₹499.00", 499_000_000, "INR", "P1Y", freeDays = 7),
            ProOffer("monthly", "sample", "₹79.00", 79_000_000, "INR", "P1M", freeDays = 7),
        )
    }

    /** Pro back on, so the other tests see every feature. */
    @After fun tearDown() {
        // A scan started by the app must not run on into the next test.
        ScanScheduler.stop(ctx)
        ProAccess.pretend(ctx, true)
        PlayBilling.plans = emptyList()
        val uris = media.uris.map { it.toString() }
        media.deleteAll()
        Library.get(ctx).forget(uris)
        com.promptphotos.app.video.VideoStore.get(ctx).forget(uris)
    }

    private fun shot(name: String) {
        rule.waitForIdle()
        Thread.sleep(1500)
        val bmp = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(outDir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun count(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().size

    private fun open(then: () -> Unit) {
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.waitUntil(15_000) { count("tab_0") > 0 }
            Thread.sleep(3000)
            then()
        }
    }

    private fun tab(i: Int) { rule.onNodeWithTag("tab_$i").performClick(); rule.waitForIdle() }

    /** A new user: PRO marks, and Settings offers the free trial with what it costs afterwards. */
    @Test fun newUserIsOfferedTheFreeTrial() {
        ProAccess.pretend(ctx, false)
        open {
            assertTrue("ads without Pro", count("adBanner") > 0)
            tab(Tabs.CLEANUP)
            shot("40_pro_cleanup_badges")
            tab(Tabs.ORGANISE)
            shot("41_pro_organise_badges")
            rule.onNodeWithTag("settingsButton").performClick()
            rule.onNodeWithTag("set_pro").performClick()
            rule.onNodeWithTag("plan_yearly").assertIsSelected()
            rule.onNodeWithText("7 days free, then ₹499.00 a year", substring = true).assertIsDisplayed()
            rule.onNodeWithTag("plan_monthly").performClick()
            rule.onNodeWithTag("plan_monthly").assertIsSelected()
            rule.onNodeWithText("7 days free, then ₹79.00 a month", substring = true).assertIsDisplayed()
            rule.onNodeWithTag("plan_yearly").performClick()
            rule.onNodeWithText("Start 7-day free trial").assertIsDisplayed()
            plansAnswered()
            shot("42_pro_plans_trial")
        }
    }

    /** An account that had the trial (after a reinstall, for one) sees the price only. */
    @Test fun noSecondTrial() {
        ProAccess.pretend(ctx, false)
        PlayBilling.plans = PlayBilling.plans.map { it.copy(freeDays = 0) }
        open {
            tab(Tabs.CLEANUP)
            rule.onNodeWithTag("clean_similar").performClick()
            rule.onNodeWithText("Upgrade").performClick()
            rule.onNodeWithTag("plan_yearly").assertIsSelected()
            assertEquals(0, rule.onAllNodesWithText("days free", substring = true).fetchSemanticsNodes().size)
            assertEquals(0, rule.onAllNodesWithText("free trial", substring = true).fetchSemanticsNodes().size)
            plansAnswered()
            shot("44_pro_plans_no_trial")
        }
    }

    /** Without Pro: Pro screens are covered, Pro actions open the plans, free screens still work. */
    @Test fun withoutProItsFeaturesAreLocked() {
        ProAccess.pretend(ctx, false)
        open {
            tab(Tabs.CLEANUP)
            rule.onNodeWithTag("clean_duplicates").performClick()
            rule.waitForIdle()
            assertEquals("duplicates stay free", 0, count("proOverlay"))
            rule.activityBack()
            rule.onNodeWithTag("clean_similar").performClick()
            rule.onNodeWithTag("proOverlay").assertIsDisplayed()
            shot("43_pro_locked_screen")
            rule.onNodeWithTag("proUpgrade").performClick()
            rule.onNodeWithTag("upgradeDialog").assertIsDisplayed()
            notNow()
            rule.onNodeWithTag("proBack").performClick()
            // The prompt box doesn't run; it opens the plans.
            tab(Tabs.ORGANISE)
            rule.onNodeWithTag("promptField").performTextInput("receipts")
            rule.onNodeWithTag("promptGo").performClick()
            rule.onNodeWithTag("upgradeDialog").assertIsDisplayed()
            // Not Back: that would only close the keyboard.
            notNow()
            // On a photo: Read text and Category carry a lock, and Select text opens the plans.
            tab(Tabs.PHOTOS)
            rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("po_test_receipt.jpg").fetchSemanticsNodes().isNotEmpty() }
            rule.onAllNodesWithContentDescription("po_test_receipt.jpg")[0].performClick()
            rule.waitUntil(10_000) { count("photoPreview") > 0 }
            shot("45_pro_photo_locked")
            rule.onNodeWithTag("readText").performClick()
            rule.onNodeWithTag("upgradeDialog").assertIsDisplayed()
            notNow()
            rule.onNodeWithTag("photoPreview").performClick()
            rule.waitUntil(10_000) { count("selectText") > 0 }
            rule.onNodeWithTag("selectText").performClick()
            rule.onNodeWithTag("upgradeDialog").assertIsDisplayed()
            assertEquals(0, count("selectTextBar"))
        }
    }

    /** Smart sorting, on by default, looks at photos only while Pro is on, and catches up once it is. */
    @Test fun smartSortingNeedsPro() = runBlocking {
        val prefs = Prefs(ctx)
        val before = prefs.visualSort
        try {
            prefs.visualSort = true
            ProAccess.pretend(ctx, false)
            val lib = Library.get(ctx)
            lib.clearScans()
            val mine = media.uris.map { it.toString() }.toSet()
            fun waiting() = MediaRepo.query(ctx, false).count { it.uri in mine && lib.needsVisual(it) }
            TestListenableWorkerBuilder<ScanWorker>(ctx).build().doWork()
            assertTrue("the free scan still ran", lib.indexedCount > 0)
            assertEquals("no photo was looked at", mine.size, waiting())
            ProAccess.pretend(ctx, true)
            TestListenableWorkerBuilder<ScanWorker>(ctx).build().doWork()
            assertEquals("all were looked at", 0, waiting())
        } finally {
            prefs.visualSort = before
        }
    }

    /** Pro on: nothing is locked, no ads, and Settings leads to the subscription. */
    @Test fun proHasNoAdsAndNoLocks() {
        ProAccess.pretend(ctx, true)
        open {
            assertEquals("no ad banner", 0, count("adBanner"))
            tab(Tabs.CLEANUP)
            rule.onNodeWithTag("clean_similar").performClick()
            rule.waitForIdle()
            assertEquals(0, count("proOverlay"))
            rule.activityBack()
            rule.onNodeWithTag("settingsButton").performClick()
            rule.onNodeWithTag("set_pro").performClick()
            rule.onNodeWithTag("proManage").assertIsDisplayed()
            assertEquals(1, rule.onAllNodesWithText("Pro is on. Thank you!").fetchSemanticsNodes().size)
            shot("46_pro_paid")
        }
    }

    /** Closes the Upgrade dialog. */
    private fun notNow() {
        rule.onNodeWithText("Not now").performClick()
        rule.waitUntil(5_000) { count("upgradeDialog") == 0 }
    }

    /** The emulator's Play services have said whether plans can load, so the dialog is at rest. */
    private fun plansAnswered() = rule.waitUntil(30_000) { PlayBilling.state != ShopState.LOADING }

    /** Android's Back. */
    private fun androidx.compose.ui.test.junit4.ComposeTestRule.activityBack() {
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        waitForIdle()
        Thread.sleep(500)
    }
}
