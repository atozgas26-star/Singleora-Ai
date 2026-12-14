package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.analysis.TechnicalIndicatorEngine
import com.example.domain.model.DataFreshness
import com.example.domain.model.FeedConnectionStatus
import com.example.domain.model.MarketStatus
import com.example.domain.model.OhlcCandle
import com.example.domain.model.SignalConfirmationStage
import com.example.domain.model.SignalType
import com.example.domain.model.TechnicalIndicators
import com.example.domain.model.TradeActionType
import com.example.domain.validation.InstitutionalFeedBadgeKind
import com.example.ui.theme.HighlightCyan
import com.example.ui.theme.LocalSignaloraColors
import com.example.ui.theme.OptionsPurple
import com.example.ui.theme.SignaloraMonoSmall
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

@Composable
fun SignaloraTopHeader(
    subtitle: String = "ADVANCED MARKET INTELLIGENCE",
    unreadAlerts: Int = 0,
    onRefresh: (() -> Unit)? = null,
    onSearch: () -> Unit,
    onAlerts: () -> Unit,
    onProfile: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalSignaloraColors.current
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 1.dp,
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, ext.royalIndigo.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            ext.royalIndigo.copy(alpha = 0.12f),
                            MaterialTheme.colorScheme.surface
                        )
                    )
                )
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .border(1.dp, ext.royalIndigo.copy(alpha = 0.5f), RoundedCornerShape(11.dp))
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_signalora_icon_1796987029014),
                        contentDescription = "Signalora AI Brand Icon",
                        modifier = Modifier.size(38.dp),
                        contentScale = ContentScale.Crop
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = "SIGNALORA AI",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.electricBlue,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onRefresh != null) {
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier.testTag("refresh_market_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh Market Data",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                IconButton(
                    onClick = onSearch,
                    modifier = Modifier.testTag("header_search_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Search Stocks and F&O",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(
                    onClick = onAlerts,
                    modifier = Modifier.testTag("alerts_bell_button")
                ) {
                    BadgedBox(
                        badge = {
                            if (unreadAlerts > 0) {
                                Badge { Text("$unreadAlerts") }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Notifications,
                            contentDescription = "Alerts and Notifications",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                IconButton(
                    onClick = onProfile,
                    modifier = Modifier.testTag("header_profile_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.AccountCircle,
                        contentDescription = "Settings and Trader Profile",
                        tint = ext.royalIndigo
                    )
                }
            }
        }
    }
}

@Composable
fun InstitutionalStatusBadge(
    kind: InstitutionalFeedBadgeKind,
    customLabel: String? = null,
    modifier: Modifier = Modifier
) {
    val ext = LocalSignaloraColors.current
    val (targetBg, targetFg) = when (kind) {
        InstitutionalFeedBadgeKind.LIVE -> ext.buyContainer to ext.buy
        InstitutionalFeedBadgeKind.OFFLINE -> ext.holdContainer to ext.hold
        InstitutionalFeedBadgeKind.INFO -> ext.royalIndigoContainer to ext.royalIndigo
        InstitutionalFeedBadgeKind.ERROR -> ext.sellContainer to ext.sell
        InstitutionalFeedBadgeKind.NOT_CONFIGURED -> ext.warningContainer to ext.warning
    }
    val bg by animateColorAsState(targetBg, label = "badge_bg")
    val fg by animateColorAsState(targetFg, label = "badge_fg")
    val pulseTransition = rememberInfiniteTransition(label = "live_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.3f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "pulse_alpha"
    )
    val dotAlpha = if (kind == InstitutionalFeedBadgeKind.LIVE) pulseAlpha else 1f

    Surface(
        color = bg,
        shape = RoundedCornerShape(50),
        modifier = modifier.border(1.dp, fg.copy(alpha = 0.45f), RoundedCornerShape(50))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .alpha(dotAlpha)
                    .background(fg, CircleShape)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = customLabel ?: kind.label,
                style = MaterialTheme.typography.labelSmall,
                color = fg,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun InstitutionalStatusBadge(
    feedStatus: FeedConnectionStatus,
    modifier: Modifier = Modifier
) {
    val kind = when (feedStatus) {
        FeedConnectionStatus.LIVE -> InstitutionalFeedBadgeKind.LIVE
        FeedConnectionStatus.CONNECTING,
        FeedConnectionStatus.RECONNECTING -> InstitutionalFeedBadgeKind.INFO
        FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED -> InstitutionalFeedBadgeKind.NOT_CONFIGURED
        FeedConnectionStatus.AUTHENTICATION_FAILED,
        FeedConnectionStatus.TOKEN_EXPIRED,
        FeedConnectionStatus.STALE_OPTION_CHAIN -> InstitutionalFeedBadgeKind.ERROR
        FeedConnectionStatus.OFFLINE,
        FeedConnectionStatus.FEED_DISCONNECTED,
        FeedConnectionStatus.MARKET_CLOSED,
        FeedConnectionStatus.DELAYED -> InstitutionalFeedBadgeKind.OFFLINE
    }
    InstitutionalStatusBadge(kind = kind, customLabel = feedStatus.label, modifier = modifier)
}

@Composable
fun InstitutionalSectionCard(
    title: String,
    subtitle: String? = null,
    badge: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val ext = LocalSignaloraColors.current
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, ext.cardBorder, RoundedCornerShape(16.dp))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelMedium,
                        color = ext.electricBlue,
                        fontWeight = FontWeight.Bold
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (badge != null) {
                    Spacer(Modifier.width(8.dp))
                    badge()
                }
            }
            content()
        }
    }
}

@Composable
fun SignalBadge(signalType: SignalType, modifier: Modifier = Modifier) {
    val ext = LocalSignaloraColors.current
    val (bg, fg) = when (signalType) {
        SignalType.STRONG_BUY, SignalType.BUY -> ext.buyContainer to ext.buy
        SignalType.STRONG_SELL, SignalType.SELL -> ext.sellContainer to ext.sell
        SignalType.HOLD -> ext.holdContainer to ext.hold
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier.border(1.dp, fg.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
    ) {
        Text(
            text = signalType.label,
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun DataFreshnessChip(freshness: DataFreshness, modifier: Modifier = Modifier) {
    val ext = LocalSignaloraColors.current
    val (bg, fg) = when (freshness) {
        DataFreshness.REAL_TIME -> ext.buyContainer to ext.buy
        DataFreshness.DELAYED -> ext.warningContainer to ext.warning
        DataFreshness.HISTORICAL_EOD -> ext.holdContainer to ext.hold
        DataFreshness.UNAVAILABLE -> ext.sellContainer to ext.sell
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(50),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .background(fg, CircleShape)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = freshness.badgeText,
                style = MaterialTheme.typography.labelSmall,
                color = fg,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun MarketStatusChip(status: MarketStatus, modifier: Modifier = Modifier) {
    val ext = LocalSignaloraColors.current
    val (bg, fg) = when (status) {
        MarketStatus.MARKET_OPEN, MarketStatus.SPECIAL_SESSION -> ext.buyContainer to ext.buy
        MarketStatus.PRE_OPEN, MarketStatus.MARKET_CLOSING -> ext.warningContainer to ext.warning
        MarketStatus.MARKET_CLOSED, MarketStatus.HOLIDAY -> ext.holdContainer to ext.hold
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(50),
        modifier = modifier
    ) {
        Text(
            text = status.label,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun IstClockBanner(
    istClock: String,
    marketStatus: MarketStatus,
    modifier: Modifier = Modifier
) {
    val ext = LocalSignaloraColors.current
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "INDIAN MARKET TIME (IST • UTC+05:30)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = istClock,
                    style = SignaloraMonoSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold
                )
            }
            MarketStatusChip(status = marketStatus)
        }
    }
}

@Composable
fun FinancialCandlestickChart(
    candles: List<OhlcCandle>,
    indicators: TechnicalIndicators?,
    showCandles: Boolean,
    showEmaOverlay: Boolean,
    showVwapOverlay: Boolean,
    showSupportResistance: Boolean,
    showEma20Overlay: Boolean = false,
    showSupertrendOverlay: Boolean = false,
    modifier: Modifier = Modifier
) {
    val ext = LocalSignaloraColors.current
    val lineColor = ext.electricBlue
    val ema9Color = ext.warning
    val ema20Color = Color(0xFF06B6D4)
    val vwapColor = ext.royalIndigo
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)

    val displayCandles = candles.takeLast(45)

    if (displayCandles.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(210.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(14.dp))
                .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Chart candles unavailable — connect to network or licensed feed.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    val supertrendSeries = if (showSupertrendOverlay) {
        TechnicalIndicatorEngine.calculateSupertrendSeries(displayCandles)
    } else emptyList()

    val minCandleLow = displayCandles.minOf { it.low }
    val maxCandleHigh = displayCandles.maxOf { it.high }
    val minPrice = if (supertrendSeries.isNotEmpty()) {
        minOf(minCandleLow, supertrendSeries.minOf { it.value })
    } else minCandleLow
    val maxPrice = if (supertrendSeries.isNotEmpty()) {
        maxOf(maxCandleHigh, supertrendSeries.maxOf { it.value })
    } else maxCandleHigh

    val priceRange = max(0.01, maxPrice - minPrice)
    val maxVol = max(1L, displayCandles.maxOf { it.volume }).toFloat()
    val ema9Series = if (showEmaOverlay) {
        TechnicalIndicatorEngine.calculateEmaSeries(displayCandles.map { it.close }, 9)
    } else emptyList()
    val ema20Series = if (showEma20Overlay) {
        TechnicalIndicatorEngine.calculateEmaSeries(displayCandles.map { it.close }, 20)
    } else emptyList()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(14.dp))
            .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "H: ₹${formatChartPrice(maxCandleHigh)}  L: ₹${formatChartPrice(minCandleLow)}",
                style = SignaloraMonoSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "${displayCandles.size} bars • Vol",
                style = SignaloraMonoSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(8.dp))

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(205.dp)
        ) {
            val chartHeight = size.height * 0.77f
            val volTop = size.height * 0.81f
            val volHeight = size.height * 0.19f
            val stepX = size.width / displayCandles.size.coerceAtLeast(1)

            fun priceToY(p: Double): Float {
                val ratio = ((p - minPrice) / priceRange).toFloat().coerceIn(0f, 1f)
                return chartHeight * (1f - ratio) + 6f
            }

            // Horizontal grid lines
            for (g in 0..3) {
                val gy = (chartHeight / 3f) * g + 6f
                drawLine(gridColor, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f)
            }

            // Support & Resistance overlays
            if (showSupportResistance && indicators != null) {
                val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                if (indicators.resistance1 in minPrice..maxPrice) {
                    val ry = priceToY(indicators.resistance1)
                    drawLine(ext.sell.copy(alpha = 0.7f), Offset(0f, ry), Offset(size.width, ry), strokeWidth = 1.5f, pathEffect = dash)
                }
                if (indicators.support1 in minPrice..maxPrice) {
                    val sy = priceToY(indicators.support1)
                    drawLine(ext.buy.copy(alpha = 0.7f), Offset(0f, sy), Offset(size.width, sy), strokeWidth = 1.5f, pathEffect = dash)
                }
            }

            // VWAP overlay
            if (showVwapOverlay && indicators != null && indicators.vwap in minPrice..maxPrice) {
                val vy = priceToY(indicators.vwap)
                drawLine(vwapColor, Offset(0f, vy), Offset(size.width, vy), strokeWidth = 2f)
            }

            if (showCandles) {
                val candleWidth = (stepX * 0.62f).coerceAtLeast(3f)
                displayCandles.forEachIndexed { idx, c ->
                    val centerX = idx * stepX + stepX / 2f
                    val isBull = c.close >= c.open
                    val color = if (isBull) ext.buy else ext.sell
                    val yHigh = priceToY(c.high)
                    val yLow = priceToY(c.low)
                    val yOpen = priceToY(c.open)
                    val yClose = priceToY(c.close)

                    drawLine(color, Offset(centerX, yHigh), Offset(centerX, yLow), strokeWidth = 1.8f)

                    val bodyTop = minOf(yOpen, yClose)
                    val bodyBottom = maxOf(yOpen, yClose)
                    drawRect(
                        color = color,
                        topLeft = Offset(centerX - candleWidth / 2f, bodyTop),
                        size = Size(candleWidth, max(2f, bodyBottom - bodyTop))
                    )

                    val vH = (c.volume.toFloat() / maxVol) * volHeight
                    drawRect(
                        color = color.copy(alpha = 0.45f),
                        topLeft = Offset(centerX - candleWidth / 2f, volTop + (volHeight - vH)),
                        size = Size(candleWidth, max(1f, vH))
                    )
                }
            } else {
                val path = Path()
                displayCandles.forEachIndexed { idx, c ->
                    val x = idx * stepX + stepX / 2f
                    val y = priceToY(c.close)
                    if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    val isBull = c.close >= c.open
                    val color = if (isBull) ext.buy else ext.sell
                    val vH = (c.volume.toFloat() / maxVol) * volHeight
                    val barW = (stepX * 0.5f).coerceAtLeast(2f)
                    drawRect(
                        color = color.copy(alpha = 0.4f),
                        topLeft = Offset(x - barW / 2f, volTop + (volHeight - vH)),
                        size = Size(barW, max(1f, vH))
                    )
                }
                drawPath(path, color = lineColor, style = Stroke(width = 3f))
            }

            // EMA 9 overlay line
            if (showEmaOverlay && ema9Series.size == displayCandles.size) {
                val emaPath = Path()
                ema9Series.forEachIndexed { idx, v ->
                    val x = idx * stepX + stepX / 2f
                    val y = priceToY(v)
                    if (idx == 0) emaPath.moveTo(x, y) else emaPath.lineTo(x, y)
                }
                drawPath(emaPath, color = ema9Color, style = Stroke(width = 2f))
            }

            // EMA 20 overlay line
            if (showEma20Overlay && ema20Series.size == displayCandles.size) {
                val ema20Path = Path()
                ema20Series.forEachIndexed { idx, v ->
                    val x = idx * stepX + stepX / 2f
                    val y = priceToY(v)
                    if (idx == 0) ema20Path.moveTo(x, y) else ema20Path.lineTo(x, y)
                }
                drawPath(ema20Path, color = ema20Color, style = Stroke(width = 2f))
            }

            // Supertrend overlay segments
            if (showSupertrendOverlay && supertrendSeries.size == displayCandles.size) {
                for (idx in 1 until supertrendSeries.size) {
                    val prev = supertrendSeries[idx - 1]
                    val curr = supertrendSeries[idx]
                    val stColor = if (curr.bullish) ext.buy else ext.sell
                    val x1 = (idx - 1) * stepX + stepX / 2f
                    val y1 = priceToY(prev.value)
                    val x2 = idx * stepX + stepX / 2f
                    val y2 = priceToY(curr.value)
                    if (prev.bullish == curr.bullish) {
                        drawLine(stColor, Offset(x1, y1), Offset(x2, y2), strokeWidth = 2.4f)
                    } else {
                        drawCircle(stColor, radius = 3.5f, center = Offset(x2, y2))
                    }
                }
            }
        }
    }
}

@Composable
fun RsiOscillatorChart(
    candles: List<OhlcCandle>,
    modifier: Modifier = Modifier
) {
    val ext = LocalSignaloraColors.current
    val displayCandles = candles.takeLast(45)
    if (displayCandles.size < 3) return
    val rsiSeries = TechnicalIndicatorEngine.calculateRsiSeries(displayCandles.map { it.close }, 14)
    val latestRsi = rsiSeries.lastOrNull() ?: 50.0
    val rsiColor = when {
        latestRsi >= 70.0 -> ext.sell
        latestRsi <= 30.0 -> ext.buy
        else -> ext.electricBlue
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(14.dp))
            .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
            .padding(12.dp)
            .testTag("rsi_oscillator_chart")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "RSI (14)",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "RSI: ${formatChartPrice(latestRsi)} (OB 70 / OS 30)",
                style = SignaloraMonoSmall,
                color = rsiColor,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.height(6.dp))
        val outlineColor = MaterialTheme.colorScheme.outline
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(82.dp)
        ) {
            val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f)
            fun rsiToY(v: Double): Float {
                val clamped = v.coerceIn(0.0, 100.0)
                return size.height * (1f - (clamped / 100.0).toFloat())
            }
            val y70 = rsiToY(70.0)
            val y50 = rsiToY(50.0)
            val y30 = rsiToY(30.0)
            drawLine(ext.sell.copy(alpha = 0.55f), Offset(0f, y70), Offset(size.width, y70), strokeWidth = 1.2f, pathEffect = dash)
            drawLine(outlineColor.copy(alpha = 0.35f), Offset(0f, y50), Offset(size.width, y50), strokeWidth = 1f)
            drawLine(ext.buy.copy(alpha = 0.55f), Offset(0f, y30), Offset(size.width, y30), strokeWidth = 1.2f, pathEffect = dash)

            val stepX = size.width / rsiSeries.size.coerceAtLeast(1)
            val path = Path()
            rsiSeries.forEachIndexed { idx, v ->
                val x = idx * stepX + stepX / 2f
                val y = rsiToY(v)
                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, color = ext.electricBlue, style = Stroke(width = 2.4f))
        }
    }
}

@Composable
fun MacdHistogramChart(
    candles: List<OhlcCandle>,
    modifier: Modifier = Modifier
) {
    val ext = LocalSignaloraColors.current
    val displayCandles = candles.takeLast(45)
    if (displayCandles.size < 3) return
    val macdSeries = TechnicalIndicatorEngine.calculateMacdSeries(displayCandles.map { it.close })
    val latest = macdSeries.lastOrNull() ?: TechnicalIndicatorEngine.MacdResult(0.0, 0.0, 0.0)
    val maxAbs = max(
        0.01,
        macdSeries.maxOfOrNull { maxOf(abs(it.line), abs(it.signal), abs(it.histogram)) } ?: 0.01
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(14.dp))
            .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
            .padding(12.dp)
            .testTag("macd_histogram_chart")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "MACD (12, 26, 9)",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "L ${formatChartPrice(latest.line)} • S ${formatChartPrice(latest.signal)} • H ${formatChartPrice(latest.histogram)}",
                style = SignaloraMonoSmall,
                color = if (latest.histogram >= 0) ext.buy else ext.sell
            )
        }
        Spacer(Modifier.height(6.dp))
        val outlineColor = MaterialTheme.colorScheme.outline
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(86.dp)
        ) {
            val midY = size.height / 2f
            fun valToY(v: Double): Float {
                val ratio = (v / maxAbs).toFloat().coerceIn(-1f, 1f)
                return midY - ratio * (midY - 4f)
            }
            drawLine(
                color = outlineColor.copy(alpha = 0.45f),
                start = Offset(0f, midY),
                end = Offset(size.width, midY),
                strokeWidth = 1f
            )

            val stepX = size.width / macdSeries.size.coerceAtLeast(1)
            val barW = (stepX * 0.55f).coerceAtLeast(2f)
            val macdPath = Path()
            val sigPath = Path()

            macdSeries.forEachIndexed { idx, pt ->
                val centerX = idx * stepX + stepX / 2f
                val hy = valToY(pt.histogram)
                val barTop = minOf(midY, hy)
                val barHeight = max(1.5f, abs(hy - midY))
                drawRect(
                    color = (if (pt.histogram >= 0) ext.buy else ext.sell).copy(alpha = 0.55f),
                    topLeft = Offset(centerX - barW / 2f, barTop),
                    size = Size(barW, barHeight)
                )

                val ly = valToY(pt.line)
                val sy = valToY(pt.signal)
                if (idx == 0) {
                    macdPath.moveTo(centerX, ly)
                    sigPath.moveTo(centerX, sy)
                } else {
                    macdPath.lineTo(centerX, ly)
                    sigPath.lineTo(centerX, sy)
                }
            }
            drawPath(macdPath, color = ext.electricBlue, style = Stroke(width = 2.2f))
            drawPath(sigPath, color = ext.warning, style = Stroke(width = 1.8f))
        }
    }
}

@Composable
fun ConfirmationStageChip(stage: SignalConfirmationStage, modifier: Modifier = Modifier) {
    val ext = LocalSignaloraColors.current
    val (bg, fg) = when (stage) {
        SignalConfirmationStage.ENTER_WINDOW -> ext.buyContainer to ext.buy
        SignalConfirmationStage.SETUP_DETECTED -> ext.electricBlue.copy(alpha = 0.16f) to HighlightCyan
        SignalConfirmationStage.WAIT, SignalConfirmationStage.NO_TRADE -> ext.warningContainer to ext.warning
        SignalConfirmationStage.MISSED_ENTRY, SignalConfirmationStage.EXPIRED -> ext.holdContainer to ext.hold
        SignalConfirmationStage.REJECT,
        SignalConfirmationStage.WAIT_EVENT_RISK,
        SignalConfirmationStage.DATA_UNAVAILABLE -> ext.sellContainer to ext.sell
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier.border(1.dp, fg.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
    ) {
        Text(
            text = stage.label,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun TradeActionChip(actionType: TradeActionType, modifier: Modifier = Modifier) {
    val ext = LocalSignaloraColors.current
    val (bg, fg) = when (actionType) {
        TradeActionType.BUY_CE, TradeActionType.BUY_PE -> OptionsPurple.copy(alpha = 0.18f) to OptionsPurple
        TradeActionType.SELL_CE, TradeActionType.SELL_PE -> ext.sellContainer to ext.sell
        TradeActionType.BUY_FUTURES, TradeActionType.BUY_EQUITY -> ext.buyContainer to ext.buy
        TradeActionType.SELL_FUTURES, TradeActionType.SELL_EQUITY -> ext.sellContainer to ext.sell
        TradeActionType.NO_TRADE -> ext.warningContainer to ext.warning
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier.border(1.dp, fg.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
    ) {
        Text(
            text = actionType.label,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun EvidenceScoreChip(score: Int, threshold: Int = 99, modifier: Modifier = Modifier) {
    val ext = LocalSignaloraColors.current
    val passes = score >= threshold
    val bg = if (passes) ext.buyContainer else ext.warningContainer
    val fg = if (passes) ext.buy else ext.warning
    Surface(
        color = bg,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier.border(1.dp, fg.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
    ) {
        Text(
            text = "Score $score/100",
            style = SignaloraMonoSmall,
            color = fg,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

private fun formatChartPrice(v: Double): String = String.format(Locale.US, "%.2f", v)
