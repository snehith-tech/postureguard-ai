package com.example.wellness.ui.games

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.wellness.audio.AmbientSoundEngine
import com.example.wellness.audio.AmbientSoundscape
import com.example.wellness.model.WellnessGameType
import com.example.wellness.ui.WellnessGlassCard
import com.example.wellness.ui.WellnessPalette
import com.example.wellness.ui.WellnessPrimaryButton
import com.example.wellness.ui.WellnessTagPill
import kotlinx.coroutines.delay

private enum class NatureScene(
    val title: String,
    val subtitle: String,
    val soundscape: AmbientSoundscape,
    @param:DrawableRes val imageRes: Int?
) {
    MISTY_FOREST(
        title = "Misty Pine Forest",
        subtitle = "Soft morning mist & rustling evergreens",
        soundscape = AmbientSoundscape.FOREST_BREEZE,
        imageRes = R.drawable.img_nature_forest
    ),
    OCEAN_HORIZON(
        title = "Ocean Horizon",
        subtitle = "Calm turquoise tides along a quiet shore",
        soundscape = AmbientSoundscape.OCEAN_WAVES,
        imageRes = R.drawable.img_nature_ocean
    ),
    ALPINE_LAKE(
        title = "Twilight Lake",
        subtitle = "Mirror-still waters & alpine stillness",
        soundscape = AmbientSoundscape.ZEN_CHIMES,
        imageRes = R.drawable.img_nature_mountain
    ),
    BAMBOO_RAIN(
        title = "Rainlit Retreat",
        subtitle = "Gentle steady rainfall in pastel twilight",
        soundscape = AmbientSoundscape.MOUNTAIN_RAIN,
        imageRes = null
    )
}

@Composable
fun NatureEscapeGame(
    reducedMotion: Boolean,
    onBack: () -> Unit,
    onSessionCompleted: (durationSeconds: Int, summary: String) -> Unit
) {
    val soundEngine = remember { AmbientSoundEngine() }
    var selectedScene by remember { mutableStateOf(NatureScene.MISTY_FOREST) }
    var durationMinutes by remember { mutableIntStateOf(3) }
    var elapsedSeconds by remember { mutableIntStateOf(0) }
    var isRunning by remember { mutableStateOf(false) }
    var isMuted by remember { mutableStateOf(false) }
    var volume by remember { mutableFloatStateOf(0.55f) }
    var completed by remember { mutableStateOf(false) }

    val totalSeconds = durationMinutes * 60
    val remainingSeconds = (totalSeconds - elapsedSeconds).coerceAtLeast(0)
    val progress = (elapsedSeconds.toFloat() / totalSeconds.coerceAtLeast(1)).coerceIn(0f, 1f)

    // Ensure audio stops cleanly when leaving screen
    DisposableEffect(Unit) {
        onDispose {
            soundEngine.stop()
        }
    }

    // Sync ambient sound engine state
    LaunchedEffect(isRunning, isMuted, selectedScene, volume) {
        soundEngine.switchSoundscape(selectedScene.soundscape)
        soundEngine.setVolume(if (isMuted) 0f else volume)
        if (isRunning && !isMuted) {
            soundEngine.start(selectedScene.soundscape, volume)
        } else {
            soundEngine.stop()
        }
    }

    // Countdown timer
    LaunchedEffect(isRunning, durationMinutes) {
        if (!isRunning) return@LaunchedEffect
        while (isRunning && elapsedSeconds < totalSeconds) {
            delay(1000L)
            elapsedSeconds++
            if (elapsedSeconds >= totalSeconds) {
                isRunning = false
                completed = true
                soundEngine.stop()
                onSessionCompleted(
                    elapsedSeconds,
                    "${selectedScene.title} • ${selectedScene.soundscape.label}"
                )
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("game_nature_escape"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        soundEngine.stop()
                        onBack()
                    },
                    modifier = Modifier.testTag("game_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Wellness")
                }
                Column {
                    Text(
                        text = WellnessGameType.NATURE_ESCAPE.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Visual serenity & live ambient soundscapes",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            WellnessTagPill(
                label = "${remainingSeconds / 60}:${(remainingSeconds % 60).toString().padStart(2, '0')}",
                color = WellnessPalette.SoftMint
            )
        }

        // Scene Viewport Card
        val sceneShape = RoundedCornerShape(28.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(250.dp)
                .clip(sceneShape)
                .testTag("nature_scene_viewport")
        ) {
            val resId = selectedScene.imageRes
            if (resId != null) {
                Image(
                    painter = painterResource(id = resId),
                    contentDescription = selectedScene.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                ProceduralRainCanvas(reducedMotion = reducedMotion)
            }

            // Soft bottom scrim for crisp readability
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.08f),
                                Color.Transparent,
                                Color(0xCC0A1E26)
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(18.dp)
            ) {
                Text(
                    text = selectedScene.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White
                )
                Text(
                    text = "${selectedScene.subtitle} • ${selectedScene.soundscape.label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.86f)
                )
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = Color(0xFF6EE7B7),
                    trackColor = Color.White.copy(alpha = 0.25f)
                )
            }
        }

        // Scene Picker
        WellnessGlassCard(accentColor = WellnessPalette.SoftMint) {
            Text("Choose Sanctuary", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                NatureScene.entries.take(2).forEach { scene ->
                    FilterChip(
                        selected = selectedScene == scene,
                        onClick = { selectedScene = scene },
                        label = { Text(scene.title, style = MaterialTheme.typography.labelSmall, maxLines = 1) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("nature_scene_${scene.name.lowercase()}")
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                NatureScene.entries.drop(2).forEach { scene ->
                    FilterChip(
                        selected = selectedScene == scene,
                        onClick = { selectedScene = scene },
                        label = { Text(scene.title, style = MaterialTheme.typography.labelSmall, maxLines = 1) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("nature_scene_${scene.name.lowercase()}")
                    )
                }
            }
        }

        // Sound & Timer Controls
        WellnessGlassCard(accentColor = WellnessPalette.SkyBlue) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Ambient Audio: ${selectedScene.soundscape.label}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                IconButton(
                    onClick = { isMuted = !isMuted },
                    modifier = Modifier.testTag("nature_mute_button")
                ) {
                    Icon(
                        imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = if (isMuted) "Unmute ambient audio" else "Mute ambient audio",
                        tint = WellnessPalette.SkyBlue
                    )
                }
            }
            Slider(
                value = if (isMuted) 0f else volume,
                onValueChange = {
                    volume = it
                    if (it > 0f && isMuted) isMuted = false
                },
                valueRange = 0f..1f
            )

            Spacer(modifier = Modifier.height(6.dp))
            Text("Escape Timer", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(1, 3, 5, 10).forEach { mins ->
                    FilterChip(
                        selected = durationMinutes == mins,
                        onClick = {
                            durationMinutes = mins
                            if (elapsedSeconds >= mins * 60) {
                                elapsedSeconds = 0
                                completed = false
                            }
                        },
                        label = { Text("${mins}m") },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                WellnessPrimaryButton(
                    text = when {
                        completed -> "Restart Escape"
                        isRunning -> "Pause Escape"
                        elapsedSeconds > 0 -> "Resume"
                        else -> "Start Nature Escape"
                    },
                    icon = if (isRunning) Icons.Default.Pause else Icons.Default.PlayArrow,
                    onClick = {
                        if (completed) {
                            elapsedSeconds = 0
                            completed = false
                            isRunning = true
                        } else {
                            isRunning = !isRunning
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("nature_play_pause_button")
                )
                OutlinedButton(
                    onClick = {
                        isRunning = false
                        elapsedSeconds = 0
                        completed = false
                        soundEngine.stop()
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Reset escape timer")
                }
            }

            if (elapsedSeconds >= 10 && !completed) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        isRunning = false
                        completed = true
                        soundEngine.stop()
                        onSessionCompleted(
                            elapsedSeconds,
                            "${selectedScene.title} • ${selectedScene.soundscape.label}"
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("nature_complete_now_button")
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Finish & Save Escape")
                }
            }
        }
    }
}

@Composable
private fun ProceduralRainCanvas(reducedMotion: Boolean) {
    val phase = if (reducedMotion) {
        0.3f
    } else {
        val transition = rememberInfiniteTransition(label = "rain_fall")
        val anim by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "rain_phase"
        )
        anim
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        drawRect(
            brush = Brush.verticalGradient(
                listOf(Color(0xFF164E63), Color(0xFF0F766E), Color(0xFF115E59))
            )
        )
        // Soft mist glow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x44A7F3D0), Color.Transparent),
                center = Offset(size.width * 0.5f, size.height * 0.25f),
                radius = size.width * 0.65f
            ),
            radius = size.width * 0.65f,
            center = Offset(size.width * 0.5f, size.height * 0.25f)
        )
        // Bamboo stalks
        listOf(0.14f, 0.20f, 0.80f, 0.87f).forEach { frac ->
            val x = size.width * frac
            drawLine(
                color = Color(0x55064E3B),
                start = Offset(x, 0f),
                end = Offset(x + 12f, size.height),
                strokeWidth = 10f
            )
        }
        // Soft slanted raindrops
        for (i in 0 until 36) {
            val col = (i * 73) % 100 / 100f
            val rowOffset = ((i * 37) % 100 / 100f + phase) % 1f
            val x = size.width * col
            val y = size.height * rowOffset
            drawLine(
                color = Color.White.copy(alpha = 0.28f),
                start = Offset(x, y),
                end = Offset(x - 6f, y + 22f),
                strokeWidth = 2f
            )
        }
    }
}
