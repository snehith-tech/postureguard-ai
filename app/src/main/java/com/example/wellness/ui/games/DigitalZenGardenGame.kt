package com.example.wellness.ui.games

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.wellness.model.WellnessGameType
import com.example.wellness.ui.WellnessGlassCard
import com.example.wellness.ui.WellnessPalette
import com.example.wellness.ui.WellnessPrimaryButton
import com.example.wellness.ui.WellnessTagPill
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private enum class ZenSandTheme(
    val label: String,
    val baseColor: Color,
    val grooveDark: Color,
    val grooveLight: Color
) {
    KYOTO_SAND("Warm Sand", Color(0xFFF3EBDD), Color(0xFFD5C4A8), Color(0xFFFFFBF4)),
    MOON_MIST("Moonstone", Color(0xFFE6F1F8), Color(0xFFBDD5E4), Color(0xFFF7FCFF)),
    SAGE_MOSS("Soft Sage", Color(0xFFE4F4EE), Color(0xFFB5DACB), Color(0xFFF5FDF9))
}

private enum class ZenElementType(val label: String) {
    RIVER_STONE("River Stone"),
    MOSS_PEBBLE("Moss Stone"),
    LOTUS("Lotus"),
    BAMBOO_LEAF("Bamboo")
}

private enum class ZenToolMode(val label: String) {
    RAKE("Rake Sand"),
    PLACE("Place Nature")
}

private data class SandStroke(
    val points: List<Offset>,
    val tines: Int
)

private data class ZenElement(
    val id: Int,
    val type: ZenElementType,
    val position: Offset,
    val radius: Float
)

@Composable
fun DigitalZenGardenGame(
    reducedMotion: Boolean,
    onBack: () -> Unit,
    onSessionCompleted: (durationSeconds: Int, summary: String) -> Unit
) {
    var sandTheme by remember { mutableStateOf(ZenSandTheme.KYOTO_SAND) }
    var toolMode by remember { mutableStateOf(ZenToolMode.RAKE) }
    var rakeTines by remember { mutableIntStateOf(5) }
    var selectedElement by remember { mutableStateOf(ZenElementType.RIVER_STONE) }

    val strokes = remember { mutableStateListOf<SandStroke>() }
    val activeStrokePoints = remember { mutableStateListOf<Offset>() }
    val elements = remember {
        mutableStateListOf(
            ZenElement(1, ZenElementType.RIVER_STONE, Offset(180f, 170f), 36f),
            ZenElement(2, ZenElementType.MOSS_PEBBLE, Offset(235f, 200f), 22f),
            ZenElement(3, ZenElementType.LOTUS, Offset(520f, 340f), 26f)
        )
    }
    var nextElementId by remember { mutableIntStateOf(4) }
    var elapsedSeconds by remember { mutableIntStateOf(0) }
    var savedBanner by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1000L)
            elapsedSeconds++
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("game_digital_zen_garden"),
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
                        text = WellnessGameType.DIGITAL_ZEN_GARDEN.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Drag to rake sand ripples or tap to place nature",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            WellnessTagPill(
                label = "${elapsedSeconds / 60}:${(elapsedSeconds % 60).toString().padStart(2, '0')}",
                color = WellnessPalette.SageGreen
            )
        }

        // Mode & Theme Selector
        WellnessGlassCard(accentColor = WellnessPalette.SageGreen) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ZenToolMode.entries.forEach { mode ->
                    FilterChip(
                        selected = toolMode == mode,
                        onClick = { toolMode = mode },
                        leadingIcon = {
                            Icon(
                                imageVector = if (mode == ZenToolMode.RAKE) Icons.Default.Brush else Icons.Default.Spa,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text(mode.label) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("zen_mode_${mode.name.lowercase()}")
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (toolMode == ZenToolMode.RAKE) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Rake:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    listOf(3 to "Fine (3)", 5 to "Classic (5)", 7 to "Wide (7)").forEach { (tines, label) ->
                        FilterChip(
                            selected = rakeTines == tines,
                            onClick = { rakeTines = tines },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ZenElementType.entries.forEach { elem ->
                        FilterChip(
                            selected = selectedElement == elem,
                            onClick = { selectedElement = elem },
                            label = { Text(elem.label, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Sand:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                ZenSandTheme.entries.forEach { theme ->
                    FilterChip(
                        selected = sandTheme == theme,
                        onClick = { sandTheme = theme },
                        label = { Text(theme.label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
        }

        // Interactive Zen Sand Canvas
        val gardenShape = RoundedCornerShape(26.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(340.dp)
                .clip(gardenShape)
                .background(sandTheme.baseColor)
                .border(
                    width = 3.dp,
                    color = Color(0xFF9C8A70).copy(alpha = 0.45f),
                    shape = gardenShape
                )
                .pointerInput(toolMode, selectedElement, rakeTines) {
                    if (toolMode == ZenToolMode.RAKE) {
                        detectDragGestures(
                            onDragStart = { start ->
                                activeStrokePoints.clear()
                                activeStrokePoints.add(start)
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val pos = change.position
                                val last = activeStrokePoints.lastOrNull()
                                if (last == null || hypot(pos.x - last.x, pos.y - last.y) >= 8f) {
                                    activeStrokePoints.add(pos)
                                }
                            },
                            onDragEnd = {
                                if (activeStrokePoints.size >= 2) {
                                    strokes.add(SandStroke(activeStrokePoints.toList(), rakeTines))
                                }
                                activeStrokePoints.clear()
                            }
                        )
                    } else {
                        detectTapGestures { tapOffset ->
                            val radius = when (selectedElement) {
                                ZenElementType.RIVER_STONE -> 34f
                                ZenElementType.MOSS_PEBBLE -> 24f
                                ZenElementType.LOTUS -> 25f
                                ZenElementType.BAMBOO_LEAF -> 28f
                            }
                            elements.add(
                                ZenElement(
                                    id = nextElementId++,
                                    type = selectedElement,
                                    position = tapOffset,
                                    radius = radius
                                )
                            )
                        }
                    }
                }
                .testTag("zen_sand_canvas")
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                // Subtle ambient sand grain lines
                val rowSpacing = 22f
                var y = rowSpacing
                while (y < size.height) {
                    drawLine(
                        color = sandTheme.grooveDark.copy(alpha = 0.16f),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.2f
                    )
                    y += rowSpacing
                }

                // Helper to render multi-tine rake path
                fun drawRakeStroke(strokePoints: List<Offset>, tines: Int) {
                    if (strokePoints.size < 2) return
                    val spacing = 11f
                    val half = (tines - 1) / 2f
                    for (t in 0 until tines) {
                        val offsetDist = (t - half) * spacing
                        val path = Path()
                        strokePoints.forEachIndexed { idx, pt ->
                            val prev = strokePoints[(idx - 1).coerceAtLeast(0)]
                            val next = strokePoints[(idx + 1).coerceAtMost(strokePoints.lastIndex)]
                            val dx = next.x - prev.x
                            val dy = next.y - prev.y
                            val len = hypot(dx, dy).coerceAtLeast(0.001f)
                            val nx = -dy / len
                            val ny = dx / len
                            val px = pt.x + nx * offsetDist
                            val py = pt.y + ny * offsetDist
                            if (idx == 0) path.moveTo(px, py) else path.lineTo(px, py)
                        }
                        // Highlight ridge
                        drawPath(
                            path = path,
                            color = sandTheme.grooveLight.copy(alpha = 0.85f),
                            style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                        // Shadow groove
                        drawPath(
                            path = path,
                            color = sandTheme.grooveDark.copy(alpha = 0.72f),
                            style = Stroke(width = 2.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                }

                strokes.forEach { drawRakeStroke(it.points, it.tines) }
                if (activeStrokePoints.size >= 2) {
                    drawRakeStroke(activeStrokePoints, rakeTines)
                }

                // Draw Zen Elements (with concentric sand rings around stones)
                elements.forEach { elem ->
                    val pos = Offset(
                        elem.position.x.coerceIn(elem.radius, size.width - elem.radius),
                        elem.position.y.coerceIn(elem.radius, size.height - elem.radius)
                    )
                    // Soft concentric sand ripple around stone
                    drawCircle(
                        color = sandTheme.grooveDark.copy(alpha = 0.40f),
                        radius = elem.radius + 14f,
                        center = pos,
                        style = Stroke(width = 2.2f)
                    )
                    drawCircle(
                        color = sandTheme.grooveDark.copy(alpha = 0.24f),
                        radius = elem.radius + 26f,
                        center = pos,
                        style = Stroke(width = 1.6f)
                    )

                    when (elem.type) {
                        ZenElementType.RIVER_STONE -> {
                            drawCircle(
                                color = Color.Black.copy(alpha = 0.14f),
                                radius = elem.radius,
                                center = Offset(pos.x + 4f, pos.y + 5f)
                            )
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(Color(0xFF94A3B8), Color(0xFF475569), Color(0xFF334155)),
                                    center = Offset(pos.x - elem.radius * 0.3f, pos.y - elem.radius * 0.3f),
                                    radius = elem.radius * 1.4f
                                ),
                                radius = elem.radius,
                                center = pos
                            )
                        }
                        ZenElementType.MOSS_PEBBLE -> {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(Color(0xFF6EE7B7), Color(0xFF059669), Color(0xFF065F46)),
                                    center = Offset(pos.x - 6f, pos.y - 6f),
                                    radius = elem.radius * 1.3f
                                ),
                                radius = elem.radius,
                                center = pos
                            )
                        }
                        ZenElementType.LOTUS -> {
                            for (i in 0 until 8) {
                                val angle = (i * 45.0) * (Math.PI / 180.0)
                                val petalCenter = Offset(
                                    pos.x + (cos(angle) * elem.radius * 0.55f).toFloat(),
                                    pos.y + (sin(angle) * elem.radius * 0.55f).toFloat()
                                )
                                drawCircle(
                                    color = Color(0xFFF9A8D4).copy(alpha = 0.85f),
                                    radius = elem.radius * 0.42f,
                                    center = petalCenter
                                )
                            }
                            drawCircle(
                                color = Color(0xFFFDE68A),
                                radius = elem.radius * 0.28f,
                                center = pos
                            )
                        }
                        ZenElementType.BAMBOO_LEAF -> {
                            drawCircle(
                                color = Color(0xFF0D9488).copy(alpha = 0.22f),
                                radius = elem.radius,
                                center = pos
                            )
                            drawLine(
                                color = Color(0xFF0F766E),
                                start = Offset(pos.x - elem.radius * 0.6f, pos.y + elem.radius * 0.5f),
                                end = Offset(pos.x + elem.radius * 0.6f, pos.y - elem.radius * 0.5f),
                                strokeWidth = 6f,
                                cap = StrokeCap.Round
                            )
                            drawCircle(
                                color = Color(0xFF34D399),
                                radius = elem.radius * 0.36f,
                                center = Offset(pos.x + 8f, pos.y - 8f)
                            )
                        }
                    }
                }
            }

            if (strokes.isEmpty() && activeStrokePoints.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White.copy(alpha = 0.78f),
                    border = BorderStroke(1.dp, WellnessPalette.SageGreen.copy(alpha = 0.3f)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(12.dp)
                ) {
                    Text(
                        text = if (toolMode == ZenToolMode.RAKE) "Drag your finger smoothly across the sand" else "Tap anywhere on the sand to place ${selectedElement.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = WellnessPalette.DeepSlateText,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // Garden Controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = {
                    if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex)
                    else if (elements.isNotEmpty()) elements.removeAt(elements.lastIndex)
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Undo")
            }
            OutlinedButton(
                onClick = {
                    strokes.clear()
                    elements.clear()
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Smooth Sand")
            }
        }

        WellnessPrimaryButton(
            text = if (savedBanner) "Session Saved to Wellness History" else "Finish & Save Zen Session",
            icon = Icons.Default.CheckCircle,
            onClick = {
                savedBanner = true
                onSessionCompleted(
                    elapsedSeconds.coerceAtLeast(20),
                    "${strokes.size} sand patterns • ${elements.size} zen elements"
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("zen_save_session_button")
        )
    }
}
