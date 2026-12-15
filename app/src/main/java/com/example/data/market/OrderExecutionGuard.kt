package com.example.data.market

import com.example.domain.model.OptionContractType
import java.util.Locale

/**
 * Hard compile-time and runtime safeguard enforcing research-only operation.
 * SIGNALORA AI must NEVER place, modify, cancel, or execute broker trading orders.
 */
object OrderExecutionGuard {
    private val PROHIBITED_ORDER_PATHS = listOf(
        "/orders",
        "/super/orders",
        "/forever",
        "/edis",
        "/killswitch",
        "/positions/convert",
        "/sliceorder",
        "/tradebook",
        "/placeorder",
        "/modifyorder",
        "/cancelorder",
        "/execute"
    )

    fun assertReadOnlyMarketDataPath(urlOrPath: String) {
        val lower = urlOrPath.lowercase(Locale.US)
        for (blocked in PROHIBITED_ORDER_PATHS) {
            if (lower.contains(blocked)) {
                throw SecurityException(
                    "ORDER EXECUTION PROHIBITED: SIGNALORA AI is strictly a research-only application. Blocked endpoint '$blocked'."
                )
            }
        }
    }

    fun isOrderExecutionEnabled(): Boolean = false

    fun attemptPlaceOrderBlocked(): Result<Nothing> = Result.failure(
        UnsupportedOperationException(
            "ORDER EXECUTION PERMANENTLY DISABLED: SIGNALORA AI generates market research signals only and never executes broker orders."
        )
    )
}

/**
 * Normalized market price sample used by the 5-minute candle builder and quote updater.
 */
data class LiveMarketTick(
    val symbol: String,
    val underlyingSymbol: String? = null,
    val strikePrice: Double? = null,
    val optionType: OptionContractType = OptionContractType.NONE,
    val expiryDateIst: String? = null,
    val ltp: Double,
    val open: Double? = null,
    val high: Double? = null,
    val low: Double? = null,
    val previousClose: Double? = null,
    val volume: Long? = null,
    val oi: Long? = null,
    val changeOi: Long? = null,
    val bid: Double? = null,
    val ask: Double? = null,
    val bidQty: Long? = null,
    val askQty: Long? = null,
    val iv: Double? = null,
    val delta: Double? = null,
    val gamma: Double? = null,
    val theta: Double? = null,
    val vega: Double? = null,
    val exchangeTimestampEpochSec: Long,
    val receivedAtEpochMs: Long = System.currentTimeMillis(),
    val averageTradedPrice: Double? = null,
    val buyQuantity: Long? = null,
    val sellQuantity: Long? = null
)
