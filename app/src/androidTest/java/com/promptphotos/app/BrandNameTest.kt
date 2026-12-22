/*
  FILE OVERVIEW
  Checks the app name where people see it: the full name in Android Settings, the short name under the
  home screen icon, and both parts on the splash, welcome and About screens. Saves a screenshot of each.
*/
package com.promptphotos.app

import android.app.Application
import android.content.ComponentName
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.promptphotos.app.ui.screens.OnboardingScreen
import com.promptphotos.app.ui.screens.SettingsPageScreen
import com.promptphotos.app.ui.screens.SettingsPages
import com.promptphotos.app.ui.screens.SplashScreen
import com.promptphotos.app.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The app is called "FrameSort – Gallery Organizer", or "FrameSort" where space is short. */
@RunWith(AndroidJUnit4::class)
class BrandNameTest {
    @get:Rule val rule = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val outDir = File(app.getExternalFilesDir(null), "screenshots").apply { mkdirs() }

    private fun shot(name: String) {
        rule.waitForIdle()
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        File(outDir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    // Test: The app id is the FrameSort one.
    @Test fun packageName() = assertEquals("com.framesort.gallery", app.packageName)

    // Test: Android shows the full name for the app and the short name under its icon.
    @Test fun systemLabels() {
        val pm = app.packageManager
        assertEquals("FrameSort – Gallery Organizer", app.applicationInfo.loadLabel(pm).toString())
        val main = pm.getActivityInfo(ComponentName(app, MainActivity::class.java), 0)
        assertEquals("FrameSort", main.loadLabel(pm).toString())
    }

    // Test: The splash, welcome and About screens show the name.
    @Test fun brandScreens() {
        val vm = AppViewModel(app)
        var screen by mutableStateOf("splash")
        rule.setContent {
            AppTheme {
                when (screen) {
                    "splash" -> SplashScreen(onDone = {})
                    "welcome" -> OnboardingScreen(onDone = {})
                    else -> SettingsPageScreen(vm, SettingsPages.ABOUT)
                }
            }
        }
        for ((name, file) in listOf("splash" to "00_splash", "welcome" to "01_welcome")) {
            screen = name
            rule.waitForIdle()
            rule.onNodeWithText("FrameSort").assertIsDisplayed()
            rule.onNodeWithText("Gallery Organizer").assertIsDisplayed()
            shot(file)
        }
        screen = "about"
        rule.waitForIdle()
        rule.onNodeWithText("FrameSort – Gallery Organizer").assertIsDisplayed()
        shot("07d_about")
    }
}
