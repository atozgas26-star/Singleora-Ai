package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalSignaloraColors
import com.example.ui.theme.SignaloraMonoSmall

/**
 * Full-screen institutional dark-navy ambient backdrop with subtle Electric Blue & Purple glows.
 * Adapts cleanly to Light theme mode when toggled in Settings.
 */
@Composable
fun TerminalAmbientBackground(
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.TopCenter,
    content: @Composable BoxScope.() -> Unit
) {
    val ext = LocalSignaloraColors.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(ext.navyGradientTop, ext.navyGradientBottom)
                )
            )
            .drawBehind {
                if (ext.isDark) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(ext.electricBlue.copy(alpha = 0.14f), Color.Transparent),
                            center = Offset(size.width * 0.15f, size.height * 0.06f),
                            radius = size.width * 0.72f
                        ),
                        radius = size.width * 0.72f,
                        center = Offset(size.width * 0.15f, size.height * 0.06f)
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(ext.optionsPurple.copy(alpha = 0.11f), Color.Transparent),
                            center = Offset(size.width * 0.88f, size.height * 0.34f),
                            radius = size.width * 0.65f
                        ),
                        radius = size.width * 0.65f,
                        center = Offset(size.width * 0.88f, size.height * 0.34f)
                    )
                }
            },
        contentAlignment = contentAlignment,
        content = content
    )
}

/**
 * Frosted glassmorphic institutional card with subtle specular top-edge border and accent glow.
 */
@Composable
fun TerminalGlassCard(
    modifier: Modifier = Modifier,
    accentColor: Color? = null,
    cornerRadius: Dp = 18.dp,
    contentPadding: Dp = 14.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val ext = LocalSignaloraColors.current
    val shape = RoundedCornerShape(cornerRadius)
    val borderBrush = if (accentColor != null) {
        Brush.linearGradient(
            colors = listOf(
                accentColor.copy(alpha = if (ext.isDark) 0.65f else 0.45f),
                ext.cardBorder.copy(alpha = 0.45f),
                accentColor.copy(alpha = if (ext.isDark) 0.30f else 0.22f)
            )
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                if (ext.isDark) Color.White.copy(alpha = 0.14f) else ext.cardBorder,
                ext.cardBorder.copy(alpha = 0.55f),
                if (ext.isDark) ext.electricBlue.copy(alpha = 0.18f) else ext.cardBorder
            )
        )
    }

    val fillBrush = Brush.verticalGradient(
        colors = listOf(
            ext.glassSurfaceTop,
            ext.glassSurface
        )
    )

    Column(
        modifier = modifier
            .clip(shape)
            .background(fillBrush)
            .border(width = 1.dp, brush = borderBrush, shape = shape)
            .padding(contentPadding),
        content = content
    )
}

/**
 * Subtle pulsing status indicator for live / delayed / offline market telemetry.
 */
@Composable
fun PulsingStatusDot(
    color: Color,
    isPulsing: Boolean = true,
    size: Dp = 8.dp
) {
    val transition = rememberInfiniteTransition(label = "status_dot_pulse")
    val alpha by transition.animateFloat(
        initialValue = if (isPulsing) 0.4f else 1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "status_dot_alpha"
    )
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(color.copy(alpha = alpha))
    )
}

/**
 * Transparent Data Source + IST Timestamp provenance pill required across all trading views.
 */
@Composable
fun DataSourceTimestampStrip(
    sourceLabel: String,
    timestampIst: String,
    statusColor: Color,
    isLive: Boolean,
    modifier: Modifier = Modifier
) {
    val ext = LocalSignaloraColors.current
    Surface(
        color = if (ext.isDark) ext.elevatedSurface.copy(alpha = 0.85f) else MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, statusColor.copy(alpha = 0.30f), RoundedCornerShape(10.dp))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                PulsingStatusDot(color = statusColor, isPulsing = isLive)
                Spacer(Modifier.width(7.dp))
                Text(
                    text = "Source: $sourceLabel",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = timestampIst,
                style = SignaloraMonoSmall,
                color = statusColor,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}
