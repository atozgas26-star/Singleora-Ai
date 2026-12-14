package com.example.data.market

import com.example.domain.model.OptionContractType
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

enum class WebSocketFeedState(val label: String) {
    OFFLINE("OFFLINE"),
    CONNECTING("CONNECTING"),
    LIVE_CONNECTED("LIVE CONNECTED"),
    RECONNECTING("RECONNECTING"),
    AUTH_FAILED("AUTH FAILED")
}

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

data class WebSocketFeedMetrics(
    val state: WebSocketFeedState = WebSocketFeedState.OFFLINE,
    val ticksReceivedCount: Long = 0L,
    val duplicateTicksBlockedCount: Long = 0L,
    val staleTicksBlockedCount: Long = 0L,
    val missingTickAlertsCount: Long = 0L,
    val lastTickEpochMs: Long? = null,
    val lastExchangeTimestampEpochSec: Long? = null,
    val lastTickIst: String = "No live updates received yet",
    val lastLatencyMs: Long = 0L,
    val reconnectAttemptCount: Int = 0,
    val subscribedSymbolsCount: Int = 0,
    val lastError: String? = null
)

data class WebSocketFeedConfig(
    val providerId: String = "DHAN",
    val webSocketUrl: String = DhanWebSocketManager.OFFICIAL_DHAN_WSS_URL,
    val apiKey: String = "",
    val accessToken: String = "",
    val clientId: String = ""
)

/**
 * Compatibility delegate wrapping [DhanWebSocketManager] so existing tests & ViewModel
 * callers seamlessly use the official DhanHQ API V2 WebSocket stack.
 */
class IndependentMarketWebSocketClient(
    httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build(),
    instrumentMasterRepository: InstrumentMasterRepository = InstrumentMasterRepository(),
    staleThresholdSec: Long = 180L,
    silenceWatchdogMs: Long = 25_000L
) {
    val dhanManager = DhanWebSocketManager(
        httpClient = httpClient,
        instrumentMasterRepository = instrumentMasterRepository,
        staleThresholdSec = staleThresholdSec,
        silenceWatchdogMs = silenceWatchdogMs
    )

    val connectionState: StateFlow<WebSocketFeedState> = dhanManager.connectionState
    val metrics: StateFlow<WebSocketFeedMetrics> = dhanManager.metrics
    val tickFlow: SharedFlow<LiveMarketTick> = dhanManager.tickFlow

    fun connect(config: WebSocketFeedConfig, symbols: Collection<String>) = dhanManager.connect(config, symbols)
    fun subscribe(symbols: Collection<String>) = dhanManager.subscribe(symbols)
    fun unsubscribe(symbols: Collection<String>) = dhanManager.unsubscribe(symbols)
    fun disconnect(reason: String = "Stopped by Owner") = dhanManager.disconnect(reason)
    fun triggerReconnect() = dhanManager.triggerReconnect()
    fun getReconnectionHistory(): List<String> = dhanManager.getReconnectionHistory()

    fun ingestRawJsonMessage(rawJson: String, nowEpochMs: Long = System.currentTimeMillis()): List<LiveMarketTick> =
        dhanManager.ingestRawJsonMessage(rawJson, nowEpochMs)

    fun ingestDhanBinaryPacket(bytes: ByteArray, nowEpochMs: Long = System.currentTimeMillis()): LiveMarketTick? =
        dhanManager.ingestDhanBinaryPacket(bytes, nowEpochMs)
}
