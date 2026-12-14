package com.example.domain.validation

import com.example.domain.model.DataFreshness
import com.example.domain.model.DataQualityStatus
import com.example.domain.model.MarketQuote
import com.example.domain.model.MarketSegment
import com.example.domain.model.MarketStatus
import com.example.domain.model.OhlcCandle
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.ValidatedMarketRecord
import com.example.domain.time.IndianMarketClock
import kotlin.math.max
import kotlin.math.min

/**
 * Centralized Data Quality & Freshness Engine for SIGNALORA AI.
 *
 * Enforces strict truthfulness across Free Mode (Manual / CSV / Historical) and Future Real-Time Mode:
 * - Tracks source, exchange, instrumentId, exchangeTimestamp, receivedTimestamp, Asia/Kolkata timezone,
 *   data age, and exact 7-state validation status:
 *   REAL_TIME_VERIFIED, DELAYED, MANUAL_INPUT, HISTORICAL, STALE, UNAVAILABLE, INVALID.
 * - Never labels historical, manual, or delayed data as REAL_TIME_VERIFIED.
 * - Blocks BUY/SELL signal generation whenever data is STALE, INVALID, or UNAVAILABLE (forcing WAIT with reason).
 */
object DataQualityEngine {

    const val DEFAULT_LIVE_STALE_THRESHOLD_SEC: Long = 15L
    const val DEFAULT_DELAYED_MAX_AGE_SEC: Long = 900L
    const val FUTURE_CLOCK_SKEW_TOLERANCE_SEC: Long = 120L

    data class FreshnessThresholds(
        val liveMaxAgeSec: Long = DEFAULT_LIVE_STALE_THRESHOLD_SEC,
        val delayedMaxAgeSec: Long = DEFAULT_DELAYED_MAX_AGE_SEC,
        val allowFutureSkewSec: Long = FUTURE_CLOCK_SKEW_TOLERANCE_SEC
    )

    fun isValidCandle(candle: OhlcCandle): Pair<Boolean, String?> {
        if (candle.timestampEpochSec <= 0L) return false to "Invalid candle timestamp (<= 0)."
        if (!candle.open.isFinite() || !candle.high.isFinite() || !candle.low.isFinite() || !candle.close.isFinite()) {
            return false to "Non-finite OHLC price value detected."
        }
        if (candle.open <= 0.0 || candle.high <= 0.0 || candle.low <= 0.0 || candle.close <= 0.0) {
            return false to "Negative or zero OHLC price detected."
        }
        if (candle.high < candle.low) {
            return false to "Impossible OHLC relationship: high (${candle.high}) < low (${candle.low})."
        }
        val bodyHigh = max(candle.open, candle.close)
        val bodyLow = min(candle.open, candle.close)
        if (candle.high + 1e-6 < bodyHigh) {
            return false to "Impossible OHLC relationship: high (${candle.high}) < max(open, close) ($bodyHigh)."
        }
        if (candle.low - 1e-6 > bodyLow) {
            return false to "Impossible OHLC relationship: low (${candle.low}) > min(open, close) ($bodyLow)."
        }
        if (candle.volume < 0L) {
            return false to "Negative volume (${candle.volume}) rejected."
        }
        return true to null
    }

    fun evaluateQuote(
        quote: MarketQuote?,
        source: String,
        isManualInput: Boolean = false,
        isHistoricalDataset: Boolean = false,
        nowEpochMs: Long = System.currentTimeMillis(),
        thresholds: FreshnessThresholds = FreshnessThresholds()
    ): ValidatedMarketRecord<MarketQuote> {
        val instrumentId = quote?.instrument?.symbol ?: "UNKNOWN"
        val exchange = quote?.instrument?.exchange?.label ?: "NSE"

        if (quote == null || quote.lastPrice == null || quote.freshness == DataFreshness.UNAVAILABLE) {
            return ValidatedMarketRecord(
                payload = null,
                source = source,
                exchange = exchange,
                instrumentId = instrumentId,
                exchangeTimestampEpochSec = quote?.exchangeTimestampEpochSec,
                receivedTimestampEpochMs = nowEpochMs,
                dataAgeSec = null,
                status = DataQualityStatus.UNAVAILABLE,
                validationReason = quote?.errorMessage ?: "Market data is unavailable for $instrumentId."
            )
        }

        val ltp = quote.lastPrice
        if (!ltp.isFinite() || ltp <= 0.0) {
            return ValidatedMarketRecord(
                payload = null,
                source = source,
                exchange = exchange,
                instrumentId = instrumentId,
                exchangeTimestampEpochSec = quote.exchangeTimestampEpochSec,
                receivedTimestampEpochMs = nowEpochMs,
                dataAgeSec = null,
                status = DataQualityStatus.INVALID,
                validationReason = "Invalid non-positive or non-finite LTP ($ltp) for $instrumentId."
            )
        }

        val open = quote.open
        val high = quote.high
        val low = quote.low
        if (open != null && high != null && low != null) {
            val check = isValidCandle(
                OhlcCandle(
                    timestampEpochSec = quote.exchangeTimestampEpochSec ?: (nowEpochMs / 1000L),
                    open = open,
                    high = high,
                    low = low,
                    close = ltp,
                    volume = quote.volume ?: 0L
                )
            )
            if (!check.first) {
                return ValidatedMarketRecord(
                    payload = null,
                    source = source,
                    exchange = exchange,
                    instrumentId = instrumentId,
                    exchangeTimestampEpochSec = quote.exchangeTimestampEpochSec,
                    receivedTimestampEpochMs = nowEpochMs,
                    dataAgeSec = null,
                    status = DataQualityStatus.INVALID,
                    validationReason = check.second ?: "Invalid OHLC quote structure."
                )
            }
        }

        val exchTs = quote.exchangeTimestampEpochSec
        val nowSec = nowEpochMs / 1000L
        val ageSec = exchTs?.let { nowSec - it }

        if (ageSec != null && ageSec < -thresholds.allowFutureSkewSec) {
            return ValidatedMarketRecord(
                payload = null,
                source = source,
                exchange = exchange,
                instrumentId = instrumentId,
                exchangeTimestampEpochSec = exchTs,
                receivedTimestampEpochMs = nowEpochMs,
                dataAgeSec = ageSec,
                status = DataQualityStatus.INVALID,
                validationReason = "Exchange timestamp is in the future by ${-ageSec}s (Asia/Kolkata check failed)."
            )
        }

        if (isManualInput) {
            return ValidatedMarketRecord(
                payload = quote,
                source = source,
                exchange = exchange,
                instrumentId = instrumentId,
                exchangeTimestampEpochSec = exchTs,
                receivedTimestampEpochMs = nowEpochMs,
                dataAgeSec = ageSec?.coerceAtLeast(0L),
                status = DataQualityStatus.MANUAL_INPUT,
                validationReason = "Validated manual market snapshot (labeled MANUAL_INPUT; never labeled live)."
            )
        }

        if (isHistoricalDataset || quote.freshness == DataFreshness.HISTORICAL_EOD) {
            return ValidatedMarketRecord(
                payload = quote,
                source = source,
                exchange = exchange,
                instrumentId = instrumentId,
                exchangeTimestampEpochSec = exchTs,
                receivedTimestampEpochMs = nowEpochMs,
                dataAgeSec = ageSec?.coerceAtLeast(0L),
                status = DataQualityStatus.HISTORICAL,
                validationReason = "Validated historical candle dataset (labeled HISTORICAL; never labeled live)."
            )
        }

        if (quote.freshness == DataFreshness.DELAYED) {
            if (ageSec != null && ageSec > thresholds.delayedMaxAgeSec) {
                return ValidatedMarketRecord(
                    payload = quote,
                    source = source,
                    exchange = exchange,
                    instrumentId = instrumentId,
                    exchangeTimestampEpochSec = exchTs,
                    receivedTimestampEpochMs = nowEpochMs,
                    dataAgeSec = ageSec,
                    status = DataQualityStatus.STALE,
                    validationReason = "Delayed feed exceeded stale threshold (${ageSec}s > ${thresholds.delayedMaxAgeSec}s). Actionable signals blocked -> WAIT."
                )
            }
            return ValidatedMarketRecord(
                payload = quote,
                source = source,
                exchange = exchange,
                instrumentId = instrumentId,
                exchangeTimestampEpochSec = exchTs,
                receivedTimestampEpochMs = nowEpochMs,
                dataAgeSec = ageSec?.coerceAtLeast(0L),
                status = DataQualityStatus.DELAYED,
                validationReason = "Delayed market data (labeled DELAYED; never labeled live)."
            )
        }

        // REAL_TIME path requires verified exchange timestamp and fresh age
        if (exchTs == null || exchTs <= 0L) {
            return ValidatedMarketRecord(
                payload = quote,
                source = source,
                exchange = exchange,
                instrumentId = instrumentId,
                exchangeTimestampEpochSec = null,
                receivedTimestampEpochMs = nowEpochMs,
                dataAgeSec = null,
                status = DataQualityStatus.STALE,
                validationReason = "Missing exchange timestamp on live quote. Live BUY/SELL blocked -> WAIT."
            )
        }

        val safeAge = ageSec?.coerceAtLeast(0L) ?: Long.MAX_VALUE
        val marketStatus = IndianMarketClock.getMarketStatus(quote.instrument.segment, nowEpochMs)
        if (safeAge > thresholds.liveMaxAgeSec) {
            val closedNote = if (marketStatus != MarketStatus.MARKET_OPEN && marketStatus != MarketStatus.SPECIAL_SESSION) {
                " Market is ${marketStatus.label} (Asia/Kolkata)."
            } else ""
            return ValidatedMarketRecord(
                payload = quote,
                source = source,
                exchange = exchange,
                instrumentId = instrumentId,
                exchangeTimestampEpochSec = exchTs,
                receivedTimestampEpochMs = nowEpochMs,
                dataAgeSec = safeAge,
                status = DataQualityStatus.STALE,
                validationReason = "Data age ${safeAge}s exceeded live freshness threshold (${thresholds.liveMaxAgeSec}s).$closedNote Live BUY/SELL blocked -> WAIT."
            )
        }

        return ValidatedMarketRecord(
            payload = quote,
            source = source,
            exchange = exchange,
            instrumentId = instrumentId,
            exchangeTimestampEpochSec = exchTs,
            receivedTimestampEpochMs = nowEpochMs,
            dataAgeSec = safeAge,
            status = DataQualityStatus.REAL_TIME_VERIFIED,
            validationReason = "Verified authorized real-time feed (${safeAge}s old, Asia/Kolkata)."
        )
    }

    fun evaluateOptionChain(
        snapshot: OptionChainSnapshot?,
        source: String,
        isUserCsvImport: Boolean = false,
        nowEpochMs: Long = System.currentTimeMillis(),
        thresholds: FreshnessThresholds = FreshnessThresholds()
    ): ValidatedMarketRecord<OptionChainSnapshot> {
        val symbol = snapshot?.underlyingSymbol ?: "UNKNOWN"
        if (snapshot == null || snapshot.strikes.isEmpty() || snapshot.freshness == DataFreshness.UNAVAILABLE) {
            return ValidatedMarketRecord(
                payload = null,
                source = source,
                exchange = "NSE",
                instrumentId = symbol,
                exchangeTimestampEpochSec = snapshot?.exchangeTimestampEpochSec,
                receivedTimestampEpochMs = nowEpochMs,
                dataAgeSec = null,
                status = DataQualityStatus.UNAVAILABLE,
                validationReason = snapshot?.statusMessage ?: "Option chain unavailable for $symbol."
            )
        }

        val invalidStrike = snapshot.strikes.firstOrNull { st ->
            st.strikePrice <= 0.0 ||
                (st.callLtp != null && st.callLtp < 0.0) ||
                (st.putLtp != null && st.putLtp < 0.0) ||
                (st.callOi != null && st.callOi < 0L) ||
                (st.putOi != null && st.putOi < 0L) ||
                (st.callIv != null && st.callIv < 0.0) ||
                (st.putIv != null && st.putIv < 0.0)
        }
        if (invalidStrike != null) {
            return ValidatedMarketRecord(
                payload = null,
                source = source,
                exchange = "NSE",
                instrumentId = symbol,
                exchangeTimestampEpochSec = snapshot.exchangeTimestampEpochSec,
                receivedTimestampEpochMs = nowEpochMs,
                dataAgeSec = null,
                status = DataQualityStatus.INVALID,
                validationReason = "Invalid negative strike/LTP/OI/IV detected at strike ${invalidStrike.strikePrice}."
            )
        }

        val exchTs = snapshot.exchangeTimestampEpochSec
        val ageSec = exchTs?.let { (nowEpochMs / 1000L) - it }

        if (isUserCsvImport) {
            return ValidatedMarketRecord(
                payload = snapshot,
                source = source,
                exchange = "NSE",
                instrumentId = symbol,
                exchangeTimestampEpochSec = exchTs,
                receivedTimestampEpochMs = nowEpochMs,
                dataAgeSec = ageSec?.coerceAtLeast(0L),
                status = DataQualityStatus.MANUAL_INPUT,
                validationReason = "Validated user-provided Option Chain CSV (${snapshot.strikes.size} strikes)."
            )
        }

        if (snapshot.freshness == DataFreshness.HISTORICAL_EOD) {
            return ValidatedMarketRecord(
                payload = snapshot,
                source = source,
                exchange = "NSE",
                instrumentId = symbol,
                exchangeTimestampEpochSec = exchTs,
                receivedTimestampEpochMs = nowEpochMs,
                dataAgeSec = ageSec?.coerceAtLeast(0L),
                status = DataQualityStatus.HISTORICAL,
                validationReason = "Historical Option Chain snapshot."
            )
        }

        if (exchTs == null || (ageSec != null && ageSec > thresholds.liveMaxAgeSec)) {
            return ValidatedMarketRecord(
                payload = snapshot,
                source = source,
                exchange = "NSE",
                instrumentId = symbol,
                exchangeTimestampEpochSec = exchTs,
                receivedTimestampEpochMs = nowEpochMs,
                dataAgeSec = ageSec?.coerceAtLeast(0L),
                status = DataQualityStatus.STALE,
                validationReason = "Option chain data is stale (${ageSec ?: "unknown"}s old). Live option BUY/SELL blocked -> WAIT."
            )
        }

        return ValidatedMarketRecord(
            payload = snapshot,
            source = source,
            exchange = "NSE",
            instrumentId = symbol,
            exchangeTimestampEpochSec = exchTs,
            receivedTimestampEpochMs = nowEpochMs,
            dataAgeSec = ageSec?.coerceAtLeast(0L),
            status = DataQualityStatus.REAL_TIME_VERIFIED,
            validationReason = "Verified live Option Chain (${snapshot.strikes.size} strikes, ${ageSec ?: 0}s old)."
        )
    }

    /**
     * Checks whether live automatic 5-minute signal generation is permitted right now.
     * Outside NSE market hours (09:15–15:30 IST, weekends, holidays), live auto-generation returns
     * MARKET CLOSED while historical/manual analysis remains available.
     */
    fun canRunLiveAutoSignal(
        status: DataQualityStatus,
        segment: MarketSegment,
        nowEpochMs: Long = System.currentTimeMillis()
    ): Pair<Boolean, String> {
        val marketStatus = IndianMarketClock.getMarketStatus(segment, nowEpochMs)
        if (marketStatus != MarketStatus.MARKET_OPEN && marketStatus != MarketStatus.SPECIAL_SESSION) {
            val holiday = IndianMarketClock.getHolidayName(nowEpochMs)
            val detail = if (holiday != null) "NSE Holiday ($holiday)" else marketStatus.label
            return false to "MARKET CLOSED ($detail in Asia/Kolkata). Live auto signals paused; historical & manual analysis remains available."
        }
        return when (status) {
            DataQualityStatus.REAL_TIME_VERIFIED -> true to "Authorized real-time feed verified during active NSE session."
            DataQualityStatus.DELAYED -> false to "DELAYED data cannot trigger live real-time signals -> WAIT."
            DataQualityStatus.MANUAL_INPUT -> false to "MANUAL_INPUT data is analyzed on-demand and never labeled as live auto-feed."
            DataQualityStatus.HISTORICAL -> false to "HISTORICAL dataset is for historical analysis/backtesting, not live signals."
            DataQualityStatus.STALE -> false to "STALE market data detected. Live BUY/SELL blocked -> WAIT."
            DataQualityStatus.UNAVAILABLE -> false to "UNAVAILABLE market data. Live BUY/SELL blocked -> WAIT."
            DataQualityStatus.INVALID -> false to "INVALID market data rejected by validator. Live BUY/SELL blocked -> WAIT."
        }
    }
}
