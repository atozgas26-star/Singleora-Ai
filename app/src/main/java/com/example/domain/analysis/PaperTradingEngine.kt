package com.example.domain.analysis

import com.example.domain.model.OptionContractType
import com.example.domain.time.IndianMarketClock
import java.util.Calendar
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

enum class PaperTradeStatus(val label: String) {
    OPEN("OPEN (SIMULATED)"),
    TARGET_1_HIT("TARGET 1 HIT (SIMULATED)"),
    TARGET_2_HIT("TARGET 2 HIT (SIMULATED)"),
    STOP_LOSS_HIT("STOP LOSS HIT (SIMULATED)"),
    CLOSED_MANUAL("CLOSED MANUALLY (SIMULATED)")
}

data class PaperTradeRecord(
    val id: String,
    val signalId: String?,
    val symbol: String,
    val segmentLabel: String,
    val direction: String,
    val isLong: Boolean,
    val entryPrice: Double,
    val currentOrExitPrice: Double,
    val stopLoss: Double,
    val target1: Double,
    val target2: Double,
    val quantity: Int,
    val status: PaperTradeStatus,
    val openedAtEpochMs: Long,
    val openedAtIst: String,
    val closedAtEpochMs: Long? = null,
    val closedAtIst: String? = null,
    val isSimulated: Boolean = true,
    val simulationNotice: String = "SIMULATED PAPER TRADE — No real broker order or capital used."
) {
    val unrealizedOrRealizedPnlInr: Double
        get() {
            val diff = if (isLong) (currentOrExitPrice - entryPrice) else (entryPrice - currentOrExitPrice)
            return ((diff * quantity) * 100.0).roundToInt() / 100.0
        }

    val realizedR: Double
        get() {
            val risk = abs(entryPrice - stopLoss).coerceAtLeast(0.05)
            val diff = if (isLong) (currentOrExitPrice - entryPrice) else (entryPrice - currentOrExitPrice)
            return ((diff / risk) * 100.0).roundToInt() / 100.0
        }
}

data class PaperPeriodStat(
    val periodLabel: String,
    val closedTrades: Int,
    val wins: Int,
    val winRatePct: Double,
    val netPnlInr: Double
)

data class PaperPortfolioSummary(
    val initialVirtualBalanceInr: Double,
    val currentVirtualBalanceInr: Double,
    val openUnrealizedPnlInr: Double,
    val closedRealizedPnlInr: Double,
    val openTradesCount: Int,
    val closedTradesCount: Int,
    val wins: Int,
    val losses: Int,
    val winRatePct: Double,
    val averageRiskReward: Double,
    val maxDrawdownPct: Double,
    val dailyStats: List<PaperPeriodStat>,
    val weeklyStats: List<PaperPeriodStat>,
    val monthlyStats: List<PaperPeriodStat>,
    val modeBanner: String = "100% SIMULATED PAPER TRADING — Virtual capital only; zero broker connection or real-money execution."
)

/**
 * Pure Virtual Paper Trading Engine.
 * Tracks virtual balance, simulated entries, virtual quantity, virtual P&L, Target/SL hits,
 * win rate, average R:R, max drawdown, and daily/weekly/monthly statistics.
 * NEVER connects to any broker order API.
 */
object PaperTradingEngine {

    const val DEFAULT_VIRTUAL_CAPITAL_INR = 1_000_000.0

    fun createSimulatedTradeFromSignal(
        signal: FiveMinuteSignal,
        quantity: Int,
        nowEpochMs: Long = System.currentTimeMillis()
    ): PaperTradeRecord? {
        if (signal.action == FiveMinuteSignalAction.WAIT) return null
        val entry = signal.entryPrice ?: return null
        val sl = signal.stopLoss ?: return null
        val t1 = signal.target1 ?: return null
        val t2 = signal.target2 ?: t1
        val safeQty = quantity.coerceAtLeast(1)
        val isLong = signal.optionType != OptionContractType.NONE ||
            signal.action == FiveMinuteSignalAction.BUY ||
            signal.action == FiveMinuteSignalAction.STRONG_BUY
        val label = if (signal.optionType != OptionContractType.NONE && signal.strikePrice != null) {
            "${signal.instrument.symbol} ${signal.strikePrice.toInt()} ${signal.optionType.label}"
        } else {
            signal.instrument.symbol
        }

        return PaperTradeRecord(
            id = "paper_${UUID.randomUUID().toString().take(8)}",
            signalId = signal.id,
            symbol = label,
            segmentLabel = signal.segmentLabel,
            direction = signal.action.label,
            isLong = isLong,
            entryPrice = entry,
            currentOrExitPrice = entry,
            stopLoss = sl,
            target1 = t1,
            target2 = t2,
            quantity = safeQty,
            status = PaperTradeStatus.OPEN,
            openedAtEpochMs = nowEpochMs,
            openedAtIst = IndianMarketClock.formatIstShort(nowEpochMs)
        )
    }

    fun markToMarket(
        trade: PaperTradeRecord,
        latestPrice: Double,
        nowEpochMs: Long = System.currentTimeMillis()
    ): PaperTradeRecord {
        if (trade.status != PaperTradeStatus.OPEN || !latestPrice.isFinite() || latestPrice <= 0.0) {
            return trade
        }
        val hitStatus = if (trade.isLong) {
            when {
                latestPrice <= trade.stopLoss -> PaperTradeStatus.STOP_LOSS_HIT
                latestPrice >= trade.target2 -> PaperTradeStatus.TARGET_2_HIT
                latestPrice >= trade.target1 -> PaperTradeStatus.TARGET_1_HIT
                else -> PaperTradeStatus.OPEN
            }
        } else {
            when {
                latestPrice >= trade.stopLoss -> PaperTradeStatus.STOP_LOSS_HIT
                latestPrice <= trade.target2 -> PaperTradeStatus.TARGET_2_HIT
                latestPrice <= trade.target1 -> PaperTradeStatus.TARGET_1_HIT
                else -> PaperTradeStatus.OPEN
            }
        }

        return if (hitStatus == PaperTradeStatus.OPEN) {
            trade.copy(currentOrExitPrice = latestPrice)
        } else {
            val exitPrice = when (hitStatus) {
                PaperTradeStatus.STOP_LOSS_HIT -> trade.stopLoss
                PaperTradeStatus.TARGET_2_HIT -> trade.target2
                PaperTradeStatus.TARGET_1_HIT -> trade.target1
                else -> latestPrice
            }
            trade.copy(
                currentOrExitPrice = exitPrice,
                status = hitStatus,
                closedAtEpochMs = nowEpochMs,
                closedAtIst = IndianMarketClock.formatIstShort(nowEpochMs)
            )
        }
    }

    fun closeManually(
        trade: PaperTradeRecord,
        exitPrice: Double,
        nowEpochMs: Long = System.currentTimeMillis()
    ): PaperTradeRecord {
        if (trade.status != PaperTradeStatus.OPEN || !exitPrice.isFinite() || exitPrice <= 0.0) return trade
        return trade.copy(
            currentOrExitPrice = exitPrice,
            status = PaperTradeStatus.CLOSED_MANUAL,
            closedAtEpochMs = nowEpochMs,
            closedAtIst = IndianMarketClock.formatIstShort(nowEpochMs)
        )
    }

    fun summarize(
        trades: List<PaperTradeRecord>,
        initialVirtualBalanceInr: Double = DEFAULT_VIRTUAL_CAPITAL_INR
    ): PaperPortfolioSummary {
        val openTrades = trades.filter { it.status == PaperTradeStatus.OPEN }
        val closedTrades = trades.filter { it.status != PaperTradeStatus.OPEN }.sortedBy { it.closedAtEpochMs ?: it.openedAtEpochMs }

        val openPnl = round2(openTrades.sumOf { it.unrealizedOrRealizedPnlInr })
        val closedPnl = round2(closedTrades.sumOf { it.unrealizedOrRealizedPnlInr })
        val wins = closedTrades.count { it.unrealizedOrRealizedPnlInr > 0.0 }
        val losses = closedTrades.size - wins
        val winRate = if (closedTrades.isNotEmpty()) round2((wins.toDouble() / closedTrades.size.toDouble()) * 100.0) else 0.0

        val avgWinR = closedTrades.filter { it.realizedR > 0.0 }.map { it.realizedR }.average().takeIf { !it.isNaN() } ?: 0.0
        val avgLossR = abs(closedTrades.filter { it.realizedR < 0.0 }.map { it.realizedR }.average().takeIf { !it.isNaN() } ?: 1.0)
        val avgRr = if (avgLossR > 0.0) round2(avgWinR / avgLossR) else round2(avgWinR)

        var equity = initialVirtualBalanceInr
        var peak = initialVirtualBalanceInr
        var maxDd = 0.0
        for (t in closedTrades) {
            equity += t.unrealizedOrRealizedPnlInr
            peak = max(peak, equity)
            val dd = if (peak > 0.0) ((peak - equity) / peak) * 100.0 else 0.0
            maxDd = max(maxDd, dd)
        }

        val daily = aggregatePeriods(closedTrades) { ts -> IndianMarketClock.formatIstDateKey(ts) }
        val weekly = aggregatePeriods(closedTrades) { ts ->
            val cal = IndianMarketClock.nowCalendarIst(ts)
            "${cal.get(Calendar.YEAR)}-W${cal.get(Calendar.WEEK_OF_YEAR).toString().padStart(2, '0')}"
        }
        val monthly = aggregatePeriods(closedTrades) { ts -> IndianMarketClock.formatIstDateKey(ts).take(7) }

        return PaperPortfolioSummary(
            initialVirtualBalanceInr = initialVirtualBalanceInr,
            currentVirtualBalanceInr = round2(initialVirtualBalanceInr + closedPnl + openPnl),
            openUnrealizedPnlInr = openPnl,
            closedRealizedPnlInr = closedPnl,
            openTradesCount = openTrades.size,
            closedTradesCount = closedTrades.size,
            wins = wins,
            losses = losses,
            winRatePct = winRate,
            averageRiskReward = avgRr,
            maxDrawdownPct = round2(maxDd),
            dailyStats = daily,
            weeklyStats = weekly,
            monthlyStats = monthly
        )
    }

    private fun aggregatePeriods(
        closedTrades: List<PaperTradeRecord>,
        keyFn: (Long) -> String
    ): List<PaperPeriodStat> {
        return closedTrades
            .groupBy { keyFn(it.closedAtEpochMs ?: it.openedAtEpochMs) }
            .toSortedMap(compareByDescending { it })
            .map { (period, list) ->
                val wins = list.count { it.unrealizedOrRealizedPnlInr > 0.0 }
                PaperPeriodStat(
                    periodLabel = period,
                    closedTrades = list.size,
                    wins = wins,
                    winRatePct = round2((wins.toDouble() / list.size.toDouble()) * 100.0),
                    netPnlInr = round2(list.sumOf { it.unrealizedOrRealizedPnlInr })
                )
            }
    }

    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
}
