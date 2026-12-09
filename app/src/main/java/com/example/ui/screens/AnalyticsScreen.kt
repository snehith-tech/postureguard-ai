package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.ExerciseCompletionRecord
import com.example.model.HistoryRecord
import com.example.model.RsiScreeningResult
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.LiquidGlassIconBadge
import com.example.ui.components.LiquidGlassPrimaryButton
import com.example.ui.components.RiskPillBadge
import com.example.ui.theme.*

@Composable
fun AnalyticsScreen(
    history: List<HistoryRecord>,
    exerciseHistory: List<ExerciseCompletionRecord>,
    rsiScreeningHistory: List<RsiScreeningResult>,
    onSaveSnapshotSession: () -> Unit,
    onExportPdfReport: () -> Unit,
    onClearHistory: () -> Unit
) {
    var reportPeriod by remember { mutableIntStateOf(0) } // 0=Daily, 1=Weekly, 2=Monthly

    val filteredSessions = remember(history, reportPeriod) {
        val count = when (reportPeriod) {
            0 -> 7
            1 -> 14
            else -> 30
        }
        history.take(count)
    }

    val avgCompliance = if (filteredSessions.isNotEmpty()) {
        filteredSessions.map { it.complianceScore }.average().toInt()
    } else 0

    val avgRsi = if (filteredSessions.isNotEmpty()) {
        filteredSessions.map { it.avgRsiScore.toDouble() }.average().toInt()
    } else 0

    val totalGoodSecs = filteredSessions.sumOf { it.goodSeconds }
    val totalPoorSecs = filteredSessions.sumOf { it.poorSeconds }
    val totalSecs = (totalGoodSecs + totalPoorSecs).coerceAtLeast(1L)
    val goodRatio = if (filteredSessions.isNotEmpty()) totalGoodSecs.toFloat() / totalSecs else 0f

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .testTag("analytics_screen"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Report Header + PDF Export
        item {
            LiquidGlassCard(cornerRadius = 26.dp, highlightColor = PrimaryPurple) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LiquidGlassIconBadge(icon = Icons.Default.Assessment, contentDescription = null)
                        Column {
                            Text("Analytics & Reports", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                            Text(
                                text = "Real persisted telemetry — zero simulated data",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Daily", "Weekly", "Monthly").forEachIndexed { idx, label ->
                        FilterChip(
                            selected = reportPeriod == idx,
                            onClick = { reportPeriod = idx },
                            label = { Text(label) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Avg Posture Score", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = if (filteredSessions.isNotEmpty()) "$avgCompliance / 100" else "--",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = PrimaryPurple
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Avg RSI Strain", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = if (filteredSessions.isNotEmpty()) "$avgRsi / 100" else "--",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (avgRsi >= 50) PosturePoorRed else PostureGoodGreen
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Exercises Done", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = "${exerciseHistory.size}",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = DeepPurple
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LiquidGlassPrimaryButton(
                        text = "Download PDF",
                        icon = Icons.Default.PictureAsPdf,
                        onClick = onExportPdfReport,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("export_pdf_button")
                    )
                    OutlinedButton(
                        onClick = onSaveSnapshotSession,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .heightIn(min = 50.dp)
                            .testTag("log_session_snapshot_button")
                    ) {
                        Icon(Icons.Default.AddTask, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Log Now")
                    }
                }
            }
        }

        // 2. Charts Card (Posture Trend + Correct vs Incorrect Split)
        item {
            LiquidGlassCard(cornerRadius = 24.dp) {
                Text("Posture Performance & RSI Trend", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(10.dp))
                if (filteredSessions.isEmpty()) {
                    Text(
                        text = "No posture sessions recorded yet. Start monitoring on the Dashboard or tap 'Log Now' above to generate live trend charts.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    PostureAndRsiDualChart(
                        sessions = filteredSessions.reversed(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(155.dp)
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Correct Posture (${(goodRatio * 100).toInt()}%)", style = MaterialTheme.typography.labelSmall, color = PostureGoodGreen, fontWeight = FontWeight.Bold)
                        Text("Incorrect (${((1f - goodRatio) * 100).toInt()}%)", style = MaterialTheme.typography.labelSmall, color = PosturePoorRed, fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { goodRatio },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(CircleShape),
                        color = PostureGoodGreen,
                        trackColor = PosturePoorRed.copy(alpha = 0.35f)
                    )
                }
            }
        }

        // 3. Monitoring Session History
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Monitoring History (${history.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (history.isNotEmpty() || exerciseHistory.isNotEmpty()) {
                    TextButton(
                        onClick = onClearHistory,
                        modifier = Modifier.testTag("clear_history_button")
                    ) {
                        Text("Clear All", color = PosturePoorRed)
                    }
                }
            }
        }

        if (history.isEmpty()) {
            item {
                LiquidGlassCard(cornerRadius = 20.dp) {
                    Text("No sessions logged yet.", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Your live monitoring sessions and compliance metrics will appear here automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(history, key = { it.id }) { record ->
                val badgeColor = when (record.state) {
                    "GOOD" -> PostureGoodGreen
                    "WARNING" -> PostureWarningAmber
                    else -> PosturePoorRed
                }
                LiquidGlassCard(cornerRadius = 20.dp, contentPadding = PaddingValues(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(record.timestamp, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        RiskPillBadge(label = "${record.state} • RSI ${record.avgRsiScore.toInt()}", color = badgeColor)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(record.summary, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Duration: ${record.durationFormatted}  •  Alerts: ${record.alertCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 4. Exercise Completion History
        item {
            Text(
                text = "Exercise Completion History (${exerciseHistory.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 6.dp)
            )
        }

        if (exerciseHistory.isEmpty()) {
            item {
                LiquidGlassCard(cornerRadius = 20.dp) {
                    Text("No stretches completed yet.", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Complete guided neck, shoulder, wrist, back, or eye exercises in the RSI & Care tab.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(exerciseHistory, key = { "ex_${it.id}" }) { ex ->
                LiquidGlassCard(cornerRadius = 18.dp, contentPadding = PaddingValues(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(ex.exerciseTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(ex.completedAtLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        RiskPillBadge(label = "${ex.durationSeconds}s DONE", color = PostureGoodGreen)
                    }
                }
            }
        }

        // 5. RSI Screening History
        if (rsiScreeningHistory.isNotEmpty()) {
            item {
                Text(
                    text = "Saved RSI Screenings (${rsiScreeningHistory.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            items(rsiScreeningHistory.take(5)) { screening ->
                val color = when (screening.category) {
                    "LOW" -> PostureGoodGreen
                    "MODERATE" -> PostureWarningAmber
                    else -> PosturePoorRed
                }
                LiquidGlassCard(cornerRadius = 18.dp, contentPadding = PaddingValues(14.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(screening.timestampLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        RiskPillBadge(label = "${screening.category} (${screening.score}/100)", color = color)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = screening.contributingFactors.firstOrNull() ?: "RSI screening recorded.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}
