package com.example.domain.analysis

import com.example.domain.model.DataFreshness
import com.example.domain.model.EventShieldStatus
import com.example.domain.model.MarketQuote
import com.example.domain.model.NewsEventItem
import com.example.domain.model.NewsEventRiskLevel
import com.example.domain.time.IndianMarketClock
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

/**
 * News & Event Risk Shield for Indian Capital Markets (NSE / BSE).
 * Monitors:
 * - Authorized live market data provider news / exchange announcements when connected
 * - Major Indian scheduled events (Budget / Holiday / Expiry volatility)
 * - Unusual spot volatility / India VIX spikes
 * Strictly never invents fake financial news headlines when offline.
 */
object NewsEventShieldEngine {

    fun evaluateEventRisk(
        benchmarkQuotes: List<MarketQuote>,
        indiaVix: Double? = null,
        authorizedEvents: List<NewsEventItem> = emptyList(),
        eventShieldEnabled: Boolean = true,
        forcePauseByOwner: Boolean = false,
        providerMode: String = "PUBLIC_DELAYED_FEED",
        nowEpochMillis: Long = System.currentTimeMillis()
    ): EventShieldStatus {
        val nowIst = IndianMarketClock.formatIstShort(nowEpochMillis)
        val cal = IndianMarketClock.nowCalendarIst(nowEpochMillis)
        val events = mutableListOf<NewsEventItem>()
        events.addAll(authorizedEvents)

        // Check exchange holiday / special session from authoritative IST calendar
        val holidayName = IndianMarketClock.getHolidayName(nowEpochMillis)
        if (holidayName != null) {
            events.add(
                NewsEventItem(
                    id = "cal_holiday",
                    title = "NSE/BSE Holiday: $holidayName",
                    source = "Authoritative IST Exchange Calendar",
                    category = "EXCHANGE_CALENDAR",
                    severity = NewsEventRiskLevel.HIGH_PAUSE,
                    timestampIst = nowIst,
                    summary = "Regular live intraday entries blocked during official exchange holiday.",
                    isLiveFeedVerified = true
                )
            )
        }

        // Check Union Budget Window (01 Feb) or RBI/Macro Expiry Day caution
        val month = cal.get(Calendar.MONTH) // 0-based
        val day = cal.get(Calendar.DAY_OF_MONTH)
        val dow = cal.get(Calendar.DAY_OF_WEEK)
        if (month == Calendar.FEBRUARY && day == 1) {
            events.add(
                NewsEventItem(
                    id = "cal_union_budget",
                    title = "Union Budget Day Volatility Window",
                    source = "Authoritative Macro Calendar",
                    category = "UNION_BUDGET",
                    severity = NewsEventRiskLevel.ELEVATED,
                    timestampIst = nowIst,
                    summary = "Union Budget session triggers sharp two-sided index option IV swings; tighter filters applied.",
                    isLiveFeedVerified = true
                )
            )
        }
        if (dow == Calendar.THURSDAY || dow == Calendar.TUESDAY) {
            events.add(
                NewsEventItem(
                    id = "cal_expiry_day",
                    title = "Index Weekly/Monthly Expiry Schedule",
                    source = "Authoritative IST Exchange Calendar",
                    category = "EXPIRY_SESSION",
                    severity = NewsEventRiskLevel.ELEVATED,
                    timestampIst = nowIst,
                    summary = "Expiry-day gamma & theta decay active; strict liquidity and spread caps enforced.",
                    isLiveFeedVerified = true
                )
            )
        }

        // Check unusual volatility from real index quotes
        val niftyQuote = benchmarkQuotes.firstOrNull { it.instrument.symbol == "NIFTY50" }
            ?: benchmarkQuotes.firstOrNull { it.instrument.isIndex }
        val maxAbsMovePct = benchmarkQuotes
            .filter { it.freshness != DataFreshness.UNAVAILABLE }
            .mapNotNull { it.changePercent?.let(::abs) }
            .maxOrNull() ?: 0.0

        val highAtrSpike = niftyQuote?.let { q ->
            if (q.candles.size >= 15 && q.lastPrice != null && q.lastPrice > 0.0) {
                val ind = TechnicalIndicatorEngine.analyzeAll(q.candles)
                (ind.atr14 / q.lastPrice) * 100.0
            } else null
        } ?: 0.0

        if (maxAbsMovePct >= 2.8 || highAtrSpike >= 3.5) {
            events.add(
                NewsEventItem(
                    id = "vol_spike",
                    title = "Unusual Index Volatility Detected (${fmt(maxAbsMovePct)}% move)",
                    source = "Real-Time Spot Telemetry",
                    category = "VOLATILITY_SPIKE",
                    severity = NewsEventRiskLevel.HIGH_PAUSE,
                    timestampIst = nowIst,
                    summary = "Excessive spot volatility exceeds capital protection ceiling. Pausing new signals until price stabilizes.",
                    isLiveFeedVerified = true
                )
            )
        }

        if (indiaVix != null && indiaVix >= 30.0) {
            events.add(
                NewsEventItem(
                    id = "vix_pause",
                    title = "Elevated India VIX (${fmt(indiaVix)})",
                    source = "Exchange Option Telemetry",
                    category = "INDIA_VIX",
                    severity = NewsEventRiskLevel.HIGH_PAUSE,
                    timestampIst = nowIst,
                    summary = "India VIX >= 30.0 increases option premium distortion; new signals paused.",
                    isLiveFeedVerified = true
                )
            )
        } else if (indiaVix != null && indiaVix >= 22.0) {
            events.add(
                NewsEventItem(
                    id = "vix_elevated",
                    title = "Moderate-High India VIX (${fmt(indiaVix)})",
                    source = "Exchange Option Telemetry",
                    category = "INDIA_VIX",
                    severity = NewsEventRiskLevel.ELEVATED,
                    timestampIst = nowIst,
                    summary = "Elevated IV detected; R:R and liquidity rules tightened.",
                    isLiveFeedVerified = true
                )
            )
        }

        if (forcePauseByOwner) {
            events.add(
                NewsEventItem(
                    id = "owner_event_pause",
                    title = "Manual Event Risk Pause Enabled by Owner",
                    source = "Owner Control Centre",
                    category = "ADMIN_OVERRIDE",
                    severity = NewsEventRiskLevel.HIGH_PAUSE,
                    timestampIst = nowIst,
                    summary = "Owner activated Event Shield pause ahead of major RBI/earnings/macro release.",
                    isLiveFeedVerified = true
                )
            )
        }

        val hasHigh = eventShieldEnabled && events.any { it.severity == NewsEventRiskLevel.HIGH_PAUSE }
        val hasElevated = eventShieldEnabled && events.any { it.severity == NewsEventRiskLevel.ELEVATED }
        val overall = when {
            !eventShieldEnabled -> NewsEventRiskLevel.NORMAL
            hasHigh -> NewsEventRiskLevel.HIGH_PAUSE
            hasElevated -> NewsEventRiskLevel.ELEVATED
            else -> NewsEventRiskLevel.NORMAL
        }

        val feedStatus = if (com.example.domain.model.IndependentMarketProvider.isAuthorizedLiveProvider(providerMode) && authorizedEvents.isNotEmpty()) {
            "Connected: Authorized Exchange Announcements (${authorizedEvents.size} live items)"
        } else {
            "Calendar & Spot Volatility Shield Active (Live news feed unavailable unless an authorized live provider is connected; zero fake headlines)"
        }

        val summary = when {
            !eventShieldEnabled -> "Event Shield disabled in Owner Control Centre."
            hasHigh -> events.first { it.severity == NewsEventRiskLevel.HIGH_PAUSE }.summary
            hasElevated -> events.first { it.severity == NewsEventRiskLevel.ELEVATED }.summary
            else -> "No excessive event-risk blocks active. Continuing scheduled market monitoring."
        }

        return EventShieldStatus(
            riskLevel = overall,
            isPausedForNewSignals = hasHigh,
            summary = summary,
            feedStatusLabel = feedStatus,
            activeEvents = events,
            evaluatedAtIst = nowIst
        )
    }

    private fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)
}
