package com.example.domain

import com.example.model.RsiScreeningInput
import com.example.model.RsiScreeningResult
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Transparent, deterministic ergonomic RSI Risk Screening Engine.
 * Evaluates 6 workstation risk inputs and produces itemized contributing factors
 * and preventive recommendations. Screening tool only — not a medical diagnosis.
 */
object RsiScreeningEngine {

    const val MEDICAL_DISCLAIMER =
        "Screening Notice: This ergonomic assessment estimates repetitive strain risk from self-reported workstation habits. It is a preventive screening tool and NOT a medical diagnosis. Consult a qualified clinician for persistent pain, numbness, or tingling."

    fun evaluate(input: RsiScreeningInput): RsiScreeningResult {
        var score = 0
        val factors = mutableListOf<String>()
        val recommendations = mutableListOf<String>()

        // 1. Repetitive activity duration (0..20 pts)
        when {
            input.repetitiveActivityHours >= 6f -> {
                score += 20
                factors.add("High continuous repetitive hand/arm activity (${format1(input.repetitiveActivityHours)} hrs/day)")
                recommendations.add("Split continuous repetitive tasks into 45-minute blocks with alternating light movement.")
            }
            input.repetitiveActivityHours >= 3.5f -> {
                score += 11
                factors.add("Moderate daily repetitive activity (${format1(input.repetitiveActivityHours)} hrs/day)")
                recommendations.add("Alternate mouse/keyboard tasks with voice dictation or brief mobility resets.")
            }
            else -> score += 3
        }

        // 2. Keyboard & mouse usage (0..18 pts)
        when {
            input.keyboardMouseHours >= 7f -> {
                score += 18
                factors.add("Heavy keyboard & mouse exposure (${format1(input.keyboardMouseHours)} hrs/day)")
                recommendations.add("Use a light-touch keyboard and neutral vertical/sculpted mouse close to shoulder line.")
            }
            input.keyboardMouseHours >= 4f -> {
                score += 10
                factors.add("Sustained daily keyboard & mouse use (${format1(input.keyboardMouseHours)} hrs/day)")
            }
            else -> score += 3
        }

        // 3. Break frequency (0..18 pts)
        when {
            input.breakFrequencyMinutes >= 90 -> {
                score += 18
                factors.add("Infrequent micro-breaks (every ${input.breakFrequencyMinutes} mins)")
                recommendations.add("Enable 20–30 minute break reminders and follow the 20-20-20 recovery cadence.")
            }
            input.breakFrequencyMinutes >= 45 -> {
                score += 10
                factors.add("Sub-optimal break intervals (every ${input.breakFrequencyMinutes} mins)")
                recommendations.add("Shorten break intervals to every 30 minutes for wrist and eye decompression.")
            }
            else -> score += 2
        }

        // 4. Wrist position (0..16 pts)
        when (input.wristPosition) {
            "Bent Upward", "Bent Downward" -> {
                score += 15
                factors.add("Non-neutral wrist flexion/extension (${input.wristPosition}) increases carpal tunnel pressure")
                recommendations.add("Flatten keyboard legs and adjust chair height so forearms stay parallel to the floor with neutral wrists.")
            }
            "Deviated Sideways" -> {
                score += 16
                factors.add("Ulnar/radial wrist deviation detected during typing")
                recommendations.add("Center the alphanumeric keyboard block in front of your torso and perform Wrist Flexor/Extensor stretches.")
            }
            else -> score += 2
        }

        // 5. Neck & shoulder discomfort 1..5 (0..18 pts)
        when {
            input.neckShoulderDiscomfort >= 4 -> {
                score += 18
                factors.add("Elevated neck/shoulder discomfort rating (${input.neckShoulderDiscomfort}/5)")
                recommendations.add("Perform Cervical Chin Tucks and Shoulder Rolls twice daily, and elevate your screen top to eye level.")
            }
            input.neckShoulderDiscomfort == 3 -> {
                score += 11
                factors.add("Moderate neck/shoulder tension reported (${input.neckShoulderDiscomfort}/5)")
                recommendations.add("Schedule gentle neck stretches and verify monitor distance is roughly an arm's length.")
            }
            input.neckShoulderDiscomfort == 2 -> score += 5
            else -> score += 0
        }

        // 6. Total daily work duration (0..10 pts)
        when {
            input.dailyWorkDurationHours >= 10f -> {
                score += 10
                factors.add("Extended daily workstation duration (${format1(input.dailyWorkDurationHours)} hrs/day)")
                recommendations.add("Incorporate a 5-minute standing or walking decompression break every 90 minutes.")
            }
            input.dailyWorkDurationHours >= 8f -> score += 5
            else -> score += 2
        }

        val clampedScore = score.coerceIn(0, 100)
        val category = when {
            clampedScore >= 65 -> "HIGH"
            clampedScore >= 35 -> "MODERATE"
            else -> "LOW"
        }

        if (factors.isEmpty()) {
            factors.add("Current workstation habits fall within low-strain ergonomic parameters.")
        }
        if (recommendations.isEmpty()) {
            recommendations.add("Keep maintaining neutral wrist alignment and regular 20-20-20 micro-breaks.")
        }

        val timestamp = SimpleDateFormat("MMM dd, hh:mm a", Locale.US).format(Date())
        return RsiScreeningResult(
            score = clampedScore,
            category = category,
            contributingFactors = factors,
            recommendations = recommendations,
            timestampLabel = timestamp
        )
    }

    private fun format1(v: Float): String = ((v * 10).toInt() / 10.0).toString()
}
