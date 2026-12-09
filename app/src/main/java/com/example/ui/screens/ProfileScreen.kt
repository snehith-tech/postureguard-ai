package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.RsiScreeningResult
import com.example.model.UserProfile
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.LiquidGlassPrimaryButton
import com.example.ui.components.RiskPillBadge
import com.example.ui.theme.*
import java.util.Locale

@Composable
fun ProfileScreen(
    user: UserProfile,
    sessionCount: Int,
    exerciseCount: Int,
    latestScreening: RsiScreeningResult?,
    onSaveProfile: (String, String, Int, Int) -> Unit,
    onLogout: () -> Unit
) {
    var fullName by remember(user.fullName) { mutableStateOf(user.fullName) }
    var roleTitle by remember(user.roleTitle) { mutableStateOf(user.roleTitle) }
    var dailyGoalMinutes by remember(user.dailyGoalMinutes) { mutableFloatStateOf(user.dailyGoalMinutes.toFloat()) }
    var workHoursPerDay by remember(user.workHoursPerDay) { mutableFloatStateOf(user.workHoursPerDay.toFloat()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("profile_screen"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Profile Header Card
        LiquidGlassCard(cornerRadius = 26.dp, highlightColor = PrimaryPurple) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = PrimaryPurple.copy(alpha = 0.18f),
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = user.fullName.trim().take(1).uppercase(Locale.US).ifBlank { "U" },
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = PrimaryPurple
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = user.fullName.ifBlank { "Member" },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = user.email,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    RiskPillBadge(label = "Member since ${user.joinedDate}", color = PrimaryPurple)
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                ProfileStat("Sessions", "$sessionCount")
                ProfileStat("Exercises", "$exerciseCount")
                ProfileStat("RSI Risk", latestScreening?.category ?: "Unscreened")
            }
        }

        // Editable Profile Details
        LiquidGlassCard(cornerRadius = 24.dp) {
            Text("Personal & Ergonomic Profile", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = fullName,
                onValueChange = { fullName = it },
                label = { Text("Full Name") },
                leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = roleTitle,
                onValueChange = { roleTitle = it },
                label = { Text("Role / Occupation") },
                leadingIcon = { Icon(Icons.Default.Work, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(14.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Daily Good Posture Goal", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text("${dailyGoalMinutes.toInt()} mins", fontWeight = FontWeight.Bold, color = PrimaryPurple)
            }
            Slider(value = dailyGoalMinutes, onValueChange = { dailyGoalMinutes = it }, valueRange = 60f..480f)

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Typical Desk Work Hours", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text("${workHoursPerDay.toInt()} hrs/day", fontWeight = FontWeight.Bold, color = PrimaryPurple)
            }
            Slider(value = workHoursPerDay, onValueChange = { workHoursPerDay = it }, valueRange = 2f..14f, steps = 11)

            Spacer(modifier = Modifier.height(14.dp))
            LiquidGlassPrimaryButton(
                text = "Save Profile Changes",
                icon = Icons.Default.Save,
                onClick = {
                    onSaveProfile(fullName, roleTitle, dailyGoalMinutes.toInt(), workHoursPerDay.toInt())
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("save_profile_button")
            )
        }

        // Logout Action
        OutlinedButton(
            onClick = onLogout,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = PosturePoorRed),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .testTag("profile_logout_button")
        ) {
            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Log Out of PostureGuard", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ProfileStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = PrimaryPurple)
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
