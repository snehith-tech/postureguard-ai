package com.example.model

data class UserProfile(
    val id: Long = 0L,
    val fullName: String = "",
    val email: String = "",
    val roleTitle: String = "Knowledge Worker",
    val dailyGoalMinutes: Int = 240,
    val workHoursPerDay: Int = 8,
    val joinedDate: String = "Today"
)

data class BiometricFeatures(
    val neckInclinationDeg: Float = 8.0f,
    val shoulderTiltDeg: Float = 1.5f,
    val torsoInclinationDeg: Float = 4.0f,
    val torsoLateralLean: Float = 0.012f,
    val leftElbowAngleDeg: Float = 94.0f,
    val rightElbowAngleDeg: Float = 92.0f,
    val shoulderWidthNorm: Float = 0.28f,
    val headShoulderRatio: Float = 0.56f,
    val bodyAsymmetryScore: Float = 0.04f
)

data class RsiRiskAssessment(
    val rsiScore: Float = 12.0f,
    val riskLevel: String = "LOW", // LOW, MODERATE, HIGH, CRITICAL
    val cervicalStrainPct: Float = 18.0f,
    val shoulderStrainPct: Float = 10.0f,
    val thoracicStrainPct: Float = 12.0f,
    val wristElbowStrainPct: Float = 8.0f,
    val recommendedBreakSeconds: Int = 20,
    val correctiveActions: List<String> = listOf(
        "Maintain current neutral posture and take a 20-second eye break every 20 minutes."
    )
)

data class RsiScreeningInput(
    val repetitiveActivityHours: Float = 3.0f,
    val keyboardMouseHours: Float = 5.0f,
    val breakFrequencyMinutes: Int = 45, // minutes between breaks
    val wristPosition: String = "Neutral", // Neutral, Bent Upward, Bent Downward, Deviated Sideways
    val neckShoulderDiscomfort: Int = 2, // 1 = None .. 5 = Severe
    val dailyWorkDurationHours: Float = 8.0f
)

data class RsiScreeningResult(
    val score: Int, // 0..100
    val category: String, // LOW, MODERATE, HIGH
    val contributingFactors: List<String>,
    val recommendations: List<String>,
    val timestampLabel: String = ""
)

data class PosturePreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val features: BiometricFeatures
)

data class ErgonomicStretch(
    val id: String,
    val title: String,
    val category: String,
    val targetRegion: String,
    val durationSeconds: Int,
    val steps: List<String>
)

data class ExerciseCompletionRecord(
    val id: Long = 0L,
    val exerciseId: String,
    val exerciseTitle: String,
    val targetRegion: String,
    val durationSeconds: Int,
    val completedAtLabel: String
)

data class PostureStateData(
    val overallState: String = "GOOD", // GOOD, WARNING, POOR
    val rawState: String = "GOOD",
    val primaryCategory: String = "GOOD_POSTURE",
    val confidence: Float = 0.92f,
    val probabilities: Map<String, Float> = mapOf("GOOD" to 0.90f, "WARNING" to 0.07f, "POOR" to 0.03f),
    val neckStatus: String = "GOOD",
    val shoulderStatus: String = "GOOD",
    val torsoStatus: String = "GOOD",
    val armStatus: String = "GOOD",
    val explanations: List<String> = listOf("All posture indicators within neutral ergonomic thresholds."),
    val features: BiometricFeatures = BiometricFeatures(),
    val rsiAssessment: RsiRiskAssessment = RsiRiskAssessment(),
    val sessionDurationSeconds: Long = 0L,
    val goodPercentage: Float = 88.0f,
    val warningPercentage: Float = 9.0f,
    val poorPercentage: Float = 3.0f,
    val backendConnected: Boolean = false
)

data class HistoryRecord(
    val id: String,
    val timestamp: String,
    val state: String,
    val durationFormatted: String,
    val summary: String,
    val complianceScore: Int = 90,
    val avgRsiScore: Float = 15.0f,
    val durationSeconds: Long = 60L,
    val goodSeconds: Long = 50L,
    val poorSeconds: Long = 10L,
    val alertCount: Int = 0
)

data class LiveSessionStats(
    val totalMonitoringSeconds: Long = 0L,
    val correctPostureSeconds: Long = 0L,
    val incorrectPostureSeconds: Long = 0L,
    val alertCount: Int = 0
)
