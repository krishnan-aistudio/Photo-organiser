/*
  FILE OVERVIEW
  On-device tests of the first-scan setup: the popup and its choices, Smart scan being on from the
  start, a scan that downloads a language pack first, and a scan that still finishes with no connection and offers the download again.
*/

package com.promptphotos.app

import android.Manifest
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import com.promptphotos.app.data.Library
import com.promptphotos.app.data.Prefs
import com.promptphotos.app.domain.IndicText
import com.promptphotos.app.smartcat.SmartCategoryStore
import com.promptphotos.app.work.IndicOcr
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

/** The first-scan setup, from the popup to the scan. */
@RunWith(AndroidJUnit4::class)
class ScanSetupE2ETest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val media = SampleMedia(ctx)
    private val prefs = Prefs(ctx)
    /** The smallest language pack (0.5 MB). */
    private val small = "pan"

    @get:Rule val rule = createEmptyComposeRule()

    @get:Rule val perms: GrantPermissionRule = GrantPermissionRule.grant(
        *(if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.POST_NOTIFICATIONS)
        else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)),
    )

    /** A phone that has never been scanned, with a few photos on it. */
    @Before fun setUp() {
        shell("settings put global hide_error_dialogs 1")
        // A scan left over from another test would hide the card this one looks for.
        ScanScheduler.stop(ctx)
        reset()
        prefs.onboarded = true
        media.createSet()
        Library.get(ctx).apply { ensureLoaded(); clearScans() }
    }

    @After fun tearDown() {
        ScanScheduler.stop(ctx)
        reset()
        prefs.scanSetupDone = true
        val uris = media.uris.map { it.toString() }
        media.deleteAll()
        Library.get(ctx).forget(uris)
        com.promptphotos.app.video.VideoStore.get(ctx).forget(uris)
    }

    private fun reset() {
        prefs.scanSetupDone = false
        prefs.pendingDownloads = emptySet()
        prefs.visualSort = false
        IndicOcr.remove(ctx, small)
    }

    /** Runs a shell command and waits for it to end. */
    private fun shell(cmd: String) {
        val out = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(cmd)
        ParcelFileDescriptor.AutoCloseInputStream(out).use { it.readBytes() }
    }

    private fun deviceShot(name: String) {
        rule.waitForIdle()
        Thread.sleep(1000)
        val dir = File(ctx.getExternalFilesDir(null), "screenshots").apply { mkdirs() }
        val bmp = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Opens the Organise tab, where the scan card is. */
    private fun openOrganise() {
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("tab_0").fetchSemanticsNodes().isNotEmpty() }
        Thread.sleep(3000) // the library loads
        rule.onNodeWithTag("tab_${Tabs.ORGANISE}").performClick()
    }

    // Test: The first Scan tap opens the popup; no language is ticked, and Skip scans without downloads.
    @Test fun popupOnFirstScanOnly() {
        ActivityScenario.launch(MainActivity::class.java).use {
            openOrganise()
            rule.onNodeWithText("Scan").performClick()
            rule.onNodeWithTag("scanSetup").assertExists()
            assertFalse("no answer yet", prefs.scanSetupDone)
            IndicText.PACKS.forEach { rule.onNodeWithTag("setup_${it.code}").assertIsOff() }
            rule.onNodeWithTag("setupTotal").assertTextEquals("Nothing to download")
            deviceShot("40_scan_setup")
            rule.onNodeWithTag("setup_mal").performScrollTo().performClick()
            rule.onNodeWithTag("setupTotal").assertTextEquals("Download: ${IndicText.sizeLabel(IndicText.of("mal")!!.bytes)}")
            deviceShot("41_scan_setup_malayalam")
            rule.onNodeWithTag("setupSkip").performClick()
            rule.onNodeWithTag("scanSetup").assertDoesNotExist()
            assertTrue(prefs.scanSetupDone)
            assertTrue("Skip downloads nothing", prefs.pendingDownloads.isEmpty())
            // The scan runs, and the next tap scans straight away.
            rule.waitUntil(120_000) { Library.get(ctx).indexedCount > 0 }
            rule.waitUntil(120_000) { rule.onAllNodes(hasText("Scan now")).fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("Scan now").performClick()
            rule.onNodeWithTag("scanSetup").assertDoesNotExist()
        }
    }

    // Test: A chosen language is downloaded at the start of the scan, then the photos are scanned.
    @Test fun scanDownloadsTheChoiceFirst() = runBlocking {
        prefs.pendingDownloads = setOf(small)
        assertEquals(ListenableWorker.Result.success(), TestListenableWorkerBuilder<ScanWorker>(ctx).build().doWork())
        assertTrue("pack downloaded", small in IndicOcr.installed(ctx))
        assertTrue("nothing left to download", prefs.pendingDownloads.isEmpty())
        assertTrue("photos scanned", Library.get(ctx).indexedCount > 0)
    }

    // Test: Smart scan starts on for new users, keeps the choice of people who used the popup when it was a download, and starts from the app.
    @Test fun smartSortingIsBuiltIn() {
        val raw = ctx.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE)
        /** Smart scan after an app start with no choice stored. */
        fun settled(done: Boolean, pending: Set<String>): Boolean {
            raw.edit().remove("visualSort").commit()
            prefs.scanSetupDone = done
            prefs.pendingDownloads = pending
            prefs.settleSmartSorting()
            return prefs.visualSort
        }
        assertTrue("new user", settled(done = false, pending = emptySet()))
        assertFalse("left it out in the popup", settled(done = true, pending = emptySet()))
        assertTrue("its download never finished", settled(done = true, pending = setOf("smart_sorting", small)))
        assertEquals("only the language is left to download", setOf(small), prefs.pendingDownloads)
        prefs.visualSort = false
        prefs.settleSmartSorting()
        assertFalse("turned off in Settings", prefs.visualSort)

        val old = File(ctx.filesDir, "visual/model-v1.tflite").apply { parentFile!!.mkdirs(); writeText("old") }
        VisualSorter.removeDownloaded(ctx)
        assertFalse("the old download is gone", old.exists())
        val matcher = VisualSorter.matcher(ctx)
        assertTrue("model starts", matcher != null)
        matcher!!.close()
    }

    // Test: Settings offers Smart scan and no basic sorting; turning Smart scan off hands over to basic sorting.
    @Test fun basicSortingTakesOverWhenSmartScanIsOff() {
        prefs.scanSetupDone = true
        prefs.visualSort = true
        assertFalse("not used with Smart scan", prefs.labelSorting)
        runBlocking { assertEquals(ListenableWorker.Result.success(), TestListenableWorkerBuilder<ScanWorker>(ctx).build().doWork()) }
        val store = SmartCategoryStore.get(ctx).apply { ensureLoaded() }
        /** True once every sorted test photo was sorted with (or without) basic sorting. */
        fun sortedWithLabels(on: Boolean): Boolean {
            val states = media.uris.mapNotNull { store.state(it.toString()) }
            return states.isNotEmpty() && states.all { it.rulesStamp.endsWith("|nolabels") != on }
        }
        rule.waitUntil(60_000) { sortedWithLabels(false) }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            openOrganise()
            scenario.onActivity { androidx.lifecycle.ViewModelProvider(it)[AppViewModel::class.java].push(Route.Settings) }
            rule.waitUntil(10_000) { rule.onAllNodesWithTag("settingsSearch").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithTag("settingsSearch").performTextInput("sorting")
            rule.onNodeWithTag("set_visualSort").assertTextContains("Smart scan")
            rule.onNodeWithTag("set_labelSorting").assertDoesNotExist()
            deviceShot("43_smart_scan_setting")
            rule.onNodeWithTag("set_visualSort").performClick()
            rule.waitUntil(5_000) { prefs.labelSorting }
            // Nobody asks for a scan or a re-sort: it starts by itself.
            rule.waitUntil(60_000) { sortedWithLabels(true) }
        }
    }

    // Test: With no connection the scan still finishes, and the scan card offers the download again.
    @Test fun offlineScanStillFinishes() {
        val net = ctx.getSystemService(ConnectivityManager::class.java)
        shell("svc wifi disable"); shell("svc data disable")
        try {
            rule.waitUntil(30_000) { net.activeNetwork == null }
            prefs.scanSetupDone = true
            prefs.pendingDownloads = setOf(small)
            prefs.visualSort = true
            runBlocking { assertEquals(ListenableWorker.Result.success(), TestListenableWorkerBuilder<ScanWorker>(ctx).build().doWork()) }
            assertTrue("photos scanned", Library.get(ctx).indexedCount > 0)
            assertEquals(setOf(small), prefs.pendingDownloads)
            // Smart scan is part of the app, so it works offline.
            assertTrue("matched offline", media.uris.any { Library.get(ctx)[it.toString()]?.visual.orEmpty().isNotEmpty() })
            ActivityScenario.launch(MainActivity::class.java).use {
                openOrganise()
                // The app may scan by itself when it notices the new photos; the offer has no button until that ends.
                rule.waitUntil(60_000) { rule.onAllNodes(hasText("Scan now")).fetchSemanticsNodes().isNotEmpty() }
                rule.waitUntil(10_000) { rule.onAllNodes(hasTestTag("downloadsRetry")).fetchSemanticsNodes().isNotEmpty() }
                rule.onNodeWithTag("downloadsMissing").assertTextEquals("Not downloaded: Punjabi")
                deviceShot("42_download_again")
            }
        } finally {
            shell("svc wifi enable"); shell("svc data enable")
            rule.waitUntil(60_000) { net.activeNetwork != null }
        }
    }
}
