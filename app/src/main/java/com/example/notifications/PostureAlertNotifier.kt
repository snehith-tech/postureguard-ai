package com.example.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.model.PostureStateData

/**
 * Handles Android OS notifications and optional sound alerts when posture drops to POOR
 * or RSI risk rises to HIGH / CRITICAL.
 */
class PostureAlertNotifier(
    private val context: Context,
    private val cooldownMs: Long = DEFAULT_COOLDOWN_MS,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private var lastAlertTimeMs: Long = 0L
    private var wasInAlertState: Boolean = false

    init {
        createNotificationChannel()
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    /**
     * Pure decision helper: determines whether an alert should fire for the given posture/RSI state.
     * Fires immediately when transitioning from a safe state into POOR posture or HIGH/CRITICAL RSI,
     * and re-fires at most once per [cooldownMs] while risk remains elevated.
     */
    fun shouldTriggerAlert(state: PostureStateData, notificationsEnabled: Boolean): Boolean {
        val isHighRisk = isPoorOrHighRsi(state)
        if (!isHighRisk) {
            wasInAlertState = false
            return false
        }
        if (!notificationsEnabled) {
            wasInAlertState = true
            return false
        }

        val now = clock()
        val transitionedIntoRisk = !wasInAlertState
        val cooldownElapsed = (now - lastAlertTimeMs) >= cooldownMs
        wasInAlertState = true

        if (transitionedIntoRisk || cooldownElapsed) {
            lastAlertTimeMs = now
            return true
        }
        return false
    }

    /**
     * Evaluates posture & RSI state and posts a system notification if thresholds are crossed.
     * Returns the user-facing alert banner message if an alert fired, or null otherwise.
     */
    fun notifyIfNeeded(
        state: PostureStateData,
        notificationsEnabled: Boolean,
        soundEnabled: Boolean
    ): String? {
        if (!shouldTriggerAlert(state, notificationsEnabled)) return null

        val rsi = state.rsiAssessment
        val title = when {
            rsi.riskLevel == "CRITICAL" -> "Critical RSI Risk (${rsi.rsiScore.toInt()}/100)"
            rsi.riskLevel == "HIGH" || rsi.rsiScore >= 50f -> "High RSI Risk (${rsi.rsiScore.toInt()}/100)"
            else -> "Poor Posture Detected (${state.primaryCategory.replace('_', ' ')})"
        }
        val recommendation = rsi.correctiveActions.firstOrNull()
            ?: state.explanations.firstOrNull()
            ?: "Sit upright, align shoulders, and take a ${rsi.recommendedBreakSeconds}s micro-break."

        val body = "$recommendation (Neck: ${state.features.neckInclinationDeg.toInt()}° • Break: ${rsi.recommendedBreakSeconds}s)"

        postSystemNotification(title = title, body = body, soundEnabled = soundEnabled)
        return "$title — $recommendation"
    }

    /**
     * Sends an immediate test RSI alert notification so the user can verify phone alerts work.
     */
    fun sendTestNotification(soundEnabled: Boolean): Boolean {
        return postSystemNotification(
            title = "PostureGuard RSI Alert Test",
            body = "High RSI risk notifications are active. You will be alerted automatically whenever posture becomes POOR or RSI risk is HIGH/CRITICAL.",
            soundEnabled = soundEnabled
        )
    }

    private fun postSystemNotification(title: String, body: String, soundEnabled: Boolean): Boolean {
        if (soundEnabled) {
            playChimeSafely()
        }

        if (!hasNotificationPermission()) {
            return false
        }

        return runCatching {
            createNotificationChannel()
            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntentFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                NOTIFICATION_ID,
                launchIntent,
                pendingIntentFlags
            )

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_posture)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .setDefaults(
                    if (soundEnabled) NotificationCompat.DEFAULT_ALL else NotificationCompat.DEFAULT_VIBRATE
                )
                .build()

            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            true
        }.getOrDefault(false)
    }

    private fun playChimeSafely() {
        runCatching {
            val toneGen = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80)
            toneGen.startTone(ToneGenerator.TONE_PROP_BEEP2, 220)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.notification_channel_description)
                enableVibration(true)
            }
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_ID = "posture_rsi_alerts"
        const val NOTIFICATION_ID = 4102
        const val DEFAULT_COOLDOWN_MS = 30_000L

        fun isPoorOrHighRsi(state: PostureStateData): Boolean {
            return state.overallState == "POOR" ||
                state.rsiAssessment.riskLevel == "HIGH" ||
                state.rsiAssessment.riskLevel == "CRITICAL" ||
                state.rsiAssessment.rsiScore >= 50f
        }
    }
}
