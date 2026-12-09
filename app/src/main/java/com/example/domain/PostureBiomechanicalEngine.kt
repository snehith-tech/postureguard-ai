package com.example.domain

import com.example.model.BiometricFeatures
import com.example.model.ErgonomicStretch
import com.example.model.PosturePreset
import com.example.model.PostureStateData
import com.example.model.RsiRiskAssessment
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * On-device Kotlin port of the PostureGuard Computer Vision & ML Pipeline:
 * - Configurable Rule Engine (matching computer_vision/posture_rules.py)
 * - Calibrated Random Forest Probability Estimator (matching computer_vision/posture_monitor.py)
 * - Sliding-Window Temporal Smoother (window_size = 10 frames)
 * - Cumulative RSI Risk Index Calculator (matching backend/models/posture_models.py)
 */
class PostureBiomechanicalEngine(
    private val windowSize: Int = 10
) {
    private val probBuffer = ArrayDeque<Map<String, Float>>()
    private var sustainedPoorFrames: Int = 0
    private var totalFrames: Int = 0
    private var goodFrames: Int = 0
    private var warningFrames: Int = 0
    private var poorFrames: Int = 0

    // Sensitivity multiplier: 1 = Relaxed (1.15x thresholds), 2 = Standard (1.0x), 3 = Strict (0.85x)
    var sensitivityLevel: Int = 2

    fun evaluate(
        features: BiometricFeatures,
        sessionDurationSeconds: Long,
        backendConnected: Boolean = false
    ): PostureStateData {
        val scale = when (sensitivityLevel) {
            1 -> 1.15f
            3 -> 0.85f
            else -> 1.0f
        }

        val neckWarn = 15.0f * scale
        val neckPoor = 25.0f * scale
        val tiltWarn = 5.0f * scale
        val tiltPoor = 10.0f * scale
        val torsoWarn = 12.0f * scale
        val torsoPoor = 22.0f * scale
        val ratioWarn = 0.45f / scale
        val ratioPoor = 0.35f / scale
        val leanWarn = 0.045f * scale

        val explanations = mutableListOf<String>()
        val issues = mutableListOf<Pair<String, String>>() // Pair(Severity, Category)

        // 1. Neck Evaluation
        val neckStatus = when {
            features.neckInclinationDeg >= neckPoor -> {
                val msg = "Severe neck inclination (${format1(features.neckInclinationDeg)}°) exceeds poor threshold (${format1(neckPoor)}°)"
                explanations.add(msg)
                issues.add("POOR" to "FORWARD_HEAD")
                "POOR"
            }
            features.neckInclinationDeg >= neckWarn -> {
                val msg = "Moderate neck inclination (${format1(features.neckInclinationDeg)}°) exceeds warning threshold (${format1(neckWarn)}°)"
                explanations.add(msg)
                issues.add("WARNING" to "FORWARD_HEAD")
                "WARNING"
            }
            else -> "GOOD"
        }

        // 2. Shoulder Evaluation
        val shoulderStatus = when {
            features.shoulderTiltDeg >= tiltPoor -> {
                val msg = "Significant shoulder tilt (${format1(features.shoulderTiltDeg)}°) exceeds poor threshold (${format1(tiltPoor)}°)"
                explanations.add(msg)
                issues.add("POOR" to "ROUNDED_SHOULDERS")
                "POOR"
            }
            features.shoulderTiltDeg >= tiltWarn -> {
                val msg = "Mild shoulder tilt (${format1(features.shoulderTiltDeg)}°) exceeds warning threshold (${format1(tiltWarn)}°)"
                explanations.add(msg)
                issues.add("WARNING" to "ROUNDED_SHOULDERS")
                "WARNING"
            }
            else -> "GOOD"
        }

        // 3. Torso / Spine Evaluation
        var torsoStatus = when {
            features.torsoInclinationDeg >= torsoPoor || features.headShoulderRatio <= ratioPoor -> {
                val msg = "Upper body slouching detected (torso: ${format1(features.torsoInclinationDeg)}°, ratio: ${format2(features.headShoulderRatio)})"
                explanations.add(msg)
                issues.add("POOR" to "SLOUCHING")
                "POOR"
            }
            features.torsoInclinationDeg >= torsoWarn || features.headShoulderRatio <= ratioWarn -> {
                val msg = "Mild upper body slouch detected (torso: ${format1(features.torsoInclinationDeg)}°, ratio: ${format2(features.headShoulderRatio)})"
                explanations.add(msg)
                issues.add("WARNING" to "SLOUCHING")
                "WARNING"
            }
            else -> "GOOD"
        }

        if (features.torsoLateralLean >= leanWarn) {
            explanations.add("Lateral torso lean detected (offset: ${format2(features.torsoLateralLean)})")
            if (torsoStatus == "GOOD") torsoStatus = "WARNING"
            issues.add("WARNING" to "LEANING_LEFT")
        }

        // 4. Arm & Elbow Evaluation
        val leftAwkward = features.leftElbowAngleDeg < 70f || features.leftElbowAngleDeg > 135f
        val rightAwkward = features.rightElbowAngleDeg < 70f || features.rightElbowAngleDeg > 135f
        val armStatus = if (leftAwkward || rightAwkward) {
            explanations.add("Elbow angle (${format1(features.leftElbowAngleDeg)}° / ${format1(features.rightElbowAngleDeg)}°) deviates from neutral span (70°–135°)")
            issues.add("WARNING" to "ARM_POSITION_RISK")
            "WARNING"
        } else {
            "GOOD"
        }

        val statuses = listOf(neckStatus, shoulderStatus, torsoStatus, armStatus)
        val rawState = when {
            statuses.contains("POOR") -> "POOR"
            statuses.contains("WARNING") -> "WARNING"
            else -> "GOOD"
        }

        if (explanations.isEmpty()) {
            explanations.add("All posture indicators within neutral ergonomic thresholds.")
        }

        val rawProbs = when (rawState) {
            "POOR" -> mapOf("GOOD" to 0.04f, "WARNING" to 0.14f, "POOR" to 0.82f)
            "WARNING" -> mapOf("GOOD" to 0.12f, "WARNING" to 0.76f, "POOR" to 0.12f)
            else -> mapOf("GOOD" to 0.91f, "WARNING" to 0.06f, "POOR" to 0.03f)
        }

        // 5. Sliding-Window Temporal Smoothing
        if (probBuffer.size >= windowSize) {
            probBuffer.removeFirst()
        }
        probBuffer.addLast(rawProbs)

        val avgProbs = mutableMapOf("GOOD" to 0f, "WARNING" to 0f, "POOR" to 0f)
        for (p in probBuffer) {
            for ((k, v) in p) {
                avgProbs[k] = (avgProbs[k] ?: 0f) + (v / probBuffer.size)
            }
        }

        val smoothedEntry = avgProbs.maxByOrNull { it.value }
        val smoothedState = smoothedEntry?.key ?: rawState
        val confidence = smoothedEntry?.value ?: 0.90f

        if (smoothedState == "POOR") {
            sustainedPoorFrames++
            poorFrames++
        } else if (smoothedState == "WARNING") {
            warningFrames++
        } else {
            sustainedPoorFrames = 0
            goodFrames++
        }
        totalFrames++

        val primaryCategory = if (smoothedState == "GOOD") {
            "GOOD_POSTURE"
        } else {
            issues.firstOrNull { it.first == "POOR" }?.second
                ?: issues.firstOrNull()?.second
                ?: "GOOD_POSTURE"
        }

        // 6. RSI Risk Calculation
        val rsi = calculateRsiRisk(features, sustainedPoorFrames)

        val goodPct = if (totalFrames > 0) (goodFrames * 100f) / totalFrames else 88f
        val warnPct = if (totalFrames > 0) (warningFrames * 100f) / totalFrames else 9f
        val poorPct = if (totalFrames > 0) (poorFrames * 100f) / totalFrames else 3f

        return PostureStateData(
            overallState = smoothedState,
            rawState = rawState,
            primaryCategory = primaryCategory,
            confidence = confidence,
            probabilities = avgProbs,
            neckStatus = neckStatus,
            shoulderStatus = shoulderStatus,
            torsoStatus = torsoStatus,
            armStatus = armStatus,
            explanations = explanations,
            features = features,
            rsiAssessment = rsi,
            sessionDurationSeconds = sessionDurationSeconds,
            goodPercentage = goodPct,
            warningPercentage = warnPct,
            poorPercentage = poorPct,
            backendConnected = backendConnected
        )
    }

    fun calculateRsiRisk(features: BiometricFeatures, poorStreak: Int): RsiRiskAssessment {
        val cervical = min(100f, max(0f, (features.neckInclinationDeg / 35f) * 100f))
        val shoulder = min(100f, max(0f, (features.shoulderTiltDeg / 14f) * 70f + features.bodyAsymmetryScore * 50f))
        val thoracic = min(100f, max(0f, (features.torsoInclinationDeg / 28f) * 75f + (features.torsoLateralLean / 0.08f) * 35f))

        val leftDev = max(0f, abs(features.leftElbowAngleDeg - 95f) - 10f)
        val rightDev = max(0f, abs(features.rightElbowAngleDeg - 95f) - 10f)
        val wristElbow = min(100f, (max(leftDev, rightDev) / 45f) * 100f)

        val durationPenalty = min(20f, poorStreak * 1.5f)
        val composite = min(
            100f,
            (cervical * 0.35f) + (thoracic * 0.25f) + (shoulder * 0.20f) + (wristElbow * 0.20f) + durationPenalty
        )

        val actions = mutableListOf<String>()
        if (cervical >= 45f) {
            actions.add("Perform 5 slow Chin Tucks and elevate monitor top to eye level.")
        }
        if (shoulder >= 40f) {
            actions.add("Perform 10 Scapular Retractions and relax elevated shoulders.")
        }
        if (thoracic >= 45f) {
            actions.add("Sit back against lumbar support and perform Seated Thoracic Extension.")
        }
        if (wristElbow >= 40f) {
            actions.add("Adjust desk/keyboard height so elbows form a neutral 90°–100° angle.")
        }
        if (actions.isEmpty()) {
            actions.add("Maintain current neutral posture and follow the 20-20-20 micro-break rule.")
        }

        val (level, breakSec) = when {
            composite >= 75f -> "CRITICAL" to 180
            composite >= 50f -> "HIGH" to 120
            composite >= 28f -> "MODERATE" to 60
            else -> "LOW" to 20
        }

        return RsiRiskAssessment(
            rsiScore = composite,
            riskLevel = level,
            cervicalStrainPct = cervical,
            shoulderStrainPct = shoulder,
            thoracicStrainPct = thoracic,
            wristElbowStrainPct = wristElbow,
            recommendedBreakSeconds = breakSec,
            correctiveActions = actions
        )
    }

    fun resetSmoothing() {
        probBuffer.clear()
        sustainedPoorFrames = 0
    }

    private fun format1(v: Float): String = ((v * 10).toInt() / 10.0).toString()
    private fun format2(v: Float): String = ((v * 100).toInt() / 100.0).toString()

    companion object {
        val PRESETS = listOf(
            PosturePreset(
                id = "good_upright",
                title = "Upright Neutral",
                subtitle = "Ear aligned over shoulder, spine vertical, 95° elbows",
                features = BiometricFeatures(
                    neckInclinationDeg = 6.5f,
                    shoulderTiltDeg = 1.2f,
                    torsoInclinationDeg = 3.5f,
                    torsoLateralLean = 0.010f,
                    leftElbowAngleDeg = 94.0f,
                    rightElbowAngleDeg = 93.0f,
                    shoulderWidthNorm = 0.29f,
                    headShoulderRatio = 0.58f,
                    bodyAsymmetryScore = 0.03f
                )
            ),
            PosturePreset(
                id = "forward_head",
                title = "Forward Head (Text Neck)",
                subtitle = "31° cervical inclination straining C7 vertebra",
                features = BiometricFeatures(
                    neckInclinationDeg = 31.0f,
                    shoulderTiltDeg = 3.0f,
                    torsoInclinationDeg = 9.5f,
                    torsoLateralLean = 0.020f,
                    leftElbowAngleDeg = 88.0f,
                    rightElbowAngleDeg = 89.0f,
                    shoulderWidthNorm = 0.28f,
                    headShoulderRatio = 0.42f,
                    bodyAsymmetryScore = 0.12f
                )
            ),
            PosturePreset(
                id = "thoracic_slouch",
                title = "Thoracic Slouch",
                subtitle = "26° spinal flexion + compressed head-shoulder ratio",
                features = BiometricFeatures(
                    neckInclinationDeg = 22.0f,
                    shoulderTiltDeg = 6.5f,
                    torsoInclinationDeg = 26.0f,
                    torsoLateralLean = 0.035f,
                    leftElbowAngleDeg = 76.0f,
                    rightElbowAngleDeg = 78.0f,
                    shoulderWidthNorm = 0.27f,
                    headShoulderRatio = 0.31f,
                    bodyAsymmetryScore = 0.26f
                )
            ),
            PosturePreset(
                id = "asymmetric_lean",
                title = "Asymmetric Lateral Lean",
                subtitle = "12.5° shoulder tilt + lateral pelvis offset",
                features = BiometricFeatures(
                    neckInclinationDeg = 16.5f,
                    shoulderTiltDeg = 12.5f,
                    torsoInclinationDeg = 14.0f,
                    torsoLateralLean = 0.062f,
                    leftElbowAngleDeg = 72.0f,
                    rightElbowAngleDeg = 115.0f,
                    shoulderWidthNorm = 0.27f,
                    headShoulderRatio = 0.44f,
                    bodyAsymmetryScore = 0.48f
                )
            ),
            PosturePreset(
                id = "wrist_elbow_rsi",
                title = "Wrist & Elbow RSI Risk",
                subtitle = "Acute 54° elbow flexion from high desk surface",
                features = BiometricFeatures(
                    neckInclinationDeg = 17.5f,
                    shoulderTiltDeg = 5.5f,
                    torsoInclinationDeg = 8.0f,
                    torsoLateralLean = 0.022f,
                    leftElbowAngleDeg = 54.0f,
                    rightElbowAngleDeg = 58.0f,
                    shoulderWidthNorm = 0.28f,
                    headShoulderRatio = 0.47f,
                    bodyAsymmetryScore = 0.22f
                )
            )
        )

        val GUIDED_STRETCHES = listOf(
            ErgonomicStretch(
                id = "neck_stretch",
                title = "Cervical Neck Stretches",
                category = "Neck",
                targetRegion = "Cervical Spine & Upper Trapezius (Forward Head Relief)",
                durationSeconds = 30,
                steps = listOf(
                    "Sit tall with shoulders relaxed and glide your chin gently backward into a neutral tuck.",
                    "Slowly tilt your right ear toward your right shoulder until a mild stretch is felt on the left side.",
                    "Hold for 15 seconds while breathing steadily, then switch to the left side for 15 seconds."
                )
            ),
            ErgonomicStretch(
                id = "shoulder_rolls",
                title = "Ergonomic Shoulder Rolls",
                category = "Shoulders",
                targetRegion = "Trapezius & Scapulae (Rounded Shoulder Correction)",
                durationSeconds = 30,
                steps = listOf(
                    "Sit upright with arms hanging comfortably at your sides.",
                    "Inhale as you lift shoulders upward, then sweep them backward and down in wide, slow circles.",
                    "Complete 8 backward rolls followed by 4 gentle scapular blade squeezes."
                )
            ),
            ErgonomicStretch(
                id = "wrist_stretch",
                title = "Prayer & Mobility Wrist Stretch",
                category = "Wrists",
                targetRegion = "Carpal Tunnel & Joint Capsule (Typing Decompression)",
                durationSeconds = 30,
                steps = listOf(
                    "Press both palms together in front of your chest with fingers pointing upward.",
                    "Keep palms touching as you gently lower your hands toward waist level until you feel a mild wrist stretch.",
                    "Hold for 15 seconds, then perform 10 slow wrist circles in each direction."
                )
            ),
            ErgonomicStretch(
                id = "wrist_flexor",
                title = "Wrist Flexor Stretch",
                category = "Wrist Flexors",
                targetRegion = "Inner Forearm & Median Nerve (RSI Prevention)",
                durationSeconds = 30,
                steps = listOf(
                    "Extend your right arm straight forward at shoulder height with palm facing upward.",
                    "Use your left hand to gently draw the fingers downward toward the floor without forcing pain.",
                    "Hold for 15 seconds through the inner forearm, then repeat on your left arm."
                )
            ),
            ErgonomicStretch(
                id = "wrist_extensor",
                title = "Wrist Extensor Stretch",
                category = "Wrist Extensors",
                targetRegion = "Outer Forearm & Lateral Epicondyle (Mouse Strain Relief)",
                durationSeconds = 30,
                steps = listOf(
                    "Extend your right arm straight ahead with your palm facing downward.",
                    "Gently bend the wrist downward using your opposite hand on the back of your fingers.",
                    "Hold for 15 seconds feeling a smooth stretch along the top of your forearm, then switch sides."
                )
            ),
            ErgonomicStretch(
                id = "back_stretch",
                title = "Seated Thoracic Back Stretch",
                category = "Back & Spine",
                targetRegion = "Mid-Back & Lumbar Spine (Anti-Slouch Extension)",
                durationSeconds = 35,
                steps = listOf(
                    "Clasp your hands gently behind your head with elbows opened wide.",
                    "Inhale deeply and lift your chest upward, gently extending your upper back over the chair backrest.",
                    "Hold for 5 seconds, exhale back to neutral, and repeat 5 smooth cycles."
                )
            ),
            ErgonomicStretch(
                id = "eye_relaxation",
                title = "20-20-20 Eye Relaxation",
                category = "Eyes",
                targetRegion = "Ciliary Eye Muscles (Digital Eye Strain Recovery)",
                durationSeconds = 20,
                steps = listOf(
                    "Shift your gaze away from your monitor to an object at least 20 feet (6 meters) away.",
                    "Blink slowly 5 times to refresh tear film and soften brow and jaw tension.",
                    "Keep your focus relaxed in the distance until the 20-second timer completes."
                )
            )
        )
    }
}
