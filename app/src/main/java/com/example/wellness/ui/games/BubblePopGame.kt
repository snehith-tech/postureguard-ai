package com.example.wellness.ui.games

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.wellness.model.WellnessGameType
import com.example.wellness.ui.WellnessGlassCard
import com.example.wellness.ui.WellnessPalette
import com.example.wellness.ui.WellnessPrimaryButton
import com.example.wellness.ui.WellnessTagPill
import kotlinx.coroutines.delay
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

private enum class BubblePace(val label: String, val speedMultiplier: Float) {
    SLOW("Slow", 0.55f),
    RELAXED("Relaxed", 1.0f),
    LIVELY("Lively", 1.55f)
}

private data class FloatingBubble(
    val id: Int,
    val x: Float,
    val y: Float,
    val radius: Float,
    val riseSpeed: Float,
    val swayPhase: Float,
    val tint: Color
)

private data class PopRipple(
    val x: Float,
    val y: Float,
    val progress: Float,
    val maxRadius: Float,
    val tint: Color
)

private val PASTEL_BUBBLE_COLORS = listOf(
    Color(0xFF38BDF8),
    Color(0xFF34D399),
    Color(0xFF2DD4BF),
    Color(0xFF60A5FA),
    Color(0xFFA7F3D0),
    Color(0xFF7DD3FC)
)

@Composable
fun BubblePopGame(
    reducedMotion: Boolean,
    onBack: () -> Unit,
    onSessionCompleted: (durationSeconds: Int, summary: String) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var pace by remember { mutableStateOf(BubblePace.RELAXED) }
    var canvasSize by remember { mutableStateOf(IntSize(900, 900)) }
    val bubbles = remember { mutableStateListOf<FloatingBubble>() }
    val ripples = remember { mutableStateListOf<PopRipple>() }
    var nextId by remember { mutableIntStateOf(1) }
    var poppedCount by remember { mutableIntStateOf(0) }
    var elapsedSeconds by remember { mutableIntStateOf(0) }
    var sessionSaved by remember { mutableStateOf(false) }

    fun spawnBubble(startAtBottom: Boolean): FloatingBubble {
        val w = canvasSize.width.coerceAtLeast(300).toFloat()
        val h = canvasSize.height.coerceAtLeast(400).toFloat()
        val r = Random.nextFloat() * 24f + 30f
        return FloatingBubble(
            id = nextId++,
            x = Random.nextFloat() * (w - r * 2f) + r,
            y = if (startAtBottom) h + r else Random.nextFloat() * (h - r * 2f) + r,
            radius = r,
            riseSpeed = Random.nextFloat() * 1.4f + 1.0f,
            swayPhase = Random.nextFloat() * 6.28f,
            tint = PASTEL_BUBBLE_COLORS.random()
        )
    }

    // Seed initial bubbles once canvas size is known
    LaunchedEffect(canvasSize) {
        if (bubbles.isEmpty() && canvasSize.width > 0) {
            repeat(12) { bubbles.add(spawnBubble(startAtBottom = false)) }
        }
    }

    // Session timer
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000L)
            elapsedSeconds++
        }
    }

    // Smooth animation loop (respects reducedMotion by keeping bubbles gently still until popped)
    LaunchedEffect(pace, reducedMotion) {
        var tick = 0f
        while (true) {
            delay(24L)
            tick += 0.04f
            val h = canvasSize.height.coerceAtLeast(400).toFloat()
            val w = canvasSize.width.coerceAtLeast(300).toFloat()

            if (!reducedMotion) {
                for (i in bubbles.indices) {
                    val b = bubbles[i]
                    val newY = b.y - b.riseSpeed * pace.speedMultiplier * 2.2f
                    val newX = (b.x + sin(tick + b.swayPhase) * 0.9f).coerceIn(b.radius, w - b.radius)
                    bubbles[i] = if (newY < -b.radius) {
                        spawnBubble(startAtBottom = true)
                    } else {
                        b.copy(x = newX, y = newY)
                    }
                }
            }

            // Advance pop ripples
            val iterator = ripples.listIterator()
            while (iterator.hasNext()) {
                val r = iterator.next()
                val nextProgress = r.progress + if (reducedMotion) 0.14f else 0.08f
                if (nextProgress >= 1f) {
                    iterator.remove()
                } else {
                    iterator.set(r.copy(progress = nextProgress))
                }
            }

            // Keep 12 bubbles active
            while (bubbles.size < 12) {
                bubbles.add(spawnBubble(startAtBottom = !reducedMotion))
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("game_bubble_pop"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("game_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Wellness")
                }
                Column {
                    Text(
                        text = WellnessGameType.BUBBLE_POP.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Tap drifting pastel bubbles to unwind",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(
                onClick = {
                    poppedCount = 0
                    bubbles.clear()
                    ripples.clear()
                    repeat(12) { bubbles.add(spawnBubble(startAtBottom = false)) }
                }
            ) {
                Icon(Icons.Default.Refresh, contentDescription = "Refill bubbles")
            }
        }

        // Score & Pace Controls
        WellnessGlassCard(accentColor = WellnessPalette.SkyBlue) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                WellnessTagPill(
                    label = "Popped: $poppedCount",
                    color = WellnessPalette.SkyBlue,
                    modifier = Modifier.testTag("bubble_pop_count")
                )
                WellnessTagPill(
                    label = "${elapsedSeconds / 60}:${(elapsedSeconds % 60).toString().padStart(2, '0')}",
                    color = WellnessPalette.SoftMint
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BubblePace.entries.forEach { p ->
                    FilterChip(
                        selected = pace == p,
                        onClick = { pace = p },
                        label = { Text(p.label) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Interactive Bubble Canvas
        val shape = RoundedCornerShape(28.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(360.dp)
                .clip(shape)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xFFE0F7FA),
                            Color(0xFFECFDF5),
                            Color(0xFFE0F2FE)
                        )
                    )
                )
                .border(1.2.dp, WellnessPalette.SkyBlue.copy(alpha = 0.35f), shape)
                .onSizeChanged { canvasSize = it }
                .pointerInput(Unit) {
                    detectTapGestures { tap ->
                        val hitIndex = bubbles.indexOfLast { b ->
                            hypot(tap.x - b.x, tap.y - b.y) <= b.radius + 18f
                        }
                        if (hitIndex >= 0) {
                            val popped = bubbles.removeAt(hitIndex)
                            poppedCount++
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            ripples.add(
                                PopRipple(
                                    x = popped.x,
                                    y = popped.y,
                                    progress = 0f,
                                    maxRadius = popped.radius * 1.85f,
                                    tint = popped.tint
                                )
                            )
                            bubbles.add(spawnBubble(startAtBottom = !reducedMotion))
                        }
                    }
                }
                .testTag("bubble_pop_canvas")
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                // Draw bubbles
                bubbles.forEach { b ->
                    val center = Offset(b.x, b.y)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.85f),
                                b.tint.copy(alpha = 0.36f),
                                b.tint.copy(alpha = 0.18f)
                            ),
                            center = Offset(b.x - b.radius * 0.28f, b.y - b.radius * 0.28f),
                            radius = b.radius * 1.15f
                        ),
                        radius = b.radius,
                        center = center
                    )
                    drawCircle(
                        color = b.tint.copy(alpha = 0.55f),
                        radius = b.radius,
                        center = center,
                        style = Stroke(width = 2.2f)
                    )
                    // Specular gloss highlight
                    drawCircle(
                        color = Color.White.copy(alpha = 0.85f),
                        radius = b.radius * 0.20f,
                        center = Offset(b.x - b.radius * 0.32f, b.y - b.radius * 0.32f)
                    )
                }

                // Draw expanding pop ripples
                ripples.forEach { r ->
                    val alpha = (1f - r.progress).coerceIn(0f, 1f)
                    drawCircle(
                        color = r.tint.copy(alpha = alpha * 0.75f),
                        radius = r.maxRadius * (0.4f + 0.6f * r.progress),
                        center = Offset(r.x, r.y),
                        style = Stroke(width = 3.5f * alpha)
                    )
                }
            }
        }

        WellnessPrimaryButton(
            text = if (sessionSaved) "Saved ($poppedCount Bubbles Popped)" else "Finish & Log Stress Release",
            icon = Icons.Default.CheckCircle,
            onClick = {
                sessionSaved = true
                onSessionCompleted(
                    elapsedSeconds.coerceAtLeast(15),
                    "$poppedCount bubbles popped • ${pace.label} pace"
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("bubble_pop_save_button")
        )
    }
}
