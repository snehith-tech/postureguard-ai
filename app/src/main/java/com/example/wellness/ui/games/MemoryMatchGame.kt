package com.example.wellness.ui.games

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FilterVintage
import androidx.compose.material.icons.filled.LocalFlorist
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Park
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.wellness.model.WellnessGameType
import com.example.wellness.ui.WellnessGlassCard
import com.example.wellness.ui.WellnessPalette
import com.example.wellness.ui.WellnessPrimaryButton
import com.example.wellness.ui.WellnessTagPill
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class MemoryDifficulty(val label: String, val pairCount: Int, val columns: Int) {
    EASY("Easy (6)", 3, 3),
    MEDIUM("Medium (12)", 6, 4),
    HARD("Hard (16)", 8, 4)
}

private data class MemorySymbol(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val tint: Color
)

private data class MemoryCardItem(
    val uid: Int,
    val symbol: MemorySymbol,
    val isFaceUp: Boolean = false,
    val isMatched: Boolean = false
)

private val MEMORY_SYMBOLS = listOf(
    MemorySymbol("lotus", "Lotus", Icons.Default.Spa, Color(0xFF0D9488)),
    MemorySymbol("pine", "Pine", Icons.Default.Park, Color(0xFF059669)),
    MemorySymbol("water", "Dew", Icons.Default.WaterDrop, Color(0xFF0284C7)),
    MemorySymbol("sun", "Sun", Icons.Default.WbSunny, Color(0xFFD97706)),
    MemorySymbol("moon", "Moon", Icons.Default.NightsStay, Color(0xFF4F46E5)),
    MemorySymbol("breeze", "Breeze", Icons.Default.Air, Color(0xFF0EA5E9)),
    MemorySymbol("blossom", "Bloom", Icons.Default.LocalFlorist, Color(0xFF10B981)),
    MemorySymbol("petal", "Petal", Icons.Default.FilterVintage, Color(0xFF0891B2))
)

private fun buildShuffledDeck(difficulty: MemoryDifficulty): List<MemoryCardItem> {
    val chosen = MEMORY_SYMBOLS.take(difficulty.pairCount)
    val paired = (chosen + chosen).shuffled()
    return paired.mapIndexed { idx, sym -> MemoryCardItem(uid = idx, symbol = sym) }
}

@Composable
fun MemoryMatchGame(
    reducedMotion: Boolean,
    onBack: () -> Unit,
    onSessionCompleted: (durationSeconds: Int, summary: String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var difficulty by remember { mutableStateOf(MemoryDifficulty.MEDIUM) }
    var cards by remember(difficulty) { mutableStateOf(buildShuffledDeck(difficulty)) }
    var firstSelectedIndex by remember(difficulty) { mutableStateOf<Int?>(null) }
    var isResolvingMismatch by remember(difficulty) { mutableStateOf(false) }
    var moves by remember(difficulty) { mutableIntStateOf(0) }
    var elapsedSeconds by remember(difficulty) { mutableIntStateOf(0) }
    var hasStarted by remember(difficulty) { mutableStateOf(false) }
    var isCompleted by remember(difficulty) { mutableStateOf(false) }

    val matchedPairs = cards.count { it.isMatched } / 2

    LaunchedEffect(hasStarted, isCompleted, difficulty) {
        if (!hasStarted || isCompleted) return@LaunchedEffect
        while (hasStarted && !isCompleted) {
            delay(1000L)
            elapsedSeconds++
        }
    }

    fun restartDeck(newDiff: MemoryDifficulty = difficulty) {
        difficulty = newDiff
        cards = buildShuffledDeck(newDiff)
        firstSelectedIndex = null
        isResolvingMismatch = false
        moves = 0
        elapsedSeconds = 0
        hasStarted = false
        isCompleted = false
    }

    fun onCardTap(index: Int) {
        if (isResolvingMismatch || isCompleted) return
        val tapped = cards[index]
        if (tapped.isFaceUp || tapped.isMatched) return

        if (!hasStarted) hasStarted = true

        val flipped = cards.toMutableList()
        flipped[index] = tapped.copy(isFaceUp = true)
        cards = flipped

        val prevIdx = firstSelectedIndex
        if (prevIdx == null) {
            firstSelectedIndex = index
        } else {
            moves++
            val prevCard = flipped[prevIdx]
            if (prevCard.symbol.id == tapped.symbol.id) {
                flipped[prevIdx] = prevCard.copy(isMatched = true, isFaceUp = true)
                flipped[index] = flipped[index].copy(isMatched = true, isFaceUp = true)
                cards = flipped
                firstSelectedIndex = null

                if (flipped.all { it.isMatched }) {
                    isCompleted = true
                    onSessionCompleted(
                        elapsedSeconds.coerceAtLeast(15),
                        "${difficulty.label} cleared in $moves moves"
                    )
                }
            } else {
                isResolvingMismatch = true
                scope.launch {
                    delay(if (reducedMotion) 600L else 750L)
                    cards = cards.mapIndexed { i, item ->
                        if (i == prevIdx || i == index) item.copy(isFaceUp = false) else item
                    }
                    firstSelectedIndex = null
                    isResolvingMismatch = false
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("game_memory_match"),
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
                    onClick = onBack,
                    modifier = Modifier.testTag("game_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Wellness")
                }
                Column {
                    Text(
                        text = WellnessGameType.MEMORY_MATCH.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Calm visual focus & gentle recall",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(
                onClick = { restartDeck() },
                modifier = Modifier.testTag("memory_restart_button")
            ) {
                Icon(Icons.Default.Refresh, contentDescription = "Shuffle new board")
            }
        }

        // Difficulty Selector + Stats
        WellnessGlassCard(accentColor = WellnessPalette.SoftMint) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MemoryDifficulty.entries.forEach { level ->
                    FilterChip(
                        selected = difficulty == level,
                        onClick = { restartDeck(level) },
                        label = { Text(level.label, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("memory_diff_${level.name.lowercase()}")
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                WellnessTagPill(label = "Pairs: $matchedPairs / ${difficulty.pairCount}", color = WellnessPalette.SoftMint)
                WellnessTagPill(label = "Moves: $moves", color = WellnessPalette.SkyBlue)
                WellnessTagPill(
                    label = "${elapsedSeconds / 60}:${(elapsedSeconds % 60).toString().padStart(2, '0')}",
                    color = WellnessPalette.SageGreen
                )
            }
        }

        if (isCompleted) {
            WellnessGlassCard(accentColor = WellnessPalette.SoftMint) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = WellnessPalette.SoftMint,
                        modifier = Modifier.size(34.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Mindful Match Complete!",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "All ${difficulty.pairCount} calm pairs matched in $moves moves (${elapsedSeconds}s). Saved to your history.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                WellnessPrimaryButton(
                    text = "Play Again",
                    icon = Icons.Default.Refresh,
                    onClick = { restartDeck() },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Interactive Card Grid
        WellnessGlassCard(accentColor = WellnessPalette.SkyBlue) {
            val rows = cards.chunked(difficulty.columns)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                rows.forEachIndexed { rowIndex, rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowItems.forEachIndexed { colIndex, card ->
                            val cardIndex = rowIndex * difficulty.columns + colIndex
                            MemoryCardTile(
                                card = card,
                                reducedMotion = reducedMotion,
                                onClick = { onCardTap(cardIndex) },
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .testTag("memory_card_$cardIndex")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MemoryCardTile(
    card: MemoryCardItem,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val revealed = card.isFaceUp || card.isMatched
    val scale by animateFloatAsState(
        targetValue = if (card.isMatched) 0.96f else 1f,
        animationSpec = tween(if (reducedMotion) 50 else 220),
        label = "card_scale"
    )
    val bgColor by animateColorAsState(
        targetValue = when {
            card.isMatched -> card.symbol.tint.copy(alpha = 0.22f)
            card.isFaceUp -> Color.White.copy(alpha = 0.92f)
            else -> WellnessPalette.SkyBlue.copy(alpha = 0.16f)
        },
        animationSpec = tween(if (reducedMotion) 80 else 240),
        label = "card_bg"
    )
    val borderColor = when {
        card.isMatched -> card.symbol.tint
        card.isFaceUp -> card.symbol.tint.copy(alpha = 0.65f)
        else -> WellnessPalette.SkyBlue.copy(alpha = 0.38f)
    }

    Surface(
        modifier = modifier
            .graphicsLayer(scaleX = scale, scaleY = scale)
            .clickable(enabled = !revealed, onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = bgColor,
        border = BorderStroke(1.5.dp, borderColor)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            if (revealed) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = card.symbol.icon,
                        contentDescription = card.symbol.label,
                        tint = card.symbol.tint,
                        modifier = Modifier.size(30.dp)
                    )
                    Text(
                        text = card.symbol.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = card.symbol.tint,
                        fontWeight = FontWeight.Bold
                    )
                }
            } else {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = "Hidden memory card",
                    tint = WellnessPalette.SkyBlue.copy(alpha = 0.65f),
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}
