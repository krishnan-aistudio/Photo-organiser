/*
  FILE OVERVIEW
  Compose UI tests: onboarding navigation and the delete review's extra confirmation.
*/

package com.promptphotos.app

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.promptphotos.app.domain.MediaItem
import com.promptphotos.app.domain.Photo
import com.promptphotos.app.ui.screens.OnboardingScreen
import com.promptphotos.app.ui.screens.ReviewDeleteContent
import com.promptphotos.app.ui.theme.AppTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Compose UI tests. */
@RunWith(AndroidJUnit4::class)
class UiTest {
    @get:Rule val rule = createComposeRule()

    // Test: Onboarding next then get started.
    @Test fun onboardingNextThenGetStarted() {
        var done = false
        rule.setContent { AppTheme { OnboardingScreen(onDone = { done = true }) } }
        rule.onNodeWithTag("next").performClick()
        rule.onNodeWithTag("next").performClick()
        rule.onNodeWithText("Get Started").assertExists().performClick()
        assertTrue(done)
    }

    // Test: Onboarding skip.
    @Test fun onboardingSkip() {
        var done = false
        rule.setContent { AppTheme { OnboardingScreen(onDone = { done = true }) } }
        rule.onNodeWithTag("skip").performClick()
        assertTrue(done)
    }

    private fun photo(id: Long) = Photo(
        MediaItem(id, "content://media/external/images/media/$id", "a.jpg", "DCIM/", "DCIM", 0, "image/jpeg", 10, 10, 1024), null,
    )

    // Test: Deleting every copy needs extra confirmation.
    @Test fun deletingEveryCopyNeedsExtraConfirmation() {
        rule.setContent {
            AppTheme {
                ReviewDeleteContent(
                    items = listOf(photo(1), photo(2)), bytes = 2048, wholeGroups = 1, ackWhole = false, onAck = {},
                    toBin = true, deleting = false, message = null, canConfirm = false, onBack = {}, onConfirm = {},
                )
            }
        }
        rule.onNodeWithTag("reviewCount").assertExists()
        rule.onNodeWithText("2 items selected").assertExists()
        rule.onNodeWithTag("confirmDelete").assertIsNotEnabled()
        rule.onNodeWithTag("ackWhole").assertExists()
    }

    // Test: Confirm enabled for normal selection.
    @Test fun confirmEnabledForNormalSelection() {
        rule.setContent {
            AppTheme {
                ReviewDeleteContent(
                    items = listOf(photo(1)), bytes = 1024, wholeGroups = 0, ackWhole = false, onAck = {},
                    toBin = true, deleting = false, message = null, canConfirm = true, onBack = {}, onConfirm = {},
                )
            }
        }
        rule.onNodeWithTag("confirmDelete").assertIsEnabled()
    }
}
