package com.example.data.market

import com.example.domain.model.BuildupType
import com.example.domain.model.DataFreshness
import com.example.domain.model.DataQualityStatus
import com.example.domain.model.Exchange
import com.example.domain.model.GreeksSource
import com.example.domain.model.Instrument
import com.example.domain.model.MarketCapCategory
import com.example.domain.model.MarketQuote
import com.example.domain.model.MarketSegment
import com.example.domain.model.OhlcCandle
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.OptionChainStrike
import com.example.domain.model.Timeframe
import com.example.domain.model.ValidatedMarketRecord
import com.example.domain.time.IndianMarketClock
import com.example.domain.validation.DataQualityEngine
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class ManualMarketSnapshotInput(
    val symbol: String,
    val exchange: Exchange = Exchange.NSE,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val ltp: Double,
    val volume: Long,
    val timestampEpochSec: Long,
    val timeframe: Timeframe = Timeframe.M5,
    val dataSource: String = "Manual User Snapshot"
)

data class CsvImportResult<T>(
    val success: Boolean,
    val record: ValidatedMarketRecord<T>,
    val rowsImported: Int = 0,
    val errors: List<String> = emptyList()
)

/**
 * Free-First Market Data Importer & In-Memory Validated Store (Phase A).
 *
 * Supports:
 * 1) Manual Market Snapshot input (strictly labeled MANUAL_INPUT, never live)
 * 2) OHLCV CSV Import (Timestamp, Open, High, Low, Close, Volume — strictly validated, rejects corrupt/duplicate/out-of-order rows)
 * 3) User-Provided Option Chain CSV Import (never fabricates missing OI, IV, Greeks, PCR, or LTP)
 *
 * Zero fabricated live prices. Zero scraping of TradingView widgets.
 */
object FreeModeMarketDataImporter {

    private val validatedQuotes = ConcurrentHashMap<String, ValidatedMarketRecord<MarketQuote>>()
    private val validatedOptionChains = ConcurrentHashMap<String, ValidatedMarketRecord<OptionChainSnapshot>>()

    fun clearAll() {
        validatedQuotes.clear()
        validatedOptionChains.clear()
    }

    fun getValidatedQuote(symbol: String): ValidatedMarketRecord<MarketQuote>? =
        validatedQuotes[symbol.trim().uppercase(Locale.US)]

    fun getAllValidatedQuotes(): List<ValidatedMarketRecord<MarketQuote>> =
        validatedQuotes.values.sortedByDescending { it.receivedTimestampEpochMs }

    fun getValidatedOptionChain(symbol: String): ValidatedMarketRecord<OptionChainSnapshot>? =
        validatedOptionChains[symbol.trim().uppercase(Locale.US)]

    fun getAllValidatedOptionChains(): List<ValidatedMarketRecord<OptionChainSnapshot>> =
        validatedOptionChains.values.sortedByDescending { it.receivedTimestampEpochMs }

    fun importManualSnapshot(
        input: ManualMarketSnapshotInput,
        existingCandles: List<OhlcCandle> = emptyList(),
        nowEpochMs: Long = System.currentTimeMillis()
    ): CsvImportResult<MarketQuote> {
        val cleanSymbol = input.symbol.trim().uppercase(Locale.US)
        if (cleanSymbol.isBlank() || !cleanSymbol.matches(Regex("^[A-Z0-9&\\-_]{1,24}$"))) {
            return invalidQuoteResult(cleanSymbol.ifBlank { "UNKNOWN" }, input.exchange.label, input.dataSource, "Invalid or empty symbol.", nowEpochMs)
        }
        if (input.timestampEpochSec <= 0L) {
            return invalidQuoteResult(cleanSymbol, input.exchange.label, input.dataSource, "Invalid timestamp (must be positive epoch seconds).", nowEpochMs)
        }
        if (input.timestampEpochSec > (nowEpochMs / 1000L) + DataQualityEngine.FUTURE_CLOCK_SKEW_TOLERANCE_SEC) {
            return invalidQuoteResult(cleanSymbol, input.exchange.label, input.dataSource, "Timestamp cannot be in the future (Asia/Kolkata check).", nowEpochMs)
        }
        if (!input.ltp.isFinite() || input.ltp <= 0.0) {
            return invalidQuoteResult(cleanSymbol, input.exchange.label, input.dataSource, "LTP must be a finite positive price.", nowEpochMs)
        }

        val candle = OhlcCandle(
            timestampEpochSec = input.timestampEpochSec,
            open = input.open,
            high = input.high,
            low = input.low,
            close = input.close,
            volume = input.volume
        )
        val (validCandle, candleErr) = DataQualityEngine.isValidCandle(candle)
        if (!validCandle) {
            return invalidQuoteResult(cleanSymbol, input.exchange.label, input.dataSource, candleErr ?: "Invalid OHLC values.", nowEpochMs)
        }
        if (input.ltp > input.high + 1e-6 || input.ltp < input.low - 1e-6) {
            return invalidQuoteResult(
                cleanSymbol,
                input.exchange.label,
                input.dataSource,
                "LTP (${input.ltp}) must be within snapshot Low (${input.low}) and High (${input.high}).",
                nowEpochMs
            )
        }

        val instrument = resolveOrBuildInstrument(cleanSymbol, input.exchange)
        val mergedCandles = (existingCandles.filter { it.timestampEpochSec < candle.timestampEpochSec } + candle)
            .sortedBy { it.timestampEpochSec }
        val prevClose = mergedCandles.dropLast(1).lastOrNull()?.close ?: input.open
        val changePct = if (prevClose > 0.0) (((input.ltp - prevClose) / prevClose) * 10000.0).roundToInt() / 100.0 else 0.0
        val tsIst = IndianMarketClock.formatIstShort(input.timestampEpochSec * 1000L)
        val nowIst = IndianMarketClock.formatIstShort(nowEpochMs)
        val cleanSource = input.dataSource.trim().ifBlank { "Manual User Snapshot" }

        val quote = MarketQuote(
            instrument = instrument,
            lastPrice = input.ltp,
            open = input.open,
            high = input.high,
            low = input.low,
            previousClose = prevClose,
            volume = input.volume,
            changePercent = changePct,
            exchangeTimestampEpochSec = input.timestampEpochSec,
            exchangeTimestampIst = tsIst,
            fetchedAtIst = nowIst,
            freshness = DataFreshness.HISTORICAL_EOD,
            sourceLabel = "$cleanSource (MANUAL_INPUT — ${input.timeframe.label})",
            candles = mergedCandles,
            errorMessage = null,
            localReceiptEpochMs = nowEpochMs
        )
        val record = DataQualityEngine.evaluateQuote(
            quote = quote,
            source = cleanSource,
            isManualInput = true,
            nowEpochMs = nowEpochMs
        )
        if (record.status == DataQualityStatus.MANUAL_INPUT) {
            validatedQuotes[cleanSymbol] = record
            return CsvImportResult(success = true, record = record, rowsImported = mergedCandles.size)
        }
        return CsvImportResult(success = false, record = record, rowsImported = 0, errors = listOf(record.validationReason))
    }

    /**
     * Parses and strictly validates OHLCV CSV data:
     * Expected columns: Timestamp, Open, High, Low, Close, Volume
     *
     * Rejects:
     * - Missing fields or blank rows with invalid syntax
     * - Invalid/unparseable timestamps
     * - Negative or zero prices, negative volume
     * - Impossible OHLC relationships (high < max(o,c), low > min(o,c), high < low)
     * - Duplicate candle timestamps
     * - Non-ascending chronological order
     */
    fun importOhlcvCsv(
        symbol: String,
        exchange: Exchange = Exchange.NSE,
        timeframe: Timeframe = Timeframe.M5,
        csvContent: String,
        sourceName: String = "Imported OHLCV CSV",
        nowEpochMs: Long = System.currentTimeMillis()
    ): CsvImportResult<MarketQuote> {
        val cleanSymbol = symbol.trim().uppercase(Locale.US)
        if (cleanSymbol.isBlank() || !cleanSymbol.matches(Regex("^[A-Z0-9&\\-_]{1,24}$"))) {
            return invalidQuoteResult(cleanSymbol.ifBlank { "UNKNOWN" }, exchange.label, sourceName, "Invalid or empty symbol for CSV import.", nowEpochMs)
        }

        val lines = csvContent.lines().map { it.trim() }.filter { it.isNotBlank() }
        if (lines.isEmpty()) {
            return invalidQuoteResult(cleanSymbol, exchange.label, sourceName, "CSV content is empty.", nowEpochMs)
        }

        val firstLower = lines.first().lowercase(Locale.US)
        val dataLines = if (firstLower.contains("timestamp") || firstLower.contains("open") || firstLower.contains("date")) {
            lines.drop(1)
        } else {
            lines
        }

        if (dataLines.isEmpty()) {
            return invalidQuoteResult(cleanSymbol, exchange.label, sourceName, "CSV contains only header with zero OHLCV rows.", nowEpochMs)
        }

        val errors = mutableListOf<String>()
        val candles = mutableListOf<OhlcCandle>()
        val seenTimestamps = HashSet<Long>()
        var lastTimestamp = Long.MIN_VALUE

        dataLines.forEachIndexed { idx, rawLine ->
            val rowNum = idx + 2
            val cols = rawLine.split(",").map { it.trim() }
            if (cols.size < 6) {
                errors += "Row $rowNum: Missing fields (expected 6 columns: Timestamp,Open,High,Low,Close,Volume; found ${cols.size})."
                return@forEachIndexed
            }
            val tsSec = parseTimestampToEpochSec(cols[0])
            if (tsSec == null || tsSec <= 0L) {
                errors += "Row $rowNum: Invalid timestamp '${cols[0]}'."
                return@forEachIndexed
            }
            if (!seenTimestamps.add(tsSec)) {
                errors += "Row $rowNum: Duplicate candle timestamp '${cols[0]}'."
                return@forEachIndexed
            }
            if (lastTimestamp != Long.MIN_VALUE && tsSec < lastTimestamp) {
                errors += "Row $rowNum: Wrong chronological order (${cols[0]} precedes previous row)."
                return@forEachIndexed
            }
            lastTimestamp = tsSec

            val open = cols[1].toDoubleOrNull()
            val high = cols[2].toDoubleOrNull()
            val low = cols[3].toDoubleOrNull()
            val close = cols[4].toDoubleOrNull()
            val volume = cols[5].toDoubleOrNull()?.toLong()

            if (open == null || high == null || low == null || close == null || volume == null) {
                errors += "Row $rowNum: Non-numeric OHLCV field."
                return@forEachIndexed
            }

            val candle = OhlcCandle(
                timestampEpochSec = tsSec,
                open = open,
                high = high,
                low = low,
                close = close,
                volume = volume
            )
            val (ok, reason) = DataQualityEngine.isValidCandle(candle)
            if (!ok) {
                errors += "Row $rowNum: $reason"
                return@forEachIndexed
            }
            candles += candle
        }

        if (errors.isNotEmpty() || candles.isEmpty()) {
            val summary = errors.take(5).joinToString(" | ").ifBlank { "No valid OHLCV rows found." }
            return CsvImportResult(
                success = false,
                record = ValidatedMarketRecord(
                    payload = null,
                    source = sourceName,
                    exchange = exchange.label,
                    instrumentId = cleanSymbol,
                    exchangeTimestampEpochSec = null,
                    receivedTimestampEpochMs = nowEpochMs,
                    dataAgeSec = null,
                    status = DataQualityStatus.INVALID,
                    validationReason = "OHLCV CSV rejected (${errors.size} validation error(s)): $summary"
                ),
                rowsImported = 0,
                errors = errors
            )
        }

        val last = candles.last()
        val prev = candles.dropLast(1).lastOrNull()?.close ?: last.open
        val changePct = if (prev > 0.0) (((last.close - prev) / prev) * 10000.0).roundToInt() / 100.0 else 0.0
        val dayHigh = candles.maxOf { it.high }
        val dayLow = candles.minOf { it.low }
        val totalVol = candles.sumOf { it.volume }
        val instrument = resolveOrBuildInstrument(cleanSymbol, exchange)

        val quote = MarketQuote(
            instrument = instrument,
            lastPrice = last.close,
            open = candles.first().open,
            high = dayHigh,
            low = dayLow,
            previousClose = prev,
            volume = totalVol,
            changePercent = changePct,
            exchangeTimestampEpochSec = last.timestampEpochSec,
            exchangeTimestampIst = IndianMarketClock.formatIstShort(last.timestampEpochSec * 1000L),
            fetchedAtIst = IndianMarketClock.formatIstShort(nowEpochMs),
            freshness = DataFreshness.HISTORICAL_EOD,
            sourceLabel = "$sourceName (HISTORICAL — ${timeframe.label}, ${candles.size} bars)",
            candles = candles,
            errorMessage = null,
            localReceiptEpochMs = nowEpochMs
        )

        val record = DataQualityEngine.evaluateQuote(
            quote = quote,
            source = sourceName,
            isHistoricalDataset = true,
            nowEpochMs = nowEpochMs
        )
        validatedQuotes[cleanSymbol] = record
        return CsvImportResult(
            success = true,
            record = record,
            rowsImported = candles.size,
            errors = emptyList()
        )
    }

    /**
     * Parses user-provided Option Chain CSV.
     * Required columns: Strike, CE_LTP, PE_LTP, CE_OI, PE_OI, CE_CHG_OI, PE_CHG_OI, CE_VOL, PE_VOL, CE_IV, PE_IV, Expiry
     * Optional Greeks columns (12..19): CE_Delta, CE_Gamma, CE_Theta, CE_Vega, PE_Delta, PE_Gamma, PE_Theta, PE_Vega
     *
     * Never fabricates missing OI, IV, Greeks, PCR, or LTP — missing optional cells stay null.
     */
    fun importOptionChainCsv(
        underlyingSymbol: String,
        spotPrice: Double?,
        csvContent: String,
        sourceName: String = "User Option Chain CSV",
        nowEpochMs: Long = System.currentTimeMillis()
    ): CsvImportResult<OptionChainSnapshot> {
        val cleanSymbol = underlyingSymbol.trim().uppercase(Locale.US)
        if (cleanSymbol.isBlank()) {
            return invalidOptionChainResult("UNKNOWN", sourceName, "Underlying symbol is required.", nowEpochMs)
        }
        val lines = csvContent.lines().map { it.trim() }.filter { it.isNotBlank() }
        if (lines.isEmpty()) {
            return invalidOptionChainResult(cleanSymbol, sourceName, "Option Chain CSV is empty.", nowEpochMs)
        }
        val firstLower = lines.first().lowercase(Locale.US)
        val dataLines = if (firstLower.contains("strike") || firstLower.contains("ce_ltp")) {
            lines.drop(1)
        } else {
            lines
        }
        if (dataLines.isEmpty()) {
            return invalidOptionChainResult(cleanSymbol, sourceName, "Option Chain CSV has no strike rows.", nowEpochMs)
        }

        val errors = mutableListOf<String>()
        val strikes = mutableListOf<OptionChainStrike>()
        val seenStrikes = HashSet<Double>()
        var detectedExpiry = ""
        var anyGreeksProvided = false

        dataLines.forEachIndexed { idx, rawLine ->
            val rowNum = idx + 2
            val c = rawLine.split(",").map { it.trim() }
            if (c.size < 12) {
                errors += "Row $rowNum: Expected at least 12 columns (Strike..Expiry); found ${c.size}."
                return@forEachIndexed
            }
            val strike = c[0].toDoubleOrNull()
            if (strike == null || strike <= 0.0) {
                errors += "Row $rowNum: Invalid strike '${c[0]}'."
                return@forEachIndexed
            }
            if (!seenStrikes.add(strike)) {
                errors += "Row $rowNum: Duplicate strike price $strike."
                return@forEachIndexed
            }

            fun optDouble(i: Int): Double? = c.getOrNull(i)?.takeIf { it.isNotBlank() && !it.equals("NA", true) }?.toDoubleOrNull()
            fun optLong(i: Int): Long? = c.getOrNull(i)?.takeIf { it.isNotBlank() && !it.equals("NA", true) }?.toDoubleOrNull()?.toLong()

            val ceLtp = optDouble(1)
            val peLtp = optDouble(2)
            val ceOi = optLong(3)
            val peOi = optLong(4)
            val ceChgOi = optLong(5)
            val peChgOi = optLong(6)
            val ceVol = optLong(7)
            val peVol = optLong(8)
            val ceIv = optDouble(9)
            val peIv = optDouble(10)
            val expiry = c[11]
            if (expiry.isNotBlank() && detectedExpiry.isBlank()) detectedExpiry = expiry

            if ((ceLtp != null && ceLtp < 0.0) || (peLtp != null && peLtp < 0.0)) {
                errors += "Row $rowNum: Negative option LTP rejected."
                return@forEachIndexed
            }
            if ((ceOi != null && ceOi < 0L) || (peOi != null && peOi < 0L)) {
                errors += "Row $rowNum: Negative Open Interest rejected."
                return@forEachIndexed
            }
            if ((ceVol != null && ceVol < 0L) || (peVol != null && peVol < 0L)) {
                errors += "Row $rowNum: Negative Volume rejected."
                return@forEachIndexed
            }
            if ((ceIv != null && ceIv < 0.0) || (peIv != null && peIv < 0.0)) {
                errors += "Row $rowNum: Negative IV rejected."
                return@forEachIndexed
            }

            val ceDelta = optDouble(12)
            val ceGamma = optDouble(13)
            val ceTheta = optDouble(14)
            val ceVega = optDouble(15)
            val peDelta = optDouble(16)
            val peGamma = optDouble(17)
            val peTheta = optDouble(18)
            val peVega = optDouble(19)
            val rowHasGreeks = ceDelta != null || peDelta != null || ceGamma != null || peGamma != null
            if (rowHasGreeks) anyGreeksProvided = true

            strikes += OptionChainStrike(
                strikePrice = strike,
                callLtp = ceLtp,
                callOi = ceOi,
                callChangeOi = ceChgOi,
                callVolume = ceVol,
                callIv = ceIv,
                callBid = null,
                callAsk = null,
                putLtp = peLtp,
                putOi = peOi,
                putChangeOi = peChgOi,
                putVolume = peVol,
                putIv = peIv,
                putBid = null,
                putAsk = null,
                callDelta = ceDelta,
                callGamma = ceGamma,
                callTheta = ceTheta,
                callVega = ceVega,
                putDelta = peDelta,
                putGamma = peGamma,
                putTheta = peTheta,
                putVega = peVega,
                greeksSource = if (rowHasGreeks) GreeksSource.PROVIDER_SUPPLIED else GreeksSource.UNAVAILABLE
            )
        }

        if (errors.isNotEmpty() || strikes.isEmpty()) {
            val msg = errors.take(5).joinToString(" | ").ifBlank { "No valid option strikes found." }
            return CsvImportResult(
                success = false,
                record = ValidatedMarketRecord(
                    payload = null,
                    source = sourceName,
                    exchange = "NSE",
                    instrumentId = cleanSymbol,
                    exchangeTimestampEpochSec = null,
                    receivedTimestampEpochMs = nowEpochMs,
                    dataAgeSec = null,
                    status = DataQualityStatus.INVALID,
                    validationReason = "Option Chain CSV rejected: $msg"
                ),
                rowsImported = 0,
                errors = errors
            )
        }

        val sortedStrikes = strikes.sortedBy { it.strikePrice }
        val totalCallOi = sortedStrikes.sumOf { it.callOi ?: 0L }
        val totalPutOi = sortedStrikes.sumOf { it.putOi ?: 0L }
        val pcr = if (totalCallOi > 0L && totalPutOi > 0L) {
            ((totalPutOi.toDouble() / totalCallOi.toDouble()) * 100.0).roundToInt() / 100.0
        } else null
        val maxPain = HybridIndianMarketDataProvider.calculateMaxPainStrike(sortedStrikes)
        val buildup = when {
            pcr != null && pcr >= 1.15 -> BuildupType.LONG_BUILDUP
            pcr != null && pcr <= 0.80 -> BuildupType.SHORT_BUILDUP
            else -> BuildupType.NEUTRAL
        }

        val snapshot = OptionChainSnapshot(
            underlyingSymbol = cleanSymbol,
            spotPrice = spotPrice?.takeIf { it.isFinite() && it > 0.0 },
            expiryDateIst = detectedExpiry.ifBlank { "User CSV Expiry" },
            pcr = pcr,
            maxPainStrike = maxPain,
            indiaVix = null,
            buildupSummary = buildup,
            strikes = sortedStrikes,
            freshness = DataFreshness.HISTORICAL_EOD,
            timestampIst = IndianMarketClock.formatIstShort(nowEpochMs),
            statusMessage = "User Option Chain CSV loaded (${sortedStrikes.size} strikes, MANUAL_INPUT — not a live exchange feed)",
            exchangeTimestampEpochSec = nowEpochMs / 1000L,
            availableExpiries = listOfNotNull(detectedExpiry.takeIf { it.isNotBlank() }),
            greeksSource = if (anyGreeksProvided) GreeksSource.PROVIDER_SUPPLIED else GreeksSource.UNAVAILABLE
        )

        val record = DataQualityEngine.evaluateOptionChain(
            snapshot = snapshot,
            source = sourceName,
            isUserCsvImport = true,
            nowEpochMs = nowEpochMs
        )
        validatedOptionChains[cleanSymbol] = record
        return CsvImportResult(success = true, record = record, rowsImported = sortedStrikes.size)
    }

    fun parseTimestampToEpochSec(raw: String): Long? {
        val text = raw.trim()
        if (text.isEmpty()) return null

        // Numeric epoch seconds or milliseconds
        text.toLongOrNull()?.let { num ->
            return if (num > 10_000_000_000L) num / 1000L else num
        }

        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd HH:mm",
            "dd-MM-yyyy HH:mm:ss",
            "dd-MM-yyyy HH:mm",
            "yyyy/MM/dd HH:mm:ss",
            "yyyy-MM-dd"
        )
        for (pattern in patterns) {
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.US).apply {
                    isLenient = false
                    timeZone = IndianMarketClock.IST_TIMEZONE
                }.parse(text)?.time
            }.getOrNull()
            if (parsed != null) return parsed / 1000L
        }
        return null
    }

    private fun resolveOrBuildInstrument(symbol: String, exchange: Exchange): Instrument {
        IndianMarketCatalog.findBySymbol(symbol)?.let { return it }
        val isIndex = symbol in setOf("NIFTY", "NIFTY50", "BANKNIFTY", "FINNIFTY", "MIDCPNIFTY", "SENSEX")
        return Instrument(
            symbol = symbol,
            name = "$symbol (${exchange.label})",
            exchange = exchange,
            segment = if (isIndex) MarketSegment.INDEX_OPTIONS else MarketSegment.EQUITY_INTRADAY,
            sector = if (isIndex) "Index" else "NSE Equity",
            marketCap = if (isIndex) MarketCapCategory.INDEX else MarketCapCategory.LARGE_CAP,
            feedTicker = "${exchange.label}:$symbol",
            isIndex = isIndex,
            isFnoEligible = isIndex
        )
    }

    private fun invalidQuoteResult(
        symbol: String,
        exchange: String,
        source: String,
        reason: String,
        nowEpochMs: Long
    ): CsvImportResult<MarketQuote> = CsvImportResult(
        success = false,
        record = ValidatedMarketRecord(
            payload = null,
            source = source,
            exchange = exchange,
            instrumentId = symbol,
            exchangeTimestampEpochSec = null,
            receivedTimestampEpochMs = nowEpochMs,
            dataAgeSec = null,
            status = DataQualityStatus.INVALID,
            validationReason = reason
        ),
        rowsImported = 0,
        errors = listOf(reason)
    )

    private fun invalidOptionChainResult(
        symbol: String,
        source: String,
        reason: String,
        nowEpochMs: Long
    ): CsvImportResult<OptionChainSnapshot> = CsvImportResult(
        success = false,
        record = ValidatedMarketRecord(
            payload = null,
            source = source,
            exchange = "NSE",
            instrumentId = symbol,
            exchangeTimestampEpochSec = null,
            receivedTimestampEpochMs = nowEpochMs,
            dataAgeSec = null,
            status = DataQualityStatus.INVALID,
            validationReason = reason
        ),
        rowsImported = 0,
        errors = listOf(reason)
    )

    /**
     * Explicit user-loadable historical 5-minute CSV template (60 bars) strictly for testing
     * Historical Analysis & 5-Minute Backtesting in Free Mode. Never auto-loaded as live data.
     */
    fun buildSampleHistorical5mCsvTemplate(basePrice: Double = 24200.0): String {
        val sb = StringBuilder()
        sb.appendLine("Timestamp,Open,High,Low,Close,Volume")
        // 2026-04-10 09:15 IST onwards in 5-minute completed candles
        var epochSec = 1775792700L
        var price = basePrice
        for (i in 0 until 65) {
            val drift = when {
                i < 20 -> -4.0 + (i % 3) * 1.5
                i < 42 -> 6.5 + (i % 4) * 2.2
                else -> 11.0 + (i % 3) * 3.0
            }
            val open = (price * 100.0).roundToInt() / 100.0
            val close = ((open + drift) * 100.0).roundToInt() / 100.0
            val high = (max(open, close) + 8.5 + (i % 5) * 1.2).let { (it * 100.0).roundToInt() / 100.0 }
            val low = (min(open, close) - 6.5 - (i % 4) * 1.0).let { (it * 100.0).roundToInt() / 100.0 }
            val vol = 18_000L + (if (i >= 40) 24_000L else 0L) + (i * 420L)
            sb.appendLine("$epochSec,$open,$high,$low,$close,$vol")
            price = close
            epochSec += 300L
        }
        return sb.toString()
    }

    /**
     * Explicit user-loadable Option Chain CSV template for testing Phase A Option Chain analysis.
     */
    fun buildSampleOptionChainCsvTemplate(atmStrike: Int = 24500, expiry: String = "30 Apr 2026"): String {
        val sb = StringBuilder()
        sb.appendLine("Strike,CE_LTP,PE_LTP,CE_OI,PE_OI,CE_CHG_OI,PE_CHG_OI,CE_VOL,PE_VOL,CE_IV,PE_IV,Expiry")
        val strikes = (-4..4).map { atmStrike + it * 50 }
        strikes.forEach { st ->
            val diff = st - atmStrike
            val ceLtp = max(12.0, 145.0 - diff * 0.48).let { (it * 100.0).roundToInt() / 100.0 }
            val peLtp = max(12.0, 138.0 + diff * 0.48).let { (it * 100.0).roundToInt() / 100.0 }
            val ceOi = 185_000L + max(0, diff) * 900L
            val peOi = 235_000L + max(0, -diff) * 950L
            val ceChg = if (diff >= 0) 14_000L else -6_500L
            val peChg = if (diff <= 0) 28_000L else 4_200L
            val ceVol = 92_000L + (500 - kotlin.math.abs(diff)) * 80L
            val peVol = 104_000L + (500 - kotlin.math.abs(diff)) * 85L
            val iv = (13.4 + kotlin.math.abs(diff) * 0.004).let { (it * 100.0).roundToInt() / 100.0 }
            sb.appendLine("$st,$ceLtp,$peLtp,$ceOi,$peOi,$ceChg,$peChg,$ceVol,$peVol,$iv,$iv,$expiry")
        }
        return sb.toString()
    }
}
