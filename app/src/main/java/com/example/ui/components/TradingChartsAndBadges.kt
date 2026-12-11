package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.analysis.TechnicalIndicatorEngine
import com.example.domain.model.DataFreshness
import com.example.domain.model.MarketStatus
import com.example.domain.model.OhlcCandle
import com.example.domain.model.SignalType
import com.example.domain.model.TechnicalIndicators
import com.example.ui.theme.LocalSignaloraColors
import com.example.ui.theme.SignaloraMonoSmall
import java.util.Locale
import kotlin.math.max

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
        modifier = modifier.border(1.dp, fg.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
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
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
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
    modifier: Modifier = Modifier
) {
    val ext = LocalSignaloraColors.current
    val lineColor = ext.electricBlue
    val ema9Color = ext.warning
    val vwapColor = ext.royalIndigo
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)

    val displayCandles = candles.takeLast(45)

    if (displayCandles.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(210.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp)),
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

    val minPrice = displayCandles.minOf { it.low }
    val maxPrice = displayCandles.maxOf { it.high }
    val priceRange = max(0.01, maxPrice - minPrice)
    val maxVol = max(1L, displayCandles.maxOf { it.volume }).toFloat()
    val ema9Series = if (showEmaOverlay) {
        TechnicalIndicatorEngine.calculateEmaSeries(displayCandles.map { it.close }, 9)
    } else emptyList()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp))
            .border(1.dp, ext.cardBorder, RoundedCornerShape(16.dp))
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "H: ₹${formatChartPrice(maxPrice)}  L: ₹${formatChartPrice(minPrice)}",
                style = SignaloraMonoSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "${displayCandles.size} bars",
                style = SignaloraMonoSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(8.dp))

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
        ) {
            val chartHeight = size.height * 0.78f
            val volTop = size.height * 0.82f
            val volHeight = size.height * 0.18f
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

                    // Volume bar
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
        }
    }
}

private fun formatChartPrice(v: Double): String = String.format(Locale.US, "%.2f", v)
