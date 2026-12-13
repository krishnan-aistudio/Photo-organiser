/*
  FILE OVERVIEW
  Opens the real app on an emulator with real scanned files, walks through the main screens
  (including Smart Categories) and saves a screenshot of each for review.
*/

package com.promptphotos.app

import android.Manifest
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import androidx.work.testing.TestListenableWorkerBuilder
import com.promptphotos.app.data.Library
import com.promptphotos.app.data.Prefs
import com.promptphotos.app.smartcat.SmartCategoryWorker
import com.promptphotos.app.work.ScanWorker
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onLast
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Opens the real app on the emulator, with real files scanned by the real pipeline, walks
 * through the main screens and saves a screenshot of each to the app's external files folder
 * (pulled by the emulator workflow). Also checks that the screens open without crashing.
 */
@RunWith(AndroidJUnit4::class)
class UiScreenshotsTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val media = SampleMedia(ctx)

    @get:Rule val rule = createEmptyComposeRule()

    @get:Rule val perms: GrantPermissionRule = GrantPermissionRule.grant(
        *(if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.POST_NOTIFICATIONS)
        else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)),
    )

    private val outDir = File(ctx.getExternalFilesDir(null), "screenshots").apply { mkdirs() }

    @Before fun setUp() = runBlocking {
        Prefs(ctx).onboarded = true
        media.createSet()
        TestListenableWorkerBuilder<ScanWorker>(ctx).build().doWork()
        TestListenableWorkerBuilder<SmartCategoryWorker>(ctx).build().doWork()
        Unit
    }

    @After fun tearDown() {
        val uris = media.uris.map { it.toString() }
        media.deleteAll()
        Library.get(ctx).forget(uris)
        com.promptphotos.app.video.VideoStore.get(ctx).forget(uris)
    }

    private fun shot(name: String) {
        rule.waitForIdle()
        Thread.sleep(1500) // let thumbnails load
        rule.waitForIdle()
        // The top window (a dialog when one is open).
        val bmp = rule.onAllNodes(isRoot()).onLast().captureToImage().asAndroidBitmap()
        File(outDir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** A real screen capture (includes the video surface and dialogs, which Compose capture can't see). */
    private fun deviceShot(name: String): Bitmap {
        rule.waitForIdle()
        val bmp = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(outDir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bmp
    }

    private fun tab(i: Int) {
        rule.onNodeWithTag("tab_$i").performClick()
    }

    // Test: Walk through main screens.
    @Test fun walkThroughMainScreens() {
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.waitUntil(15_000) { rule.onAllNodesWithTag("tab_0").fetchSemanticsNodes().isNotEmpty() }
            Thread.sleep(3000) // the library loads and smart albums are worked out in the background
            shot("01_home")

            tab(Tabs.ALBUMS); shot("02_albums")

            tab(Tabs.SEARCH); shot("03_search_suggestions")
            rule.onNodeWithTag("searchField").performTextInput("screenshots containing payment details")
            rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("Screenshot_20240305-101010.png").fetchSemanticsNodes().isNotEmpty() }
            shot("04_search_payment")

            rule.onAllNodesWithContentDescription("Screenshot_20240305-101010.png")[0].performClick()
            shot("05_photo_screenshot_details")
            androidx.test.espresso.Espresso.pressBack()

            tab(Tabs.CLEAN); shot("06_clean")
            tab(Tabs.SETTINGS); shot("07_settings")

            tab(Tabs.SEARCH)
            rule.onNodeWithTag("searchField").performTextClearance()
            rule.onNodeWithTag("searchField").performTextInput("cafe")
            rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("po_test_receipt.jpg").fetchSemanticsNodes().isNotEmpty() }
            rule.onAllNodesWithContentDescription("po_test_receipt.jpg")[0].performClick()
            shot("08_photo_receipt")
            rule.onNodeWithTag("reviewDoc").performScrollTo()
            shot("09_photo_receipt_details")
            rule.onNodeWithTag("reviewDoc").performClick()
            shot("10_review_receipt")
            androidx.test.espresso.Espresso.pressBack()
            androidx.test.espresso.Espresso.pressBack()

            tab(Tabs.HOME)
            rule.onNodeWithText("Smart Organisation").performClick()
            rule.onNodeWithTag("orgStatus").assertExists()
            shot("11_organisation")
            androidx.test.espresso.Espresso.pressBack()
            rule.onNodeWithText("Storage insights").performClick()
            shot("12_storage_insights")
            androidx.test.espresso.Espresso.pressBack()

            tab(Tabs.ALBUMS)
            // The albums list is lazy: scroll the list itself until the section is composed.
            rule.onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(hasText("Documents & screenshots"))
            shot("13_albums_documents")

            // Smart Categories: grid, one category, the photo section and the management screen.
            rule.onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(hasTestTag("smartCategoriesEntry"))
            rule.onNodeWithTag("smartCategoriesEntry").performClick()
            rule.waitUntil(10_000) { rule.onAllNodesWithTag("smartGrid").fetchSemanticsNodes().isNotEmpty() }
            shot("14_smart_categories")
            rule.onNodeWithTag("smartGrid").performScrollToNode(hasTestTag("cat_documents"))
            rule.onNodeWithTag("cat_documents").performClick()
            shot("15_smart_category_documents")
            rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("po_test_receipt.jpg").fetchSemanticsNodes().isNotEmpty() }
            rule.onAllNodesWithContentDescription("po_test_receipt.jpg")[0].performClick()
            rule.onNodeWithTag("smartSection").performScrollTo()
            shot("16_photo_smart_section")
            rule.onNodeWithTag("editSmart").performClick()
            shot("17_change_categories")
            androidx.test.espresso.Espresso.pressBack()
            androidx.test.espresso.Espresso.pressBack()
            androidx.test.espresso.Espresso.pressBack()
            rule.onNodeWithTag("manageCategories").performClick()
            shot("18_manage_categories")
        }
    }

    // Test: Gallery, video player and Video Review Centre with real videos.
    @Test fun walkThroughVideoScreens() {
        media.saveVideo("po_cam.mp4", "PO_TEST_cam.mp4", "DCIM/Camera/")
        media.saveVideo("po_cam_reencoded.mp4", "po_test_copy.mp4", "Movies/PO-Test/")
        media.saveVideo("po_ai.mp4", "po_test_ai.mp4", "Movies/PO-Test/")
        runBlocking {
            TestListenableWorkerBuilder<ScanWorker>(ctx).build().doWork()
            TestListenableWorkerBuilder<com.promptphotos.app.video.VideoWorker>(ctx).build().doWork()
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.waitUntil(15_000) { rule.onAllNodesWithTag("tab_0").fetchSemanticsNodes().isNotEmpty() }
            Thread.sleep(3000)
            tab(Tabs.ALBUMS)
            rule.onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(hasTestTag("galleryEntry"))
            rule.onNodeWithTag("galleryEntry").performClick()
            rule.waitUntil(10_000) { rule.onAllNodesWithTag("galleryGrid").fetchSemanticsNodes().isNotEmpty() }
            shot("19_gallery_all")
            rule.onNodeWithTag("galleryTab2").performClick()
            shot("20_gallery_videos")
            rule.onNodeWithTag("galleryTab3").performClick()
            shot("21_gallery_albums")
            rule.onNodeWithTag("galleryTab2").performClick()
            rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("PO_TEST_cam.mp4").fetchSemanticsNodes().isNotEmpty() }
            rule.onAllNodesWithContentDescription("PO_TEST_cam.mp4")[0].performClick()
            rule.waitUntil(10_000) { rule.onAllNodesWithTag("playerInfo").fetchSemanticsNodes().isNotEmpty() }
            Thread.sleep(2500) // let playback start
            val screen = deviceShot("22_video_player")
            assertTrue("player error shown", rule.onAllNodesWithTag("playerError").fetchSemanticsNodes().isEmpty())
            // The 4:3 test pattern fills the width in portrait: its upper part (above the centre controls) has colour.
            val y = screen.height / 2 - screen.width / 4
            val colourful = (1..9).count { k ->
                val c = screen.getPixel(screen.width * k / 10, y)
                maxOf(android.graphics.Color.red(c), android.graphics.Color.green(c), android.graphics.Color.blue(c)) > 60
            }
            assertTrue("video frames are drawn ($colourful of 9 points)", colourful >= 5)
            rule.onNodeWithTag("playerInfo").performClick()
            deviceShot("23_video_details")
            androidx.test.espresso.Espresso.pressBack()
            androidx.test.espresso.Espresso.pressBack()
            androidx.test.espresso.Espresso.pressBack()
            tab(Tabs.CLEAN)
            rule.onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(hasText("Video Review Centre"))
            rule.onNodeWithText("Video Review Centre").performClick()
            rule.waitUntil(10_000) { rule.onAllNodesWithTag("videoReview").fetchSemanticsNodes().isNotEmpty() }
            Thread.sleep(1500) // the report is worked out in the background
            shot("24_video_review")
            rule.onNodeWithTag("rv_similar").performClick()
            shot("25_video_review_similar")
        }
    }
}
