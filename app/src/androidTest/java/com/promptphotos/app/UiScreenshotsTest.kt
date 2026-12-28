/*
  FILE OVERVIEW
  Opens the real app on an emulator with real scanned files, walks through the main screens
  (including Smart Categories) and saves a screenshot of each for review.
*/

package com.promptphotos.app

import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertIsDisplayed
import android.content.Intent
import android.Manifest
import android.content.ClipboardManager
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import com.promptphotos.app.data.MediaRepo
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
import androidx.work.workDataOf
import com.promptphotos.app.work.TextReadWorker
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
        // The emulator's own "Pixel Launcher isn't responding" dialogs would cover the device screenshots.
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("settings put global hide_error_dialogs 1").close()
        Prefs(ctx).onboarded = true
        media.createSet()
        TestListenableWorkerBuilder<ScanWorker>(ctx).build().doWork()
        // The scan reads text only in text-like pictures; read the rest as "Read text in all photos" does.
        TestListenableWorkerBuilder<TextReadWorker>(ctx).setInputData(workDataOf(TextReadWorker.KEY_ALL to true)).build().doWork()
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

    /** Full screen on the receipt: hold "Cafe" and drag to "Mumbai" on the next line, then copy, tap, select all and leave. */
    private fun selectTextOnReceipt() {
        rule.onNodeWithTag("selectText").performClick()
        rule.waitUntil(30_000) { rule.onAllNodesWithTag("textOverlay").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("textCopy").assertIsNotEnabled()
        deviceShot("08d_select_text")
        fun selected() = rule.onNodeWithTag("textOverlay").fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString()
        /** A point of the 1200 x 1600 receipt, on the screen. */
        fun TouchInjectionScope.onReceipt(x: Float, y: Float): Offset {
            val k = minOf(width / 1200f, height / 1600f)
            return Offset((width - 1200 * k) / 2 + x * k, (height - 1600 * k) / 2 + y * k)
        }
        rule.onNodeWithTag("textOverlay").performTouchInput {
            down(onReceipt(90f, 88f))
            advanceEventTime(1000)
            moveTo(onReceipt(250f, 130f))
            moveTo(onReceipt(450f, 170f))
            up()
        }
        rule.waitForIdle()
        assertEquals("Cafe Mocha\nBandra West, Mumbai", selected())
        deviceShot("08e_text_selected")
        rule.onNodeWithTag("textCopy").performClick()
        var copied = ""
        scenario.onActivity { a -> copied = a.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text.toString() }
        assertEquals("Cafe Mocha\nBandra West, Mumbai", copied)
        rule.onNodeWithTag("textOverlay").performTouchInput { click(onReceipt(90f, 88f)) }
        rule.waitForIdle()
        assertEquals("a tap picks one word", "Cafe", selected())
        // Drag the handle under the word's right end to the word beside it.
        rule.onNodeWithTag("textOverlay").performTouchInput {
            val knob = onReceipt(160f, 106f) + Offset(0f, 9.dp.toPx())
            down(knob)
            moveTo(knob + Offset(20f, 0f))
            moveTo(onReceipt(260f, 106f) + Offset(0f, 9.dp.toPx()))
            up()
        }
        rule.waitForIdle()
        assertEquals("a handle moves its end", "Cafe Mocha", selected())
        rule.onNodeWithTag("textSelectAll").performClick()
        rule.waitForIdle()
        assertTrue(selected(), selected().startsWith("Cafe Mocha") && selected().endsWith("visit again"))
        deviceShot("08f_text_all")
        rule.onNodeWithTag("textDone").performClick()
        rule.onNodeWithTag("textOverlay").assertDoesNotExist()
    }

    /** The activity under test (set by each test). */
    private lateinit var scenario: ActivityScenario<MainActivity>

    /**
     * Back through the activity's back dispatcher (the app's own Back handling). Unlike Espresso's
     * pressBack it doesn't need window focus, which system dialogs on the emulator (e.g. "Pixel
     * Launcher isn't responding") can take away.
     */
    private fun back() {
        rule.waitForIdle()
        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    private fun tab(i: Int) {
        rule.onNodeWithTag("tab_$i").performClick()
    }

    /** The "N photos · size" line under the Photos title. */
    private fun photosCount() = rule.onNodeWithTag("photosCount").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()

    /** Opens the Albums tab of the bottom bar. */
    private fun albums() = tab(Tabs.ALBUMS)

    // Test: Walk through main screens.
    @Test fun walkThroughMainScreens() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario = it
            rule.waitUntil(15_000) { rule.onAllNodesWithTag("tab_0").fetchSemanticsNodes().isNotEmpty() }
            Thread.sleep(3000) // the library loads and smart albums are worked out in the background
            // The app opens on Photos.
            rule.waitUntil(10_000) { rule.onAllNodesWithTag("photosGrid").fetchSemanticsNodes().isNotEmpty() }
            deviceShot("02a_photos")
            // The top bar must sit below the status bar (edge-to-edge), so Settings is never hidden.
            var statusBar = 0
            scenario.onActivity {
                statusBar = androidx.core.view.ViewCompat.getRootWindowInsets(it.window.decorView)
                    ?.getInsets(androidx.core.view.WindowInsetsCompat.Type.statusBars())?.top ?: 0
            }
            val settingsTop = rule.onNodeWithTag("settingsButton").fetchSemanticsNode().boundsInRoot.top
            assertTrue("Settings ($settingsTop px) is below the status bar ($statusBar px)", settingsTop >= statusBar)
            // Photos are grouped under day headers; sort and filters open from the round filter button.
            rule.onAllNodesWithTag("dayHeader").fetchSemanticsNodes().isNotEmpty().let { assertTrue("day headers shown", it) }
            rule.onNodeWithTag("filterButton").performClick()
            rule.waitUntil(5_000) { rule.onAllNodesWithTag("filterDone").fetchSemanticsNodes().isNotEmpty() }
            Thread.sleep(800) // let the sheet finish sliding up
            deviceShot("02b_filters")
            rule.onNodeWithTag("filterDone").performClick()
            rule.waitUntil(5_000) { rule.onAllNodesWithTag("filterDone").fetchSemanticsNodes().isEmpty() }
            // One tap on a category chip filters the grid; a second tap shows everything again.
            val all = photosCount()
            rule.onNodeWithTag("photosChips").performScrollToNode(hasTestTag("chip_documents"))
            rule.onNodeWithTag("chip_documents").performClick()
            rule.waitForIdle()
            assertNotEquals("the chip filters the grid", all, photosCount())
            deviceShot("02d_category_chip")
            rule.onNodeWithTag("chip_documents").performClick()
            rule.waitForIdle()
            assertEquals("a second tap clears it", all, photosCount())
            albums(); shot("02_albums")
            // The bottom bar has the five tabs in order; Docs stays hidden.
            listOf(Tabs.PHOTOS, Tabs.VIDEOS, Tabs.ALBUMS, Tabs.ORGANISE, Tabs.CLEANUP).forEach { rule.onNodeWithTag("tab_$it").assertExists() }
            // The floating bar and Settings stay on the albums list and inside an album.
            rule.onNodeWithTag("bottomBar").assertExists()
            rule.onNodeWithTag("settingsButton").assertExists()
            // Each album tile has its own Share button.
            assertTrue("share button on album tiles", rule.onAllNodes(SemanticsMatcher("an album share button") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("share_album_") == true }, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
            rule.onAllNodes(SemanticsMatcher("an album tile") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("album_") == true })[0].performClick()
            rule.onNodeWithTag("bottomBar").assertExists()
            rule.onNodeWithTag("settingsButton").assertExists()
            rule.onNodeWithTag("shareAll").assertExists()
            shot("02c_album_floating_bar")
            back()
            back()

            rule.onNodeWithTag("photosSearch").performClick()
            shot("03_search_suggestions")
            rule.onNodeWithTag("searchField").performTextInput("screenshots containing payment details")
            rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("Screenshot_20240305-101010.png").fetchSemanticsNodes().isNotEmpty() }
            shot("04_search_payment")

            rule.onAllNodesWithContentDescription("Screenshot_20240305-101010.png")[0].performClick()
            shot("05_photo_screenshot_details")
            back()
            back()

            tab(Tabs.CLEANUP); deviceShot("06_clean")
            // Clean up lists: the eye button views a photo full screen without selecting it.
            // Every tool is in view without scrolling.
            listOf("duplicates", "similar", "large", "blurred", "screenshots", "videos", "bin", "insights")
                .filter { it != "bin" || Build.VERSION.SDK_INT >= 30 }.forEach { rule.onNodeWithTag("clean_$it").assertIsDisplayed() }
            rule.onNodeWithTag("clean_screenshots").performClick()
            rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("View Screenshot_20240305-101010.png").fetchSemanticsNodes().isNotEmpty() }
            shot("06b_clean_screenshots")
            rule.onAllNodesWithContentDescription("View Screenshot_20240305-101010.png")[0].performClick()
            rule.onNodeWithTag("fullscreenPhoto").assertExists()
            Thread.sleep(500)
            deviceShot("06c_clean_view")
            // With more than one photo in the list, a swipe right-to-left shows the next one.
            if (rule.onAllNodesWithTag("fullscreenPosition").fetchSemanticsNodes().isNotEmpty()) {
                val before = rule.onNodeWithTag("fullscreenPosition").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
                rule.onNodeWithTag("fullscreenPager").performTouchInput { swipeLeft() }
                rule.waitForIdle()
                val after = rule.onNodeWithTag("fullscreenPosition").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
                assertNotEquals(before, after)
                deviceShot("06e_clean_view_swiped")
            }
            rule.onNodeWithTag("fullscreenClose").performClick()
            rule.onNodeWithTag("fullscreenPhoto").assertDoesNotExist()
            back()
            // Docs tab: hidden for now; when shown, with nothing picked yet it offers Add folder and Add files.
            if (Tabs.SHOW_DOCS) {
                tab(Tabs.DOCS)
                rule.onNodeWithTag("docsTab").assertExists()
                shot("06d_docs")
            } else {
                rule.onNodeWithTag("tab_${Tabs.DOCS}").assertDoesNotExist()
            }
            rule.onNodeWithTag("settingsButton").performClick(); shot("07_settings")
            // Settings search narrows the grouped rows.
            rule.onNodeWithTag("settingsSearch").performTextInput("dark")
            rule.onNodeWithTag("set_theme").assertExists()
            rule.onNodeWithTag("set_folders").assertDoesNotExist()
            shot("07b_settings_search")
            rule.onNodeWithTag("settingsSearch").performTextClearance()
            // Google Drive backup is hidden for now.
            rule.onNodeWithTag("set_backup").assertDoesNotExist()
            back()

            tab(Tabs.PHOTOS)
            rule.onNodeWithTag("photosSearch").performClick()
            rule.onNodeWithTag("searchField").performTextClearance()
            rule.onNodeWithTag("searchField").performTextInput("cafe")
            rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("po_test_receipt.jpg").fetchSemanticsNodes().isNotEmpty() }
            rule.onAllNodesWithContentDescription("po_test_receipt.jpg")[0].performClick()
            shot("08_photo_receipt")
            // Details start hidden and open on tap.
            rule.onNodeWithTag("photoDetails").assertDoesNotExist()
            rule.onNodeWithTag("detailsToggle").performScrollTo().performClick()
            rule.onNodeWithTag("photoDetails").assertExists()
            shot("08b_photo_details")
            // Tapping the photo opens it full screen; the close button leaves.
            rule.onNodeWithTag("photoPreview").performScrollTo().performClick()
            rule.onNodeWithTag("fullscreenPhoto").assertExists()
            Thread.sleep(500)
            deviceShot("08c_photo_fullscreen")
            selectTextOnReceipt()
            rule.onNodeWithTag("fullscreenClose").performClick()
            rule.onNodeWithTag("fullscreenPhoto").assertDoesNotExist()
            // The text read from the photo can be selected and copied.
            rule.onNodeWithTag("photoText").performScrollTo()
            shot("09_photo_receipt_text")
            rule.onNodeWithTag("copyText").performClick()
            // The actions stay in view wherever the page is scrolled.
            listOf("sharePhoto", "addToAlbum", "photoCategories", "readText", "openGallery").forEach { rule.onNodeWithTag(it).assertIsDisplayed() }
            shot("09b_photo_tools")
            back()
            back()

            // Smart organisation status opens from Settings.
            rule.onNodeWithTag("settingsButton").performClick()
            rule.onNodeWithText("Organisation status").performScrollTo().performClick()
            rule.onNodeWithTag("orgStatus").assertExists()
            shot("11_organisation")
            back()
            back()
            tab(Tabs.CLEANUP)
            // The tab keeps its scroll position from the visit above: scroll back up to the storage card.
            rule.onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(hasTestTag("storageOverview"))
            rule.onNodeWithTag("storageOverview").performClick()
            shot("12_storage_insights")
            back()

            albums()
            // The albums list is lazy: scroll the list itself until the section is composed.
            // Two sections: folders on the phone, then Smart Categories.
            rule.onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(hasTestTag("smartCatsAll"))
            shot("13_albums_smart_categories")

            // Organise: the scan card, organisation progress and the ways to organise.
            tab(Tabs.ORGANISE)
            rule.onNodeWithTag("organiseTab").assertExists()
            rule.onNodeWithTag("organiseEntry").assertExists()
            deviceShot("10_organise")

            // A category opens straight from the tab, and a ready-made prompt opens its result.
            rule.onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(hasTestTag("cat_documents"))
            rule.onNodeWithTag("cat_documents").assertExists()
            rule.onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(hasTestTag("organiseEntry"))
            rule.onNodeWithText("Group by trip or event").performClick()
            rule.waitUntil(15_000) { rule.onAllNodesWithText("Save view").fetchSemanticsNodes().isNotEmpty() }
            shot("10b_prompt_result")
            back()

            // Smart Categories (from Organise): grid, one category, the photo section and the management screen.
            rule.onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(hasTestTag("smartCategoriesEntry"))
            rule.onNodeWithTag("smartCategoriesEntry").performClick()
            rule.waitUntil(10_000) { rule.onAllNodesWithTag("smartGrid").fetchSemanticsNodes().isNotEmpty() }
            shot("14_smart_categories")
            rule.onNodeWithTag("smartGrid").performScrollToNode(hasTestTag("cat_documents"))
            rule.onNodeWithTag("share_cat_documents", useUnmergedTree = true).assertExists()
            rule.onNodeWithTag("cat_documents").performClick()
            shot("15_smart_category_documents")
            rule.onNodeWithTag("shareAll").assertExists()
            rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("po_test_receipt.jpg").fetchSemanticsNodes().isNotEmpty() }
            rule.onAllNodesWithContentDescription("po_test_receipt.jpg")[0].performClick()
            // Smart Categories sit inside the Details section, which starts closed.
            rule.onNodeWithTag("detailsToggle").performScrollTo().performClick()
            rule.onNodeWithTag("smartSection").performScrollTo()
            shot("16_photo_smart_section")
            rule.onNodeWithTag("editSmart").performClick()
            shot("17_change_categories")
            back()
            back()
            back()
            rule.onNodeWithTag("manageCategories").performClick()
            shot("18_manage_categories")
        }
    }

    // Test: Shortcuts on the app icon open their screens, in a new and in an already open app; Back returns to the tab.
    @Test fun appIconShortcuts() {
        fun intent(id: String) = Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra(Shortcuts.EXTRA, id)
        ActivityScenario.launch<MainActivity>(intent(Shortcuts.DUPLICATES)).use { scenario = it
            rule.waitUntil(15_000) { rule.onAllNodesWithText("Duplicate Photos").fetchSemanticsNodes().isNotEmpty() }
            back()
            rule.onNodeWithTag("clean_duplicates").assertIsDisplayed()
            scenario.onActivity { a -> InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(a, intent(Shortcuts.SEARCH)) }
            rule.waitUntil(5_000) { rule.onAllNodesWithTag("searchField").fetchSemanticsNodes().isNotEmpty() }
            val ids = androidx.core.content.pm.ShortcutManagerCompat.getDynamicShortcuts(ctx).map { s -> s.id }
            assertEquals(setOf(Shortcuts.SEARCH, Shortcuts.CATEGORIES, Shortcuts.DUPLICATES, Shortcuts.CLEANUP), ids.toSet())
        }
    }

    // Test: Selection and deletion from the Photos tab: long-press selects, Select all, the shared
    // dialog (cancel keeps everything), then deleting one of the app's own test photos for real.
    @Test fun selectAndDeleteFromPhotos() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario = it
            rule.waitUntil(15_000) { rule.onAllNodesWithTag("tab_0").fetchSemanticsNodes().isNotEmpty() }
            Thread.sleep(3000)
            tab(Tabs.PHOTOS)
            rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("po_test_receipt.jpg").fetchSemanticsNodes().isNotEmpty() }
            rule.onAllNodesWithContentDescription("po_test_receipt.jpg")[0].performTouchInput { longClick() }
            rule.onNodeWithTag("selectionCount").assertTextEquals("1 selected")
            shot("26_photos_selection")
            rule.onNodeWithTag("selectAll").performClick()
            shot("27_photos_select_all")
            rule.onNodeWithTag("selectionDelete").performClick()
            rule.onNodeWithTag("deleteDialog").assertExists()
            deviceShot("28_delete_dialog_bulk")
            rule.onNodeWithTag("deleteCancel").performClick()
            assertTrue("cancel keeps the files", MediaRepo.stillPresent(ctx, media.uris.map { it.toString() }).size == media.uris.size)
            rule.onNodeWithTag("selectionCancel").performClick()

            // Open one photo and delete it from its own screen (the app created it, so Android allows it without a dialog).
            val mine = media.uris.map { it.toString() }.toSet()
            val receipt = MediaRepo.query(ctx, false).first { it.name == "po_test_receipt.jpg" && it.uri in mine }.uri
            rule.onAllNodesWithContentDescription("po_test_receipt.jpg")[0].performClick()
            // Swiping on the photo page moves to the photo beside it in the Photos list, and back.
            fun shown() = rule.onNodeWithTag("photoPreview").fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString()
            fun swipe(toNext: Boolean) { rule.onNodeWithTag("photoSwipe").performTouchInput { if (toNext) swipeLeft() else swipeRight() }; rule.waitForIdle() }
            assertEquals("po_test_receipt.jpg", shown())
            swipe(toNext = true)
            val wentNext = shown() != "po_test_receipt.jpg"
            if (wentNext) { shot("29a_photo_swiped"); swipe(toNext = false) }
            else { swipe(toNext = false); assertNotEquals("a swipe either way shows another photo", "po_test_receipt.jpg", shown()); shot("29a_photo_swiped"); swipe(toNext = true) }
            assertEquals("po_test_receipt.jpg", shown())
            rule.onNodeWithTag("photoDelete").performClick()
            rule.onNodeWithTag("deleteName").assertTextEquals("po_test_receipt.jpg")
            deviceShot("29_delete_dialog_single")
            rule.onNodeWithTag("deleteConfirm").performClick()
            rule.waitUntil(15_000) { MediaRepo.stillPresent(ctx, listOf(receipt)).isEmpty() }
            rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("po_test_receipt.jpg").fetchSemanticsNodes().isEmpty() }
            shot("30_after_delete")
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
        ActivityScenario.launch(MainActivity::class.java).use { scenario = it
            rule.waitUntil(15_000) { rule.onAllNodesWithTag("tab_0").fetchSemanticsNodes().isNotEmpty() }
            Thread.sleep(3000)
            albums()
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
            rule.onNodeWithText("Close").performClick()
            back()
            back()
            back()
            tab(Tabs.VIDEOS)
            rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("PO_TEST_cam.mp4").fetchSemanticsNodes().isNotEmpty() }
            shot("23b_videos_tab")
            rule.onNodeWithTag("videosReview").performClick()
            rule.waitUntil(10_000) { rule.onAllNodesWithTag("videoReview").fetchSemanticsNodes().isNotEmpty() }
            Thread.sleep(1500) // the report is worked out in the background
            shot("24_video_review")
            rule.onNodeWithTag("rv_similar").performClick()
            shot("25_video_review_similar")
        }
    }
}
