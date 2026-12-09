package com.example.wellness.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.wellness.model.WellnessGameType
import com.example.wellness.ui.games.BreathingBubbleGame
import com.example.wellness.ui.games.BubblePopGame
import com.example.wellness.ui.games.DigitalZenGardenGame
import com.example.wellness.ui.games.MemoryMatchGame
import com.example.wellness.ui.games.NatureEscapeGame
import com.example.wellness.viewmodel.WellnessViewModel

/**
 * Self-contained host composable for the Stress Relief & Mind Wellness module.
 * Routes between the Wellness Dashboard and each of the 5 modular mini-games.
 */
@Composable
fun WellnessModuleHost(
    wellnessViewModel: WellnessViewModel,
    breakReminderMinutes: Int,
    monitoringSeconds: Long,
    initialSectionTab: Int = 0,
    onResumeWork: () -> Unit
) {
    val activeGame by wellnessViewModel.activeGame.collectAsStateWithLifecycle()
    val metrics by wellnessViewModel.metrics.collectAsStateWithLifecycle()
    val sessions by wellnessViewModel.sessions.collectAsStateWithLifecycle()
    val moods by wellnessViewModel.moods.collectAsStateWithLifecycle()
    val breakSuggestion by wellnessViewModel.breakSuggestion.collectAsStateWithLifecycle()
    val reducedMotion by wellnessViewModel.reducedMotion.collectAsStateWithLifecycle()

    if (activeGame != null) {
        BackHandler { wellnessViewModel.closeGame() }
    }

    WellnessAmbientBackground(reducedMotion = reducedMotion) {
        Crossfade(
            targetState = activeGame,
            animationSpec = tween(durationMillis = if (reducedMotion) 80 else 240),
            label = "wellness_game_crossfade"
        ) { game ->
            when (game) {
                null -> {
                    WellnessDashboardScreen(
                        metrics = metrics,
                        sessions = sessions,
                        moods = moods,
                        breakSuggestion = breakSuggestion,
                        breakReminderMinutes = breakReminderMinutes,
                        monitoringSeconds = monitoringSeconds,
                        reducedMotion = reducedMotion,
                        initialSectionTab = initialSectionTab,
                        onToggleReducedMotion = { wellnessViewModel.setReducedMotion(it) },
                        onOpenGame = { wellnessViewModel.openGame(it) },
                        onLogMood = { mood, note -> wellnessViewModel.logMood(mood, note) },
                        onSkipBreakSuggestion = { wellnessViewModel.skipBreakSuggestion() },
                        onResumeWork = onResumeWork
                    )
                }
                WellnessGameType.BREATHING_BUBBLE -> {
                    BreathingBubbleGame(
                        reducedMotion = reducedMotion,
                        onBack = { wellnessViewModel.closeGame() },
                        onSessionCompleted = { duration, summary ->
                            wellnessViewModel.recordCompletedSession(
                                WellnessGameType.BREATHING_BUBBLE,
                                duration,
                                summary
                            )
                        }
                    )
                }
                WellnessGameType.MEMORY_MATCH -> {
                    MemoryMatchGame(
                        reducedMotion = reducedMotion,
                        onBack = { wellnessViewModel.closeGame() },
                        onSessionCompleted = { duration, summary ->
                            wellnessViewModel.recordCompletedSession(
                                WellnessGameType.MEMORY_MATCH,
                                duration,
                                summary
                            )
                        }
                    )
                }
                WellnessGameType.DIGITAL_ZEN_GARDEN -> {
                    DigitalZenGardenGame(
                        reducedMotion = reducedMotion,
                        onBack = { wellnessViewModel.closeGame() },
                        onSessionCompleted = { duration, summary ->
                            wellnessViewModel.recordCompletedSession(
                                WellnessGameType.DIGITAL_ZEN_GARDEN,
                                duration,
                                summary
                            )
                        }
                    )
                }
                WellnessGameType.BUBBLE_POP -> {
                    BubblePopGame(
                        reducedMotion = reducedMotion,
                        onBack = { wellnessViewModel.closeGame() },
                        onSessionCompleted = { duration, summary ->
                            wellnessViewModel.recordCompletedSession(
                                WellnessGameType.BUBBLE_POP,
                                duration,
                                summary
                            )
                        }
                    )
                }
                WellnessGameType.NATURE_ESCAPE -> {
                    NatureEscapeGame(
                        reducedMotion = reducedMotion,
                        onBack = { wellnessViewModel.closeGame() },
                        onSessionCompleted = { duration, summary ->
                            wellnessViewModel.recordCompletedSession(
                                WellnessGameType.NATURE_ESCAPE,
                                duration,
                                summary
                            )
                        }
                    )
                }
            }
        }
    }
}
