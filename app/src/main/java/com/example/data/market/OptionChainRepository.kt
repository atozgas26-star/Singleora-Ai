package com.example.data.market

import com.example.domain.model.BuildupType
import com.example.domain.model.DataFreshness
import com.example.domain.model.GreeksSource
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.OptionChainStrike
import com.example.domain.model.OptionContractType
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.roundToInt

data class OptionChainAnalyticsSummary(
    val underlyingSymbol: String,
    val atmStrike: Double?,
    val pcr: Double?,
    val maxPainStrike: Double?,
    val highestCallOiStrike: Double?,
    val highestCallOi: Long?,
    val highestPutOiStrike: Double?,
    val highestPutOi: Long?,
    val netCallOiChange: Long?,
    val netPutOiChange: Long?,
    val oiBuildupLabel: String,
    val volumeBuildupLabel: String,
    val ivMovementLabel: String,
    val avgAtmIv: Double?,
    val isDataComplete: Boolean,
    val missingDataReasons: List<String>
)

/**
 * DhanHQ Option Chain Repository & Option-Chain Indicator Engine.
 *
 * Strictly computes PCR, Max Pain, Highest Call/Put OI, OI buildup/unwinding,
 * Volume buildup, and IV expansion/contraction ONLY from complete, timestamped Dhan data.
 * Never fabricates missing Greeks, OI changes, or strikes.
 */
class OptionChainRepository(
    private val dhanMarketDataService: DhanMarketDataService,
    private val instrumentMasterRepository: InstrumentMasterRepository
) {
    private val previousAvgIvBySymbol = ConcurrentHashMap<String, Double>()
    private val latestChains = ConcurrentHashMap<String, OptionChainSnapshot>()

    fun fetchOptionChain(
        restBaseUrl: String,
        clientId: String,
        accessToken: String,
        symbol: String,
        expiryDate: String?,
        fallbackSpot: Double?,
        nowIst: String
    ): Pair<OptionChainSnapshot?, String?> {
        val (snapshot, err) = dhanMarketDataService.fetchOptionChain(
            restBaseUrl = restBaseUrl,
            clientId = clientId,
            accessToken = accessToken,
            symbol = symbol,
            expiryDate = expiryDate,
            fallbackSpot = fallbackSpot,
            nowIst = nowIst
        )
        if (snapshot != null && snapshot.strikes.isNotEmpty()) {
            latestChains[symbol.uppercase()] = snapshot
        }
        return snapshot to err
    }

    fun getLatestSnapshot(symbol: String): OptionChainSnapshot? = latestChains[symbol.uppercase()]

    fun computeAnalyticsSummary(snapshot: OptionChainSnapshot): OptionChainAnalyticsSummary {
        val missing = mutableListOf<String>()
        if (snapshot.freshness != DataFreshness.REAL_TIME) {
            missing.add("Option chain is not real-time (${snapshot.freshness.label})")
        }
        if (snapshot.spotPrice == null || snapshot.spotPrice <= 0.0) {
            missing.add("Underlying spot price unavailable")
        }
        if (snapshot.strikes.isEmpty()) {
            missing.add("No option chain strikes available")
        }
        if (snapshot.exchangeTimestampEpochSec == null || snapshot.exchangeTimestampEpochSec <= 0L) {
            missing.add("Exchange timestamp unavailable")
        }

        if (missing.isNotEmpty()) {
            return OptionChainAnalyticsSummary(
                underlyingSymbol = snapshot.underlyingSymbol,
                atmStrike = null,
                pcr = null,
                maxPainStrike = null,
                highestCallOiStrike = null,
                highestCallOi = null,
                highestPutOiStrike = null,
                highestPutOi = null,
                netCallOiChange = null,
                netPutOiChange = null,
                oiBuildupLabel = "UNAVAILABLE (Incomplete Option Chain)",
                volumeBuildupLabel = "UNAVAILABLE",
                ivMovementLabel = "UNAVAILABLE",
                avgAtmIv = null,
                isDataComplete = false,
                missingDataReasons = missing
            )
        }

        val spot = snapshot.spotPrice!!
        val atmStrike = snapshot.strikes.minByOrNull { abs(it.strikePrice - spot) }?.strikePrice

        val highestCall = snapshot.strikes.maxByOrNull { it.callOi ?: -1L }?.takeIf { (it.callOi ?: 0L) > 0L }
        val highestPut = snapshot.strikes.maxByOrNull { it.putOi ?: -1L }?.takeIf { (it.putOi ?: 0L) > 0L }

        val callChgValues = snapshot.strikes.mapNotNull { it.callChangeOi }
        val putChgValues = snapshot.strikes.mapNotNull { it.putChangeOi }
        val netCallChg = if (callChgValues.isNotEmpty()) callChgValues.sum() else null
        val netPutChg = if (putChgValues.isNotEmpty()) putChgValues.sum() else null

        val oiBuildupLabel = when {
            netCallChg == null || netPutChg == null -> "OI Change Unavailable (Awaiting Previous OI)"
            netPutChg > 0L && netPutChg > netCallChg * 1.2 -> "Put Writing / Bullish OI Buildup"
            netCallChg > 0L && netCallChg > netPutChg * 1.2 -> "Call Writing / Bearish OI Buildup"
            netCallChg < 0L && netPutChg >= 0L -> "Call Unwinding / Short Covering"
            netPutChg < 0L && netCallChg >= 0L -> "Put Unwinding / Long Unwinding"
            else -> "Balanced OI Positioning"
        }

        val totalCallVol = snapshot.strikes.sumOf { it.callVolume ?: 0L }
        val totalPutVol = snapshot.strikes.sumOf { it.putVolume ?: 0L }
        val volumeBuildupLabel = when {
            totalCallVol == 0L && totalPutVol == 0L -> "Volume Unavailable"
            totalCallVol > totalPutVol * 1.25 -> "Call Volume Expansion (${totalCallVol} vs ${totalPutVol})"
            totalPutVol > totalCallVol * 1.25 -> "Put Volume Expansion (${totalPutVol} vs ${totalCallVol})"
            else -> "Balanced Option Volume (CE $totalCallVol / PE $totalPutVol)"
        }

        val atmRow = snapshot.strikes.firstOrNull { it.strikePrice == atmStrike }
        val atmIvs = listOfNotNull(atmRow?.callIv, atmRow?.putIv).filter { it > 0.0 }
        val avgAtmIv = if (atmIvs.isNotEmpty()) (atmIvs.average() * 100.0).roundToInt() / 100.0 else null

        val ivMovementLabel = if (avgAtmIv != null) {
            val prevIv = previousAvgIvBySymbol.put(snapshot.underlyingSymbol.uppercase(), avgAtmIv)
            when {
                prevIv == null -> "ATM IV ${avgAtmIv}% (Baseline Recorded)"
                avgAtmIv - prevIv >= 0.75 -> "IV Expansion (+${((avgAtmIv - prevIv) * 100).roundToInt() / 100.0}% -> ${avgAtmIv}%)"
                prevIv - avgAtmIv >= 0.75 -> "IV Contraction (-${((prevIv - avgAtmIv) * 100).roundToInt() / 100.0}% -> ${avgAtmIv}%)"
                else -> "IV Stable (${avgAtmIv}%)"
            }
        } else {
            "IV Unavailable from Dhan Feed"
        }

        return OptionChainAnalyticsSummary(
            underlyingSymbol = snapshot.underlyingSymbol,
            atmStrike = atmStrike,
            pcr = snapshot.pcr,
            maxPainStrike = snapshot.maxPainStrike,
            highestCallOiStrike = highestCall?.strikePrice,
            highestCallOi = highestCall?.callOi,
            highestPutOiStrike = highestPut?.strikePrice,
            highestPutOi = highestPut?.putOi,
            netCallOiChange = netCallChg,
            netPutOiChange = netPutChg,
            oiBuildupLabel = oiBuildupLabel,
            volumeBuildupLabel = volumeBuildupLabel,
            ivMovementLabel = ivMovementLabel,
            avgAtmIv = avgAtmIv,
            isDataComplete = true,
            missingDataReasons = emptyList()
        )
    }

    fun resolveMoneyness(strikePrice: Double, atmStrike: Double?, optionType: OptionContractType): String {
        if (atmStrike == null) return "OTM"
        if (abs(strikePrice - atmStrike) <= maxOf(0.01, atmStrike * 0.0002)) return "ATM"
        return when (optionType) {
            OptionContractType.CE -> if (strikePrice < atmStrike) "ITM" else "OTM"
            OptionContractType.PE -> if (strikePrice > atmStrike) "ITM" else "OTM"
            OptionContractType.NONE -> "ATM"
        }
    }
}
