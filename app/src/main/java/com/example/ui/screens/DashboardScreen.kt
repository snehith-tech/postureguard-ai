package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.PostureBiomechanicalEngine
import com.example.model.*
import com.example.ui.components.*
import com.example.ui.theme.*
import com.example.wellness.model.WellnessBreakSuggestion
import com.example.wellness.model.WellnessGameType
import com.example.wellness.ui.WellnessGlassCard
import com.example.wellness.ui.WellnessIconGlassOrb
import com.example.wellness.ui.WellnessPalette
import com.example.wellness.ui.WellnessPrimaryButton
import com.example.wellness.ui.WellnessSmartBreakBanner
import com.example.wellness.ui.WellnessTagPill
import com.example.wellness.viewmodel.formatWellnessDuration
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(
    user: UserProfile,
    state: PostureStateData,
    liveStats: LiveSessionStats,
    history: List<HistoryRecord>,
    latestScreening: RsiScreeningResult?,
    isMonitoring: Boolean,
    selectedPresetId: String,
    breakReminderMinutes: Int,
    onToggleMonitoring: () -> Unit,
    onSelectPreset: (PosturePreset) -> Unit,
    onOpenScanner: () -> Unit,
    onOpenRsiScreening: () -> Unit,
    onOpenExercises: () -> Unit,
    onOpenProfile: () -> Unit,
    wellnessBreakSuggestion: WellnessBreakSuggestion = WellnessBreakSuggestion(),
    dailyRelaxationSeconds: Int = 0,
    completedWellnessSessions: Int = 0,
    onOpenWellness: () -> Unit = {},
    onStartWellnessGame: (WellnessGameType) -> Unit = {},
    onSkipWellnessBreak: () -> Unit = {},
    onOpenWellnessHistory: () -> Unit = {}
) {
    val scrollState = rememberScrollState()
    var chartTab by remember { mutableIntStateOf(0) } // 0=Daily, 1=Weekly, 2=Monthly

    val todayFormatted = remember {
        SimpleDateFormat("EEEE, MMM d", Locale.US).format(Date())
    }

    val postureScore = remember(state, liveStats) {
        if (liveStats.totalMonitoringSeconds > 0) {
            ((liveStats.correctPostureSeconds * 100L) / liveStats.totalMonitoringSeconds).toInt().coerceIn(0, 100)
        } else {
            when (state.overallState) {
                "GOOD" -> (85 + (state.confidence * 13)).toInt().coerceIn(80, 99)
                "WARNING" -> 64
                "POOR" -> 38
                else -> 75
            }
        }
    }

    val statusColor by animateColorAsState(
        targetValue = when (state.overallState) {
            "GOOD" -> PostureGoodGreen
            "WARNING" -> PostureWarningAmber
            "POOR" -> PosturePoorRed
            else -> PrimaryPurple
        },
        label = "dashboard_status_color"
    )

    val rsiColor = when (state.rsiAssessment.riskLevel) {
        "LOW" -> PostureGoodGreen
        "MODERATE" -> PostureWarningAmber
        else -> PosturePoorRed
    }

    val totalMonitoringSecs = liveStats.totalMonitoringSeconds + history.sumOf { it.durationSeconds }
    val totalGoodSecs = liveStats.correctPostureSeconds + history.sumOf { it.goodSeconds }
    val totalPoorSecs = liveStats.incorrectPostureSeconds + history.sumOf { it.poorSeconds }
    val totalAlerts = liveStats.alertCount + history.sumOf { it.alertCount }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("dashboard_screen"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // A. Welcome Section
        LiquidGlassCard(
            cornerRadius = 24.dp,
            contentPadding = PaddingValues(18.dp),
            onClick = onOpenProfile
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = todayFormatted.uppercase(Locale.US),
                        style = MaterialTheme.typography.labelSmall,
                        color = PrimaryPurple,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Hello, ${user.fullName.ifBlank { "Member" }}",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = when {
                            state.overallState == "POOR" -> "High strain detected — sit upright and take a short reset."
                            isMonitoring -> "Live posture monitoring active. Stay tall and relaxed."
                            history.isEmpty() -> "Ready to start your first ergonomic monitoring session."
                            else -> "You have logged ${history.size} posture sessions. Keep your streak strong."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = PrimaryPurple.copy(alpha = 0.16f),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("dashboard_profile_avatar")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = user.fullName.trim().take(1).uppercase(Locale.US).ifBlank { "P" },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = PrimaryPurple
                        )
                    }
                }
            }
        }

        // Optional Smart Break Integration (never forces or interrupts active monitoring)
        WellnessSmartBreakBanner(
            suggestion = wellnessBreakSuggestion,
            onStartActivity = onStartWellnessGame,
            onSkip = onSkipWellnessBreak,
            onResumeWork = onSkipWellnessBreak,
            onViewHistory = onOpenWellnessHistory
        )

        // B & D. Posture Score Ring + Live Monitoring Hero Card
        LiquidGlassCard(
            modifier = Modifier.testTag("posture_status_card"),
            cornerRadius = 28.dp,
            highlightColor = statusColor,
            contentPadding = PaddingValues(20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                RiskPillBadge(
                    label = if (state.backendConnected) "LIVE PC MEDIAPIPE SYNC" else "ON-DEVICE / DEMO ENGINE",
                    color = if (state.backendConnected) PostureGoodGreen else PrimaryPurple,
                    modifier = Modifier.testTag("data_source_badge")
                )
                RiskPillBadge(
                    label = "${(state.confidence * 100).toInt()}% CONF",
                    color = statusColor
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                AnimatedPostureScoreRing(
                    score = postureScore,
                    statusLabel = when (state.overallState) {
                        "GOOD" -> "Good"
                        "WARNING" -> "Moderate"
                        else -> "Poor"
                    },
                    accentColor = statusColor,
                    ringSize = 136.dp
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Posture Score",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Focus: ${state.primaryCategory.replace('_', ' ')}",
                        style = MaterialTheme.typography.labelMedium,
                        color = statusColor,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = state.explanations.firstOrNull() ?: "Neutral ergonomic alignment.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LiquidGlassPrimaryButton(
                    text = if (isMonitoring) "Stop & Save" else "Start Monitoring",
                    icon = if (isMonitoring) Icons.Default.Stop else Icons.Default.PlayArrow,
                    onClick = onToggleMonitoring,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("toggle_monitoring_button")
                )
                OutlinedButton(
                    onClick = onOpenScanner,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .heightIn(min = 50.dp)
                        .testTag("open_scanner_button")
                ) {
                    Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Live Cam")
                }
            }
        }

        // C. RSI Risk Level Card
        LiquidGlassCard(
            cornerRadius = 24.dp,
            highlightColor = rsiColor,
            onClick = onOpenRsiScreening
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    LiquidGlassIconBadge(
                        icon = Icons.Default.HealthAndSafety,
                        contentDescription = null,
                        tint = rsiColor
                    )
                    Column {
                        Text(
                            text = "RSI Risk Level",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = latestScreening?.let { "Last Screening: ${it.category} (${it.score}/100)" }
                                ?: "Live Strain Index: ${state.rsiAssessment.rsiScore.toInt()}/100",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                RiskPillBadge(label = "${state.rsiAssessment.riskLevel} RISK", color = rsiColor)
            }

            Spacer(modifier = Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { (state.rsiAssessment.rsiScore / 100f).coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(CircleShape),
                color = rsiColor,
                trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = state.rsiAssessment.correctiveActions.firstOrNull()
                    ?: "Take a ${state.rsiAssessment.recommendedBreakSeconds}s recovery break.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // E. Statistics Grid
        Text(
            text = "Ergonomic Statistics",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StatGlassTile(
                icon = Icons.Default.Schedule,
                label = "Monitored",
                value = formatDurationShort(totalMonitoringSecs),
                tint = PrimaryPurple,
                modifier = Modifier.weight(1f)
            )
            StatGlassTile(
                icon = Icons.Default.CheckCircle,
                label = "Correct",
                value = formatDurationShort(totalGoodSecs),
                tint = PostureGoodGreen,
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StatGlassTile(
                icon = Icons.Default.WarningAmber,
                label = "Incorrect",
                value = formatDurationShort(totalPoorSecs),
                tint = PostureWarningAmber,
                modifier = Modifier.weight(1f)
            )
            StatGlassTile(
                icon = Icons.Default.NotificationsActive,
                label = "Alerts Fired",
                value = "$totalAlerts",
                tint = PosturePoorRed,
                modifier = Modifier.weight(1f)
            )
        }

        // F. Interactive Charts Card (Real Persisted User Data Only)
        LiquidGlassCard(cornerRadius = 24.dp) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Performance & RSI Trends",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("Daily", "Weekly", "Monthly").forEachIndexed { idx, label ->
                        FilterChip(
                            selected = chartTab == idx,
                            onClick = { chartTab = idx },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            val displayedSessions = remember(history, chartTab) {
                val limit = when (chartTab) {
                    0 -> 6
                    1 -> 10
                    else -> 14
                }
                history.take(limit).reversed()
            }

            if (displayedSessions.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 22.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ShowChart,
                            contentDescription = null,
                            tint = PrimaryPurple.copy(alpha = 0.7f),
                            modifier = Modifier.size(34.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "No recorded sessions yet",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Start Monitoring above to populate real posture & RSI charts.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                Text(
                    text = "Posture Score Bars & RSI Risk Line (${displayedSessions.size} sessions)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                PostureAndRsiDualChart(
                    sessions = displayedSessions,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                )
            }
        }

        // Interactive Quick Calibration Presets (for instant testing)
        Text(
            text = "Quick Ergonomic Test Scenarios",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PostureBiomechanicalEngine.PRESETS.forEach { preset ->
                FilterChip(
                    selected = selectedPresetId == preset.id,
                    onClick = { onSelectPreset(preset) },
                    label = { Text(preset.title) },
                    modifier = Modifier.testTag("dashboard_preset_${preset.id}")
                )
            }
        }

        // G. Personalized Recommendations Card
        LiquidGlassCard(cornerRadius = 24.dp) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LiquidGlassIconBadge(
                        icon = Icons.Default.TipsAndUpdates,
                        contentDescription = null,
                        tint = PrimaryPurple,
                        size = 38.dp,
                        iconSize = 20.dp
                    )
                    Text(
                        text = "Personalized Care Plan",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                TextButton(onClick = onOpenExercises) {
                    Text("Stretches", color = PrimaryPurple, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            RecommendationRow(
                icon = Icons.Default.Timer,
                title = "Break Reminder Cadence",
                detail = "Every $breakReminderMinutes mins take a ${state.rsiAssessment.recommendedBreakSeconds}s decompression pause."
            )
            RecommendationRow(
                icon = Icons.Default.AccessibilityNew,
                title = "Posture Adjustment",
                detail = state.explanations.firstOrNull() ?: "Align ears above shoulders and keep elbows near 90°."
            )
            RecommendationRow(
                icon = Icons.Default.DesktopWindows,
                title = "Workspace Ergonomics",
                detail = "Position top edge of your screen at eye level, ~60 cm away, with neutral wrists."
            )
        }

        // H. Stress Relief & Mind Wellness Module Entry Card
        WellnessGlassCard(
            cornerRadius = 24.dp,
            accentColor = WellnessPalette.SageGreen,
            onClick = onOpenWellness,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("dashboard_wellness_card")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    WellnessIconGlassOrb(
                        icon = Icons.Default.Spa,
                        contentDescription = null,
                        accentColor = WellnessPalette.SageGreen,
                        size = 44.dp,
                        iconSize = 22.dp
                    )
                    Column {
                        Text(
                            text = "Stress Relief & Mind Wellness",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "5 mindful mini-games, mood tracker & calm soundscapes",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                WellnessTagPill(
                    label = formatWellnessDuration(dailyRelaxationSeconds),
                    color = WellnessPalette.SkyBlue
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WellnessPrimaryButton(
                    text = "Open Sanctuary",
                    icon = Icons.Default.Spa,
                    onClick = onOpenWellness,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("dashboard_open_wellness_button")
                )
                OutlinedButton(
                    onClick = { onStartWellnessGame(WellnessGameType.BREATHING_BUBBLE) },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Breathe")
                }
            }
            if (completedWellnessSessions > 0) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "$completedWellnessSessions completed relaxation sessions logged",
                    style = MaterialTheme.typography.labelSmall,
                    color = WellnessPalette.SageGreen
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun StatGlassTile(
    icon: ImageVector,
    label: String,
    value: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    LiquidGlassCard(
        modifier = modifier,
        cornerRadius = 20.dp,
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LiquidGlassIconBadge(icon = icon, contentDescription = null, tint = tint, size = 38.dp, iconSize = 19.dp)
            Column {
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun RecommendationRow(icon: ImageVector, title: String, detail: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(icon, contentDescription = null, tint = PrimaryPurple, modifier = Modifier.size(18.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Text(text = detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun PostureAndRsiDualChart(
    sessions: List<HistoryRecord>,
    modifier: Modifier = Modifier
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val padBottom = 14f
        val chartH = h - padBottom
        if (sessions.isEmpty()) return@Canvas

        // Horizontal reference lines
        listOf(0.25f, 0.5f, 0.75f).forEach { frac ->
            val y = chartH * frac
            drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1.5f)
        }

        val slotW = w / sessions.size
        val barW = (slotW * 0.48f).coerceIn(10f, 36f)
        val rsiPath = Path()

        sessions.forEachIndexed { i, rec ->
            val cx = slotW * i + slotW / 2f
            val scoreH = (rec.complianceScore.coerceIn(0, 100) / 100f) * chartH
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(PrimaryPurple, AccentViolet.copy(alpha = 0.45f))),
                topLeft = Offset(cx - barW / 2f, chartH - scoreH),
                size = Size(barW, scoreH),
                cornerRadius = CornerRadius(10f, 10f)
            )

            val rsiY = chartH - (rec.avgRsiScore.coerceIn(0f, 100f) / 100f) * chartH
            if (i == 0) rsiPath.moveTo(cx, rsiY) else rsiPath.lineTo(cx, rsiY)
        }

        drawPath(
            path = rsiPath,
            color = PostureWarningAmber,
            style = Stroke(width = 4.5f, cap = StrokeCap.Round)
        )

        sessions.forEachIndexed { i, rec ->
            val cx = slotW * i + slotW / 2f
            val rsiY = chartH - (rec.avgRsiScore.coerceIn(0f, 100f) / 100f) * chartH
            drawCircle(color = PureWhite, radius = 7f, center = Offset(cx, rsiY))
            drawCircle(color = PostureWarningAmber, radius = 4.5f, center = Offset(cx, rsiY))
        }
    }
}

private fun formatDurationShort(totalSeconds: Long): String {
    if (totalSeconds <= 0L) return "0m"
    val hours = totalSeconds / 3600
    val mins = (totalSeconds % 3600) / 60
    val secs = totalSeconds % 60
    return when {
        hours > 0 -> "${hours}h ${mins}m"
        mins > 0 -> "${mins}m ${secs}s"
        else -> "${secs}s"
    }
}
