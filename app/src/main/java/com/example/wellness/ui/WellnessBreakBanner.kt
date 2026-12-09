package com.example.wellness.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.wellness.model.WellnessBreakSuggestion
import com.example.wellness.model.WellnessGameType

/**
 * Optional, non-intrusive smart break banner integrated with PostureGuard.
 * Never pauses work or forces gameplay; offers Start Relaxation, Skip, Resume Work, and History.
 */
@Composable
fun WellnessSmartBreakBanner(
    suggestion: WellnessBreakSuggestion,
    onStartActivity: (WellnessGameType) -> Unit,
    onSkip: () -> Unit,
    onResumeWork: () -> Unit,
    onViewHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!suggestion.isVisible) return

    WellnessGlassCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("wellness_break_recommendation_card"),
        cornerRadius = 24.dp,
        accentColor = WellnessPalette.SoftMint,
        contentPadding = PaddingValues(16.dp)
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
                    icon = Icons.Default.Spa,
                    contentDescription = null,
                    accentColor = WellnessPalette.SoftMint,
                    size = 40.dp,
                    iconSize = 20.dp
                )
                Column {
                    WellnessTagPill(
                        label = "OPTIONAL MINDFUL BREAK",
                        color = WellnessPalette.SageGreen
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Time for a gentle reset?",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
            IconButton(
                onClick = onSkip,
                modifier = Modifier.testTag("wellness_break_skip_icon")
            ) {
                Icon(Icons.Default.Close, contentDescription = "Skip break recommendation")
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = suggestion.reason,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            WellnessPrimaryButton(
                text = "Try ${suggestion.recommendedGame.title}",
                icon = Icons.Default.PlayArrow,
                onClick = { onStartActivity(suggestion.recommendedGame) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("wellness_break_start_button")
            )
            OutlinedButton(
                onClick = onSkip,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.testTag("wellness_break_skip_button")
            ) {
                Text("Skip")
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = onResumeWork,
                modifier = Modifier.testTag("wellness_break_resume_work_button")
            ) {
                Text(
                    text = "Resume Work",
                    color = WellnessPalette.DeepOcean,
                    fontWeight = FontWeight.SemiBold
                )
            }
            TextButton(
                onClick = onViewHistory,
                modifier = Modifier.testTag("wellness_break_history_button")
            ) {
                Icon(
                    imageVector = Icons.Default.History,
                    contentDescription = null,
                    tint = WellnessPalette.SageGreen,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Wellness History",
                    color = WellnessPalette.SageGreen,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
