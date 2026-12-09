package com.example

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `read app_name string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("PostureGuard", appName)
    }

    @Test
    fun `landing page opens register and authenticates into full Liquid Glass navigation`() {
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("landing_screen").assertExists()

        // Navigate from Landing -> Register
        composeTestRule.onNodeWithTag("landing_get_started_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("register_screen").assertExists()

        // Register a new user
        composeTestRule.onNodeWithTag("register_name_input").performScrollTo().performTextInput("Dr. Maya Lin")
        composeTestRule.onNodeWithTag("register_email_input").performScrollTo().performTextInput("maya@postureguard.ai")
        composeTestRule.onNodeWithTag("register_password_input").performScrollTo().performTextInput("Posture2026")
        composeTestRule.onNodeWithTag("register_confirm_password_input").performScrollTo().performTextInput("Posture2026")
        composeTestRule.onNodeWithTag("register_submit_button").performScrollTo().performClick()

        // Wait for Room coroutine to complete registration and open Dashboard
        composeTestRule.waitUntil(timeoutMillis = 5000) {
            composeTestRule.onAllNodesWithTag("dashboard_screen").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("dashboard_screen").assertExists()

        // Live AI Scanner
        composeTestRule.onNodeWithTag("nav_scanner").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("scanner_screen").assertExists()

        // RSI & Care (Screening + 7 Exercises)
        composeTestRule.onNodeWithTag("nav_rsi_coach").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("rsi_coach_screen").assertExists()
        composeTestRule.onNodeWithTag("tab_exercise_library").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("start_stretch_eye_relaxation").performScrollTo().assertExists()

        // Analytics & Reports
        composeTestRule.onNodeWithTag("nav_analytics").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("analytics_screen").assertExists()

        // Settings
        composeTestRule.onNodeWithTag("nav_settings").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_screen").assertExists()

        // Profile
        composeTestRule.onNodeWithTag("topbar_profile_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("profile_screen").assertExists()
    }
}
