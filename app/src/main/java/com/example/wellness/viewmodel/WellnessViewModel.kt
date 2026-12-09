package com.example.wellness.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.wellness.data.MoodCheckInEntity
import com.example.wellness.data.WellnessDatabase
import com.example.wellness.data.WellnessSessionEntity
import com.example.wellness.model.MoodCheckInRecord
import com.example.wellness.model.MoodType
import com.example.wellness.model.WellnessBreakSuggestion
import com.example.wellness.model.WellnessDashboardMetrics
import com.example.wellness.model.WellnessGameType
import com.example.wellness.model.WellnessSessionRecord
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class WellnessViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("postureguard_wellness_prefs", Context.MODE_PRIVATE)
    private val dao = WellnessDatabase.getInstance(application).wellnessDao()

    private val _wellnessEvents = MutableSharedFlow<String>(extraBufferCapacity = 6)
    val wellnessEvents: SharedFlow<String> = _wellnessEvents.asSharedFlow()

    private val _reducedMotion = MutableStateFlow(prefs.getBoolean("reduced_motion", false))
    val reducedMotion: StateFlow<Boolean> = _reducedMotion.asStateFlow()

    private val _activeGame = MutableStateFlow<WellnessGameType?>(null)
    val activeGame: StateFlow<WellnessGameType?> = _activeGame.asStateFlow()

    private val _sessions = MutableStateFlow<List<WellnessSessionRecord>>(emptyList())
    val sessions: StateFlow<List<WellnessSessionRecord>> = _sessions.asStateFlow()

    private val _moods = MutableStateFlow<List<MoodCheckInRecord>>(emptyList())
    val moods: StateFlow<List<MoodCheckInRecord>> = _moods.asStateFlow()

    private val _metrics = MutableStateFlow(WellnessDashboardMetrics())
    val metrics: StateFlow<WellnessDashboardMetrics> = _metrics.asStateFlow()

    private val _breakSuggestion = MutableStateFlow(WellnessBreakSuggestion())
    val breakSuggestion: StateFlow<WellnessBreakSuggestion> = _breakSuggestion.asStateFlow()

    private var boundEmail: String? = null
    private var observeJobs: MutableList<Job> = mutableListOf()
    private var snoozedUntilEpochMs: Long = 0L

    fun bindUser(email: String?) {
        val normalized = email?.trim()?.lowercase(Locale.US)
        if (normalized == boundEmail) return
        boundEmail = normalized

        observeJobs.forEach { it.cancel() }
        observeJobs.clear()

        if (normalized.isNullOrBlank()) {
            _sessions.value = emptyList()
            _moods.value = emptyList()
            _metrics.value = WellnessDashboardMetrics()
            _activeGame.value = null
            _breakSuggestion.value = WellnessBreakSuggestion()
            return
        }

        observeJobs += viewModelScope.launch {
            dao.observeSessionsForUser(normalized).collect { list ->
                val mapped = list.map {
                    WellnessSessionRecord(
                        id = it.id,
                        gameType = WellnessGameType.fromId(it.gameId),
                        durationSeconds = it.durationSeconds,
                        summary = it.summary,
                        completedAtLabel = it.completedAtLabel,
                        completedAtEpochMs = it.completedAtEpochMs
                    )
                }
                _sessions.value = mapped
                recomputeMetrics(mapped, _moods.value)
            }
        }

        observeJobs += viewModelScope.launch {
            dao.observeMoodsForUser(normalized).collect { list ->
                val mapped = list.map {
                    MoodCheckInRecord(
                        id = it.id,
                        mood = MoodType.fromId(it.moodId),
                        note = it.note,
                        timestampLabel = it.timestampLabel,
                        createdAtEpochMs = it.createdAtEpochMs
                    )
                }
                _moods.value = mapped
                recomputeMetrics(_sessions.value, mapped)
            }
        }
    }

    private fun recomputeMetrics(
        sessions: List<WellnessSessionRecord>,
        moods: List<MoodCheckInRecord>
    ) {
        val startOfToday = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val dailySecs = sessions
            .filter { it.completedAtEpochMs >= startOfToday }
            .sumOf { it.durationSeconds }

        val recentGames = sessions
            .map { it.gameType }
            .distinct()
            .take(4)

        _metrics.value = WellnessDashboardMetrics(
            dailyRelaxationSeconds = dailySecs,
            totalCompletedSessions = sessions.size,
            recentlyPlayedGames = recentGames,
            latestMood = moods.firstOrNull()
        )
    }

    fun setReducedMotion(enabled: Boolean) {
        _reducedMotion.value = enabled
        prefs.edit().putBoolean("reduced_motion", enabled).apply()
    }

    fun openGame(game: WellnessGameType) {
        _activeGame.value = game
    }

    fun closeGame() {
        _activeGame.value = null
    }

    fun recordCompletedSession(
        game: WellnessGameType,
        durationSeconds: Int,
        summary: String
    ) {
        val email = boundEmail ?: "local_guest"
        val cleanDuration = durationSeconds.coerceAtLeast(15)
        val label = SimpleDateFormat("MMM dd, hh:mm a", Locale.US).format(Date())
        viewModelScope.launch {
            dao.insertSession(
                WellnessSessionEntity(
                    userEmail = email,
                    gameId = game.id,
                    durationSeconds = cleanDuration,
                    summary = summary,
                    completedAtLabel = label
                )
            )
            // Taking a relaxation break resets any active break nudge cleanly
            _breakSuggestion.value = WellnessBreakSuggestion(isVisible = false)
            snoozedUntilEpochMs = System.currentTimeMillis() + 10 * 60_000L
            _wellnessEvents.tryEmit("Saved ${game.title} (${formatWellnessDuration(cleanDuration)}) to Wellness History.")
        }
    }

    fun logMood(mood: MoodType, note: String = "") {
        val email = boundEmail ?: "local_guest"
        val label = SimpleDateFormat("MMM dd, hh:mm a", Locale.US).format(Date())
        viewModelScope.launch {
            dao.insertMood(
                MoodCheckInEntity(
                    userEmail = email,
                    moodId = mood.id,
                    note = note.trim(),
                    timestampLabel = label
                )
            )
            _wellnessEvents.tryEmit("Mood check-in logged: ${mood.label}")
        }
    }

    /**
     * Non-intrusive smart break integration with PostureGuard's live monitoring & RSI signals.
     * Never pauses monitoring or forces game play; surfaces an optional recommendation card only.
     */
    fun evaluateSmartBreakRecommendation(
        monitoringSeconds: Long,
        breakReminderMinutes: Int,
        overallPostureState: String,
        rsiScore: Float,
        recommendedBreakSeconds: Int
    ) {
        val now = System.currentTimeMillis()
        if (now < snoozedUntilEpochMs) return

        val sittingMinutes = (monitoringSeconds / 60L).toInt()
        val thresholdSeconds = breakReminderMinutes.coerceAtLeast(1) * 60L

        val (shouldSuggest, reason, suggestedGame) = when {
            monitoringSeconds >= thresholdSeconds && monitoringSeconds > 0 -> Triple(
                true,
                "You've been sitting for ${sittingMinutes.coerceAtLeast(breakReminderMinutes)} min. A 2-minute mindful reset can ease fatigue.",
                WellnessGameType.BREATHING_BUBBLE
            )
            overallPostureState == "POOR" || rsiScore >= 50f -> Triple(
                true,
                "Elevated posture strain detected (RSI ${rsiScore.toInt()}/100). Optional calm break ready whenever you're free.",
                WellnessGameType.NATURE_ESCAPE
            )
            recommendedBreakSeconds >= 60 && monitoringSeconds >= 120L -> Triple(
                true,
                "PostureGuard suggests a short decompression pause to refresh your neck, wrists, and focus.",
                WellnessGameType.DIGITAL_ZEN_GARDEN
            )
            else -> Triple(false, "", WellnessGameType.BREATHING_BUBBLE)
        }

        if (shouldSuggest) {
            _breakSuggestion.value = WellnessBreakSuggestion(
                isVisible = true,
                reason = reason,
                recommendedGame = suggestedGame,
                sittingMinutes = sittingMinutes
            )
        }
    }

    fun skipBreakSuggestion() {
        snoozedUntilEpochMs = System.currentTimeMillis() + 15 * 60_000L
        _breakSuggestion.value = WellnessBreakSuggestion(isVisible = false)
    }

    fun clearWellnessDataForCurrentUser() {
        val email = boundEmail ?: return
        viewModelScope.launch {
            dao.clearSessionsForUser(email)
            dao.clearMoodsForUser(email)
        }
    }

    override fun onCleared() {
        super.onCleared()
        observeJobs.forEach { it.cancel() }
    }
}

fun formatWellnessDuration(totalSeconds: Int): String {
    if (totalSeconds <= 0) return "0m"
    val mins = totalSeconds / 60
    val secs = totalSeconds % 60
    return when {
        mins >= 60 -> "${mins / 60}h ${mins % 60}m"
        mins > 0 && secs > 0 -> "${mins}m ${secs}s"
        mins > 0 -> "${mins}m"
        else -> "${secs}s"
    }
}
