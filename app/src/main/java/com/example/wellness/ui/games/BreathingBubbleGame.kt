package com.example.wellness.ui.games

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.wellness.model.WellnessGameType
import com.example.wellness.ui.WellnessGlassCard
import com.example.wellness.ui.WellnessPalette
import com.example.wellness.ui.WellnessPrimaryButton
import com.example.wellness.ui.WellnessTagPill
import kotlinx.coroutines.delay

private enum class BreathingPattern(
    val label: String,
    val inhaleSec: Int,
    val holdSec: Int,
    val exhaleSec: Int,
    val restSec: Int
) {
    BOX("Box 4-4-4-4", 4, 4, 4, 4),
    RELAX_478("Calm 4-7-8", 4, 7, 8, 1),
    GENTLE("Gentle 4-2-4", 4, 2, 4, 2)
}

private enum class BreathPhase(val title: String, val cue: String) {
    INHALE("Breathe In", "Fill your lungs slowly through your nose"),
    HOLD("Hold Gently", "Soften your jaw and drop your shoulders"),
    EXHALE("Breathe Out", "Release tension slowly and completely"),
    REST("Rest", "Pause effortlessly before the next breath")
}

@Composable
fun BreathingBubbleGame(
    reducedMotion: Boolean,
    onBack: () -> Unit,
    onSessionCompleted: (durationSeconds: Int, summary: String) -> Unit
) {
    var selectedPattern by remember { mutableStateOf(BreathingPattern.BOX) }
    var targetMinutes by remember { mutableIntStateOf(2) }
    var isRunning by remember { mutableStateOf(false) }
    var elapsedSeconds by remember { mutableIntStateOf(0) }
    var completedCycles by remember { mutableIntStateOf(0) }
    var currentPhase by remember { mutableStateOf(BreathPhase.INHALE) }
    var phaseRemainingSec by remember { mutableIntStateOf(selectedPattern.inhaleSec) }
    var sessionFinished by remember { mutableStateOf(false) }

    val totalTargetSeconds = targetMinutes * 60

    // Reset phase timers if pattern changes while stopped
    LaunchedEffect(selectedPattern) {
        if (!isRunning && elapsedSeconds == 0) {
            currentPhase = BreathPhase.INHALE
            phaseRemainingSec = selectedPattern.inhaleSec
        }
    }

    // Real 1-second breathing loop
    LaunchedEffect(isRunning, selectedPattern, targetMinutes) {
        if (!isRunning) return@LaunchedEffect
        while (isRunning && elapsedSeconds < totalTargetSeconds) {
            delay(1000L)
            elapsedSeconds++
            if (phaseRemainingSec > 1) {
                phaseRemainingSec--
            } else {
                when (currentPhase) {
                    BreathPhase.INHALE -> {
                        currentPhase = BreathPhase.HOLD
                        phaseRemainingSec = selectedPattern.holdSec
                    }
                    BreathPhase.HOLD -> {
                        currentPhase = BreathPhase.EXHALE
                        phaseRemainingSec = selectedPattern.exhaleSec
                    }
                    BreathPhase.EXHALE -> {
                        if (selectedPattern.restSec > 0) {
                            currentPhase = BreathPhase.REST
                            phaseRemainingSec = selectedPattern.restSec
                        } else {
                            completedCycles++
                            currentPhase = BreathPhase.INHALE
                            phaseRemainingSec = selectedPattern.inhaleSec
                        }
                    }
                    BreathPhase.REST -> {
                        completedCycles++
                        currentPhase = BreathPhase.INHALE
                        phaseRemainingSec = selectedPattern.inhaleSec
                    }
                }
            }
            if (elapsedSeconds >= totalTargetSeconds) {
                isRunning = false
                sessionFinished = true
                onSessionCompleted(
                    elapsedSeconds,
                    "${selectedPattern.label} • $completedCycles calm breath cycles"
                )
            }
        }
    }

    val targetScale = when {
        !isRunning && elapsedSeconds == 0 -> 0.56f
        currentPhase == BreathPhase.INHALE -> 1.0f
        currentPhase == BreathPhase.HOLD -> 1.0f
        currentPhase == BreathPhase.EXHALE -> 0.48f
        else -> 0.48f
    }

    val phaseDurationMs = when (currentPhase) {
        BreathPhase.INHALE -> selectedPattern.inhaleSec * 1000
        BreathPhase.HOLD -> 600
        BreathPhase.EXHALE -> selectedPattern.exhaleSec * 1000
        BreathPhase.REST -> 600
    }

    val animatedScale by animateFloatAsState(
        targetValue = if (reducedMotion) 0.72f else targetScale,
        animationSpec = tween(
            durationMillis = if (reducedMotion) 250 else phaseDurationMs,
            easing = FastOutSlowInEasing
        ),
        label = "breathing_bubble_scale"
    )

    val phaseColor = when (currentPhase) {
        BreathPhase.INHALE -> WellnessPalette.SkyBlue
        BreathPhase.HOLD -> WellnessPalette.SageGreen
        BreathPhase.EXHALE -> WellnessPalette.SoftMint
        BreathPhase.REST -> Color(0xFF38BDF8)
    }

    val remainingTotal = (totalTargetSeconds - elapsedSeconds).coerceAtLeast(0)
    val progress = (elapsedSeconds.toFloat() / totalTargetSeconds.coerceAtLeast(1)).coerceIn(0f, 1f)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("game_breathing_bubble"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("game_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Wellness")
                }
                Column {
                    Text(
                        text = WellnessGameType.BREATHING_BUBBLE.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Calm autonomic breath pacing",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            WellnessTagPill(
                label = "${remainingTotal / 60}:${(remainingTotal % 60).toString().padStart(2, '0')}",
                color = WellnessPalette.SkyBlue
            )
        }

        // Animated Bubble Card
        WellnessGlassCard(
            accentColor = phaseColor,
            cornerRadius = 28.dp,
            contentPadding = PaddingValues(20.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(250.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(230.dp)) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val maxRadius = size.minDimension / 2f
                    val outerRadius = maxRadius * (0.45f + 0.50f * animatedScale)
                    val innerRadius = outerRadius * 0.72f

                    // Outer soft halo
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(phaseColor.copy(alpha = 0.28f), Color.Transparent),
                            center = center,
                            radius = maxRadius
                        ),
                        radius = maxRadius,
                        center = center
                    )

                    // Expanding/contracting pastel bubble
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.72f),
                                phaseColor.copy(alpha = 0.45f),
                                WellnessPalette.SoftMint.copy(alpha = 0.25f)
                            ),
                            center = Offset(center.x - outerRadius * 0.22f, center.y - outerRadius * 0.22f),
                            radius = outerRadius
                        ),
                        radius = outerRadius,
                        center = center
                    )

                    // Inner luminous core
                    drawCircle(
                        color = phaseColor.copy(alpha = 0.22f),
                        radius = innerRadius,
                        center = center
                    )

                    // Session progress halo ring
                    drawArc(
                        color = phaseColor.copy(alpha = 0.80f),
                        startAngle = -90f,
                        sweepAngle = progress * 360f,
                        useCenter = false,
                        style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round)
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (sessionFinished) "Complete" else if (isRunning) currentPhase.title else "Ready",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (sessionFinished) {
                            "$completedCycles cycles"
                        } else if (isRunning) {
                            "${phaseRemainingSec}s"
                        } else {
                            "${targetMinutes} min session"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = phaseColor
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (sessionFinished) "Session logged! Feel your shoulders soften." else currentPhase.cue,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = phaseColor,
                trackColor = phaseColor.copy(alpha = 0.16f)
            )
            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                WellnessPrimaryButton(
                    text = when {
                        sessionFinished -> "Start Again"
                        isRunning -> "Pause"
                        elapsedSeconds > 0 -> "Resume"
                        else -> "Begin Breathing"
                    },
                    icon = if (isRunning) Icons.Default.Pause else Icons.Default.PlayArrow,
                    onClick = {
                        if (sessionFinished) {
                            elapsedSeconds = 0
                            completedCycles = 0
                            currentPhase = BreathPhase.INHALE
                            phaseRemainingSec = selectedPattern.inhaleSec
                            sessionFinished = false
                            isRunning = true
                        } else {
                            isRunning = !isRunning
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("breathing_start_pause_button")
                )
                OutlinedButton(
                    onClick = {
                        isRunning = false
                        elapsedSeconds = 0
                        completedCycles = 0
                        sessionFinished = false
                        currentPhase = BreathPhase.INHALE
                        phaseRemainingSec = selectedPattern.inhaleSec
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Reset breathing")
                }
            }

            if (elapsedSeconds >= 10 && !sessionFinished) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        isRunning = false
                        sessionFinished = true
                        onSessionCompleted(
                            elapsedSeconds,
                            "${selectedPattern.label} • $completedCycles cycles"
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("breathing_complete_now_button")
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Finish & Save Progress")
                }
            }
        }

        // Pattern & Duration Configuration
        WellnessGlassCard(accentColor = WellnessPalette.SageGreen) {
            Text(
                text = "Breathing Cadence",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BreathingPattern.entries.forEach { pattern ->
                    FilterChip(
                        selected = selectedPattern == pattern,
                        onClick = {
                            selectedPattern = pattern
                            if (!isRunning) {
                                currentPhase = BreathPhase.INHALE
                                phaseRemainingSec = pattern.inhaleSec
                            }
                        },
                        label = { Text(pattern.label, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Session Duration",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(1, 2, 3, 5).forEach { mins ->
                    FilterChip(
                        selected = targetMinutes == mins,
                        onClick = {
                            targetMinutes = mins
                            if (elapsedSeconds >= mins * 60) {
                                elapsedSeconds = 0
                                sessionFinished = false
                            }
                        },
                        label = { Text("${mins}m") },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("breathing_duration_${mins}m")
                    )
                }
            }
        }
    }
}
