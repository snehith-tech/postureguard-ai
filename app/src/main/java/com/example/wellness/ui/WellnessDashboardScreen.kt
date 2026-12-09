package com.example.wellness.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.wellness.model.MoodCheckInRecord
import com.example.wellness.model.MoodType
import com.example.wellness.model.WellnessBreakSuggestion
import com.example.wellness.model.WellnessDashboardMetrics
import com.example.wellness.model.WellnessGameType
import com.example.wellness.model.WellnessSessionRecord
import com.example.wellness.viewmodel.formatWellnessDuration

@Composable
fun WellnessDashboardScreen(
    metrics: WellnessDashboardMetrics,
    sessions: List<WellnessSessionRecord>,
    moods: List<MoodCheckInRecord>,
    breakSuggestion: WellnessBreakSuggestion,
    breakReminderMinutes: Int,
    monitoringSeconds: Long,
    reducedMotion: Boolean,
    initialSectionTab: Int = 0, // 0 = Sanctuary & Games, 1 = Wellness History
    onToggleReducedMotion: (Boolean) -> Unit,
    onOpenGame: (WellnessGameType) -> Unit,
    onLogMood: (MoodType, String) -> Unit,
    onSkipBreakSuggestion: () -> Unit,
    onResumeWork: () -> Unit
) {
    var activeTab by remember(initialSectionTab) { mutableIntStateOf(initialSectionTab) }
    var selectedMood by remember { mutableStateOf(metrics.latestMood?.mood ?: MoodType.CALM) }
    var moodNote by remember { mutableStateOf("") }

    val minsUntilNextBreak = remember(monitoringSeconds, breakReminderMinutes) {
        val intervalSecs = breakReminderMinutes.coerceAtLeast(1) * 60L
        val elapsedInWindow = monitoringSeconds % intervalSecs
        val remainingSecs = (intervalSecs - elapsedInWindow).coerceAtLeast(0L)
        ((remainingSecs + 59L) / 60L).toInt().coerceAtLeast(1)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("wellness_dashboard_screen"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Serene Header Card
        WellnessGlassCard(
            cornerRadius = 26.dp,
            accentColor = WellnessPalette.SkyBlue,
            contentPadding = PaddingValues(18.dp)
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
                        size = 48.dp,
                        iconSize = 24.dp
                    )
                    Column {
                        WellnessTagPill(
                            label = "STRESS RELIEF & MIND WELLNESS",
                            color = WellnessPalette.DeepOcean
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Mindful Sanctuary",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
                OutlinedButton(
                    onClick = onResumeWork,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("wellness_resume_work_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Work", style = MaterialTheme.typography.labelMedium)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Take a calm, distraction-free pause between ergonomic work intervals. Always optional — resume anytime.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AccessibilityNew,
                        contentDescription = null,
                        tint = WellnessPalette.SageGreen,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Reduced Motion Mode",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Switch(
                    checked = reducedMotion,
                    onCheckedChange = onToggleReducedMotion,
                    modifier = Modifier.testTag("wellness_reduced_motion_switch")
                )
            }
        }

        // Optional Smart Break Banner (if active)
        WellnessSmartBreakBanner(
            suggestion = breakSuggestion,
            onStartActivity = onOpenGame,
            onSkip = onSkipBreakSuggestion,
            onResumeWork = onResumeWork,
            onViewHistory = { activeTab = 1 }
        )

        // Daily Relaxation Time, Completed Sessions & Break Reminder Tiles
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            WellnessMetricTile(
                icon = Icons.Default.Timer,
                label = "Daily Relaxation",
                value = formatWellnessDuration(metrics.dailyRelaxationSeconds),
                accent = WellnessPalette.SkyBlue,
                modifier = Modifier
                    .weight(1f)
                    .testTag("metric_daily_relaxation")
            )
            WellnessMetricTile(
                icon = Icons.Default.CheckCircle,
                label = "Completed",
                value = "${metrics.totalCompletedSessions} sessions",
                accent = WellnessPalette.SoftMint,
                modifier = Modifier
                    .weight(1f)
                    .testTag("metric_completed_sessions")
            )
        }

        WellnessGlassCard(
            cornerRadius = 20.dp,
            accentColor = WellnessPalette.SageGreen,
            contentPadding = PaddingValues(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    WellnessIconGlassOrb(
                        icon = Icons.Default.NotificationsActive,
                        contentDescription = null,
                        accentColor = WellnessPalette.SageGreen,
                        size = 38.dp,
                        iconSize = 18.dp
                    )
                    Column {
                        Text(
                            text = "Break Reminder Cadence",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (monitoringSeconds > 0) {
                                "Every ${breakReminderMinutes}m • Next gentle nudge in ~${minsUntilNextBreak}m"
                            } else {
                                "Every ${breakReminderMinutes}m when posture monitoring is active"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                WellnessTagPill(label = "${breakReminderMinutes}m", color = WellnessPalette.SageGreen)
            }
        }

        // Section Switcher (Sanctuary vs History)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = activeTab == 0,
                onClick = { activeTab = 0 },
                leadingIcon = {
                    Icon(Icons.Default.SelfImprovement, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                label = { Text("Games & Mood") },
                modifier = Modifier
                    .weight(1f)
                    .testTag("wellness_tab_sanctuary")
            )
            FilterChip(
                selected = activeTab == 1,
                onClick = { activeTab = 1 },
                leadingIcon = {
                    Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                label = { Text("History (${sessions.size})") },
                modifier = Modifier
                    .weight(1f)
                    .testTag("wellness_tab_history")
            )
        }

        if (activeTab == 0) {
            // Recently Played Games (if any)
            if (metrics.recentlyPlayedGames.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Recently Played",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        metrics.recentlyPlayedGames.forEach { game ->
                            WellnessGlassCard(
                                cornerRadius = 18.dp,
                                accentColor = game.accentColor,
                                onClick = { onOpenGame(game) },
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                modifier = Modifier.testTag("recent_game_${game.id}")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = game.icon,
                                        contentDescription = null,
                                        tint = game.accentColor,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = game.title,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Personal Mood Tracker
            WellnessGlassCard(
                cornerRadius = 24.dp,
                accentColor = selectedMood.color,
                modifier = Modifier.testTag("wellness_mood_tracker_card")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Personal Mood Tracker",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    metrics.latestMood?.let {
                        WellnessTagPill(label = "Last: ${it.mood.label}", color = it.mood.color)
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = selectedMood.guidance,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MoodType.entries.forEach { mood ->
                        FilterChip(
                            selected = selectedMood == mood,
                            onClick = { selectedMood = mood },
                            leadingIcon = {
                                Icon(
                                    imageVector = mood.icon,
                                    contentDescription = null,
                                    tint = mood.color,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text(mood.label) },
                            modifier = Modifier.testTag("mood_chip_${mood.id}")
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = moodNote,
                    onValueChange = { moodNote = it },
                    label = { Text("Optional quick reflection") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mood_note_input")
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WellnessPrimaryButton(
                        text = "Log ${selectedMood.label} Check-In",
                        onClick = {
                            onLogMood(selectedMood, moodNote)
                            moodNote = ""
                        },
                        accentStart = selectedMood.color,
                        accentEnd = WellnessPalette.SageGreen,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("log_mood_button")
                    )
                    OutlinedButton(
                        onClick = { onOpenGame(selectedMood.suggestedGame) },
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text("Try Reset", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            // All 5 Wellness Mini-Games
            Text(
                text = "Relaxation Mini-Games",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            WellnessGameType.entries.forEach { game ->
                WellnessGameCard(
                    game = game,
                    onPlay = { onOpenGame(game) }
                )
            }
        } else {
            // Wellness History View (Sessions + Mood Logs)
            WellnessGlassCard(
                cornerRadius = 24.dp,
                accentColor = WellnessPalette.SkyBlue,
                modifier = Modifier.testTag("wellness_history_section")
            ) {
                Text(
                    text = "Completed Wellness Sessions",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                if (sessions.isEmpty()) {
                    Text(
                        text = "No completed relaxation sessions yet. Try Breathing Bubble, Digital Zen Garden, or any mini-game to start building your calm streak.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    sessions.forEachIndexed { idx, record ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            WellnessIconGlassOrb(
                                icon = record.gameType.icon,
                                contentDescription = null,
                                accentColor = record.gameType.accentColor,
                                size = 40.dp,
                                iconSize = 20.dp
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = record.gameType.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = record.summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = record.completedAtLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = WellnessPalette.MutedTealText
                                )
                            }
                            WellnessTagPill(
                                label = formatWellnessDuration(record.durationSeconds),
                                color = record.gameType.accentColor
                            )
                        }
                        if (idx < sessions.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                        }
                    }
                }
            }

            WellnessGlassCard(
                cornerRadius = 24.dp,
                accentColor = WellnessPalette.SoftMint
            ) {
                Text(
                    text = "Mood Check-In Log",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                if (moods.isEmpty()) {
                    Text(
                        text = "No mood check-ins recorded yet. Log how you feel on the Games & Mood tab.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    moods.take(15).forEachIndexed { idx, entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            WellnessIconGlassOrb(
                                icon = entry.mood.icon,
                                contentDescription = null,
                                accentColor = entry.mood.color,
                                size = 36.dp,
                                iconSize = 18.dp
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.mood.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                if (entry.note.isNotBlank()) {
                                    Text(
                                        text = entry.note,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Text(
                                text = entry.timestampLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (idx < moods.take(15).lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun WellnessMetricTile(
    icon: ImageVector,
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    WellnessGlassCard(
        modifier = modifier,
        cornerRadius = 20.dp,
        accentColor = accent,
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            WellnessIconGlassOrb(
                icon = icon,
                contentDescription = null,
                accentColor = accent,
                size = 38.dp,
                iconSize = 19.dp
            )
            Column {
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold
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
private fun WellnessGameCard(
    game: WellnessGameType,
    onPlay: () -> Unit
) {
    WellnessGlassCard(
        cornerRadius = 22.dp,
        accentColor = game.accentColor,
        onClick = onPlay,
        contentPadding = PaddingValues(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("wellness_game_card_${game.id}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            WellnessIconGlassOrb(
                icon = game.icon,
                contentDescription = game.title,
                accentColor = game.accentColor,
                size = 52.dp,
                iconSize = 26.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    WellnessTagPill(label = game.category, color = game.accentColor)
                    Text(
                        text = "~${game.defaultMinutes} min",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = game.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = game.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onPlay,
                modifier = Modifier.testTag("play_game_${game.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Start ${game.title}",
                    tint = game.accentColor,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}
