package com.example.domain.analysis

import com.example.data.market.LiveMarketTick
import com.example.domain.model.OhlcCandle
import com.example.domain.validation.DataQualityEngine
import kotlin.math.max
import kotlin.math.min

data class FiveMinuteAggregationResult(
    val completedCandles: List<OhlcCandle>,
    val activeIncompleteCandle: OhlcCandle?,
    val rejectedInputsCount: Int
)

/**
 * Deterministic 5-Minute Completed Candle Builder.
 *
 * Aggregates validated ticks or lower-timeframe (1m / 5m) candles into strict 300-second buckets.
 * Only COMPLETED 5-minute candles are passed into the Automatic 5-Minute Signal Engine so signals
 * never repaint on forming bars and never fire on invalid/out-of-order inputs.
 */
object FiveMinuteCandleBuilder {

    const val FIVE_MINUTE_BUCKET_SEC: Long = 300L

    fun alignBucketStartSec(epochSec: Long): Long =
        (epochSec / FIVE_MINUTE_BUCKET_SEC) * FIVE_MINUTE_BUCKET_SEC

    /**
     * Builds 5-minute candles from raw validated ticks.
     * Any bucket whose end (`bucketStart + 300`) <= `referenceNowEpochSec` is considered COMPLETED.
     */
    fun buildFromTicks(
        ticks: List<LiveMarketTick>,
        referenceNowEpochSec: Long
    ): FiveMinuteAggregationResult {
        if (ticks.isEmpty()) {
            return FiveMinuteAggregationResult(emptyList(), null, 0)
        }
        var rejected = 0
        val sortedValid = ticks.filter { tick ->
            val ok = tick.ltp.isFinite() && tick.ltp > 0.0 && tick.exchangeTimestampEpochSec > 0L
            if (!ok) rejected++
            ok
        }.sortedBy { it.exchangeTimestampEpochSec }

        if (sortedValid.isEmpty()) {
            return FiveMinuteAggregationResult(emptyList(), null, rejected)
        }

        val buckets = linkedMapOf<Long, MutableList<LiveMarketTick>>()
        for (tick in sortedValid) {
            val bucketStart = alignBucketStartSec(tick.exchangeTimestampEpochSec)
            buckets.getOrPut(bucketStart) { mutableListOf() }.add(tick)
        }

        val completed = mutableListOf<OhlcCandle>()
        var incomplete: OhlcCandle? = null

        val orderedKeys = buckets.keys.sorted()
        for (bucketStart in orderedKeys) {
            val group = buckets[bucketStart] ?: continue
            val first = group.first()
            val last = group.last()
            val high = group.maxOf { max(it.ltp, it.high ?: it.ltp) }
            val low = group.minOf { min(it.ltp, it.low ?: it.ltp) }
            val volume = computeBucketVolume(group)
            val candle = OhlcCandle(
                timestampEpochSec = bucketStart,
                open = first.ltp,
                high = max(high, max(first.ltp, last.ltp)),
                low = min(low, min(first.ltp, last.ltp)),
                close = last.ltp,
                volume = volume
            )
            if (!DataQualityEngine.isValidCandle(candle).first) {
                rejected++
                continue
            }
            if (bucketStart + FIVE_MINUTE_BUCKET_SEC <= referenceNowEpochSec) {
                completed += candle
            } else {
                incomplete = candle
            }
        }

        return FiveMinuteAggregationResult(
            completedCandles = completed,
            activeIncompleteCandle = incomplete,
            rejectedInputsCount = rejected
        )
    }

    /**
     * Resamples validated 1-minute or 5-minute OHLCV candles into strict completed 5-minute candles.
     */
    fun buildFromCandles(
        candles: List<OhlcCandle>,
        referenceNowEpochSec: Long? = null
    ): FiveMinuteAggregationResult {
        if (candles.isEmpty()) {
            return FiveMinuteAggregationResult(emptyList(), null, 0)
        }
        var rejected = 0
        val valid = candles.filter { c ->
            val ok = DataQualityEngine.isValidCandle(c).first
            if (!ok) rejected++
            ok
        }.sortedBy { it.timestampEpochSec }

        if (valid.isEmpty()) {
            return FiveMinuteAggregationResult(emptyList(), null, rejected)
        }

        val buckets = linkedMapOf<Long, MutableList<OhlcCandle>>()
        for (c in valid) {
            val bucketStart = alignBucketStartSec(c.timestampEpochSec)
            buckets.getOrPut(bucketStart) { mutableListOf() }.add(c)
        }

        val completed = mutableListOf<OhlcCandle>()
        var incomplete: OhlcCandle? = null
        val orderedKeys = buckets.keys.sorted()

        for (bucketStart in orderedKeys) {
            val group = buckets[bucketStart] ?: continue
            val aggregated = OhlcCandle(
                timestampEpochSec = bucketStart,
                open = group.first().open,
                high = group.maxOf { it.high },
                low = group.minOf { it.low },
                close = group.last().close,
                volume = group.sumOf { it.volume }
            )
            if (referenceNowEpochSec == null || bucketStart + FIVE_MINUTE_BUCKET_SEC <= referenceNowEpochSec) {
                completed += aggregated
            } else {
                incomplete = aggregated
            }
        }

        return FiveMinuteAggregationResult(
            completedCandles = completed,
            activeIncompleteCandle = incomplete,
            rejectedInputsCount = rejected
        )
    }

    private fun computeBucketVolume(group: List<LiveMarketTick>): Long {
        val vols = group.mapNotNull { it.volume }.filter { it >= 0L }
        if (vols.isEmpty()) return 0L
        // Cumulative exchange day volume delta inside the 5-min bucket
        val delta = vols.last() - vols.first()
        return if (delta > 0L) delta else vols.maxOrNull() ?: 0L
    }
}
