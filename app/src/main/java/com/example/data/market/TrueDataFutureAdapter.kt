package com.example.data.market

import com.example.domain.model.DataQualityStatus
import com.example.domain.model.Instrument
import com.example.domain.model.MarketQuote
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.Timeframe
import com.example.domain.model.ValidatedMarketRecord

enum class RealTimeSegmentCapability(val label: String) {
    REST_SNAPSHOT("REST Market Snapshots"),
    WEBSOCKET_STREAM("WebSocket Real-Time Stream"),
    HISTORICAL_CANDLES("Historical Candles"),
    NSE_EQUITY("NSE Equity"),
    NSE_INDEX("NSE Index"),
    STOCK_FNO("Stock F&O"),
    INDEX_FNO("Index F&O"),
    OPTION_CHAIN("Option Chain"),
    PROVIDER_GREEKS("Available Option Greeks")
}

data class RealTimeProviderVerification(
    val providerId: String,
    val providerName: String,
    val credentialsPresent: Boolean,
    val subscriptionActive: Boolean,
    val permissionsVerified: Boolean,
    val grantedSegments: Set<RealTimeSegmentCapability> = emptySet(),
    val canActivateLiveMode: Boolean = credentialsPresent && subscriptionActive && permissionsVerified,
    val statusMessage: String
)

/**
 * Provider-independent Real-Time Market Data Adapter contract (Phase B).
 *
 * Allows optional future activation of an authorized NSE/BSE data provider without rewriting
 * the Signal Engine, Technical Indicator Engine, Scanner, or UI layers.
 * Strictly read-only market data — ZERO order execution capabilities.
 */
interface RealTimeMarketDataAdapter {
    val providerId: String
    val providerName: String
    val supportedCapabilities: Set<RealTimeSegmentCapability>

    fun verifyEligibility(config: IndependentProviderConfig): RealTimeProviderVerification
    suspend fun fetchValidatedQuote(instrument: Instrument, timeframe: Timeframe, config: IndependentProviderConfig): ValidatedMarketRecord<MarketQuote>
    suspend fun fetchValidatedOptionChain(symbol: String, expiryDate: String?, config: IndependentProviderConfig): ValidatedMarketRecord<OptionChainSnapshot>
}

/**
 * Future Real-Time Data Provider Adapter for TrueData Market Data API.
 *
 * Strict Compliance Rules:
 * - Never activates live mode automatically.
 * - Never assumes a TrueData Workspace plan includes API access.
 * - Never auto-purchases or fabricates credentials, ticks, or option chain data.
 * - Activates ONLY after Owner configures valid credentials AND verifies active API subscription & segment permissions.
 */
class TrueDataFutureAdapter : RealTimeMarketDataAdapter {

    override val providerId: String = "TRUEDATA_FUTURE"
    override val providerName: String = "TrueData Market Data API (Future Adapter)"
    override val supportedCapabilities: Set<RealTimeSegmentCapability> = setOf(
        RealTimeSegmentCapability.REST_SNAPSHOT,
        RealTimeSegmentCapability.WEBSOCKET_STREAM,
        RealTimeSegmentCapability.HISTORICAL_CANDLES,
        RealTimeSegmentCapability.NSE_EQUITY,
        RealTimeSegmentCapability.NSE_INDEX,
        RealTimeSegmentCapability.STOCK_FNO,
        RealTimeSegmentCapability.INDEX_FNO,
        RealTimeSegmentCapability.OPTION_CHAIN,
        RealTimeSegmentCapability.PROVIDER_GREEKS
    )

    override fun verifyEligibility(config: IndependentProviderConfig): RealTimeProviderVerification {
        val hasCreds = config.apiKey.trim().isNotEmpty() && config.accessToken.trim().isNotEmpty()
        val hasRest = config.restBaseUrl.trim().startsWith("https://", ignoreCase = true)
        val hasWs = config.webSocketUrl.trim().startsWith("wss://", ignoreCase = true)

        if (!hasCreds || (!hasRest && !hasWs)) {
            return RealTimeProviderVerification(
                providerId = providerId,
                providerName = providerName,
                credentialsPresent = false,
                subscriptionActive = false,
                permissionsVerified = false,
                grantedSegments = emptySet(),
                canActivateLiveMode = false,
                statusMessage = "FUTURE REAL-TIME ADAPTER STANDBY: TrueData API credentials and active Market Data API subscription (separate from Workspace plan) are required before activating live mode."
            )
        }

        // Credentials present, but subscription & permissions require explicit live handshake verification
        return RealTimeProviderVerification(
            providerId = providerId,
            providerName = providerName,
            credentialsPresent = true,
            subscriptionActive = false,
            permissionsVerified = false,
            grantedSegments = emptySet(),
            canActivateLiveMode = false,
            statusMessage = "Credentials saved. Run Owner Live Verification against your licensed TrueData API endpoint to verify active subscription and segment permissions (NSE Equity / F&O / Option Chain / Greeks) before switching from Free Mode."
        )
    }

    override suspend fun fetchValidatedQuote(
        instrument: Instrument,
        timeframe: Timeframe,
        config: IndependentProviderConfig
    ): ValidatedMarketRecord<MarketQuote> {
        val verification = verifyEligibility(config)
        return ValidatedMarketRecord(
            payload = null,
            source = providerName,
            exchange = instrument.exchange.label,
            instrumentId = instrument.symbol,
            exchangeTimestampEpochSec = null,
            receivedTimestampEpochMs = System.currentTimeMillis(),
            dataAgeSec = null,
            status = DataQualityStatus.UNAVAILABLE,
            validationReason = verification.statusMessage
        )
    }

    override suspend fun fetchValidatedOptionChain(
        symbol: String,
        expiryDate: String?,
        config: IndependentProviderConfig
    ): ValidatedMarketRecord<OptionChainSnapshot> {
        val verification = verifyEligibility(config)
        return ValidatedMarketRecord(
            payload = null,
            source = providerName,
            exchange = "NSE",
            instrumentId = symbol,
            exchangeTimestampEpochSec = null,
            receivedTimestampEpochMs = System.currentTimeMillis(),
            dataAgeSec = null,
            status = DataQualityStatus.UNAVAILABLE,
            validationReason = verification.statusMessage
        )
    }
}
