package com.example.data

import com.example.data.local.ExerciseCompletionDao
import com.example.data.local.ExerciseCompletionEntity
import com.example.data.local.PostureSessionDao
import com.example.data.local.PostureSessionEntity
import com.example.data.local.RsiScreeningDao
import com.example.data.local.RsiScreeningEntity
import com.example.data.local.UserDao
import com.example.data.local.UserEntity
import com.example.data.remote.AnalyzeRequestDto
import com.example.data.remote.PostureApiService
import com.example.domain.AuthSecurity
import com.example.domain.PostureBiomechanicalEngine
import com.example.model.BiometricFeatures
import com.example.model.PostureStateData
import com.example.model.RsiRiskAssessment
import com.example.model.RsiScreeningResult
import com.example.model.UserProfile
import kotlinx.coroutines.flow.Flow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PostureRepository(
    private val sessionDao: PostureSessionDao?,
    private val engine: PostureBiomechanicalEngine = PostureBiomechanicalEngine(),
    private val userDao: UserDao? = null,
    private val exerciseDao: ExerciseCompletionDao? = null,
    private val rsiScreeningDao: RsiScreeningDao? = null
) {
    private var apiUrl: String = "http://10.0.2.2:8000/"
    private var apiService: PostureApiService = PostureApiService.create(apiUrl)
    var isBackendOnline: Boolean = false
        private set
    var lastBackendError: String? = null
        private set

    fun observeSessionsForUser(email: String): Flow<List<PostureSessionEntity>>? =
        sessionDao?.observeSessionsForUser(email)

    fun observeExercisesForUser(email: String): Flow<List<ExerciseCompletionEntity>>? =
        exerciseDao?.observeForUser(email)

    fun observeRsiScreeningsForUser(email: String): Flow<List<RsiScreeningEntity>>? =
        rsiScreeningDao?.observeForUser(email)

    // --- Authentication & Profile (Salted PBKDF2-HMAC-SHA256 in Room SQLite) ---

    suspend fun registerUser(fullName: String, email: String, password: String): Result<UserProfile> {
        val dao = userDao ?: return Result.failure(IllegalStateException("Local database unavailable"))
        val cleanEmail = email.trim().lowercase(Locale.US)
        val existing = dao.findByEmail(cleanEmail)
        if (existing != null) {
            return Result.failure(IllegalArgumentException("An account with this email already exists."))
        }
        val salt = AuthSecurity.generateSalt()
        val hash = AuthSecurity.hashPassword(password, salt)
        val joined = SimpleDateFormat("MMM dd, yyyy", Locale.US).format(Date())
        val entity = UserEntity(
            fullName = fullName.trim(),
            email = cleanEmail,
            passwordHash = hash,
            salt = salt,
            joinedDate = joined
        )
        val id = dao.insertUser(entity)
        return Result.success(entity.copy(id = id).toProfile())
    }

    suspend fun loginUser(email: String, password: String): Result<UserProfile> {
        val dao = userDao ?: return Result.failure(IllegalStateException("Local database unavailable"))
        val cleanEmail = email.trim().lowercase(Locale.US)
        val user = dao.findByEmail(cleanEmail)
            ?: return Result.failure(IllegalArgumentException("No account found for $cleanEmail."))
        val valid = AuthSecurity.verifyPassword(password, user.salt, user.passwordHash)
        if (!valid) {
            return Result.failure(IllegalArgumentException("Incorrect password. Please try again."))
        }
        return Result.success(user.toProfile())
    }

    suspend fun resetPassword(email: String, newPassword: String): Result<Unit> {
        val dao = userDao ?: return Result.failure(IllegalStateException("Local database unavailable"))
        val cleanEmail = email.trim().lowercase(Locale.US)
        dao.findByEmail(cleanEmail)
            ?: return Result.failure(IllegalArgumentException("No account registered with $cleanEmail."))
        val newSalt = AuthSecurity.generateSalt()
        val newHash = AuthSecurity.hashPassword(newPassword, newSalt)
        dao.updatePassword(cleanEmail, newHash, newSalt)
        return Result.success(Unit)
    }

    suspend fun getUserByEmail(email: String): UserProfile? {
        return userDao?.findByEmail(email.trim().lowercase(Locale.US))?.toProfile()
    }

    suspend fun updateUserProfile(profile: UserProfile): Result<UserProfile> {
        val dao = userDao ?: return Result.failure(IllegalStateException("Local database unavailable"))
        dao.updateProfile(
            email = profile.email,
            fullName = profile.fullName.trim(),
            roleTitle = profile.roleTitle.trim().ifBlank { "Knowledge Worker" },
            dailyGoalMinutes = profile.dailyGoalMinutes.coerceIn(30, 720),
            workHoursPerDay = profile.workHoursPerDay.coerceIn(1, 16)
        )
        return Result.success(profile)
    }

    // --- Backend Sync & Biomechanical Inference ---

    fun updateBackendUrl(newUrl: String): String {
        val normalized = PostureApiService.normalizeBaseUrl(newUrl)
        if (normalized != apiUrl) {
            runCatching {
                val created = PostureApiService.create(normalized)
                apiUrl = normalized
                apiService = created
                lastBackendError = null
            }.onFailure { err ->
                lastBackendError = err.message ?: "Invalid backend URL"
            }
        }
        return apiUrl
    }

    fun setSensitivity(level: Int) {
        engine.sensitivityLevel = level
    }

    fun resetSmoothing() {
        engine.resetSmoothing()
    }

    suspend fun pingBackend(): Boolean {
        return runCatching {
            val health = apiService.checkHealth()
            isBackendOnline = health.status == "healthy"
            lastBackendError = if (isBackendOnline) null else "Unexpected status: ${health.status}"
            isBackendOnline
        }.getOrElse { err ->
            isBackendOnline = false
            lastBackendError = err.message ?: err::class.java.simpleName
            false
        }
    }

    suspend fun evaluateFeatures(
        features: BiometricFeatures,
        sessionDurationSeconds: Long,
        tryRemoteBackend: Boolean = false
    ): PostureStateData {
        val localResult = engine.evaluate(
            features = features,
            sessionDurationSeconds = sessionDurationSeconds,
            backendConnected = isBackendOnline
        )
        if (!tryRemoteBackend) return localResult

        return runCatching {
            val dto = AnalyzeRequestDto(
                neck_inclination_deg = features.neckInclinationDeg,
                shoulder_tilt_deg = features.shoulderTiltDeg,
                torso_inclination_deg = features.torsoInclinationDeg,
                torso_lateral_lean = features.torsoLateralLean,
                left_elbow_angle_deg = features.leftElbowAngleDeg,
                right_elbow_angle_deg = features.rightElbowAngleDeg,
                shoulder_width_norm = features.shoulderWidthNorm,
                head_shoulder_ratio = features.headShoulderRatio,
                body_asymmetry_score = features.bodyAsymmetryScore
            )
            val remote = apiService.analyzePosture(dto)
            isBackendOnline = true
            lastBackendError = null
            val remoteRsi = remote.rsi_assessment?.let {
                RsiRiskAssessment(
                    rsiScore = it.rsi_score,
                    riskLevel = it.risk_level,
                    cervicalStrainPct = it.cervical_strain_pct,
                    shoulderStrainPct = it.shoulder_strain_pct,
                    thoracicStrainPct = it.thoracic_strain_pct,
                    wristElbowStrainPct = it.wrist_elbow_strain_pct,
                    recommendedBreakSeconds = it.recommended_break_seconds,
                    correctiveActions = it.corrective_actions
                )
            } ?: localResult.rsiAssessment

            localResult.copy(
                overallState = remote.smoothed_class,
                rawState = remote.raw_class,
                primaryCategory = remote.primary_category,
                confidence = remote.confidence,
                explanations = remote.explanations.ifEmpty { localResult.explanations },
                rsiAssessment = remoteRsi,
                backendConnected = true
            )
        }.getOrElse { err ->
            isBackendOnline = false
            lastBackendError = err.message ?: err::class.java.simpleName
            localResult.copy(backendConnected = false)
        }
    }

    suspend fun fetchLatestFromBackend(sessionDurationSeconds: Long): PostureStateData? {
        return runCatching {
            val remote = apiService.getLatestPosture()
            isBackendOnline = true
            lastBackendError = null
            val dto = remote.features
            val remoteFeatures = BiometricFeatures(
                neckInclinationDeg = dto?.neck_inclination_deg ?: 8.0f,
                shoulderTiltDeg = dto?.shoulder_tilt_deg ?: 1.5f,
                torsoInclinationDeg = dto?.torso_inclination_deg ?: 4.0f,
                torsoLateralLean = dto?.torso_lateral_lean ?: 0.01f,
                leftElbowAngleDeg = dto?.left_elbow_angle_deg ?: 92.0f,
                rightElbowAngleDeg = dto?.right_elbow_angle_deg ?: 92.0f,
                shoulderWidthNorm = dto?.shoulder_width_norm ?: 0.29f,
                headShoulderRatio = dto?.head_shoulder_ratio ?: 0.56f,
                bodyAsymmetryScore = dto?.body_asymmetry_score ?: 0.04f
            )
            val evaluated = engine.evaluate(remoteFeatures, sessionDurationSeconds, backendConnected = true)
            val remoteRsi = remote.rsi_assessment?.let {
                RsiRiskAssessment(
                    rsiScore = it.rsi_score,
                    riskLevel = it.risk_level,
                    cervicalStrainPct = it.cervical_strain_pct,
                    shoulderStrainPct = it.shoulder_strain_pct,
                    thoracicStrainPct = it.thoracic_strain_pct,
                    wristElbowStrainPct = it.wrist_elbow_strain_pct,
                    recommendedBreakSeconds = it.recommended_break_seconds,
                    correctiveActions = it.corrective_actions
                )
            } ?: evaluated.rsiAssessment

            evaluated.copy(
                overallState = remote.smoothed_class,
                rawState = remote.raw_class,
                primaryCategory = remote.primary_category,
                confidence = remote.confidence,
                explanations = remote.explanations.ifEmpty { evaluated.explanations },
                features = remoteFeatures,
                rsiAssessment = remoteRsi,
                backendConnected = true
            )
        }.getOrElse { err ->
            isBackendOnline = false
            lastBackendError = err.message ?: err::class.java.simpleName
            null
        }
    }

    // --- Real User Telemetry Persistence ---

    suspend fun saveSession(session: PostureSessionEntity) {
        sessionDao?.insertSession(session)
    }

    suspend fun clearAllUserData(email: String) {
        sessionDao?.clearSessionsForUser(email)
        exerciseDao?.clearForUser(email)
        rsiScreeningDao?.clearForUser(email)
    }

    suspend fun saveExerciseCompletion(entity: ExerciseCompletionEntity) {
        exerciseDao?.insert(entity)
    }

    suspend fun saveRsiScreening(email: String, result: RsiScreeningResult) {
        rsiScreeningDao?.insert(
            RsiScreeningEntity(
                userEmail = email,
                riskScore = result.score,
                riskCategory = result.category,
                factorsSummary = result.contributingFactors.joinToString(" | "),
                recommendationsSummary = result.recommendations.joinToString(" | "),
                timestampLabel = result.timestampLabel
            )
        )
    }

    private fun UserEntity.toProfile(): UserProfile = UserProfile(
        id = id,
        fullName = fullName,
        email = email,
        roleTitle = roleTitle,
        dailyGoalMinutes = dailyGoalMinutes,
        workHoursPerDay = workHoursPerDay,
        joinedDate = joinedDate
    )
}
