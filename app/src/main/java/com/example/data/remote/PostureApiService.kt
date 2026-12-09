package com.example.data.remote

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import java.util.concurrent.TimeUnit

data class AnalyzeRequestDto(
    val session_id: String = "android_client",
    val neck_inclination_deg: Float,
    val shoulder_tilt_deg: Float,
    val torso_inclination_deg: Float,
    val torso_lateral_lean: Float,
    val left_elbow_angle_deg: Float,
    val right_elbow_angle_deg: Float,
    val shoulder_width_norm: Float,
    val head_shoulder_ratio: Float,
    val body_asymmetry_score: Float
)

data class RsiAssessmentDto(
    val rsi_score: Float = 0f,
    val risk_level: String = "LOW",
    val cervical_strain_pct: Float = 0f,
    val shoulder_strain_pct: Float = 0f,
    val thoracic_strain_pct: Float = 0f,
    val wrist_elbow_strain_pct: Float = 0f,
    val recommended_break_seconds: Int = 20,
    val corrective_actions: List<String> = emptyList()
)

data class FeaturesDto(
    val neck_inclination_deg: Float = 8.0f,
    val shoulder_tilt_deg: Float = 1.5f,
    val torso_inclination_deg: Float = 4.0f,
    val torso_lateral_lean: Float = 0.01f,
    val left_elbow_angle_deg: Float = 92.0f,
    val right_elbow_angle_deg: Float = 92.0f,
    val shoulder_width_norm: Float = 0.29f,
    val head_shoulder_ratio: Float = 0.56f,
    val body_asymmetry_score: Float = 0.04f,
    val is_valid: Boolean = true
)

data class AnalyzeResponseDto(
    val timestamp: Double = 0.0,
    val session_id: String = "default_session",
    val raw_class: String = "GOOD",
    val smoothed_class: String = "GOOD",
    val confidence: Float = 0.9f,
    val probabilities: Map<String, Float> = emptyMap(),
    val is_uncertain: Boolean = false,
    val primary_category: String = "GOOD_POSTURE",
    val explanations: List<String> = emptyList(),
    val joint_statuses: Map<String, String> = emptyMap(),
    val features: FeaturesDto? = null,
    val rsi_assessment: RsiAssessmentDto? = null
)

data class HealthResponseDto(
    val status: String = "healthy",
    val model_loaded: Boolean = true,
    val version: String = "1.2.0"
)

interface PostureApiService {
    @GET("api/v1/health")
    suspend fun checkHealth(): HealthResponseDto

    @GET("api/v1/latest")
    suspend fun getLatestPosture(): AnalyzeResponseDto

    @POST("api/v1/analyze")
    suspend fun analyzePosture(@Body payload: AnalyzeRequestDto): AnalyzeResponseDto

    companion object {
        fun normalizeBaseUrl(rawUrl: String): String {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return "http://10.0.2.2:8000/"
            val withScheme = if (trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true)
            ) {
                trimmed
            } else {
                "http://$trimmed"
            }
            return if (withScheme.endsWith("/")) withScheme else "$withScheme/"
        }

        fun create(baseUrl: String = "http://10.0.2.2:8000/"): PostureApiService {
            val normalizedUrl = normalizeBaseUrl(baseUrl)
            val moshi = Moshi.Builder()
                .add(KotlinJsonAdapterFactory())
                .build()
            val okHttp = OkHttpClient.Builder()
                .connectTimeout(2, TimeUnit.SECONDS)
                .readTimeout(2, TimeUnit.SECONDS)
                .build()
            return Retrofit.Builder()
                .baseUrl(normalizedUrl)
                .client(okHttp)
                .addConverterFactory(MoshiConverterFactory.create(moshi))
                .build()
                .create(PostureApiService::class.java)
        }
    }
}
