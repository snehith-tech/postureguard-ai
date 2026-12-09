package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.LiquidGlassIconBadge
import com.example.ui.components.LiquidGlassPrimaryButton
import com.example.ui.theme.PosturePoorRed
import com.example.ui.theme.PrimaryPurple

@Composable
fun SettingsScreen(
    isDarkTheme: Boolean = false,
    notificationsEnabled: Boolean = true,
    soundAlerts: Boolean = false,
    sensitivityLevel: Int = 2,
    breakReminderMinutes: Int = 30,
    storeLocalHistory: Boolean = true,
    backendUrl: String = "http://10.0.2.2:8000/",
    backendStatusText: String = "On-Device Calibration Mode",
    onDarkThemeChanged: (Boolean) -> Unit = {},
    onNotificationsChanged: (Boolean) -> Unit = {},
    onSoundAlertsChanged: (Boolean) -> Unit = {},
    onSensitivityChanged: (Int) -> Unit = {},
    onBreakReminderChanged: (Int) -> Unit = {},
    onStoreLocalHistoryChanged: (Boolean) -> Unit = {},
    onBackendUrlChanged: (String) -> Unit = {},
    onTestBackendConnection: () -> Unit = {},
    onSendTestNotification: () -> Unit = {},
    onOpenProfile: () -> Unit = {},
    onClearPersonalData: () -> Unit = {},
    onLogout: () -> Unit = {}
) {
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(16.dp)
            .testTag("settings_screen"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Settings & Preferences",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.ExtraBold
        )

        // 1. Appearance (Light & Dark Liquid Glass Theme)
        LiquidGlassCard(cornerRadius = 22.dp) {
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
                    LiquidGlassIconBadge(
                        icon = if (isDarkTheme) Icons.Default.DarkMode else Icons.Default.LightMode,
                        contentDescription = null,
                        size = 40.dp,
                        iconSize = 20.dp
                    )
                    Column {
                        Text("Dark Liquid Glass Theme", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = if (isDarkTheme) "Deep Indigo Glass active" else "Soft Lavender Glass active",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = isDarkTheme,
                    onCheckedChange = onDarkThemeChanged,
                    modifier = Modifier.testTag("switch_dark_theme")
                )
            }
        }

        // 2. Notification & Break Reminder Settings
        LiquidGlassCard(cornerRadius = 22.dp) {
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
                    LiquidGlassIconBadge(icon = Icons.Default.Notifications, contentDescription = null, size = 40.dp, iconSize = 20.dp)
                    Column {
                        Text("Posture & RSI Alerts", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "Notify when posture is POOR or RSI risk is HIGH",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = notificationsEnabled,
                    onCheckedChange = onNotificationsChanged,
                    modifier = Modifier.testTag("switch_posture_alerts")
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            Spacer(modifier = Modifier.height(12.dp))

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
                    LiquidGlassIconBadge(icon = Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, size = 40.dp, iconSize = 20.dp)
                    Column {
                        Text("Sound Feedback", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                        Text("Play gentle chime on high RSI alerts", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Switch(
                    checked = soundAlerts,
                    onCheckedChange = onSoundAlertsChanged,
                    modifier = Modifier.testTag("switch_sound_feedback")
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            Text("Break Reminder Interval", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(20, 30, 45, 60).forEach { mins ->
                    FilterChip(
                        selected = breakReminderMinutes == mins,
                        onClick = { onBreakReminderChanged(mins) },
                        label = { Text("${mins}m") }
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            OutlinedButton(
                onClick = onSendTestNotification,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("send_test_rsi_notification_button")
            ) {
                Icon(Icons.Default.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Send Test RSI Notification")
            }
        }

        // 3. Monitoring Sensitivity & FastAPI Workstation Sync
        LiquidGlassCard(cornerRadius = 22.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LiquidGlassIconBadge(icon = Icons.Default.Tune, contentDescription = null, size = 40.dp, iconSize = 20.dp)
                Text("Monitoring & AI Backend Sync", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(12.dp))

            Text("Detection Sensitivity", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Slider(
                value = sensitivityLevel.toFloat(),
                onValueChange = { onSensitivityChanged(it.toInt().coerceIn(1, 3)) },
                valueRange = 1f..3f,
                steps = 1,
                modifier = Modifier.testTag("slider_sensitivity")
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Relaxed", style = MaterialTheme.typography.labelSmall)
                Text("Standard", style = MaterialTheme.typography.labelSmall)
                Text("Strict", style = MaterialTheme.typography.labelSmall)
            }

            Spacer(modifier = Modifier.height(14.dp))
            OutlinedTextField(
                value = backendUrl,
                onValueChange = onBackendUrlChanged,
                label = { Text("FastAPI PC Backend URL") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("backend_url_input")
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text("Status: $backendStatusText", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(modifier = Modifier.height(10.dp))
            LiquidGlassPrimaryButton(
                text = "Test FastAPI Connection",
                icon = Icons.Default.CloudSync,
                onClick = onTestBackendConnection,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("test_backend_button")
            )
        }

        // 4. Privacy & Profile Management
        LiquidGlassCard(cornerRadius = 22.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LiquidGlassIconBadge(icon = Icons.Default.PrivacyTip, contentDescription = null, size = 40.dp, iconSize = 20.dp)
                Text("Privacy & Account", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Save Monitoring History Locally", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text("Store sessions and RSI screenings in on-device Room SQLite", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = storeLocalHistory, onCheckedChange = onStoreLocalHistoryChanged)
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenProfile,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Edit Profile")
                }
                OutlinedButton(
                    onClick = onClearPersonalData,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = PosturePoorRed),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Wipe Data")
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            TextButton(
                onClick = onLogout,
                colors = ButtonDefaults.textButtonColors(contentColor = PosturePoorRed),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Log Out", fontWeight = FontWeight.Bold)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}
