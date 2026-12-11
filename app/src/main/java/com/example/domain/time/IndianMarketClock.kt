package com.example.domain.time

import com.example.domain.model.MarketSegment
import com.example.domain.model.MarketStatus
import com.example.domain.model.Timeframe
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Authoritative Indian Market Clock locked exclusively to Asia/Kolkata (IST, UTC+05:30).
 * Never relies on device timezone or UAE time.
 */
object IndianMarketClock {

    val IST_TIMEZONE: TimeZone = TimeZone.getTimeZone("Asia/Kolkata")

    /**
     * Authoritative 2026 NSE/BSE Trading Holidays (YYYY-MM-DD in IST).
     * Configurable/extensible for exchange circulars.
     */
    private val NSE_BSE_HOLIDAYS_2026 = mapOf(
        "2026-01-26" to "Republic Day",
        "2026-03-03" to "Holi",
        "2026-03-26" to "Shri Ram Navami",
        "2026-03-31" to "Shri Mahavir Jayanti",
        "2026-04-03" to "Good Friday",
        "2026-04-14" to "Dr. Baba Saheb Ambedkar Jayanti",
        "2026-05-01" to "Maharashtra Day",
        "2026-05-28" to "Bakri Id",
        "2026-06-26" to "Muharram",
        "2026-09-14" to "Ganesh Chaturthi",
        "2026-10-02" to "Mahatma Gandhi Jayanti",
        "2026-10-20" to "Dussehra",
        "2026-11-10" to "Diwali Balipratipada",
        "2026-11-24" to "Guru Nanak Jayanti",
        "2026-12-25" to "Christmas"
    )

    // Muhurat Trading special evening session (Diwali Laxmi Pujan 2026)
    private val MUHURAT_SESSIONS = mapOf(
        "2026-11-08" to Pair(18 * 60, 19 * 60 + 15) // 18:00 - 19:15 IST
    )

    fun nowCalendarIst(epochMillis: Long = System.currentTimeMillis()): Calendar {
        return Calendar.getInstance(IST_TIMEZONE).apply {
            timeInMillis = epochMillis
        }
    }

    fun formatIstClock(epochMillis: Long = System.currentTimeMillis()): String {
        val fmt = SimpleDateFormat("dd MMM yyyy, HH:mm:ss 'IST'", Locale.US)
        fmt.timeZone = IST_TIMEZONE
        return fmt.format(Date(epochMillis))
    }

    fun formatIstShort(epochMillis: Long): String {
        val fmt = SimpleDateFormat("dd MMM yyyy, HH:mm 'IST'", Locale.US)
        fmt.timeZone = IST_TIMEZONE
        return fmt.format(Date(epochMillis))
    }

    fun formatIstDateKey(epochMillis: Long = System.currentTimeMillis()): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        fmt.timeZone = IST_TIMEZONE
        return fmt.format(Date(epochMillis))
    }

    fun getHolidayName(epochMillis: Long = System.currentTimeMillis()): String? {
        val dateKey = formatIstDateKey(epochMillis)
        return NSE_BSE_HOLIDAYS_2026[dateKey]
    }

    fun getMarketStatus(
        segment: MarketSegment = MarketSegment.EQUITY_INTRADAY,
        epochMillis: Long = System.currentTimeMillis(),
        currencyStartMin: Int = 9 * 60,
        currencyEndMin: Int = 17 * 60,
        commodityStartMin: Int = 9 * 60,
        commodityEndMin: Int = 23 * 60 + 30
    ): MarketStatus {
        val cal = nowCalendarIst(epochMillis)
        val dateKey = formatIstDateKey(epochMillis)
        val minuteOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)

        // Check special Muhurat trading window first
        MUHURAT_SESSIONS[dateKey]?.let { (start, end) ->
            if (minuteOfDay in start until end) return MarketStatus.SPECIAL_SESSION
        }

        if (NSE_BSE_HOLIDAYS_2026.containsKey(dateKey)) {
            return MarketStatus.HOLIDAY
        }

        val dayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
        if (dayOfWeek == Calendar.SATURDAY || dayOfWeek == Calendar.SUNDAY) {
            return MarketStatus.MARKET_CLOSED
        }

        return when (segment) {
            MarketSegment.CURRENCY_DERIVATIVES -> {
                when {
                    minuteOfDay in currencyStartMin until currencyEndMin -> MarketStatus.MARKET_OPEN
                    else -> MarketStatus.MARKET_CLOSED
                }
            }
            MarketSegment.COMMODITY_DERIVATIVES -> {
                when {
                    minuteOfDay in commodityStartMin until commodityEndMin -> MarketStatus.MARKET_OPEN
                    else -> MarketStatus.MARKET_CLOSED
                }
            }
            else -> {
                // NSE/BSE Equity & Equity F&O session in IST
                when {
                    minuteOfDay in (9 * 60) until (9 * 60 + 15) -> MarketStatus.PRE_OPEN
                    minuteOfDay in (9 * 60 + 15) until (15 * 60 + 30) -> MarketStatus.MARKET_OPEN
                    minuteOfDay in (15 * 60 + 30) until (15 * 60 + 40) -> MarketStatus.MARKET_CLOSING
                    else -> MarketStatus.MARKET_CLOSED
                }
            }
        }
    }

    /**
     * Live intraday signals MUST NOT be generated outside the configured active IST session.
     * Daily and Weekly historical analysis continues outside market hours.
     */
    fun canGenerateSignal(
        segment: MarketSegment,
        timeframe: Timeframe,
        epochMillis: Long = System.currentTimeMillis()
    ): Pair<Boolean, String> {
        if (!timeframe.isIntraday && !segment.isIntradayOnly) {
            return true to "Daily/Weekly historical analysis permitted outside market hours."
        }
        val status = getMarketStatus(segment, epochMillis)
        return when (status) {
            MarketStatus.MARKET_OPEN, MarketStatus.SPECIAL_SESSION ->
                true to "Active ${segment.displayName} session (${status.label})."
            MarketStatus.PRE_OPEN ->
                false to "Live intraday signals blocked during NSE/BSE Pre-Open (09:00–09:15 IST). Wait for 09:15 IST."
            MarketStatus.MARKET_CLOSING ->
                false to "Live intraday signals blocked during Closing session (15:30–15:40 IST)."
            MarketStatus.HOLIDAY ->
                false to "Exchange Holiday (${getHolidayName(epochMillis) ?: "NSE/BSE Holiday"}). Live intraday signals disabled."
            MarketStatus.MARKET_CLOSED ->
                false to "Market Closed in IST (${formatIstShort(epochMillis)}). Switch to 1D/1W timeframe for historical analysis."
        }
    }

    fun calculateSignalExpiryIst(
        timeframe: Timeframe,
        generatedEpochMillis: Long = System.currentTimeMillis()
    ): String {
        val expiryMillis = generatedEpochMillis + timeframe.expiryMinutes * 60_000L
        return formatIstShort(expiryMillis)
    }

    fun isIstTimestampExpired(expiresAtIst: String, nowEpochMillis: Long = System.currentTimeMillis()): Boolean {
        if (expiresAtIst.isBlank()) return false
        return try {
            val fmt = SimpleDateFormat("dd MMM yyyy, HH:mm 'IST'", Locale.US).apply {
                timeZone = IST_TIMEZONE
            }
            val parsed = fmt.parse(expiresAtIst) ?: return false
            nowEpochMillis >= parsed.time
        } catch (_: Exception) {
            false
        }
    }
}
