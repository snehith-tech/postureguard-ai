package com.example

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.ui.theme.MyApplicationTheme
import com.example.wellness.ui.WellnessModuleHost
import com.example.wellness.viewmodel.WellnessViewModel
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WellnessRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `wellness dashboard, mood tracker, all five mini-games, and smart break integration work end-to-end`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val wellnessViewModel = WellnessViewModel(app)
        wellnessViewModel.bindUser("alex@wellness.ai")
        // Trigger smart break recommendation from prolonged sitting / elevated RSI
        wellnessViewModel.evaluateSmartBreakRecommendation(
            monitoringSeconds = 1860L,
            breakReminderMinutes = 30,
            overallPostureState = "POOR",
            rsiScore = 62f,
            recommendedBreakSeconds = 60
        )

        var resumedWork = false

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                WellnessModuleHost(
                    wellnessViewModel = wellnessViewModel,
                    breakReminderMinutes = 30,
                    monitoringSeconds = 1860L,
                    initialSectionTab = 0,
                    onResumeWork = { resumedWork = true }
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("wellness_dashboard_screen").assertExists()

        // Smart optional break recommendation card is shown and can be skipped without interrupting work
        composeTestRule.onNodeWithTag("wellness_break_recommendation_card").assertExists()
        composeTestRule.onNodeWithTag("wellness_break_skip_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        // Toggle Reduced Motion accessibility mode
        composeTestRule.onNodeWithTag("wellness_reduced_motion_switch").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        // Log a personal mood check-in
        composeTestRule.onNodeWithTag("mood_chip_stressed").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("log_mood_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        // 1. Open Breathing Bubble game & return
        composeTestRule.onNodeWithTag("wellness_game_card_breathing_bubble").performScrollTo().performClick()
        composeTestRule.waitUntil(timeoutMillis = 3000) {
            composeTestRule.onAllNodesWithTag("game_breathing_bubble").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("breathing_start_pause_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("game_back_button").performScrollTo().performClick()
        composeTestRule.waitUntil(timeoutMillis = 3000) {
            composeTestRule.onAllNodesWithTag("wellness_dashboard_screen").fetchSemanticsNodes().isNotEmpty()
        }

        // 2. Open Memory Match game, switch to Easy, tap a card, return
        composeTestRule.onNodeWithTag("wellness_game_card_memory_match").performScrollTo().performClick()
        composeTestRule.waitUntil(timeoutMillis = 3000) {
            composeTestRule.onAllNodesWithTag("game_memory_match").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("memory_diff_easy").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("memory_card_0").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("game_back_button").performScrollTo().performClick()
        composeTestRule.waitUntil(timeoutMillis = 3000) {
            composeTestRule.onAllNodesWithTag("wellness_dashboard_screen").fetchSemanticsNodes().isNotEmpty()
        }

        // 3. Open Digital Zen Garden, save session, return
        composeTestRule.onNodeWithTag("wellness_game_card_digital_zen_garden").performScrollTo().performClick()
        composeTestRule.waitUntil(timeoutMillis = 3000) {
            composeTestRule.onAllNodesWithTag("game_digital_zen_garden").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("zen_save_session_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("game_back_button").performScrollTo().performClick()
        composeTestRule.waitUntil(timeoutMillis = 3000) {
            composeTestRule.onAllNodesWithTag("wellness_dashboard_screen").fetchSemanticsNodes().isNotEmpty()
        }

        // 4. Open Bubble Pop game, save session & return
        composeTestRule.onNodeWithTag("wellness_game_card_bubble_pop").performScrollTo().performClick()
        composeTestRule.waitUntil(timeoutMillis = 3000) {
            composeTestRule.onAllNodesWithTag("game_bubble_pop").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("bubble_pop_save_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("game_back_button").performScrollTo().performClick()
        composeTestRule.waitUntil(timeoutMillis = 3000) {
            composeTestRule.onAllNodesWithTag("wellness_dashboard_screen").fetchSemanticsNodes().isNotEmpty()
        }

        // 5. Open Nature Escape game, switch scenes & return
        composeTestRule.onNodeWithTag("wellness_game_card_nature_escape").performScrollTo().performClick()
        composeTestRule.waitUntil(timeoutMillis = 3000) {
            composeTestRule.onAllNodesWithTag("game_nature_escape").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("nature_scene_ocean_horizon").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("game_back_button").performScrollTo().performClick()
        composeTestRule.waitUntil(timeoutMillis = 3000) {
            composeTestRule.onAllNodesWithTag("wellness_dashboard_screen").fetchSemanticsNodes().isNotEmpty()
        }

        // Verify Wellness History tab displays saved sessions cleanly
        composeTestRule.onNodeWithTag("wellness_tab_history").performScrollTo().performClick()
        composeTestRule.waitUntil(timeoutMillis = 3000) {
            composeTestRule.onAllNodesWithTag("wellness_history_section").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("wellness_history_section").assertExists()

        // Resume Work callback fires cleanly
        composeTestRule.onNodeWithTag("wellness_resume_work_button").performScrollTo().performClick()
        assertTrue(resumedWork)
    }
}
