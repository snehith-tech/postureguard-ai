package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.components.LiquidGlassBackground
import com.example.ui.screens.*
import com.example.ui.theme.LocalLiquidGlassColors
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.PrimaryPurple
import com.example.viewmodel.PostureViewModel
import com.example.wellness.ui.WellnessModuleHost
import com.example.wellness.ui.WellnessPalette
import com.example.wellness.viewmodel.WellnessViewModel
import java.util.Locale

sealed class AppDestination(val route: String) {
    object Landing : AppDestination("landing")
    object Login : AppDestination("login")
    object Register : AppDestination("register")
    object MainShell : AppDestination("main_shell")
}

sealed class Screen(val route: String, val title: String, val icon: ImageVector) {
    object Dashboard : Screen("dashboard", "Dashboard", Icons.Default.Home)
    object Scanner : Screen("scanner", "Live AI", Icons.Default.CenterFocusStrong)
    object RsiCoach : Screen("rsi_coach", "RSI & Care", Icons.Default.HealthAndSafety)
    object Analytics : Screen("analytics", "Analytics", Icons.Default.Assessment)
    object Settings : Screen("settings", "Settings", Icons.Default.Settings)
    object Profile : Screen("profile", "Profile", Icons.Default.Person)
    object Wellness : Screen("wellness", "Wellness", Icons.Default.Spa)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: PostureViewModel = viewModel()
            val isDarkTheme by viewModel.isDarkTheme.collectAsStateWithLifecycle()
            MyApplicationTheme(darkTheme = isDarkTheme) {
                PostureGuardApp(viewModel = viewModel)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PostureGuardApp(viewModel: PostureViewModel = viewModel()) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val authError by viewModel.authError.collectAsStateWithLifecycle()
    val authLoading by viewModel.authLoading.collectAsStateWithLifecycle()

    val postureState by viewModel.postureState.collectAsStateWithLifecycle()
    val liveStats by viewModel.liveStats.collectAsStateWithLifecycle()
    val isMonitoring by viewModel.isMonitoring.collectAsStateWithLifecycle()
    val selectedPresetId by viewModel.selectedPresetId.collectAsStateWithLifecycle()
    val currentFeatures by viewModel.currentFeatures.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val exerciseHistory by viewModel.exerciseHistory.collectAsStateWithLifecycle()
    val rsiScreeningInput by viewModel.rsiScreeningInput.collectAsStateWithLifecycle()
    val latestRsiScreening by viewModel.latestRsiScreening.collectAsStateWithLifecycle()
    val rsiScreeningHistory by viewModel.rsiScreeningHistory.collectAsStateWithLifecycle()
    val isDarkTheme by viewModel.isDarkTheme.collectAsStateWithLifecycle()
    val notificationsEnabled by viewModel.notificationsEnabled.collectAsStateWithLifecycle()
    val soundFeedbackEnabled by viewModel.soundFeedbackEnabled.collectAsStateWithLifecycle()
    val sensitivityLevel by viewModel.sensitivityLevel.collectAsStateWithLifecycle()
    val breakReminderMinutes by viewModel.breakReminderMinutes.collectAsStateWithLifecycle()
    val storeLocalHistory by viewModel.storeLocalHistory.collectAsStateWithLifecycle()
    val backendUrl by viewModel.backendUrl.collectAsStateWithLifecycle()
    val backendStatusText by viewModel.backendStatusText.collectAsStateWithLifecycle()
    val activeStretch by viewModel.activeStretch.collectAsStateWithLifecycle()
    val stretchRemainingSeconds by viewModel.stretchRemainingSeconds.collectAsStateWithLifecycle()

    val wellnessViewModel: WellnessViewModel = viewModel()
    val wellnessMetrics by wellnessViewModel.metrics.collectAsStateWithLifecycle()
    val wellnessBreakSuggestion by wellnessViewModel.breakSuggestion.collectAsStateWithLifecycle()

    var destination by remember { mutableStateOf<AppDestination>(AppDestination.Landing) }
    var currentScreen by remember { mutableStateOf<Screen>(Screen.Dashboard) }
    var rsiInitialTab by remember { mutableIntStateOf(0) }
    var wellnessInitialTab by remember { mutableIntStateOf(0) }
    var pendingTestNotification by remember { mutableStateOf(false) }

    // Automatically enter MainShell when an authenticated user session is restored
    LaunchedEffect(currentUser) {
        wellnessViewModel.bindUser(currentUser?.email)
        if (currentUser != null && destination != AppDestination.MainShell) {
            destination = AppDestination.MainShell
        }
    }

    // Smart non-intrusive wellness break recommendation linked to live sitting time & RSI signals
    LaunchedEffect(
        currentUser,
        liveStats.totalMonitoringSeconds,
        breakReminderMinutes,
        postureState.overallState,
        postureState.rsiAssessment.rsiScore,
        postureState.rsiAssessment.recommendedBreakSeconds
    ) {
        if (currentUser != null) {
            wellnessViewModel.evaluateSmartBreakRecommendation(
                monitoringSeconds = liveStats.totalMonitoringSeconds,
                breakReminderMinutes = breakReminderMinutes,
                overallPostureState = postureState.overallState,
                rsiScore = postureState.rsiAssessment.rsiScore,
                recommendedBreakSeconds = postureState.rsiAssessment.recommendedBreakSeconds
            )
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (pendingTestNotification) {
            pendingTestNotification = false
            viewModel.sendTestRsiNotification()
        } else if (!granted) {
            viewModel.setNotificationsEnabled(false)
        }
    }

    fun requestNotificationPermissionIfNeeded(triggerTestAfterGrant: Boolean = false) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                pendingTestNotification = triggerTestAfterGrant
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        if (triggerTestAfterGrant) {
            viewModel.sendTestRsiNotification()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.alertEvents.collect { message ->
            snackbarHostState.showSnackbar(
                message = message,
                duration = SnackbarDuration.Short
            )
        }
    }

    LaunchedEffect(Unit) {
        wellnessViewModel.wellnessEvents.collect { message ->
            snackbarHostState.showSnackbar(
                message = message,
                duration = SnackbarDuration.Short
            )
        }
    }

    Crossfade(
        targetState = destination,
        animationSpec = tween(260),
        label = "root_navigation"
    ) { dest ->
        when (dest) {
            is AppDestination.Landing -> {
                LandingScreen(
                    onGetStarted = {
                        viewModel.clearAuthError()
                        destination = AppDestination.Register
                    },
                    onSignIn = {
                        viewModel.clearAuthError()
                        destination = AppDestination.Login
                    }
                )
            }
            is AppDestination.Login -> {
                BackHandler { destination = AppDestination.Landing }
                LoginScreen(
                    authError = authError,
                    isLoading = authLoading,
                    onLogin = { email, pass ->
                        viewModel.login(email, pass) {
                            currentScreen = Screen.Dashboard
                            destination = AppDestination.MainShell
                        }
                    },
                    onResetPassword = { email, newPass, cb ->
                        viewModel.resetPassword(email, newPass, cb)
                    },
                    onNavigateToRegister = {
                        viewModel.clearAuthError()
                        destination = AppDestination.Register
                    },
                    onBackToLanding = { destination = AppDestination.Landing },
                    onClearError = { viewModel.clearAuthError() }
                )
            }
            is AppDestination.Register -> {
                BackHandler { destination = AppDestination.Landing }
                RegisterScreen(
                    authError = authError,
                    isLoading = authLoading,
                    onRegister = { name, email, pass, confirm ->
                        viewModel.register(name, email, pass, confirm) {
                            currentScreen = Screen.Dashboard
                            destination = AppDestination.MainShell
                        }
                    },
                    onNavigateToLogin = {
                        viewModel.clearAuthError()
                        destination = AppDestination.Login
                    },
                    onBackToLanding = { destination = AppDestination.Landing },
                    onClearError = { viewModel.clearAuthError() }
                )
            }
            is AppDestination.MainShell -> {
                val activeUser = currentUser
                if (activeUser == null) {
                    LaunchedEffect(Unit) { destination = AppDestination.Landing }
                    return@Crossfade
                }

                if (currentScreen != Screen.Dashboard) {
                    BackHandler { currentScreen = Screen.Dashboard }
                }

                val bottomTabs = listOf(
                    Screen.Dashboard,
                    Screen.Scanner,
                    Screen.RsiCoach,
                    Screen.Analytics,
                    Screen.Settings
                )
                val glass = LocalLiquidGlassColors.current

                LiquidGlassBackground {
                    Scaffold(
                        modifier = Modifier.fillMaxSize(),
                        containerColor = androidx.compose.ui.graphics.Color.Transparent,
                        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                        topBar = {
                            TopAppBar(
                                title = {
                                    Text(
                                        text = when (currentScreen) {
                                            Screen.Profile -> "User Profile"
                                            Screen.Wellness -> "Mind Wellness"
                                            else -> "PostureGuard AI"
                                        },
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                },
                                navigationIcon = {
                                    if (currentScreen == Screen.Profile || currentScreen == Screen.Wellness) {
                                        IconButton(onClick = {
                                            wellnessViewModel.closeGame()
                                            currentScreen = Screen.Dashboard
                                        }) {
                                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to dashboard")
                                        }
                                    }
                                },
                                actions = {
                                    TextButton(
                                        onClick = {
                                            wellnessInitialTab = 0
                                            wellnessViewModel.closeGame()
                                            currentScreen = Screen.Wellness
                                        },
                                        modifier = Modifier.testTag("topbar_wellness_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Spa,
                                            contentDescription = "Open Stress Relief and Mind Wellness",
                                            tint = WellnessPalette.SageGreen,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "Wellness",
                                            color = WellnessPalette.SageGreen,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    IconButton(
                                        onClick = { currentScreen = Screen.Profile },
                                        modifier = Modifier.testTag("topbar_profile_button")
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = PrimaryPurple.copy(alpha = 0.18f),
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    text = activeUser.fullName.trim().take(1).uppercase(Locale.US).ifBlank { "U" },
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = PrimaryPurple
                                                )
                                            }
                                        }
                                    }
                                },
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = glass.navFill,
                                    titleContentColor = MaterialTheme.colorScheme.onSurface
                                )
                            )
                        },
                        bottomBar = {
                            NavigationBar(
                                containerColor = glass.navFill,
                                tonalElevation = 0.dp
                            ) {
                                bottomTabs.forEach { screen ->
                                    NavigationBarItem(
                                        icon = { Icon(screen.icon, contentDescription = screen.title) },
                                        label = { Text(screen.title, maxLines = 1) },
                                        selected = currentScreen == screen,
                                        onClick = { currentScreen = screen },
                                        modifier = Modifier.testTag("nav_${screen.route}")
                                    )
                                }
                            }
                        }
                    ) { innerPadding ->
                        Box(modifier = Modifier.padding(innerPadding)) {
                            Crossfade(
                                targetState = currentScreen,
                                animationSpec = tween(220),
                                label = "tab_transition"
                            ) { screen ->
                                when (screen) {
                                    is Screen.Dashboard -> {
                                        DashboardScreen(
                                            user = activeUser,
                                            state = postureState,
                                            liveStats = liveStats,
                                            history = history,
                                            latestScreening = latestRsiScreening,
                                            isMonitoring = isMonitoring,
                                            selectedPresetId = selectedPresetId,
                                            breakReminderMinutes = breakReminderMinutes,
                                            onToggleMonitoring = {
                                                if (!isMonitoring && notificationsEnabled) {
                                                    requestNotificationPermissionIfNeeded()
                                                }
                                                viewModel.toggleMonitoring()
                                            },
                                            onSelectPreset = { viewModel.applyPreset(it) },
                                            onOpenScanner = { currentScreen = Screen.Scanner },
                                            onOpenRsiScreening = {
                                                rsiInitialTab = 0
                                                currentScreen = Screen.RsiCoach
                                            },
                                            onOpenExercises = {
                                                rsiInitialTab = 1
                                                currentScreen = Screen.RsiCoach
                                            },
                                            onOpenProfile = { currentScreen = Screen.Profile },
                                            wellnessBreakSuggestion = wellnessBreakSuggestion,
                                            dailyRelaxationSeconds = wellnessMetrics.dailyRelaxationSeconds,
                                            completedWellnessSessions = wellnessMetrics.totalCompletedSessions,
                                            onOpenWellness = {
                                                wellnessInitialTab = 0
                                                wellnessViewModel.closeGame()
                                                currentScreen = Screen.Wellness
                                            },
                                            onStartWellnessGame = { game ->
                                                wellnessInitialTab = 0
                                                wellnessViewModel.openGame(game)
                                                currentScreen = Screen.Wellness
                                            },
                                            onSkipWellnessBreak = { wellnessViewModel.skipBreakSuggestion() },
                                            onOpenWellnessHistory = {
                                                wellnessInitialTab = 1
                                                wellnessViewModel.closeGame()
                                                currentScreen = Screen.Wellness
                                            }
                                        )
                                    }
                                    is Screen.Scanner -> {
                                        ScannerScreen(
                                            state = postureState,
                                            features = currentFeatures,
                                            isMonitoring = isMonitoring,
                                            selectedPresetId = selectedPresetId,
                                            onToggleMonitoring = {
                                                if (!isMonitoring && notificationsEnabled) {
                                                    requestNotificationPermissionIfNeeded()
                                                }
                                                viewModel.toggleMonitoring()
                                            },
                                            onRestartMonitoring = { viewModel.restartMonitoring() },
                                            onSelectPreset = { viewModel.applyPreset(it) },
                                            onUpdateFeatures = { viewModel.updateBiometricFeatures(it) },
                                            onResetSmoothing = { viewModel.resetSmoothingBuffer() }
                                        )
                                    }
                                    is Screen.RsiCoach -> {
                                        RsiCoachScreen(
                                            rsi = postureState.rsiAssessment,
                                            screeningInput = rsiScreeningInput,
                                            latestScreening = latestRsiScreening,
                                            activeStretch = activeStretch,
                                            stretchRemainingSeconds = stretchRemainingSeconds,
                                            completedExercises = exerciseHistory,
                                            initialTab = rsiInitialTab,
                                            onUpdateScreeningInput = { viewModel.updateRsiScreeningInput(it) },
                                            onRunScreening = { viewModel.runAndSaveRsiScreening() },
                                            onStartStretch = { viewModel.startGuidedStretch(it) },
                                            onCompleteStretchNow = { viewModel.completeActiveStretchNow() },
                                            onCancelStretch = { viewModel.cancelGuidedStretch() }
                                        )
                                    }
                                    is Screen.Analytics -> {
                                        AnalyticsScreen(
                                            history = history,
                                            exerciseHistory = exerciseHistory,
                                            rsiScreeningHistory = rsiScreeningHistory,
                                            onSaveSnapshotSession = { viewModel.saveCurrentSessionToHistory() },
                                            onExportPdfReport = { viewModel.exportPdfReport() },
                                            onClearHistory = { viewModel.clearAllPersonalData() }
                                        )
                                    }
                                    is Screen.Settings -> {
                                        SettingsScreen(
                                            isDarkTheme = isDarkTheme,
                                            notificationsEnabled = notificationsEnabled,
                                            soundAlerts = soundFeedbackEnabled,
                                            sensitivityLevel = sensitivityLevel,
                                            breakReminderMinutes = breakReminderMinutes,
                                            storeLocalHistory = storeLocalHistory,
                                            backendUrl = backendUrl,
                                            backendStatusText = backendStatusText,
                                            onDarkThemeChanged = { viewModel.setDarkTheme(it) },
                                            onNotificationsChanged = { enabled ->
                                                viewModel.setNotificationsEnabled(enabled)
                                                if (enabled) requestNotificationPermissionIfNeeded()
                                            },
                                            onSoundAlertsChanged = { viewModel.setSoundFeedbackEnabled(it) },
                                            onSensitivityChanged = { viewModel.updateSensitivity(it) },
                                            onBreakReminderChanged = { viewModel.setBreakReminderMinutes(it) },
                                            onStoreLocalHistoryChanged = { viewModel.setStoreLocalHistory(it) },
                                            onBackendUrlChanged = { viewModel.updateBackendUrl(it) },
                                            onTestBackendConnection = { viewModel.testBackendConnection() },
                                            onSendTestNotification = { requestNotificationPermissionIfNeeded(triggerTestAfterGrant = true) },
                                            onOpenProfile = { currentScreen = Screen.Profile },
                                            onClearPersonalData = {
                                                viewModel.clearAllPersonalData()
                                                wellnessViewModel.clearWellnessDataForCurrentUser()
                                            },
                                            onLogout = {
                                                viewModel.logout { destination = AppDestination.Landing }
                                            }
                                        )
                                    }
                                    is Screen.Profile -> {
                                        ProfileScreen(
                                            user = activeUser,
                                            sessionCount = history.size,
                                            exerciseCount = exerciseHistory.size,
                                            latestScreening = latestRsiScreening,
                                            onSaveProfile = { name, role, goal, hrs ->
                                                viewModel.updateProfile(name, role, goal, hrs)
                                            },
                                            onLogout = {
                                                viewModel.logout { destination = AppDestination.Landing }
                                            }
                                        )
                                    }
                                    is Screen.Wellness -> {
                                        WellnessModuleHost(
                                            wellnessViewModel = wellnessViewModel,
                                            breakReminderMinutes = breakReminderMinutes,
                                            monitoringSeconds = liveStats.totalMonitoringSeconds,
                                            initialSectionTab = wellnessInitialTab,
                                            onResumeWork = {
                                                wellnessViewModel.closeGame()
                                                currentScreen = Screen.Dashboard
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
