/*
  FILE OVERVIEW
  On-device tests of the first-scan setup: the popup and its choices, a scan that downloads a language
  pack first, and a scan that still finishes with no connection and offers the download again.
*/

package com.promptphotos.app

import android.Manifest
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import com.promptphotos.app.data.Library
import com.promptphotos.app.data.Prefs
import com.promptphotos.app.domain.IndicText
import com.promptphotos.app.domain.ScanSetup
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
        VisualSorter.remove(ctx)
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

    // Test: The first Scan tap opens the popup; Smart sorting is ticked, languages aren't, and Skip scans without downloads.
    @Test fun popupOnFirstScanOnly() {
        ActivityScenario.launch(MainActivity::class.java).use {
            openOrganise()
            rule.onNodeWithText("Scan").performClick()
            rule.onNodeWithTag("scanSetup").assertExists()
            assertFalse("no answer yet", prefs.scanSetupDone)
            rule.onNodeWithTag("setup_${ScanSetup.SMART_SORTING}").assertIsOn()
            IndicText.PACKS.forEach { rule.onNodeWithTag("setup_${it.code}").assertIsOff() }
            rule.onNodeWithTag("setupTotal").assertTextEquals("Download: 41.0 MB")
            deviceShot("40_scan_setup")
            rule.onNodeWithTag("setup_mal").performScrollTo().performClick()
            rule.onNodeWithTag("setupTotal").assertTextEquals("Download: 46.3 MB")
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
            assertFalse(VisualSorter.installed(ctx))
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

    // Test: Smart sorting's real 41 MB file comes from the public website, starts, and is turned on by the scan.
    @Test fun scanDownloadsSmartSorting() = runBlocking {
        prefs.pendingDownloads = setOf(ScanSetup.SMART_SORTING)
        assertEquals(ListenableWorker.Result.success(), TestListenableWorkerBuilder<ScanWorker>(ctx).build().doWork())
        assertTrue("model downloaded", VisualSorter.installed(ctx))
        assertTrue("nothing left to download", prefs.pendingDownloads.isEmpty())
        assertTrue("turned on", prefs.visualSort)
        val matcher = VisualSorter.matcher(ctx)
        assertTrue("model starts", matcher != null)
        matcher!!.close()
        assertTrue("photos scanned", Library.get(ctx).indexedCount > 0)
    }

    // Test: With no connection the scan still finishes, and the scan card offers the download again.
    @Test fun offlineScanStillFinishes() {
        val net = ctx.getSystemService(ConnectivityManager::class.java)
        shell("svc wifi disable"); shell("svc data disable")
        try {
            rule.waitUntil(30_000) { net.activeNetwork == null }
            prefs.scanSetupDone = true
            prefs.pendingDownloads = setOf(ScanSetup.SMART_SORTING, small)
            runBlocking { assertEquals(ListenableWorker.Result.success(), TestListenableWorkerBuilder<ScanWorker>(ctx).build().doWork()) }
            assertTrue("photos scanned", Library.get(ctx).indexedCount > 0)
            assertEquals(setOf(ScanSetup.SMART_SORTING, small), prefs.pendingDownloads)
            assertFalse(prefs.visualSort)
            ActivityScenario.launch(MainActivity::class.java).use {
                openOrganise()
                // The app may scan by itself when it notices the new photos; the offer has no button until that ends.
                rule.waitUntil(60_000) { rule.onAllNodes(hasText("Scan now")).fetchSemanticsNodes().isNotEmpty() }
                rule.waitUntil(10_000) { rule.onAllNodes(hasTestTag("downloadsRetry")).fetchSemanticsNodes().isNotEmpty() }
                rule.onNodeWithTag("downloadsMissing").assertTextEquals("Not downloaded: Smart sorting, Punjabi")
                deviceShot("42_download_again")
            }
        } finally {
            shell("svc wifi enable"); shell("svc data enable")
            rule.waitUntil(60_000) { net.activeNetwork != null }
        }
    }
}
