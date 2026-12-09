package com.example.wellness.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalLiquidGlassColors

// Calm Blue, Sage/Mint Green & Soft Pastel Wellness Palette
object WellnessPalette {
    val SkyBlue = Color(0xFF0EA5E9)
    val DeepOcean = Color(0xFF0369A1)
    val SoftMint = Color(0xFF10B981)
    val SageGreen = Color(0xFF0D9488)
    val PastelSky = Color(0xFFE0F2FE)
    val PastelMint = Color(0xFFD1FAE5)
    val PastelMist = Color(0xFFF0FDF9)
    val PastelSand = Color(0xFFF5EFE6)
    val DeepSlateText = Color(0xFF0F2937)
    val MutedTealText = Color(0xFF47626E)

    // Dark-mode calm companions
    val DarkBgTop = Color(0xFF081822)
    val DarkBgMid = Color(0xFF0D2330)
    val DarkBgBottom = Color(0xFF0C2A2A)
    val DarkGlassCard = Color(0xB8112B38)
}

/**
 * Serene pastel blue-and-sage glassmorphic ambient backdrop with Reduced Motion support.
 */
@Composable
fun WellnessAmbientBackground(
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val isDark = LocalLiquidGlassColors.current.isDark
    val drift = if (reducedMotion) {
        0.5f
    } else {
        val infiniteTransition = rememberInfiniteTransition(label = "wellness_ambient")
        val value by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 12000, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "wellness_orb_drift"
        )
        value
    }

    val bgColors = if (isDark) {
        listOf(WellnessPalette.DarkBgTop, WellnessPalette.DarkBgMid, WellnessPalette.DarkBgBottom)
    } else {
        listOf(Color(0xFFEAF7FF), Color(0xFFF4FDFB), Color(0xFFE6FAF1))
    }

    val orbBlue = if (isDark) Color(0x360EA5E9) else Color(0x4038BDF8)
    val orbMint = if (isDark) Color(0x3610B981) else Color(0x3D34D399)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(bgColors))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(orbBlue, Color.Transparent),
                    center = Offset(w * (0.18f + 0.08f * drift), h * (0.12f + 0.04f * drift)),
                    radius = w * 0.72f
                ),
                radius = w * 0.72f,
                center = Offset(w * (0.18f + 0.08f * drift), h * (0.12f + 0.04f * drift))
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(orbMint, Color.Transparent),
                    center = Offset(w * (0.86f - 0.08f * drift), h * (0.58f - 0.05f * drift)),
                    radius = w * 0.68f
                ),
                radius = w * 0.68f,
                center = Offset(w * (0.86f - 0.08f * drift), h * (0.58f - 0.05f * drift))
            )
        }
        content()
    }
}

/**
 * Calm blue/mint translucent glassmorphic card for the Stress Relief & Mind Wellness module.
 */
@Composable
fun WellnessGlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    accentColor: Color = WellnessPalette.SkyBlue,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val isDark = LocalLiquidGlassColors.current.isDark
    val shape = RoundedCornerShape(cornerRadius)
    val baseFill = if (isDark) WellnessPalette.DarkGlassCard else Color(0xD6FFFFFF)
    val fillBrush = Brush.linearGradient(
        colors = listOf(
            baseFill,
            accentColor.copy(alpha = if (isDark) 0.14f else 0.08f)
        )
    )
    val borderBrush = Brush.linearGradient(
        colors = listOf(
            accentColor.copy(alpha = if (isDark) 0.55f else 0.45f),
            Color.White.copy(alpha = if (isDark) 0.18f else 0.90f),
            WellnessPalette.SoftMint.copy(alpha = 0.35f)
        )
    )

    val cardMod = if (onClick != null) {
        modifier
            .shadow(elevation = 8.dp, shape = shape, spotColor = accentColor.copy(alpha = 0.22f))
            .clip(shape)
            .background(fillBrush)
            .border(1.1.dp, borderBrush, shape)
            .clickable(onClick = onClick)
    } else {
        modifier
            .shadow(elevation = 6.dp, shape = shape, spotColor = accentColor.copy(alpha = 0.18f))
            .clip(shape)
            .background(fillBrush)
            .border(1.dp, borderBrush, shape)
    }

    Column(
        modifier = cardMod.padding(contentPadding),
        content = content
    )
}

@Composable
fun WellnessIconGlassOrb(
    icon: ImageVector,
    contentDescription: String?,
    accentColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp,
    iconSize: Dp = 22.dp
) {
    val isDark = LocalLiquidGlassColors.current.isDark
    val shape = RoundedCornerShape(15.dp)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        accentColor.copy(alpha = if (isDark) 0.30f else 0.18f),
                        accentColor.copy(alpha = if (isDark) 0.14f else 0.07f)
                    )
                )
            )
            .border(1.dp, accentColor.copy(alpha = 0.45f), shape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = accentColor,
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
fun WellnessPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    accentStart: Color = WellnessPalette.SkyBlue,
    accentEnd: Color = WellnessPalette.SageGreen,
    enabled: Boolean = true
) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .shadow(
                elevation = if (enabled) 8.dp else 0.dp,
                shape = shape,
                spotColor = accentStart.copy(alpha = 0.35f)
            )
            .clip(shape)
            .background(
                Brush.horizontalGradient(
                    if (enabled) listOf(accentStart, accentEnd)
                    else listOf(Color.Gray, Color.DarkGray)
                )
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = text,
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun WellnessTagPill(
    label: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.40f))
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = color,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}
