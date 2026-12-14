package com.example.data.market

import com.example.domain.model.Exchange
import java.util.Locale

data class ExchangeInstrumentRecord(
    val exchange: Exchange,
    val exchangeToken: String?,
    val tradingSymbol: String,
    val providerSymbol: String,
    val name: String,
    val instrumentType: String,
    val segment: String,
    val underlyingSymbol: String?,
    val expiryDate: String?,
    val strikePrice: Double?,
    val lotSize: Int?,
    val tickSize: Double?,
    val buyAllowed: Boolean = true,
    val sellAllowed: Boolean = true
)

data class InstrumentMasterBreakdown(
    val total: Int = 0,
    val nseCount: Int = 0,
    val bseCount: Int = 0,
    val cashCount: Int = 0,
    val fnoCount: Int = 0,
    val indicesCount: Int = 0
)

/**
 * Independent NSE/BSE Exchange Instrument Master parser and normalizer.
 * Supports Cash Equity, Index/Stock Futures, and CE/PE Options without any broker lock-in.
 */
object ExchangeInstrumentMaster {

    fun toExchangeUnderlying(appSymbol: String): String = when (appSymbol.uppercase(Locale.US)) {
        "NIFTY50", "NIFTY", "^NSEI" -> "NIFTY"
        "BANKNIFTY", "NIFTYBANK", "^NSEBANK" -> "BANKNIFTY"
        "FINNIFTY" -> "FINNIFTY"
        "MIDCPNIFTY" -> "MIDCPNIFTY"
        "SENSEX", "^BSESN" -> "SENSEX"
        "BANKEX", "^BSEBANK" -> "BANKEX"
        else -> appSymbol.uppercase(Locale.US)
    }

    fun toPrimaryExchange(appSymbol: String, fallback: Exchange = Exchange.NSE): Exchange =
        when (appSymbol.uppercase(Locale.US)) {
            "SENSEX", "BANKEX" -> Exchange.BSE
            else -> fallback
        }

    fun summarize(records: List<ExchangeInstrumentRecord>): InstrumentMasterBreakdown {
        var nse = 0
        var bse = 0
        var cash = 0
        var fno = 0
        var idx = 0
        for (rec in records) {
            if (rec.exchange == Exchange.BSE) bse++ else nse++
            val segUpper = rec.segment.uppercase(Locale.US)
            val typeUpper = rec.instrumentType.uppercase(Locale.US)
            when {
                typeUpper == "IDX" || typeUpper == "INDEX" -> idx++
                segUpper == "FNO" || segUpper == "NFO" || segUpper == "BFO" ||
                    typeUpper in setOf("CE", "PE", "FUT", "OPTIDX", "OPTSTK", "FUTIDX", "FUTSTK") -> fno++
                else -> cash++
            }
        }
        return InstrumentMasterBreakdown(
            total = records.size,
            nseCount = nse,
            bseCount = bse,
            cashCount = cash,
            fnoCount = fno,
            indicesCount = idx
        )
    }

    fun parseCsv(csvText: String): List<ExchangeInstrumentRecord> {
        val lines = csvText.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.toList()
        if (lines.size < 2) return emptyList()
        val header = splitCsvLine(lines.first()).map { it.lowercase(Locale.US).trim() }
        val idxExchange = header.indexOfFirst { it == "exchange" }
        val idxToken = header.indexOfFirst { it == "exchange_token" || it == "instrument_token" || it == "token" }
        val idxTrading = header.indexOfFirst { it == "trading_symbol" || it == "tradingsymbol" || it == "symbol" }
        val idxProviderSym = header.indexOfFirst { it == "provider_symbol" || it == "instrument_key" }
        val idxName = header.indexOfFirst { it == "name" }
        val idxType = header.indexOfFirst { it == "instrument_type" || it == "type" }
        val idxSegment = header.indexOfFirst { it == "segment" }
        val idxUnderlying = header.indexOfFirst { it == "underlying_symbol" || it == "underlying" }
        val idxExpiry = header.indexOfFirst { it == "expiry_date" || it == "expiry" }
        val idxStrike = header.indexOfFirst { it == "strike_price" || it == "strike" }
        val idxLot = header.indexOfFirst { it == "lot_size" || it == "lotsize" }
        val idxTick = header.indexOfFirst { it == "tick_size" || it == "ticksize" }
        val idxBuy = header.indexOfFirst { it == "buy_allowed" }
        val idxSell = header.indexOfFirst { it == "sell_allowed" }

        val out = ArrayList<ExchangeInstrumentRecord>(lines.size - 1)
        for (i in 1 until lines.size) {
            val cols = splitCsvLine(lines[i])
            fun col(idx: Int): String = if (idx in cols.indices) cols[idx].trim() else ""
            val tradingSym = col(idxTrading)
            if (tradingSym.isBlank()) continue
            val exchStr = col(idxExchange).uppercase(Locale.US)
            val exch = if (exchStr.startsWith("BSE") || exchStr == "BFO") Exchange.BSE else Exchange.NSE
            val seg = col(idxSegment).uppercase(Locale.US).ifBlank { "CASH" }
            val instType = col(idxType).uppercase(Locale.US).ifBlank { "EQ" }
            val provSym = col(idxProviderSym).ifBlank { "${exch.name}:$tradingSym" }
            out.add(
                ExchangeInstrumentRecord(
                    exchange = exch,
                    exchangeToken = col(idxToken).ifBlank { null },
                    tradingSymbol = tradingSym,
                    providerSymbol = provSym,
                    name = col(idxName).ifBlank { tradingSym },
                    instrumentType = instType,
                    segment = seg,
                    underlyingSymbol = col(idxUnderlying).ifBlank { null },
                    expiryDate = col(idxExpiry).ifBlank { null },
                    strikePrice = col(idxStrike).toDoubleOrNull()?.takeIf { it > 0.0 },
                    lotSize = col(idxLot).toDoubleOrNull()?.toInt()?.takeIf { it > 0 },
                    tickSize = col(idxTick).toDoubleOrNull()?.takeIf { it > 0.0 },
                    buyAllowed = col(idxBuy).let { it.isBlank() || it == "1" || it.equals("true", true) },
                    sellAllowed = col(idxSell).let { it.isBlank() || it == "1" || it.equals("true", true) }
                )
            )
        }
        return out
    }

    fun extractAvailableExpiries(
        records: List<ExchangeInstrumentRecord>,
        underlyingAppSymbol: String
    ): List<String> {
        val target = toExchangeUnderlying(underlyingAppSymbol)
        return records.asSequence()
            .filter { rec ->
                val u = rec.underlyingSymbol?.uppercase(Locale.US) ?: ""
                u == target && !rec.expiryDate.isNullOrBlank()
            }
            .mapNotNull { it.expiryDate }
            .distinct()
            .sorted()
            .toList()
    }

    fun findContractsForUnderlying(
        records: List<ExchangeInstrumentRecord>,
        underlyingAppSymbol: String,
        expiryDate: String? = null
    ): List<ExchangeInstrumentRecord> {
        val target = toExchangeUnderlying(underlyingAppSymbol)
        return records.filter { rec ->
            val u = rec.underlyingSymbol?.uppercase(Locale.US) ?: ""
            u == target && (expiryDate.isNullOrBlank() || rec.expiryDate == expiryDate)
        }
    }

    fun resolveNearestFuturesContract(
        records: List<ExchangeInstrumentRecord>,
        underlyingAppSymbol: String
    ): ExchangeInstrumentRecord? {
        val target = toExchangeUnderlying(underlyingAppSymbol)
        return records.asSequence()
            .filter { rec ->
                rec.instrumentType.uppercase(Locale.US).startsWith("FUT") &&
                    (rec.underlyingSymbol.equals(target, true) || rec.tradingSymbol.startsWith(target, true))
            }
            .sortedBy { it.expiryDate ?: "9999-12-31" }
            .firstOrNull()
    }

    fun toExchange(symbol: String, defaultExchange: Exchange = Exchange.NSE): Exchange {
        return when (symbol.trim().uppercase(Locale.US)) {
            "SENSEX", "BANKEX", "BSE500" -> Exchange.BSE
            "NIFTY", "NIFTY50", "BANKNIFTY", "NIFTYBANK", "FINNIFTY", "MIDCPNIFTY", "INDIAVIX" -> Exchange.NSE
            else -> defaultExchange
        }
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
