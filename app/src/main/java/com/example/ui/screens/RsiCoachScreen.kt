package com.example.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import androidx.compose.ui.unit.dp
import com.example.domain.PostureBiomechanicalEngine
import com.example.domain.RsiScreeningEngine
import com.example.model.*
import com.example.ui.components.*
import com.example.ui.theme.*

@Composable
fun RsiCoachScreen(
    rsi: RsiRiskAssessment,
    screeningInput: RsiScreeningInput,
    latestScreening: RsiScreeningResult?,
    activeStretch: ErgonomicStretch?,
    stretchRemainingSeconds: Int,
    completedExercises: List<ExerciseCompletionRecord>,
    initialTab: Int = 0,
    onUpdateScreeningInput: (RsiScreeningInput) -> Unit,
    onRunScreening: () -> Unit,
    onStartStretch: (ErgonomicStretch) -> Unit,
    onCompleteStretchNow: () -> Unit,
    onCancelStretch: () -> Unit
) {
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) }
    val scrollState = rememberScrollState()
    val completedIds = remember(completedExercises) { completedExercises.map { it.exerciseId }.toSet() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(16.dp)
            .testTag("rsi_coach_screen"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Segmented Liquid Glass Switcher: RSI Risk Assessment vs Exercise & Correction Library
        LiquidGlassCard(
            cornerRadius = 20.dp,
            contentPadding = PaddingValues(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TabPillButton(
                    title = "RSI Assessment",
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("tab_rsi_assessment")
                )
                TabPillButton(
                    title = "Exercises (7)",
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("tab_exercise_library")
                )
            }
        }

        if (selectedTab == 0) {
            RsiScreeningSection(
                liveRsi = rsi,
                input = screeningInput,
                latestResult = latestScreening,
                onUpdateInput = onUpdateScreeningInput,
                onRunScreening = onRunScreening
            )
        } else {
            ExerciseLibrarySection(
                activeStretch = activeStretch,
                stretchRemainingSeconds = stretchRemainingSeconds,
                completedIds = completedIds,
                onStartStretch = onStartStretch,
                onCompleteStretchNow = onCompleteStretchNow,
                onCancelStretch = onCancelStretch
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun TabPillButton(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (selected) {
        LiquidGlassPrimaryButton(
            text = title,
            onClick = onClick,
            modifier = modifier
        )
    } else {
        TextButton(
            onClick = onClick,
            modifier = modifier.heightIn(min = 48.dp)
        ) {
            Text(
                text = title,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun RsiScreeningSection(
    liveRsi: RsiRiskAssessment,
    input: RsiScreeningInput,
    latestResult: RsiScreeningResult?,
    onUpdateInput: (RsiScreeningInput) -> Unit,
    onRunScreening: () -> Unit
) {
    val livePreviewResult = remember(input) { RsiScreeningEngine.evaluate(input) }
    val displayResult = latestResult ?: livePreviewResult
    val riskColor = when (displayResult.category) {
        "LOW" -> PostureGoodGreen
        "MODERATE" -> PostureWarningAmber
        else -> PosturePoorRed
    }

    // 1. Live & Screening Risk Score Card
    LiquidGlassCard(
        modifier = Modifier.testTag("rsi_gauge_card"),
        cornerRadius = 26.dp,
        highlightColor = riskColor
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LiquidGlassIconBadge(icon = Icons.Default.HealthAndSafety, contentDescription = null, tint = riskColor)
                Column {
                    Text("RSI Risk Screening", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Live Strain: ${liveRsi.rsiScore.toInt()}/100 • Questionnaire: ${displayResult.score}/100",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            RiskPillBadge(label = "${displayResult.category} RISK", color = riskColor)
        }

        Spacer(modifier = Modifier.height(16.dp))

        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            AnimatedPostureScoreRing(
                score = displayResult.score,
                statusLabel = "${displayResult.category} RISK",
                accentColor = riskColor,
                ringSize = 148.dp
            )
        }

        Spacer(modifier = Modifier.height(14.dp))
        Text("Contributing Risk Factors", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(4.dp))
        displayResult.contributingFactors.forEach { factor ->
            Text("• $factor", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
        }

        Spacer(modifier = Modifier.height(10.dp))
        Text("Preventive Recommendations", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(4.dp))
        displayResult.recommendations.forEach { rec ->
            Text("• $rec", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    // 2. Interactive 6-Factor RSI Questionnaire
    LiquidGlassCard(cornerRadius = 24.dp) {
        Text(
            text = "6-Factor Workstation RSI Questionnaire",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Adjust your daily ergonomic habits below to calculate a transparent rule-based RSI screening score.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(14.dp))

        QuestionnaireSlider(
            label = "1. Repetitive Activity Duration",
            valueText = "${format1(input.repetitiveActivityHours)} hrs/day",
            value = input.repetitiveActivityHours,
            range = 0f..10f
        ) { onUpdateInput(input.copy(repetitiveActivityHours = it)) }

        QuestionnaireSlider(
            label = "2. Keyboard & Mouse Usage",
            valueText = "${format1(input.keyboardMouseHours)} hrs/day",
            value = input.keyboardMouseHours,
            range = 0f..12f
        ) { onUpdateInput(input.copy(keyboardMouseHours = it)) }

        QuestionnaireSlider(
            label = "3. Break Frequency",
            valueText = "Every ${input.breakFrequencyMinutes} min",
            value = input.breakFrequencyMinutes.toFloat(),
            range = 15f..120f
        ) { onUpdateInput(input.copy(breakFrequencyMinutes = it.toInt())) }

        Text(
            text = "4. Typical Wrist Position",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 6.dp)
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("Neutral", "Bent Upward", "Bent Downward", "Deviated Sideways").forEach { pos ->
                FilterChip(
                    selected = input.wristPosition == pos,
                    onClick = { onUpdateInput(input.copy(wristPosition = pos)) },
                    label = { Text(pos) }
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        QuestionnaireSlider(
            label = "5. Neck & Shoulder Discomfort (1 = None, 5 = Severe)",
            valueText = "Level ${input.neckShoulderDiscomfort} / 5",
            value = input.neckShoulderDiscomfort.toFloat(),
            range = 1f..5f,
            steps = 3
        ) { onUpdateInput(input.copy(neckShoulderDiscomfort = it.toInt().coerceIn(1, 5))) }

        QuestionnaireSlider(
            label = "6. Total Daily Work Duration",
            valueText = "${format1(input.dailyWorkDurationHours)} hrs/day",
            value = input.dailyWorkDurationHours,
            range = 2f..14f
        ) { onUpdateInput(input.copy(dailyWorkDurationHours = it)) }

        Spacer(modifier = Modifier.height(14.dp))
        LiquidGlassPrimaryButton(
            text = "Calculate & Save RSI Screening",
            icon = Icons.AutoMirrored.Filled.FactCheck,
            onClick = onRunScreening,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("save_rsi_screening_button")
        )
    }

    // 3. Explicit Non-Medical Diagnosis Disclaimer
    LiquidGlassCard(
        cornerRadius = 18.dp,
        highlightColor = DeepPurple,
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Default.Info, contentDescription = null, tint = PrimaryPurple, modifier = Modifier.size(20.dp))
            Text(
                text = RsiScreeningEngine.MEDICAL_DISCLAIMER,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ExerciseLibrarySection(
    activeStretch: ErgonomicStretch?,
    stretchRemainingSeconds: Int,
    completedIds: Set<String>,
    onStartStretch: (ErgonomicStretch) -> Unit,
    onCompleteStretchNow: () -> Unit,
    onCancelStretch: () -> Unit
) {
    // Active Timer Banner
    if (activeStretch != null) {
        LiquidGlassCard(
            modifier = Modifier.testTag("active_stretch_banner"),
            cornerRadius = 26.dp,
            highlightColor = PrimaryPurple
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    RiskPillBadge(label = "ACTIVE RECOVERY TIMER", color = PrimaryPurple)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = activeStretch.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Text(
                    text = "${stretchRemainingSeconds}s",
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = PrimaryPurple
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            AnimatedExerciseIllustration(
                category = activeStretch.category,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(92.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            activeStretch.steps.forEachIndexed { idx, step ->
                Text(
                    text = "${idx + 1}. $step",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(vertical = 2.dp)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LiquidGlassPrimaryButton(
                    text = "Mark Completed",
                    icon = Icons.Default.CheckCircle,
                    onClick = onCompleteStretchNow,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = onCancelStretch,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.heightIn(min = 50.dp)
                ) {
                    Text("Stop")
                }
            }
        }
    }

    // 7-Exercise Guided Library
    Text(
        text = "Guided Ergonomic Exercise Library",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold
    )

    PostureBiomechanicalEngine.GUIDED_STRETCHES.forEach { stretch ->
        val isCompleted = completedIds.contains(stretch.id)
        var expanded by remember(stretch.id) { mutableStateOf(false) }

        LiquidGlassCard(
            cornerRadius = 22.dp,
            highlightColor = if (isCompleted) PostureGoodGreen else null,
            onClick = { expanded = !expanded }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AnimatedExerciseIllustration(
                    category = stretch.category,
                    modifier = Modifier
                        .size(60.dp)
                        .clip(RoundedCornerShape(16.dp))
                )
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stretch.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        if (isCompleted) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = "Completed",
                                tint = PostureGoodGreen,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Text(
                        text = "${stretch.category} • ${stretch.durationSeconds}s",
                        style = MaterialTheme.typography.labelSmall,
                        color = PrimaryPurple,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stretch.targetRegion,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (expanded) 3 else 1
                    )
                }

                FilledTonalButton(
                    onClick = { onStartStretch(stretch) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("start_stretch_${stretch.id}")
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Start")
                }
            }

            if (expanded) {
                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Spacer(modifier = Modifier.height(8.dp))
                stretch.steps.forEachIndexed { idx, step ->
                    Text(
                        text = "${idx + 1}. $step",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AnimatedExerciseIllustration(
    category: String,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "exercise_anim_$category")
    val phase by transition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "phase"
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h / 2f

        drawRoundRect(
            brush = Brush.linearGradient(listOf(PrimaryPurple.copy(alpha = 0.16f), LightLavender.copy(alpha = 0.35f))),
            size = size
        )

        // Pulsing motion halo
        drawCircle(
            color = PrimaryPurple.copy(alpha = 0.18f),
            radius = (minOf(w, h) * 0.34f) + phase * 4f,
            center = Offset(cx, cy)
        )

        val stroke = Stroke(width = 5f, cap = StrokeCap.Round)
        when {
            category.contains("Eye", ignoreCase = true) -> {
                drawCircle(color = PrimaryPurple, radius = minOf(w, h) * 0.22f, center = Offset(cx, cy), style = stroke)
                drawCircle(color = DeepPurple, radius = minOf(w, h) * 0.08f, center = Offset(cx + phase * 5f, cy))
            }
            category.contains("Wrist", ignoreCase = true) -> {
                val bend = phase * 12f
                drawLine(DeepPurple, Offset(cx - w * 0.25f, cy), Offset(cx, cy), strokeWidth = 6f, cap = StrokeCap.Round)
                drawLine(PrimaryPurple, Offset(cx, cy), Offset(cx + w * 0.22f, cy + bend), strokeWidth = 6f, cap = StrokeCap.Round)
                drawCircle(PostureGoodGreen, radius = 6f, center = Offset(cx, cy))
            }
            category.contains("Shoulder", ignoreCase = true) -> {
                drawCircle(PrimaryPurple, radius = minOf(w, h) * 0.20f, center = Offset(cx, cy), style = stroke)
                drawCircle(DeepPurple, radius = 6f, center = Offset(cx - w * 0.18f, cy + phase * 6f))
                drawCircle(DeepPurple, radius = 6f, center = Offset(cx + w * 0.18f, cy - phase * 6f))
            }
            else -> {
                // Neck / Back upright alignment arc
                drawLine(DeepPurple, Offset(cx, cy + h * 0.26f), Offset(cx + phase * 6f, cy - h * 0.06f), strokeWidth = 6f, cap = StrokeCap.Round)
                drawCircle(PrimaryPurple, radius = minOf(w, h) * 0.13f, center = Offset(cx + phase * 8f, cy - h * 0.22f))
            }
        }
    }
}

@Composable
private fun QuestionnaireSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(text = valueText, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = PrimaryPurple)
        }
        Slider(value = value, onValueChange = onValueChange, valueRange = range, steps = steps)
    }
}

private fun format1(v: Float): String = ((v * 10).toInt() / 10.0).toString()
