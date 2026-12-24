/*
  FILE OVERVIEW
  Captures the screens used in the Google Play listing. It only runs when asked for (the
  "Store screenshots" workflow passes -e storeShots NAME), against the sample library that
  tools/store/make_library.py put on the emulator. NAME is the folder the pictures go to.
*/

package com.promptphotos.app

import android.Manifest
import android.graphics.Bitmap
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import androidx.work.testing.TestListenableWorkerBuilder
import com.promptphotos.app.data.Prefs
import com.promptphotos.app.smartcat.SmartCategoryWorker
import com.promptphotos.app.work.ScanWorker
import com.promptphotos.app.work.VisualSorter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Walks through the real app and saves the Google Play screens. Skipped in normal test runs. */
@RunWith(AndroidJUnit4::class)
class StoreScreenshotsTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val set = InstrumentationRegistry.getArguments().getString("storeShots").orEmpty()

    @get:Rule val rule = createEmptyComposeRule()

    @get:Rule val perms: GrantPermissionRule = GrantPermissionRule.grant(
        Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.POST_NOTIFICATIONS,
    )

    private lateinit var scenario: ActivityScenario<MainActivity>

    @Before fun setUp() = runBlocking {
        assumeTrue("only for the store screenshots workflow", set.isNotEmpty())
        Prefs(ctx).onboarded = true
        // The optional "Better photo sorting" model, as a user turns it on in Settings.
        if (!VisualSorter.installed(ctx)) assertTrue("model downloaded", VisualSorter.download(ctx) { })
        Prefs(ctx).visualSort = true
        Prefs(ctx).recentSearches = emptyList()
        TestListenableWorkerBuilder<ScanWorker>(ctx).build().doWork()
        TestListenableWorkerBuilder<SmartCategoryWorker>(ctx).build().doWork()
        Unit
    }

    /** What is really on the display, status bar included. */
    private fun shot(name: String) {
        rule.waitForIdle()
        Thread.sleep(2500) // thumbnails
        rule.waitForIdle()
        val dir = File(ctx.getExternalFilesDir(null), "store/$set").apply { mkdirs() }
        val bmp = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun back() {
        rule.waitForIdle()
        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    private fun tab(i: Int) = rule.onNodeWithTag("tab_$i").performClick()

    private fun waitFor(tag: String) = rule.waitUntil(20_000) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    /** A screen that fails doesn't lose the others: every failure is reported at the end. */
    private val failures = ArrayList<String>()
    private fun step(name: String, block: () -> Unit) {
        try { block() } catch (e: Throwable) { failures += "$name: ${e.message?.take(300)}" }
        // Back to the main tabs for the next step.
        repeat(5) {
            val main = rule.onAllNodesWithTag("tab_0").fetchSemanticsNodes().isNotEmpty() && rule.onAllNodesWithTag("smartGrid").fetchSemanticsNodes().isEmpty()
            if (!main) back()
        }
    }

    // Test: Save every store screen.
    @Test fun capture() {
        ActivityScenario.launch(MainActivity::class.java).use { s -> scenario = s
            waitFor("tab_0")
            waitFor("photosGrid")
            Thread.sleep(5000)
            step("photos") { shot("photos") }
            step("albums") { tab(Tabs.ALBUMS); shot("albums") }
            step("organise") { tab(Tabs.ORGANISE); waitFor("organiseTab"); shot("organise") }
            step("smart") {
                tab(Tabs.ORGANISE)
                rule.onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(hasTestTag("smartCategoriesEntry"))
                rule.onNodeWithTag("smartCategoriesEntry").performClick()
                waitFor("smartGrid"); shot("smart_categories")
                rule.onNodeWithTag("smartGrid").performScrollToNode(hasTestTag("cat_nature"))
                rule.onNodeWithTag("cat_nature").performClick()
                shot("category_nature")
            }
            step("cleanup") { tab(Tabs.CLEANUP); shot("cleanup") }
            listOf("Duplicate photos" to "duplicates", "Similar photos" to "similar").forEach { (row, name) ->
                step(name) {
                    tab(Tabs.CLEANUP)
                    val item = hasText(row) and hasClickAction()
                    rule.onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(item)
                    rule.onAllNodes(item)[0].performClick()
                    shot(name)
                }
            }
            step("insights") {
                tab(Tabs.CLEANUP)
                rule.onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(hasTestTag("storageOverview"))
                rule.onNodeWithTag("storageOverview").performClick(); shot("insights")
            }
            step("search") {
                tab(Tabs.PHOTOS)
                rule.onNodeWithTag("photosSearch").performClick(); shot("search_home")
                rule.onNodeWithTag("searchField").performTextInput("flower")
                rule.onNodeWithTag("searchField").performImeAction()
                Thread.sleep(3000)
                shot("search")
            }
            step("receipt") {
                tab(Tabs.PHOTOS)
                rule.onNodeWithTag("photosSearch").performClick()
                rule.onNodeWithTag("searchField").performTextClearance()
                rule.onNodeWithTag("searchField").performTextInput("cappuccino")
                rule.onNodeWithTag("searchField").performImeAction()
                rule.waitUntil(15_000) { rule.onAllNodesWithContentDescription("receipt.jpg").fetchSemanticsNodes().isNotEmpty() }
                rule.onAllNodesWithContentDescription("receipt.jpg")[0].performClick()
                shot("receipt")
                rule.onNodeWithTag("photoText").performScrollTo()
                shot("receipt_text")
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }
}
