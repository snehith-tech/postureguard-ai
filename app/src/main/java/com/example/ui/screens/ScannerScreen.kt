package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.domain.PostureBiomechanicalEngine
import com.example.model.BiometricFeatures
import com.example.model.PosturePreset
import com.example.model.PostureStateData
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.LiquidGlassIconBadge
import com.example.ui.components.LiquidGlassPrimaryButton
import com.example.ui.components.RiskPillBadge
import com.example.ui.theme.*
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun ScannerScreen(
    state: PostureStateData,
    features: BiometricFeatures,
    isMonitoring: Boolean,
    selectedPresetId: String,
    onToggleMonitoring: () -> Unit,
    onRestartMonitoring: () -> Unit,
    onSelectPreset: (PosturePreset) -> Unit,
    onUpdateFeatures: (BiometricFeatures) -> Unit,
    onResetSmoothing: () -> Unit
) {
    val context = LocalContext.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var cameraEnabled by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (granted) cameraEnabled = true
    }

    val scrollState = rememberScrollState()
    val stateColor = when (state.overallState) {
        "GOOD" -> PostureGoodGreen
        "WARNING" -> PostureWarningAmber
        "POOR" -> PosturePoorRed
        else -> PrimaryPurple
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(16.dp)
            .testTag("scanner_screen"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Transparent Mode Indicator (Real MediaPipe Backend Sync vs On-Device Demo/Calibration)
        LiquidGlassCard(
            cornerRadius = 20.dp,
            highlightColor = if (state.backendConnected) PostureGoodGreen else PostureWarningAmber,
            contentPadding = PaddingValues(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                LiquidGlassIconBadge(
                    icon = if (state.backendConnected) Icons.Default.CloudDone else Icons.Default.Science,
                    contentDescription = null,
                    tint = if (state.backendConnected) PostureGoodGreen else PostureWarningAmber,
                    size = 40.dp,
                    iconSize = 20.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (state.backendConnected) {
                            "Real MediaPipe Pose Sync Active"
                        } else {
                            "Interactive Demo & Camera Preview Mode"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (state.backendConnected) {
                            "Receiving live 33-point body angles from your FastAPI + MediaPipe webcam server."
                        } else {
                            "Phone CameraX previews your framing; connect FastAPI + MediaPipe in Settings for live webcam pose inference, or calibrate angles below."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Visual Poor Posture Alert Banner
        if (state.overallState == "POOR") {
            LiquidGlassCard(
                cornerRadius = 18.dp,
                highlightColor = PosturePoorRed,
                contentPadding = PaddingValues(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = PosturePoorRed)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "POOR POSTURE ALERT — ${state.primaryCategory.replace('_', ' ')}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = PosturePoorRed
                        )
                        Text(
                            text = state.explanations.firstOrNull() ?: "Correct neck and shoulder alignment immediately.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // Live CameraX + 33-Joint Skeleton Overlay Viewport
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .height(315.dp)
                .testTag("skeleton_hud_card"),
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(containerColor = DarkCanvasDeep)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (hasCameraPermission && cameraEnabled) {
                    CameraPreviewLayer(modifier = Modifier.fillMaxSize())
                }

                BiomechanicalSkeletonCanvas(
                    features = features,
                    state = state,
                    modifier = Modifier.fillMaxSize()
                )

                // Top HUD Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xCC1E1B4B))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(stateColor)
                        )
                        Text(
                            text = "${state.overallState} (${(state.confidence * 100).toInt()}%)",
                            color = stateColor,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        IconButton(
                            onClick = onResetSmoothing,
                            modifier = Modifier
                                .size(38.dp)
                                .testTag("reset_smoothing_button")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = "Reset smoothing", tint = PureWhite)
                        }
                        FilledTonalIconButton(
                            onClick = {
                                if (hasCameraPermission) {
                                    cameraEnabled = !cameraEnabled
                                } else {
                                    permissionLauncher.launch(Manifest.permission.CAMERA)
                                }
                            },
                            modifier = Modifier
                                .size(38.dp)
                                .testTag("camera_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (cameraEnabled) Icons.Default.VideocamOff else Icons.Default.CameraAlt,
                                contentDescription = "Toggle CameraX preview"
                            )
                        }
                    }
                }

                // Bottom Joint Angles HUD
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color(0xD91E1B4B))
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = "Neck ${formatAngle(features.neckInclinationDeg)}°  •  Tilt ${formatAngle(features.shoulderTiltDeg)}°  •  Torso ${formatAngle(features.torsoInclinationDeg)}°  •  Elbow ${formatAngle(features.leftElbowAngleDeg)}°",
                        color = AccentViolet,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = state.explanations.firstOrNull() ?: "",
                        color = PureWhite.copy(alpha = 0.9f),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1
                    )
                }
            }
        }

        // Stop / Start / Restart Controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LiquidGlassPrimaryButton(
                text = if (isMonitoring) "Stop Monitoring" else "Start Monitoring",
                icon = if (isMonitoring) Icons.Default.Stop else Icons.Default.PlayArrow,
                onClick = onToggleMonitoring,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(
                onClick = onRestartMonitoring,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.heightIn(min = 50.dp)
            ) {
                Icon(Icons.Default.RestartAlt, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Restart")
            }
        }

        // Posture Presets
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Ergonomic Calibration Presets",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            RiskPillBadge(label = state.primaryCategory.replace('_', ' '), color = stateColor)
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PostureBiomechanicalEngine.PRESETS.forEach { preset ->
                FilterChip(
                    selected = selectedPresetId == preset.id,
                    onClick = { onSelectPreset(preset) },
                    label = { Text(preset.title) },
                    modifier = Modifier.testTag("preset_${preset.id}")
                )
            }
        }

        // Biomechanical Angle Sliders
        LiquidGlassCard(cornerRadius = 24.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LiquidGlassIconBadge(icon = Icons.Default.Tune, contentDescription = null, size = 38.dp, iconSize = 19.dp)
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Biomechanical Angle Calibration",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            AngleSliderControl(
                label = "Neck Inclination (Forward Head)",
                value = features.neckInclinationDeg,
                range = 0f..45f,
                hint = "Moderate ≥ 15° | High Risk ≥ 25°"
            ) { onUpdateFeatures(features.copy(neckInclinationDeg = it)) }

            AngleSliderControl(
                label = "Shoulder Alignment Tilt",
                value = features.shoulderTiltDeg,
                range = 0f..20f,
                hint = "Moderate ≥ 5° | High Risk ≥ 10°"
            ) {
                onUpdateFeatures(
                    features.copy(
                        shoulderTiltDeg = it,
                        bodyAsymmetryScore = (it / 22f).coerceIn(0f, 1f)
                    )
                )
            }

            AngleSliderControl(
                label = "Torso Spinal Slouch",
                value = features.torsoInclinationDeg,
                range = 0f..35f,
                hint = "Moderate ≥ 12° | High Risk ≥ 22°"
            ) {
                val ratio = (0.60f - (it / 100f)).coerceIn(0.25f, 0.65f)
                onUpdateFeatures(features.copy(torsoInclinationDeg = it, headShoulderRatio = ratio))
            }

            AngleSliderControl(
                label = "Elbow Flexion Angle (RSI)",
                value = features.leftElbowAngleDeg,
                range = 45f..150f,
                hint = "Ideal Ergonomic Range: 70°–135°"
            ) {
                onUpdateFeatures(features.copy(leftElbowAngleDeg = it, rightElbowAngleDeg = it))
            }
        }
    }
}

@Composable
private fun AngleSliderControl(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    hint: String,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(
                text = "${formatAngle(value)}°",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = PrimaryPurple
            )
        }
        Text(text = hint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(value = value, onValueChange = onValueChange, valueRange = range)
    }
}

@Composable
private fun BiomechanicalSkeletonCanvas(
    features: BiometricFeatures,
    state: PostureStateData,
    modifier: Modifier = Modifier
) {
    val neckColor = statusToColor(state.neckStatus)
    val shoulderColor = statusToColor(state.shoulderStatus)
    val torsoColor = statusToColor(state.torsoStatus)
    val armColor = statusToColor(state.armStatus)

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f

        val hipMid = Offset(cx, h * 0.78f)
        val leftHip = Offset(cx - w * 0.10f, h * 0.78f)
        val rightHip = Offset(cx + w * 0.10f, h * 0.78f)

        val torsoRad = Math.toRadians(features.torsoInclinationDeg.toDouble()).toFloat()
        val spineLen = h * 0.34f
        val shoulderMid = Offset(
            x = hipMid.x + sin(torsoRad) * spineLen * 0.65f,
            y = hipMid.y - cos(torsoRad) * spineLen
        )

        val tiltRad = Math.toRadians(features.shoulderTiltDeg.toDouble()).toFloat()
        val halfShoulder = w * 0.16f
        val leftShoulder = Offset(
            x = shoulderMid.x - cos(tiltRad) * halfShoulder,
            y = shoulderMid.y - sin(tiltRad) * halfShoulder
        )
        val rightShoulder = Offset(
            x = shoulderMid.x + cos(tiltRad) * halfShoulder,
            y = shoulderMid.y + sin(tiltRad) * halfShoulder
        )

        val neckRad = Math.toRadians(features.neckInclinationDeg.toDouble()).toFloat()
        val neckLen = h * 0.18f
        val headCenter = Offset(
            x = shoulderMid.x + sin(neckRad) * neckLen,
            y = shoulderMid.y - cos(neckRad) * neckLen
        )

        val leftElbow = Offset(leftShoulder.x - w * 0.06f, leftShoulder.y + h * 0.18f)
        val rightElbow = Offset(rightShoulder.x + w * 0.06f, rightShoulder.y + h * 0.18f)

        val elbowFlexRad = Math.toRadians((features.leftElbowAngleDeg - 90f).toDouble()).toFloat()
        val forearmLen = w * 0.11f
        val leftWrist = Offset(leftElbow.x + cos(elbowFlexRad) * forearmLen, leftElbow.y + sin(elbowFlexRad) * forearmLen)
        val rightWrist = Offset(rightElbow.x - cos(elbowFlexRad) * forearmLen, rightElbow.y + sin(elbowFlexRad) * forearmLen)

        drawLine(AccentViolet.copy(alpha = 0.25f), Offset(hipMid.x, h * 0.14f), Offset(hipMid.x, h * 0.85f), strokeWidth = 3f)
        drawLine(torsoColor, leftHip, rightHip, strokeWidth = 7f, cap = StrokeCap.Round)
        drawLine(torsoColor, hipMid, shoulderMid, strokeWidth = 9f, cap = StrokeCap.Round)
        drawLine(shoulderColor, leftShoulder, rightShoulder, strokeWidth = 9f, cap = StrokeCap.Round)
        drawLine(neckColor, shoulderMid, headCenter, strokeWidth = 9f, cap = StrokeCap.Round)
        drawLine(armColor, leftShoulder, leftElbow, strokeWidth = 7f, cap = StrokeCap.Round)
        drawLine(armColor, leftElbow, leftWrist, strokeWidth = 7f, cap = StrokeCap.Round)
        drawLine(armColor, rightShoulder, rightElbow, strokeWidth = 7f, cap = StrokeCap.Round)
        drawLine(armColor, rightElbow, rightWrist, strokeWidth = 7f, cap = StrokeCap.Round)

        listOf(
            headCenter to neckColor,
            shoulderMid to shoulderColor,
            leftShoulder to shoulderColor,
            rightShoulder to shoulderColor,
            leftElbow to armColor,
            rightElbow to armColor,
            leftWrist to armColor,
            rightWrist to armColor,
            hipMid to torsoColor
        ).forEach { (pt, color) ->
            drawCircle(color = color.copy(alpha = 0.30f), radius = 18f, center = pt)
            drawCircle(color = DarkCanvasDeep, radius = 10f, center = pt)
            drawCircle(color = color, radius = 7.5f, center = pt)
        }
    }
}

@Composable
private fun CameraPreviewLayer(modifier: Modifier = Modifier) {
    val lifecycleOwner = LocalLifecycleOwner.current
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            val previewView = PreviewView(ctx)
            val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
            cameraProviderFuture.addListener({
                runCatching {
                    val cameraProvider = cameraProviderFuture.get()
                    val preview = Preview.Builder().build().also {
                        it.setSurfaceProvider(previewView.surfaceProvider)
                    }
                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_FRONT_CAMERA, preview)
                }
            }, ContextCompat.getMainExecutor(ctx))
            previewView
        }
    )
}

private fun statusToColor(status: String): Color = when (status) {
    "GOOD" -> PostureGoodGreen
    "WARNING" -> PostureWarningAmber
    "POOR" -> PosturePoorRed
    else -> AccentViolet
}

private fun formatAngle(v: Float): String = ((v * 10).toInt() / 10.0).toString()
