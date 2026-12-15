package com.example.data.market

import com.example.domain.model.Exchange
import com.example.domain.time.IndianMarketClock
import java.util.concurrent.atomic.AtomicReference

data class InstrumentMasterSyncReport(
    val success: Boolean,
    val totalRecords: Int,
    val breakdown: InstrumentMasterBreakdown,
    val syncedAtIst: String,
    val sourceLabel: String,
    val errorMessage: String? = null
)

/**
 * Exchange Instrument Master Repository for NSE/BSE Cash, Index, and F&O contract metadata.
 *
 * Parses standardized NSE/BSE ExchangeInstrumentMaster CSV records imported by the user
 * without relying on DhanHQ or external broker scrip master endpoints.
 * Never fabricates missing expiry dates, strike prices, or lot sizes.
 */
class InstrumentMasterRepository {
    private val recordsRef = AtomicReference<List<ExchangeInstrumentRecord>>(emptyList())
    private val lastSyncReportRef = AtomicReference(
        InstrumentMasterSyncReport(
            success = false,
            totalRecords = 0,
            breakdown = InstrumentMasterBreakdown(),
            syncedAtIst = "Not synced yet",
            sourceLabel = "Local Exchange Instrument Master (Free Mode)"
        )
    )

    fun getCachedRecords(): List<ExchangeInstrumentRecord> = recordsRef.get()

    fun getBreakdown(): InstrumentMasterBreakdown = ExchangeInstrumentMaster.summarize(recordsRef.get())

    fun getLastSyncReport(): InstrumentMasterSyncReport = lastSyncReportRef.get()

    fun getAvailableExpiries(underlyingSymbol: String): List<String> =
        ExchangeInstrumentMaster.extractAvailableExpiries(recordsRef.get(), underlyingSymbol)

    fun getVerifiedLotSize(underlyingSymbol: String): Int? =
        ExchangeInstrumentMaster.findContractsForUnderlying(recordsRef.get(), underlyingSymbol)
            .firstOrNull { it.lotSize != null && it.lotSize > 0 }?.lotSize

    fun resolveNearestFutures(underlyingSymbol: String): ExchangeInstrumentRecord? =
        ExchangeInstrumentMaster.resolveNearestFuturesContract(recordsRef.get(), underlyingSymbol)

    /**
     * Loads a standardized ExchangeInstrumentMaster CSV payload directly.
     */
    fun ingestCsv(csvText: String, sourceLabel: String = "Exchange Instrument Master CSV"): InstrumentMasterSyncReport {
        val records = ExchangeInstrumentMaster.parseCsv(csvText)
        val nowIst = IndianMarketClock.formatIstShort(System.currentTimeMillis())
        if (records.isEmpty()) {
            val report = InstrumentMasterSyncReport(
                success = false,
                totalRecords = 0,
                breakdown = InstrumentMasterBreakdown(),
                syncedAtIst = nowIst,
                sourceLabel = sourceLabel,
                errorMessage = "Instrument master CSV returned 0 valid NSE/BSE records."
            )
            lastSyncReportRef.set(report)
            return report
        }
        recordsRef.set(records)
        val breakdown = ExchangeInstrumentMaster.summarize(records)
        val report = InstrumentMasterSyncReport(
            success = true,
            totalRecords = records.size,
            breakdown = breakdown,
            syncedAtIst = nowIst,
            sourceLabel = sourceLabel
        )
        lastSyncReportRef.set(report)
        return report
    }
}
