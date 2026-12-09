package com.example.wellness.model

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Battery2Bar
import androidx.compose.material.icons.filled.BubbleChart
import androidx.compose.material.icons.filled.CenterFocusWeak
import androidx.compose.material.icons.filled.Forest
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Mood
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.Waves
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

enum class WellnessGameType(
    val id: String,
    val title: String,
    val subtitle: String,
    val category: String,
    val defaultMinutes: Int,
    val icon: ImageVector,
    val accentHex: Long,
    val softBgHex: Long
) {
    BREATHING_BUBBLE(
        id = "breathing_bubble",
        title = "Breathing Bubble",
        subtitle = "Guided expanding & contracting breath rhythm",
        category = "Breathwork",
        defaultMinutes = 2,
        icon = Icons.Default.Air,
        accentHex = 0xFF0EA5E9,
        softBgHex = 0xFFE0F2FE
    ),
    MEMORY_MATCH(
        id = "memory_match",
        title = "Memory Match",
        subtitle = "Mindful pastel card matching with 3 tiers",
        category = "Gentle Focus",
        defaultMinutes = 3,
        icon = Icons.Default.GridView,
        accentHex = 0xFF10B981,
        softBgHex = 0xFFD1FAE5
    ),
    DIGITAL_ZEN_GARDEN(
        id = "digital_zen_garden",
        title = "Digital Zen Garden",
        subtitle = "Rake soothing sand ripples & arrange stones",
        category = "Tactile Calm",
        defaultMinutes = 4,
        icon = Icons.Default.Spa,
        accentHex = 0xFF0D9488,
        softBgHex = 0xFFCCFBF1
    ),
    BUBBLE_POP(
        id = "bubble_pop",
        title = "Bubble Pop",
        subtitle = "Release tension popping drifting pastel bubbles",
        category = "Stress Release",
        defaultMinutes = 2,
        icon = Icons.Default.BubbleChart,
        accentHex = 0xFF38BDF8,
        softBgHex = 0xFFE0F7FA
    ),
    NATURE_ESCAPE(
        id = "nature_escape",
        title = "Nature Escape",
        subtitle = "Tranquil scenes with live ambient soundscapes",
        category = "Sensory Rest",
        defaultMinutes = 5,
        icon = Icons.Default.Forest,
        accentHex = 0xFF059669,
        softBgHex = 0xFFECFDF5
    );

    val accentColor: Color get() = Color(accentHex)
    val softSurfaceColor: Color get() = Color(softBgHex)

    companion object {
        fun fromId(id: String): WellnessGameType =
            entries.firstOrNull { it.id == id } ?: BREATHING_BUBBLE
    }
}

enum class MoodType(
    val id: String,
    val label: String,
    val guidance: String,
    val icon: ImageVector,
    val accentHex: Long,
    val suggestedGame: WellnessGameType
) {
    CALM(
        id = "calm",
        label = "Calm",
        guidance = "Wonderful balance. Keep this steady rhythm going.",
        icon = Icons.Default.SelfImprovement,
        accentHex = 0xFF0D9488,
        suggestedGame = WellnessGameType.DIGITAL_ZEN_GARDEN
    ),
    REFRESHED(
        id = "refreshed",
        label = "Refreshed",
        guidance = "Clear mind and relaxed shoulders — great state for deep work.",
        icon = Icons.Default.AutoAwesome,
        accentHex = 0xFF10B981,
        suggestedGame = WellnessGameType.NATURE_ESCAPE
    ),
    FOCUSED(
        id = "focused",
        label = "Focused",
        guidance = "Channel your momentum, and remember gentle eye & wrist rests.",
        icon = Icons.Default.CenterFocusWeak,
        accentHex = 0xFF0284C7,
        suggestedGame = WellnessGameType.MEMORY_MATCH
    ),
    TIRED(
        id = "tired",
        label = "Tired",
        guidance = "A 2-minute nature pause or gentle breath cycle can restore energy.",
        icon = Icons.Default.Battery2Bar,
        accentHex = 0xFF6366F1,
        suggestedGame = WellnessGameType.NATURE_ESCAPE
    ),
    STRESSED(
        id = "stressed",
        label = "Stressed",
        guidance = "Slow exhales lower tension quickly. Try Breathing Bubble or Bubble Pop.",
        icon = Icons.Default.Waves,
        accentHex = 0xFF0EA5E9,
        suggestedGame = WellnessGameType.BREATHING_BUBBLE
    );

    val color: Color get() = Color(accentHex)

    companion object {
        fun fromId(id: String): MoodType = entries.firstOrNull { it.id == id } ?: CALM
    }
}

data class WellnessSessionRecord(
    val id: Long,
    val gameType: WellnessGameType,
    val durationSeconds: Int,
    val summary: String,
    val completedAtLabel: String,
    val completedAtEpochMs: Long
)

data class MoodCheckInRecord(
    val id: Long,
    val mood: MoodType,
    val note: String,
    val timestampLabel: String,
    val createdAtEpochMs: Long
)

data class WellnessBreakSuggestion(
    val isVisible: Boolean = false,
    val reason: String = "",
    val recommendedGame: WellnessGameType = WellnessGameType.BREATHING_BUBBLE,
    val sittingMinutes: Int = 0
)

data class WellnessDashboardMetrics(
    val dailyRelaxationSeconds: Int = 0,
    val totalCompletedSessions: Int = 0,
    val recentlyPlayedGames: List<WellnessGameType> = emptyList(),
    val latestMood: MoodCheckInRecord? = null
)
