/*
  FILE OVERVIEW
  Walks through the phone's own Settings app and taps "Clear storage" for this app: Android must open
  the app's Storage screen instead of erasing its data, and clearing there must keep saved data.
*/

package com.promptphotos.app

import android.app.UiAutomation
import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.promptphotos.app.data.Prefs
import com.promptphotos.app.data.db.AlbumEntity
import com.promptphotos.app.data.db.AppDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** "Clear storage" in the phone's Settings can't erase the app's data. */
@RunWith(AndroidJUnit4::class)
class ManageSpaceTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val ui: UiAutomation = InstrumentationRegistry.getInstrumentation().uiAutomation
    private val outDir = File(ctx.getExternalFilesDir(null), "screenshots").apply { mkdirs() }

    // Test: The manifest names a class that exists (Settings greys the button out when it doesn't).
    @Test fun manifestNamesTheScreen() =
        assertEquals(ManageSpaceActivity::class.java.name, ctx.applicationInfo.manageSpaceActivityName)

    // Test: Settings -> app -> Storage -> Clear storage opens our screen, and data survives clearing there.
    @Test fun clearStorageKeepsData() = runBlocking {
        val albums = AppDatabase.get(ctx).albums()
        val id = albums.insert(AlbumEntity(name = "Keep me", createdAt = 1L, updatedAt = 1L))
        val searches = Prefs(ctx).recentSearches
        Prefs(ctx).recentSearches = listOf("keep me too")
        val temporary = File(ctx.cacheDir, "manage-space-test.bin").apply { writeBytes(ByteArray(1024)) }
        try {
            shell("settings put global hide_error_dialogs 1")
            shell("am start -a android.settings.APPLICATION_DETAILS_SETTINGS -d package:${ctx.packageName}")
            tap("Storage & cache")
            waitFor("Clear cache")
            shot("20_android_storage_page")
            tap("Clear storage")
            waitFor("Always kept")
            shot("20b_storage_screen")

            tap("Clear temporary files")
            val end = System.currentTimeMillis() + 10_000
            while (temporary.exists() && System.currentTimeMillis() < end) Thread.sleep(200)
            assertFalse("temporary files are cleared", temporary.exists())
            assertEquals("Keep me", albums.get(id)?.name)
            assertEquals(listOf("keep me too"), Prefs(ctx).recentSearches)
        } finally {
            temporary.delete()
            albums.delete(id)
            Prefs(ctx).recentSearches = searches
            repeat(4) { ui.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); Thread.sleep(300) }
        }
    }

    /** Runs a shell command and waits for it to end. */
    private fun shell(cmd: String) {
        ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(cmd)).use { it.readBytes() }
    }

    /** The node whose text is exactly [text] (ignoring case), searched from [node] down. */
    private fun find(node: AccessibilityNodeInfo?, text: String): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.text?.toString().equals(text, ignoreCase = true)) return node
        for (i in 0 until node.childCount) find(node.getChild(i), text)?.let { return it }
        return null
    }

    /** First scrollable node, to reach rows below the fold. */
    private fun scrollable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null || node.isScrollable) return node
        for (i in 0 until node.childCount) scrollable(node.getChild(i))?.let { return it }
        return null
    }

    /** Waits up to 20 seconds for [text] in the window on top, scrolling down if needed. */
    private fun waitFor(text: String): AccessibilityNodeInfo {
        val end = System.currentTimeMillis() + 20_000
        var found: AccessibilityNodeInfo? = null
        while (found == null && System.currentTimeMillis() < end) {
            Thread.sleep(700)
            val root = ui.rootInActiveWindow
            // The emulator's own "Pixel Launcher isn't responding" dialog can cover Settings: tap its Wait button.
            val wait = find(root, "Wait")
            if (wait != null) { clickableAround(wait)?.performAction(AccessibilityNodeInfo.ACTION_CLICK); continue }
            found = find(root, text)
            if (found == null) scrollable(root)?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
        }
        if (found == null) shot("20_missing")
        assertNotNull("\"$text\" is on screen", found)
        return found!!
    }

    /** [node] itself, or the closest view around it that can be tapped. */
    private fun clickableAround(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var n: AccessibilityNodeInfo? = node
        while (n != null && !n.isClickable) n = n.parent
        return n
    }

    /** Taps [text], or the row or button around it. */
    private fun tap(text: String) {
        val n = clickableAround(waitFor(text))
        assertNotNull("\"$text\" can be tapped", n)
        n!!.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    private fun shot(name: String) {
        Thread.sleep(1000)
        val bmp = ui.takeScreenshot() ?: return
        File(outDir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
