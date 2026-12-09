package com.example

import com.example.domain.AuthSecurity
import com.example.domain.PostureBiomechanicalEngine
import com.example.domain.RsiScreeningEngine
import com.example.model.BiometricFeatures
import com.example.model.RsiScreeningInput
import com.example.notifications.PostureAlertNotifier
import org.junit.Assert.*
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun `upright posture evaluates to GOOD and LOW RSI risk`() {
        val engine = PostureBiomechanicalEngine(windowSize = 5)
        val upright = PostureBiomechanicalEngine.PRESETS.first { it.id == "good_upright" }.features
        val res = engine.evaluate(upright, sessionDurationSeconds = 120L)

        assertEquals("GOOD", res.overallState)
        assertEquals("GOOD_POSTURE", res.primaryCategory)
        assertEquals("LOW", res.rsiAssessment.riskLevel)
        assertTrue(res.rsiAssessment.rsiScore < 25f)
        assertFalse(PostureAlertNotifier.isPoorOrHighRsi(res))
    }

    @Test
    fun `forward head and slouch evaluate to POOR and HIGH RSI risk`() {
        val engine = PostureBiomechanicalEngine(windowSize = 3)
        val poorFeatures = BiometricFeatures(
            neckInclinationDeg = 32f,
            shoulderTiltDeg = 11f,
            torsoInclinationDeg = 25f,
            torsoLateralLean = 0.06f,
            leftElbowAngleDeg = 55f,
            rightElbowAngleDeg = 58f,
            shoulderWidthNorm = 0.27f,
            headShoulderRatio = 0.30f,
            bodyAsymmetryScore = 0.48f
        )

        var lastState = engine.evaluate(poorFeatures, sessionDurationSeconds = 60L)
        repeat(3) {
            lastState = engine.evaluate(poorFeatures, sessionDurationSeconds = 65L)
        }

        assertEquals("POOR", lastState.overallState)
        assertEquals("FORWARD_HEAD", lastState.primaryCategory)
        assertTrue(lastState.rsiAssessment.rsiScore >= 50f)
        assertTrue(lastState.rsiAssessment.riskLevel in listOf("HIGH", "CRITICAL"))
        assertTrue(PostureAlertNotifier.isPoorOrHighRsi(lastState))
    }

    @Test
    fun `PBKDF2 password hashing verifies matching password and rejects wrong password`() {
        val salt = AuthSecurity.generateSalt()
        val hash = AuthSecurity.hashPassword("SecurePass123", salt)
        assertTrue(AuthSecurity.verifyPassword("SecurePass123", salt, hash))
        assertFalse(AuthSecurity.verifyPassword("WrongPass123", salt, hash))
        assertNull(AuthSecurity.validateEmail("alex@postureguard.ai"))
        assertNotNull(AuthSecurity.validateEmail("not-an-email"))
        assertNull(AuthSecurity.validatePassword("ValidPass9"))
        assertNotNull(AuthSecurity.validatePassword("short"))
    }

    @Test
    fun `RSI screening engine classifies low and high risk transparently`() {
        val lowInput = RsiScreeningInput(
            repetitiveActivityHours = 1.5f,
            keyboardMouseHours = 2.0f,
            breakFrequencyMinutes = 20,
            wristPosition = "Neutral",
            neckShoulderDiscomfort = 1,
            dailyWorkDurationHours = 6.0f
        )
        val lowRes = RsiScreeningEngine.evaluate(lowInput)
        assertEquals("LOW", lowRes.category)
        assertTrue(lowRes.score < 35)

        val highInput = RsiScreeningInput(
            repetitiveActivityHours = 7.0f,
            keyboardMouseHours = 8.5f,
            breakFrequencyMinutes = 100,
            wristPosition = "Deviated Sideways",
            neckShoulderDiscomfort = 5,
            dailyWorkDurationHours = 11.0f
        )
        val highRes = RsiScreeningEngine.evaluate(highInput)
        assertEquals("HIGH", highRes.category)
        assertTrue(highRes.score >= 65)
        assertTrue(highRes.contributingFactors.size >= 4)
    }

    @Test
    fun `exercise library includes all 7 required stretch categories`() {
        assertEquals(7, PostureBiomechanicalEngine.GUIDED_STRETCHES.size)
        val ids = PostureBiomechanicalEngine.GUIDED_STRETCHES.map { it.id }.toSet()
        assertTrue(
            ids.containsAll(
                listOf(
                    "neck_stretch",
                    "shoulder_rolls",
                    "wrist_stretch",
                    "wrist_flexor",
                    "wrist_extensor",
                    "back_stretch",
                    "eye_relaxation"
                )
            )
        )
    }
}
