/*
  FILE OVERVIEW
  Compose UI test for the compact Smart Categories grid. Renders the real screen at several screen
  widths (narrow 320 dp, regular 360 dp and 411 dp, large 600 dp), checks the number of columns, that
  tiles stay compact, that both sections and their controls exist, and saves a screenshot of each size.
*/
package com.promptphotos.app

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.promptphotos.app.ui.screens.SmartCategoriesScreen
import com.promptphotos.app.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.roundToInt

/** Checks the compact grid on narrow, regular and large screens. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class SmartCategoriesLayoutTest {
    @get:Rule val rule = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val outDir = File(app.getExternalFilesDir(null), "screenshots").apply { mkdirs() }

    /** Matches every category tile (test tags "cat_<key>"). */
    private val tile = SemanticsMatcher("category tile") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("cat_") == true }

    // Test: Three columns on phones, two on narrow screens, compact tiles, both sections.
    @Test fun gridAdaptsToScreenWidth() {
        val vm = AppViewModel(app)
        var width by mutableStateOf(411.dp)
        rule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(width, 800.dp))) {
                AppTheme(1) { SmartCategoriesScreen(vm) }
            }
        }
        // Built-in categories are seeded in the background; then "View all" shows every one of them.
        rule.waitUntil(20_000) { rule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.TestTag, "photoSection_action")).fetchSemanticsNodes().isNotEmpty() }
        // Both section headings are on screen before the grid is expanded.
        rule.onNodeWithTag("photoSection").assertExists()
        rule.onNodeWithTag("videoSection").assertExists()
        rule.onNodeWithTag("photoSection_action").performClick()

        for ((w, expected) in listOf(320.dp to 2, 360.dp to 3, 411.dp to 3, 600.dp to 3)) {
            width = w
            rule.waitForIdle()
            val nodes = rule.onAllNodes(tile).fetchSemanticsNodes()
            assertTrue("tiles shown at $w", nodes.size >= expected)
            val firstTop = nodes.minOf { it.boundsInRoot.top }
            val firstRow = nodes.filter { (it.boundsInRoot.top - firstTop) < 2f }
            assertEquals("columns at $w", expected, firstRow.size)
            // Compact: a tile is never much taller than it is wide.
            firstRow.forEach { n -> assertTrue("tile height at $w", n.boundsInRoot.height < n.boundsInRoot.width * 1.6f) }
            val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
            File(outDir, "smart_compact_${w.value.roundToInt()}dp.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }

        // Collapsing hides the photo tiles; expanding brings them back.
        rule.onNodeWithTag("photoSection_toggle").performClick()
        rule.waitForIdle()
        assertTrue(rule.onAllNodes(tile).fetchSemanticsNodes().isEmpty())
        rule.onNodeWithTag("photoSection_toggle").performClick()
        rule.waitForIdle()
        assertTrue(rule.onAllNodes(tile).fetchSemanticsNodes().isNotEmpty())
    }
}
