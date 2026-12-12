package com.example.data.market

import com.example.domain.model.Exchange
import java.util.Locale

data class GrowwInstrumentRecord(
    val exchange: Exchange,
    val exchangeToken: String?,
    val tradingSymbol: String,
    val growwSymbol: String,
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
 * Parses and queries Groww's Official Instrument Master CSV
 * (https://growwapi-assets.groww.in/instruments/instrument.csv).
 * Works during Stage A (Free Trial) without paid stream credentials and never invents unavailable contracts.
 */
object GrowwInstrumentMaster {

    const val OFFICIAL_INSTRUMENT_CSV_URL = "https://growwapi-assets.groww.in/instruments/instrument.csv"

    fun toGrowwUnderlying(signaloraSymbol: String): String = when (signaloraSymbol.uppercase(Locale.US)) {
        "NIFTY50", "NIFTY 50", "NIFTY" -> "NIFTY"
        "BANKNIFTY", "NIFTY BANK" -> "BANKNIFTY"
        "FINNIFTY" -> "FINNIFTY"
        "MIDCPNIFTY" -> "MIDCPNIFTY"
        "SENSEX", "BSE SENSEX" -> "SENSEX"
        "BANKEX" -> "BANKEX"
        else -> signaloraSymbol.uppercase(Locale.US)
    }

    fun toGrowwExchange(signaloraSymbol: String, fallback: Exchange = Exchange.NSE): Exchange {
        return when (signaloraSymbol.uppercase(Locale.US)) {
            "SENSEX", "BANKEX" -> Exchange.BSE
            else -> fallback
        }
    }

    fun parseCsv(csvText: String, maxRows: Int = Int.MAX_VALUE): List<GrowwInstrumentRecord> {
        if (csvText.isBlank()) return emptyList()
        val lines = csvText.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()
        if (lines.size < 2) return emptyList()

        val headerCols = splitCsvLine(lines.first()).map { it.lowercase(Locale.US).trim() }
        fun colIndex(vararg names: String): Int {
            for (n in names) {
                val idx = headerCols.indexOf(n)
                if (idx >= 0) return idx
            }
            return -1
        }

        val iExch = colIndex("exchange")
        val iTok = colIndex("exchange_token")
        val iSym = colIndex("trading_symbol", "tradingsymbol", "symbol")
        val iGrowwSym = colIndex("groww_symbol")
        val iName = colIndex("name")
        val iType = colIndex("instrument_type")
        val iSeg = colIndex("segment")
        val iUnderlying = colIndex("underlying_symbol")
        val iExpiry = colIndex("expiry_date")
        val iStrike = colIndex("strike_price")
        val iLot = colIndex("lot_size")
        val iTick = colIndex("tick_size")
        val iBuy = colIndex("buy_allowed")
        val iSell = colIndex("sell_allowed")

        val out = mutableListOf<GrowwInstrumentRecord>()
        for (idx in 1 until lines.size) {
            if (out.size >= maxRows) break
            val cells = splitCsvLine(lines[idx])
            if (cells.size < 3) continue
            fun cell(cIdx: Int): String = if (cIdx in cells.indices) cells[cIdx].trim() else ""

            val exStr = cell(iExch).uppercase(Locale.US)
            val exchange = if (exStr == "BSE") Exchange.BSE else Exchange.NSE
            val sym = cell(iSym)
            val growwSym = cell(iGrowwSym).ifBlank { "$exStr-$sym" }
            if (sym.isBlank() && growwSym.isBlank()) continue

            val strike = cell(iStrike).toDoubleOrNull()?.takeIf { it > 0.0 }
            val lot = cell(iLot).toIntOrNull()?.takeIf { it > 0 }
            val tick = cell(iTick).toDoubleOrNull()?.takeIf { it > 0.0 }
            val buyFlag = cell(iBuy)
            val sellFlag = cell(iSell)

            out.add(
                GrowwInstrumentRecord(
                    exchange = exchange,
                    exchangeToken = cell(iTok).ifBlank { null },
                    tradingSymbol = sym.ifBlank { growwSym },
                    growwSymbol = growwSym,
                    name = cell(iName).ifBlank { sym },
                    instrumentType = cell(iType).ifBlank { "EQ" }.uppercase(Locale.US),
                    segment = cell(iSeg).ifBlank { "CASH" }.uppercase(Locale.US),
                    underlyingSymbol = cell(iUnderlying).ifBlank { null },
                    expiryDate = cell(iExpiry).ifBlank { null },
                    strikePrice = strike,
                    lotSize = lot,
                    tickSize = tick,
                    buyAllowed = buyFlag != "0" && !buyFlag.equals("false", ignoreCase = true),
                    sellAllowed = sellFlag != "0" && !sellFlag.equals("false", ignoreCase = true)
                )
            )
        }
        return out
    }

    fun findContractsForUnderlying(
        records: List<GrowwInstrumentRecord>,
        signaloraSymbol: String
    ): List<GrowwInstrumentRecord> {
        val u = toGrowwUnderlying(signaloraSymbol)
        return records.filter { rec ->
            rec.underlyingSymbol.equals(u, ignoreCase = true) ||
                rec.tradingSymbol.equals(u, ignoreCase = true) ||
                rec.growwSymbol.startsWith("${rec.exchange.name}-$u", ignoreCase = true)
        }
    }

    fun resolveNearestFuturesContract(
        records: List<GrowwInstrumentRecord>,
        signaloraSymbol: String
    ): GrowwInstrumentRecord? {
        return findContractsForUnderlying(records, signaloraSymbol)
            .filter { it.instrumentType == "FUT" || it.growwSymbol.endsWith("-FUT", ignoreCase = true) }
            .sortedBy { it.expiryDate ?: "9999-12-31" }
            .firstOrNull()
    }

    fun summarize(records: List<GrowwInstrumentRecord>): InstrumentMasterBreakdown {
        var nse = 0
        var bse = 0
        var cash = 0
        var fno = 0
        var idx = 0
        for (r in records) {
            if (r.exchange == Exchange.BSE) bse++ else nse++
            when (r.segment.uppercase(Locale.US)) {
                "FNO" -> fno++
                "CASH" -> cash++
            }
            if (r.instrumentType.equals("IDX", ignoreCase = true)) idx++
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

    fun extractAvailableExpiries(
        records: List<GrowwInstrumentRecord>,
        signaloraSymbol: String
    ): List<String> {
        return findContractsForUnderlying(records, signaloraSymbol)
            .mapNotNull { it.expiryDate?.takeIf { d -> d.isNotBlank() } }
            .distinct()
            .sorted()
    }

    private fun splitCsvLine(line: String): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        for (ch in line) {
            when {
                ch == '"' -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> {
                    out.add(sb.toString())
                    sb.clear()
                }
                else -> sb.append(ch)
            }
        }
        out.add(sb.toString())
        return out
    }
}
