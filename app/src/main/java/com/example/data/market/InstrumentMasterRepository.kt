package com.example.data.market

import com.example.domain.model.Exchange
import com.example.domain.model.OptionContractType
import com.example.domain.time.IndianMarketClock
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

data class DhanSecurityMapping(
    val appSymbol: String,
    val exchangeSegment: String,
    val securityId: Int,
    val exchange: Exchange,
    val instrumentType: String,
    val underlyingSymbol: String? = null,
    val expiryDate: String? = null,
    val strikePrice: Double? = null,
    val optionType: OptionContractType = OptionContractType.NONE,
    val lotSize: Int? = null,
    val tickSize: Double? = null
)

data class InstrumentMasterSyncReport(
    val success: Boolean,
    val totalRecords: Int,
    val breakdown: InstrumentMasterBreakdown,
    val syncedAtIst: String,
    val sourceLabel: String,
    val errorMessage: String? = null
)

/**
 * Official DhanHQ Instrument Master Repository.
 *
 * Parses the official Dhan scrip master CSV (`https://images.dhan.co/api-data/api-scrip-master.csv`)
 * as well as normalized CSV feeds from the Owner's secure Dhan backend relay.
 *
 * Non-negotiable integrity rules:
 * - Uses verified official Dhan security IDs for core indices & NSE equities.
 * - Never invents instrument IDs, strike prices, lot sizes, or expiry dates for unmapped F&O contracts.
 */
class InstrumentMasterRepository(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()
) {
    private val recordsRef = AtomicReference<List<ExchangeInstrumentRecord>>(emptyList())
    private val dhanMappingsBySymbolRef = AtomicReference<Map<String, DhanSecurityMapping>>(CORE_VERIFIED_DHAN_IDS)
    private val dhanMappingsBySecurityIdRef = AtomicReference<Map<Int, DhanSecurityMapping>>(
        CORE_VERIFIED_DHAN_IDS.values.associateBy { it.securityId }
    )
    private val lastSyncReportRef = AtomicReference(
        InstrumentMasterSyncReport(
            success = false,
            totalRecords = 0,
            breakdown = InstrumentMasterBreakdown(),
            syncedAtIst = "Not synced yet",
            sourceLabel = "Official Dhan Scrip Master (Pending Sync)"
        )
    )

    companion object {
        const val OFFICIAL_DHAN_SCRIP_MASTER_CSV_URL = "https://images.dhan.co/api-data/api-scrip-master.csv"

        /**
         * Official verified DhanHQ V2 Security IDs for core Indian Indices & F&O-eligible NSE Equities.
         * Reference: https://docs.dhanhq.co/docs/api/dhanhq-api/instruments
         */
        val CORE_VERIFIED_DHAN_IDS: Map<String, DhanSecurityMapping> = mapOf(
            "NIFTY50" to DhanSecurityMapping("NIFTY50", "IDX_I", 13, Exchange.NSE, "INDEX", "NIFTY"),
            "NIFTY" to DhanSecurityMapping("NIFTY50", "IDX_I", 13, Exchange.NSE, "INDEX", "NIFTY"),
            "BANKNIFTY" to DhanSecurityMapping("BANKNIFTY", "IDX_I", 25, Exchange.NSE, "INDEX", "BANKNIFTY"),
            "FINNIFTY" to DhanSecurityMapping("FINNIFTY", "IDX_I", 27, Exchange.NSE, "INDEX", "FINNIFTY"),
            "MIDCPNIFTY" to DhanSecurityMapping("MIDCPNIFTY", "IDX_I", 442, Exchange.NSE, "INDEX", "MIDCPNIFTY"),
            "SENSEX" to DhanSecurityMapping("SENSEX", "IDX_I", 51, Exchange.BSE, "INDEX", "SENSEX"),
            "BANKEX" to DhanSecurityMapping("BANKEX", "IDX_I", 69, Exchange.BSE, "INDEX", "BANKEX"),
            "RELIANCE" to DhanSecurityMapping("RELIANCE", "NSE_EQ", 2885, Exchange.NSE, "EQUITY", "RELIANCE"),
            "TCS" to DhanSecurityMapping("TCS", "NSE_EQ", 11536, Exchange.NSE, "EQUITY", "TCS"),
            "HDFCBANK" to DhanSecurityMapping("HDFCBANK", "NSE_EQ", 1333, Exchange.NSE, "EQUITY", "HDFCBANK"),
            "ICICIBANK" to DhanSecurityMapping("ICICIBANK", "NSE_EQ", 4963, Exchange.NSE, "EQUITY", "ICICIBANK"),
            "INFY" to DhanSecurityMapping("INFY", "NSE_EQ", 1594, Exchange.NSE, "EQUITY", "INFY"),
            "SBIN" to DhanSecurityMapping("SBIN", "NSE_EQ", 3045, Exchange.NSE, "EQUITY", "SBIN"),
            "BHARTIARTL" to DhanSecurityMapping("BHARTIARTL", "NSE_EQ", 10604, Exchange.NSE, "EQUITY", "BHARTIARTL"),
            "ITC" to DhanSecurityMapping("ITC", "NSE_EQ", 1660, Exchange.NSE, "EQUITY", "ITC"),
            "LT" to DhanSecurityMapping("LT", "NSE_EQ", 11483, Exchange.NSE, "EQUITY", "LT"),
            "BAJFINANCE" to DhanSecurityMapping("BAJFINANCE", "NSE_EQ", 317, Exchange.NSE, "EQUITY", "BAJFINANCE"),
            "AXISBANK" to DhanSecurityMapping("AXISBANK", "NSE_EQ", 5900, Exchange.NSE, "EQUITY", "AXISBANK"),
            "KOTAKBANK" to DhanSecurityMapping("KOTAKBANK", "NSE_EQ", 1922, Exchange.NSE, "EQUITY", "KOTAKBANK"),
            "MARUTI" to DhanSecurityMapping("MARUTI", "NSE_EQ", 10999, Exchange.NSE, "EQUITY", "MARUTI"),
            "TATAMOTORS" to DhanSecurityMapping("TATAMOTORS", "NSE_EQ", 3456, Exchange.NSE, "EQUITY", "TATAMOTORS"),
            "SUNPHARMA" to DhanSecurityMapping("SUNPHARMA", "NSE_EQ", 3351, Exchange.NSE, "EQUITY", "SUNPHARMA"),
            "HAL" to DhanSecurityMapping("HAL", "NSE_EQ", 2303, Exchange.NSE, "EQUITY", "HAL"),
            "BEL" to DhanSecurityMapping("BEL", "NSE_EQ", 383, Exchange.NSE, "EQUITY", "BEL"),
            "TRENT" to DhanSecurityMapping("TRENT", "NSE_EQ", 1964, Exchange.NSE, "EQUITY", "TRENT")
        )

        /**
         * Parses official Dhan scrip master CSV (`SEM_EXM_EXCH_ID`, `SEM_SEGMENT`, `SEM_SMST_SECURITY_ID`, ...)
         * or falls back cleanly to standard normalized ExchangeInstrumentMaster CSV format.
         */
        fun parseDhanScripMasterCsv(csvText: String): Pair<List<ExchangeInstrumentRecord>, List<DhanSecurityMapping>> {
            val lines = csvText.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.toList()
            if (lines.size < 2) return emptyList<ExchangeInstrumentRecord>() to emptyList()
            val header = splitCsvLine(lines.first()).map { it.uppercase(Locale.US).trim() }

            val idxExch = header.indexOf("SEM_EXM_EXCH_ID")
            val idxSeg = header.indexOf("SEM_SEGMENT")
            val idxSecId = header.indexOf("SEM_SMST_SECURITY_ID")
            val idxInstName = header.indexOf("SEM_INSTRUMENT_NAME")
            val idxTradingSym = header.indexOf("SEM_TRADING_SYMBOL")
            val idxCustomSym = header.indexOf("SEM_CUSTOM_SYMBOL")
            val idxExpiry = header.indexOf("SEM_EXPIRY_DATE")
            val idxStrike = header.indexOf("SEM_STRIKE_PRICE")
            val idxOptType = header.indexOf("SEM_OPTION_TYPE")
            val idxLot = header.indexOf("SEM_LOT_UNITS")
            val idxTick = header.indexOf("SEM_TICK_SIZE")

            if (idxSecId < 0 || idxTradingSym < 0) {
                val standard = ExchangeInstrumentMaster.parseCsv(csvText)
                val mapped = standard.mapNotNull { rec ->
                    val secId = rec.exchangeToken?.toIntOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
                    DhanSecurityMapping(
                        appSymbol = rec.tradingSymbol.uppercase(Locale.US),
                        exchangeSegment = normalizeDhanSegment(rec.exchange, rec.segment, rec.instrumentType),
                        securityId = secId,
                        exchange = rec.exchange,
                        instrumentType = rec.instrumentType,
                        underlyingSymbol = rec.underlyingSymbol,
                        expiryDate = rec.expiryDate,
                        strikePrice = rec.strikePrice,
                        optionType = parseOptionType(rec.instrumentType),
                        lotSize = rec.lotSize,
                        tickSize = rec.tickSize
                    )
                }
                return standard to mapped
            }

            val records = ArrayList<ExchangeInstrumentRecord>(minOf(lines.size, 20000))
            val mappings = ArrayList<DhanSecurityMapping>(minOf(lines.size, 20000))

            for (i in 1 until lines.size) {
                val cols = splitCsvLine(lines[i])
                fun col(idx: Int): String = if (idx in cols.indices) cols[idx].trim() else ""
                val secId = col(idxSecId).toIntOrNull()?.takeIf { it > 0 } ?: continue
                val tradingSym = col(idxTradingSym).ifBlank { continue }
                val exchRaw = col(idxExch).uppercase(Locale.US)
                val segRaw = col(idxSeg).uppercase(Locale.US)
                val instName = col(idxInstName).uppercase(Locale.US)

                // Keep NSE/BSE equities, indices, and F&O contracts only
                val exchange = when {
                    exchRaw == "BSE" -> Exchange.BSE
                    exchRaw == "NSE" -> Exchange.NSE
                    else -> continue
                }
                val dhanSegment = mapDhanCsvSegment(exchange, segRaw, instName) ?: continue
                val optType = parseOptionType(col(idxOptType))
                val expiry = col(idxExpiry).substringBefore(" ").takeIf { it.isNotBlank() && it != "NA" }
                val strike = col(idxStrike).toDoubleOrNull()?.takeIf { it > 0.0 }
                val lot = col(idxLot).toDoubleOrNull()?.toInt()?.takeIf { it > 0 }
                val tick = col(idxTick).toDoubleOrNull()?.takeIf { it > 0.0 }
                val customName = col(idxCustomSym).ifBlank { tradingSym }
                val underlying = extractUnderlying(tradingSym, instName)
                val normalizedType = when {
                    optType == OptionContractType.CE -> "CE"
                    optType == OptionContractType.PE -> "PE"
                    instName.contains("FUT") -> "FUT"
                    instName == "INDEX" || dhanSegment == "IDX_I" -> "INDEX"
                    else -> "EQ"
                }

                records.add(
                    ExchangeInstrumentRecord(
                        exchange = exchange,
                        exchangeToken = secId.toString(),
                        tradingSymbol = tradingSym,
                        providerSymbol = "$dhanSegment:$secId",
                        name = customName,
                        instrumentType = normalizedType,
                        segment = dhanSegment,
                        underlyingSymbol = underlying,
                        expiryDate = expiry,
                        strikePrice = strike,
                        lotSize = lot,
                        tickSize = tick
                    )
                )
                mappings.add(
                    DhanSecurityMapping(
                        appSymbol = tradingSym.uppercase(Locale.US),
                        exchangeSegment = dhanSegment,
                        securityId = secId,
                        exchange = exchange,
                        instrumentType = normalizedType,
                        underlyingSymbol = underlying,
                        expiryDate = expiry,
                        strikePrice = strike,
                        optionType = optType,
                        lotSize = lot,
                        tickSize = tick
                    )
                )
            }
            return records to mappings
        }

        private fun mapDhanCsvSegment(exchange: Exchange, segRaw: String, instName: String): String? {
            if (segRaw == "I" || instName == "INDEX") return "IDX_I"
            return when {
                exchange == Exchange.NSE && (segRaw == "E" || instName == "EQUITY") -> "NSE_EQ"
                exchange == Exchange.BSE && (segRaw == "E" || instName == "EQUITY") -> "BSE_EQ"
                exchange == Exchange.NSE && (segRaw == "D" || instName.startsWith("OPT") || instName.startsWith("FUT")) -> "NSE_FNO"
                exchange == Exchange.BSE && (segRaw == "D" || instName.startsWith("OPT") || instName.startsWith("FUT")) -> "BSE_FNO"
                else -> null
            }
        }

        private fun normalizeDhanSegment(exchange: Exchange, seg: String, instType: String): String {
            val s = seg.uppercase(Locale.US)
            if (s in setOf("IDX_I", "NSE_EQ", "BSE_EQ", "NSE_FNO", "BSE_FNO")) return s
            if (instType.equals("INDEX", true) || instType.equals("IDX", true)) return "IDX_I"
            val isFno = s in setOf("FNO", "NFO", "BFO", "D") ||
                instType.uppercase(Locale.US) in setOf("CE", "PE", "FUT", "OPTIDX", "OPTSTK", "FUTIDX", "FUTSTK")
            return when {
                isFno && exchange == Exchange.BSE -> "BSE_FNO"
                isFno -> "NSE_FNO"
                exchange == Exchange.BSE -> "BSE_EQ"
                else -> "NSE_EQ"
            }
        }

        private fun parseOptionType(raw: String): OptionContractType = when (raw.trim().uppercase(Locale.US)) {
            "CE", "CALL" -> OptionContractType.CE
            "PE", "PUT" -> OptionContractType.PE
            else -> OptionContractType.NONE
        }

        private fun extractUnderlying(tradingSymbol: String, instName: String): String {
            val upper = tradingSymbol.uppercase(Locale.US)
            if (instName == "INDEX") {
                return when {
                    upper.contains("BANK") && upper.contains("NIFTY") -> "BANKNIFTY"
                    upper.contains("FIN") && upper.contains("NIFTY") -> "FINNIFTY"
                    upper.contains("MID") && upper.contains("NIFTY") -> "MIDCPNIFTY"
                    upper.contains("NIFTY") -> "NIFTY"
                    upper.contains("SENSEX") -> "SENSEX"
                    upper.contains("BANKEX") -> "BANKEX"
                    else -> upper
                }
            }
            return upper.substringBefore("-").substringBefore(" ")
        }

        private fun splitCsvLine(line: String): List<String> {
            val result = mutableListOf<String>()
            val sb = StringBuilder()
            var inQuotes = false
            for (ch in line) {
                when {
                    ch == '"' -> inQuotes = !inQuotes
                    ch == ',' && !inQuotes -> {
                        result.add(sb.toString())
                        sb.setLength(0)
                    }
                    else -> sb.append(ch)
                }
            }
            result.add(sb.toString())
            return result
        }
    }

    fun resolveBySymbol(symbol: String): DhanSecurityMapping? {
        val upper = symbol.trim().uppercase(Locale.US)
        if (upper.isEmpty()) return null
        return dhanMappingsBySymbolRef.get()[upper] ?: CORE_VERIFIED_DHAN_IDS[upper]
    }

    fun resolveBySecurityId(securityId: Int): DhanSecurityMapping? {
        return dhanMappingsBySecurityIdRef.get()[securityId]
    }

    fun getCachedRecords(): List<ExchangeInstrumentRecord> = recordsRef.get()

    fun getBreakdown(): InstrumentMasterBreakdown = ExchangeInstrumentMaster.summarize(recordsRef.get())

    fun getLastSyncReport(): InstrumentMasterSyncReport = lastSyncReportRef.get()

    fun getAvailableExpiries(underlyingSymbol: String): List<String> =
        ExchangeInstrumentMaster.extractAvailableExpiries(recordsRef.get(), underlyingSymbol)

    fun getVerifiedLotSize(underlyingSymbol: String): Int? =
        ExchangeInstrumentMaster.findContractsForUnderlying(recordsRef.get(), underlyingSymbol)
            .firstOrNull { it.lotSize != null && it.lotSize > 0 }?.lotSize

    fun resolveNearestFutures(underlyingSymbol: String): DhanSecurityMapping? {
        val rec = ExchangeInstrumentMaster.resolveNearestFuturesContract(recordsRef.get(), underlyingSymbol)
            ?: return null
        val secId = rec.exchangeToken?.toIntOrNull()?.takeIf { it > 0 } ?: return null
        return DhanSecurityMapping(
            appSymbol = rec.tradingSymbol.uppercase(Locale.US),
            exchangeSegment = rec.segment,
            securityId = secId,
            exchange = rec.exchange,
            instrumentType = rec.instrumentType,
            underlyingSymbol = rec.underlyingSymbol,
            expiryDate = rec.expiryDate,
            strikePrice = rec.strikePrice,
            lotSize = rec.lotSize,
            tickSize = rec.tickSize
        )
    }

    /**
     * Loads a parsed CSV payload directly (used by both live sync and unit tests).
     */
    fun ingestCsv(csvText: String, sourceLabel: String = "Official Dhan Scrip Master"): InstrumentMasterSyncReport {
        val (records, mappings) = parseDhanScripMasterCsv(csvText)
        val nowIst = IndianMarketClock.formatIstShort(System.currentTimeMillis())
        if (records.isEmpty()) {
            val report = InstrumentMasterSyncReport(
                success = false,
                totalRecords = 0,
                breakdown = InstrumentMasterBreakdown(),
                syncedAtIst = nowIst,
                sourceLabel = sourceLabel,
                errorMessage = "Dhan instrument master CSV returned 0 valid NSE/BSE records."
            )
            lastSyncReportRef.set(report)
            return report
        }
        recordsRef.set(records)
        val mergedBySymbol = HashMap<String, DhanSecurityMapping>(CORE_VERIFIED_DHAN_IDS)
        val mergedById = HashMap<Int, DhanSecurityMapping>(CORE_VERIFIED_DHAN_IDS.values.associateBy { it.securityId })
        for (m in mappings) {
            mergedBySymbol.putIfAbsent(m.appSymbol, m)
            mergedById.putIfAbsent(m.securityId, m)
        }
        dhanMappingsBySymbolRef.set(mergedBySymbol)
        dhanMappingsBySecurityIdRef.set(mergedById)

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

    /**
     * Downloads the official DhanHQ Scrip Master CSV (or fetches from the Owner's secure Dhan backend).
     */
    fun syncFromOfficialOrBackend(
        backendRestUrl: String? = null,
        accessToken: String? = null,
        clientId: String? = null
    ): Result<InstrumentMasterSyncReport> {
        val targetUrl = if (!backendRestUrl.isNullOrBlank() &&
            backendRestUrl.startsWith("https://", ignoreCase = true) &&
            !backendRestUrl.contains("api.dhan.co", ignoreCase = true)
        ) {
            "${backendRestUrl.trimEnd('/')}/api/v1/instruments"
        } else {
            OFFICIAL_DHAN_SCRIP_MASTER_CSV_URL
        }
        return runCatching {
            val reqBuilder = Request.Builder().url(targetUrl).get()
            if (targetUrl != OFFICIAL_DHAN_SCRIP_MASTER_CSV_URL) {
                if (!accessToken.isNullOrBlank()) reqBuilder.header("Authorization", "Bearer $accessToken")
                if (!clientId.isNullOrBlank()) reqBuilder.header("client-id", clientId)
            }
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("Instrument master HTTP ${resp.code}")
                }
                val body = resp.body?.string().orEmpty()
                val report = ingestCsv(body, if (targetUrl == OFFICIAL_DHAN_SCRIP_MASTER_CSV_URL) "Official Dhan Scrip Master" else "Secure Dhan Backend")
                if (!report.success) error(report.errorMessage ?: "Empty Dhan instrument master")
                report
            }
        }.onFailure { err ->
            lastSyncReportRef.set(
                InstrumentMasterSyncReport(
                    success = false,
                    totalRecords = recordsRef.get().size,
                    breakdown = getBreakdown(),
                    syncedAtIst = IndianMarketClock.formatIstShort(System.currentTimeMillis()),
                    sourceLabel = targetUrl,
                    errorMessage = err.localizedMessage ?: "Failed to sync Dhan instrument master"
                )
            )
        }
    }
}
