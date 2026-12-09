package com.example.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.PostureRepository
import com.example.data.local.ExerciseCompletionEntity
import com.example.data.local.PostureAppDatabase
import com.example.data.local.PostureSessionEntity
import com.example.domain.AuthSecurity
import com.example.domain.PdfReportExporter
import com.example.domain.PostureBiomechanicalEngine
import com.example.domain.RsiScreeningEngine
import com.example.model.BiometricFeatures
import com.example.model.ErgonomicStretch
import com.example.model.ExerciseCompletionRecord
import com.example.model.HistoryRecord
import com.example.model.LiveSessionStats
import com.example.model.PosturePreset
import com.example.model.PostureStateData
import com.example.model.RsiScreeningInput
import com.example.model.RsiScreeningResult
import com.example.model.UserProfile
import com.example.notifications.PostureAlertNotifier
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PostureViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("postureguard_prefs", Context.MODE_PRIVATE)

    private val repository: PostureRepository = run {
        val db = PostureAppDatabase.getInstance(application)
        PostureRepository(
            sessionDao = db.postureSessionDao(),
            engine = PostureBiomechanicalEngine(),
            userDao = db.userDao(),
            exerciseDao = db.exerciseCompletionDao(),
            rsiScreeningDao = db.rsiScreeningDao()
        )
    }
    private val alertNotifier: PostureAlertNotifier = PostureAlertNotifier(application)

    private val _alertEvents = MutableSharedFlow<String>(extraBufferCapacity = 6)
    val alertEvents: SharedFlow<String> = _alertEvents.asSharedFlow()

    // Authentication & User Profile State
    private val _currentUser = MutableStateFlow<UserProfile?>(null)
    val currentUser: StateFlow<UserProfile?> = _currentUser.asStateFlow()

    private val _authError = MutableStateFlow<String?>(null)
    val authError: StateFlow<String?> = _authError.asStateFlow()

    private val _authLoading = MutableStateFlow(false)
    val authLoading: StateFlow<Boolean> = _authLoading.asStateFlow()

    // Live Posture & Monitoring State
    private val _postureState = MutableStateFlow(PostureStateData())
    val postureState: StateFlow<PostureStateData> = _postureState.asStateFlow()

    private val _isMonitoring = MutableStateFlow(false)
    val isMonitoring: StateFlow<Boolean> = _isMonitoring.asStateFlow()

    private val _liveStats = MutableStateFlow(LiveSessionStats())
    val liveStats: StateFlow<LiveSessionStats> = _liveStats.asStateFlow()

    private val _selectedPresetId = MutableStateFlow("good_upright")
    val selectedPresetId: StateFlow<String> = _selectedPresetId.asStateFlow()

    private val _currentFeatures = MutableStateFlow(PostureBiomechanicalEngine.PRESETS.first().features)
    val currentFeatures: StateFlow<BiometricFeatures> = _currentFeatures.asStateFlow()

    // Real Persisted Analytics State (zero fake data)
    private val _history = MutableStateFlow<List<HistoryRecord>>(emptyList())
    val history: StateFlow<List<HistoryRecord>> = _history.asStateFlow()

    private val _exerciseHistory = MutableStateFlow<List<ExerciseCompletionRecord>>(emptyList())
    val exerciseHistory: StateFlow<List<ExerciseCompletionRecord>> = _exerciseHistory.asStateFlow()

    private val _rsiScreeningInput = MutableStateFlow(RsiScreeningInput())
    val rsiScreeningInput: StateFlow<RsiScreeningInput> = _rsiScreeningInput.asStateFlow()

    private val _latestRsiScreening = MutableStateFlow<RsiScreeningResult?>(null)
    val latestRsiScreening: StateFlow<RsiScreeningResult?> = _latestRsiScreening.asStateFlow()

    private val _rsiScreeningHistory = MutableStateFlow<List<RsiScreeningResult>>(emptyList())
    val rsiScreeningHistory: StateFlow<List<RsiScreeningResult>> = _rsiScreeningHistory.asStateFlow()

    // Settings & Theme State
    private val _isDarkTheme = MutableStateFlow(prefs.getBoolean("dark_theme", false))
    val isDarkTheme: StateFlow<Boolean> = _isDarkTheme.asStateFlow()

    private val _backendUrl = MutableStateFlow(prefs.getString("backend_url", "http://10.0.2.2:8000/") ?: "http://10.0.2.2:8000/")
    val backendUrl: StateFlow<String> = _backendUrl.asStateFlow()

    private val _backendStatusText = MutableStateFlow("On-Device Calibration Mode (Backend Not Connected)")
    val backendStatusText: StateFlow<String> = _backendStatusText.asStateFlow()

    private val _sensitivityLevel = MutableStateFlow(2)
    val sensitivityLevel: StateFlow<Int> = _sensitivityLevel.asStateFlow()

    private val _breakReminderMinutes = MutableStateFlow(prefs.getInt("break_reminder_min", 30))
    val breakReminderMinutes: StateFlow<Int> = _breakReminderMinutes.asStateFlow()

    private val _notificationsEnabled = MutableStateFlow(prefs.getBoolean("notifications_enabled", true))
    val notificationsEnabled: StateFlow<Boolean> = _notificationsEnabled.asStateFlow()

    private val _soundFeedbackEnabled = MutableStateFlow(prefs.getBoolean("sound_enabled", false))
    val soundFeedbackEnabled: StateFlow<Boolean> = _soundFeedbackEnabled.asStateFlow()

    private val _storeLocalHistory = MutableStateFlow(prefs.getBoolean("store_local_history", true))
    val storeLocalHistory: StateFlow<Boolean> = _storeLocalHistory.asStateFlow()

    // Guided Exercise Timer State
    private val _activeStretch = MutableStateFlow<ErgonomicStretch?>(null)
    val activeStretch: StateFlow<ErgonomicStretch?> = _activeStretch.asStateFlow()

    private val _stretchRemainingSeconds = MutableStateFlow(0)
    val stretchRemainingSeconds: StateFlow<Int> = _stretchRemainingSeconds.asStateFlow()

    private var timerJob: Job? = null
    private var stretchJob: Job? = null
    private var userDataJobs: MutableList<Job> = mutableListOf()
    private var secondsElapsed = 0L

    init {
        repository.updateBackendUrl(_backendUrl.value)
        viewModelScope.launch {
            evaluateSnapshot(_currentFeatures.value)
            val savedEmail = prefs.getString("active_user_email", null)
            if (!savedEmail.isNullOrBlank()) {
                val profile = repository.getUserByEmail(savedEmail)
                if (profile != null) {
                    activateUserSession(profile)
                }
            }
        }
    }

    // --- Authentication Actions ---

    fun clearAuthError() {
        _authError.value = null
    }

    fun register(fullName: String, email: String, password: String, confirmPassword: String, onSuccess: () -> Unit) {
        val nameErr = AuthSecurity.validateFullName(fullName)
        val emailErr = AuthSecurity.validateEmail(email)
        val passErr = AuthSecurity.validatePassword(password)
        when {
            nameErr != null -> { _authError.value = nameErr; return }
            emailErr != null -> { _authError.value = emailErr; return }
            passErr != null -> { _authError.value = passErr; return }
            password != confirmPassword -> { _authError.value = "Passwords do not match."; return }
        }

        viewModelScope.launch {
            _authLoading.value = true
            _authError.value = null
            val res = repository.registerUser(fullName, email, password)
            _authLoading.value = false
            res.onSuccess { profile ->
                activateUserSession(profile)
                _alertEvents.tryEmit("Welcome to PostureGuard AI, ${profile.fullName}!")
                onSuccess()
            }.onFailure { err ->
                _authError.value = err.message ?: "Registration failed."
            }
        }
    }

    fun login(email: String, password: String, onSuccess: () -> Unit) {
        val emailErr = AuthSecurity.validateEmail(email)
        if (emailErr != null) { _authError.value = emailErr; return }
        if (password.isBlank()) { _authError.value = "Password is required."; return }

        viewModelScope.launch {
            _authLoading.value = true
            _authError.value = null
            val res = repository.loginUser(email, password)
            _authLoading.value = false
            res.onSuccess { profile ->
                activateUserSession(profile)
                _alertEvents.tryEmit("Signed in as ${profile.fullName}")
                onSuccess()
            }.onFailure { err ->
                _authError.value = err.message ?: "Login failed."
            }
        }
    }

    fun resetPassword(email: String, newPassword: String, onComplete: (Boolean, String) -> Unit) {
        val emailErr = AuthSecurity.validateEmail(email)
        val passErr = AuthSecurity.validatePassword(newPassword)
        if (emailErr != null) { onComplete(false, emailErr); return }
        if (passErr != null) { onComplete(false, passErr); return }

        viewModelScope.launch {
            val res = repository.resetPassword(email, newPassword)
            res.onSuccess {
                onComplete(true, "Password updated successfully. You can now sign in.")
            }.onFailure { err ->
                onComplete(false, err.message ?: "Could not reset password.")
            }
        }
    }

    fun logout(onLoggedOut: () -> Unit) {
        if (_isMonitoring.value) {
            _isMonitoring.value = false
            timerJob?.cancel()
        }
        userDataJobs.forEach { it.cancel() }
        userDataJobs.clear()
        prefs.edit().remove("active_user_email").apply()
        _currentUser.value = null
        _history.value = emptyList()
        _exerciseHistory.value = emptyList()
        _rsiScreeningHistory.value = emptyList()
        _latestRsiScreening.value = null
        _liveStats.value = LiveSessionStats()
        secondsElapsed = 0L
        onLoggedOut()
    }

    fun updateProfile(fullName: String, roleTitle: String, dailyGoalMinutes: Int, workHoursPerDay: Int) {
        val current = _currentUser.value ?: return
        val nameErr = AuthSecurity.validateFullName(fullName)
        if (nameErr != null) {
            _alertEvents.tryEmit(nameErr)
            return
        }
        val updated = current.copy(
            fullName = fullName.trim(),
            roleTitle = roleTitle.trim().ifBlank { "Knowledge Worker" },
            dailyGoalMinutes = dailyGoalMinutes.coerceIn(30, 720),
            workHoursPerDay = workHoursPerDay.coerceIn(1, 16)
        )
        viewModelScope.launch {
            repository.updateUserProfile(updated).onSuccess {
                _currentUser.value = it
                _alertEvents.tryEmit("Profile updated.")
            }
        }
    }

    private fun activateUserSession(profile: UserProfile) {
        _currentUser.value = profile
        prefs.edit().putString("active_user_email", profile.email).apply()
        observeUserTelemetry(profile.email)
    }

    private fun observeUserTelemetry(email: String) {
        userDataJobs.forEach { it.cancel() }
        userDataJobs.clear()

        userDataJobs += viewModelScope.launch {
            repository.observeSessionsForUser(email)?.collect { entities ->
                _history.value = entities.map { entity ->
                    val mins = (entity.durationSeconds / 60).coerceAtLeast(1)
                    HistoryRecord(
                        id = entity.id.toString(),
                        timestamp = entity.timestampLabel,
                        state = entity.dominantState,
                        durationFormatted = "${mins}m (${entity.complianceScore}% score)",
                        summary = entity.summary,
                        complianceScore = entity.complianceScore,
                        avgRsiScore = entity.avgRsiScore,
                        durationSeconds = entity.durationSeconds,
                        goodSeconds = entity.goodSeconds,
                        poorSeconds = entity.poorSeconds,
                        alertCount = entity.alertCount
                    )
                }
            }
        }

        userDataJobs += viewModelScope.launch {
            repository.observeExercisesForUser(email)?.collect { list ->
                _exerciseHistory.value = list.map {
                    ExerciseCompletionRecord(
                        id = it.id,
                        exerciseId = it.exerciseId,
                        exerciseTitle = it.exerciseTitle,
                        targetRegion = it.targetRegion,
                        durationSeconds = it.durationSeconds,
                        completedAtLabel = it.completedAtLabel
                    )
                }
            }
        }

        userDataJobs += viewModelScope.launch {
            repository.observeRsiScreeningsForUser(email)?.collect { list ->
                val mapped = list.map {
                    RsiScreeningResult(
                        score = it.riskScore,
                        category = it.riskCategory,
                        contributingFactors = it.factorsSummary.split(" | ").filter { s -> s.isNotBlank() },
                        recommendations = it.recommendationsSummary.split(" | ").filter { s -> s.isNotBlank() },
                        timestampLabel = it.timestampLabel
                    )
                }
                _rsiScreeningHistory.value = mapped
                _latestRsiScreening.value = mapped.firstOrNull()
            }
        }
    }

    // --- Posture & Monitoring ---

    fun applyPreset(preset: PosturePreset) {
        _selectedPresetId.value = preset.id
        _currentFeatures.value = preset.features
        viewModelScope.launch {
            repeat(6) {
                evaluateSnapshot(preset.features)
            }
        }
    }

    fun updateBiometricFeatures(updated: BiometricFeatures) {
        _selectedPresetId.value = "custom"
        _currentFeatures.value = updated
        viewModelScope.launch {
            repeat(4) {
                evaluateSnapshot(updated)
            }
        }
    }

    private fun publishPostureState(state: PostureStateData, countTowardSession: Boolean = false) {
        _postureState.value = state
        val alertBanner = alertNotifier.notifyIfNeeded(
            state = state,
            notificationsEnabled = _notificationsEnabled.value,
            soundEnabled = _soundFeedbackEnabled.value
        )
        var firedAlert = false
        if (alertBanner != null) {
            firedAlert = true
            _alertEvents.tryEmit(alertBanner)
        }
        if (countTowardSession) {
            val prev = _liveStats.value
            val isGood = state.overallState == "GOOD"
            _liveStats.value = prev.copy(
                totalMonitoringSeconds = prev.totalMonitoringSeconds + 1,
                correctPostureSeconds = prev.correctPostureSeconds + if (isGood) 1 else 0,
                incorrectPostureSeconds = prev.incorrectPostureSeconds + if (!isGood) 1 else 0,
                alertCount = prev.alertCount + if (firedAlert) 1 else 0
            )
        }
    }

    private suspend fun evaluateSnapshot(
        features: BiometricFeatures,
        tryRemote: Boolean = false,
        countTowardSession: Boolean = false
    ) {
        val evaluated = repository.evaluateFeatures(
            features = features,
            sessionDurationSeconds = secondsElapsed,
            tryRemoteBackend = tryRemote
        )
        publishPostureState(evaluated, countTowardSession = countTowardSession)
    }

    fun toggleMonitoring() {
        if (!_isMonitoring.value) startMonitoring() else stopMonitoringAndSave()
    }

    fun startMonitoring() {
        if (_isMonitoring.value) return
        _isMonitoring.value = true
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (true) {
                delay(1000L)
                secondsElapsed++
                val shouldPollBackend = repository.isBackendOnline || (secondsElapsed % 3L == 1L)
                if (shouldPollBackend) {
                    val liveRemote = repository.fetchLatestFromBackend(secondsElapsed)
                    if (liveRemote != null) {
                        _currentFeatures.value = liveRemote.features
                        publishPostureState(liveRemote, countTowardSession = true)
                        _backendStatusText.value = "Live MediaPipe Backend Sync Active (${_backendUrl.value})"
                        continue
                    }
                }
                evaluateSnapshot(_currentFeatures.value, tryRemote = false, countTowardSession = true)
            }
        }
    }

    fun stopMonitoringAndSave() {
        _isMonitoring.value = false
        timerJob?.cancel()
        if (_storeLocalHistory.value && secondsElapsed > 0) {
            saveCurrentSessionToHistory()
        }
    }

    fun restartMonitoring() {
        timerJob?.cancel()
        _isMonitoring.value = false
        secondsElapsed = 0L
        _liveStats.value = LiveSessionStats()
        repository.resetSmoothing()
        startMonitoring()
    }

    fun saveCurrentSessionToHistory() {
        val userEmail = _currentUser.value?.email ?: return
        val current = _postureState.value
        val stats = _liveStats.value
        val formatter = SimpleDateFormat("MMM dd, hh:mm a", Locale.US)
        val label = formatter.format(Date())
        val totalSecs = stats.totalMonitoringSeconds.coerceAtLeast(secondsElapsed).coerceAtLeast(30L)
        val goodSecs = if (stats.totalMonitoringSeconds > 0) stats.correctPostureSeconds
        else ((totalSecs * current.goodPercentage) / 100f).toLong()
        val poorSecs = (totalSecs - goodSecs).coerceAtLeast(0L)
        val compliance = if (totalSecs > 0) ((goodSecs * 100L) / totalSecs).toInt().coerceIn(0, 100)
        else (current.goodPercentage + current.warningPercentage * 0.4f).toInt().coerceIn(0, 100)
        val summaryText = current.explanations.firstOrNull()
            ?: "Posture session logged with ${current.overallState} alignment."

        viewModelScope.launch {
            repository.saveSession(
                PostureSessionEntity(
                    userEmail = userEmail,
                    timestampLabel = label,
                    dominantState = current.overallState,
                    primaryCategory = current.primaryCategory,
                    durationSeconds = totalSecs,
                    goodSeconds = goodSecs,
                    poorSeconds = poorSecs,
                    alertCount = stats.alertCount,
                    complianceScore = compliance,
                    avgRsiScore = current.rsiAssessment.rsiScore,
                    avgNeckAngleDeg = current.features.neckInclinationDeg,
                    summary = summaryText
                )
            )
            _alertEvents.tryEmit("Monitoring session saved to your analytics history.")
        }
    }

    fun clearAllPersonalData() {
        val email = _currentUser.value?.email ?: return
        viewModelScope.launch {
            repository.clearAllUserData(email)
            _liveStats.value = LiveSessionStats()
            secondsElapsed = 0L
            _alertEvents.tryEmit("All personal telemetry & history cleared.")
        }
    }

    fun resetSmoothingBuffer() {
        repository.resetSmoothing()
        viewModelScope.launch { evaluateSnapshot(_currentFeatures.value) }
    }

    // --- RSI Screening Module ---

    fun updateRsiScreeningInput(updated: RsiScreeningInput) {
        _rsiScreeningInput.value = updated
    }

    fun runAndSaveRsiScreening() {
        val result = RsiScreeningEngine.evaluate(_rsiScreeningInput.value)
        _latestRsiScreening.value = result
        val email = _currentUser.value?.email
        if (!email.isNullOrBlank() && _storeLocalHistory.value) {
            viewModelScope.launch {
                repository.saveRsiScreening(email, result)
            }
        }
        _alertEvents.tryEmit("RSI Screening Complete: ${result.category} RISK (${result.score}/100)")
    }

    // --- Guided Exercise Library ---

    fun startGuidedStretch(stretch: ErgonomicStretch) {
        stretchJob?.cancel()
        _activeStretch.value = stretch
        _stretchRemainingSeconds.value = stretch.durationSeconds
        stretchJob = viewModelScope.launch {
            while (_stretchRemainingSeconds.value > 0) {
                delay(1000L)
                _stretchRemainingSeconds.value = (_stretchRemainingSeconds.value - 1).coerceAtLeast(0)
            }
            recordExerciseCompletion(stretch)
            _activeStretch.value = null
        }
    }

    fun completeActiveStretchNow() {
        val current = _activeStretch.value ?: return
        stretchJob?.cancel()
        _activeStretch.value = null
        _stretchRemainingSeconds.value = 0
        viewModelScope.launch {
            recordExerciseCompletion(current)
        }
    }

    fun cancelGuidedStretch() {
        stretchJob?.cancel()
        _activeStretch.value = null
        _stretchRemainingSeconds.value = 0
    }

    private suspend fun recordExerciseCompletion(stretch: ErgonomicStretch) {
        val email = _currentUser.value?.email ?: return
        val timeLabel = SimpleDateFormat("MMM dd, hh:mm a", Locale.US).format(Date())
        repository.saveExerciseCompletion(
            ExerciseCompletionEntity(
                userEmail = email,
                exerciseId = stretch.id,
                exerciseTitle = stretch.title,
                targetRegion = stretch.targetRegion,
                durationSeconds = stretch.durationSeconds,
                completedAtLabel = timeLabel
            )
        )
        _alertEvents.tryEmit("Completed: ${stretch.title}!")
    }

    // --- PDF Report Export ---

    fun exportPdfReport() {
        val user = _currentUser.value ?: UserProfile(fullName = "PostureGuard User", email = "local")
        val result = PdfReportExporter.exportReport(
            context = getApplication(),
            user = user,
            sessions = _history.value,
            exercises = _exerciseHistory.value,
            latestScreening = _latestRsiScreening.value
        )
        result.onSuccess { path ->
            _alertEvents.tryEmit("PDF report saved to $path")
        }.onFailure { err ->
            _alertEvents.tryEmit("PDF export failed: ${err.message}")
        }
    }

    // --- Settings ---

    fun setDarkTheme(enabled: Boolean) {
        _isDarkTheme.value = enabled
        prefs.edit().putBoolean("dark_theme", enabled).apply()
    }

    fun updateSensitivity(level: Int) {
        val clamped = level.coerceIn(1, 3)
        _sensitivityLevel.value = clamped
        repository.setSensitivity(clamped)
        viewModelScope.launch {
            repeat(5) { evaluateSnapshot(_currentFeatures.value) }
        }
    }

    fun setBreakReminderMinutes(minutes: Int) {
        _breakReminderMinutes.value = minutes
        prefs.edit().putInt("break_reminder_min", minutes).apply()
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        _notificationsEnabled.value = enabled
        prefs.edit().putBoolean("notifications_enabled", enabled).apply()
    }

    fun setSoundFeedbackEnabled(enabled: Boolean) {
        _soundFeedbackEnabled.value = enabled
        prefs.edit().putBoolean("sound_enabled", enabled).apply()
    }

    fun setStoreLocalHistory(enabled: Boolean) {
        _storeLocalHistory.value = enabled
        prefs.edit().putBoolean("store_local_history", enabled).apply()
    }

    fun sendTestRsiNotification() {
        val sent = alertNotifier.sendTestNotification(soundEnabled = _soundFeedbackEnabled.value)
        if (sent) {
            _alertEvents.tryEmit("Test RSI alert notification sent to your status bar.")
        } else {
            _alertEvents.tryEmit("Enable Notification permission in Android settings to receive status bar RSI alerts.")
        }
    }

    fun updateBackendUrl(url: String) {
        _backendUrl.value = url
        repository.updateBackendUrl(url)
        prefs.edit().putString("backend_url", url).apply()
    }

    fun testBackendConnection() {
        viewModelScope.launch {
            val normalized = repository.updateBackendUrl(_backendUrl.value)
            _backendUrl.value = normalized
            prefs.edit().putString("backend_url", normalized).apply()
            _backendStatusText.value = "Testing connection to $normalized..."
            val connected = repository.pingBackend()
            if (connected) {
                val liveRemote = repository.fetchLatestFromBackend(secondsElapsed)
                if (liveRemote != null) {
                    _currentFeatures.value = liveRemote.features
                    publishPostureState(liveRemote)
                    _backendStatusText.value = "Connected & Synced ($normalized)"
                } else {
                    _backendStatusText.value = "Connected to Backend ($normalized) — Waiting for PC webcam stream"
                }
            } else {
                val reason = repository.lastBackendError?.let { " ($it)" } ?: ""
                _backendStatusText.value = "Backend Offline$reason — On-Device Demo/Calibration Mode"
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        timerJob?.cancel()
        stretchJob?.cancel()
        userDataJobs.forEach { it.cancel() }
    }
}
