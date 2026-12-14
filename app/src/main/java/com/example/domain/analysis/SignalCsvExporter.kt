package com.example.domain.analysis

import com.example.domain.time.IndianMarketClock
import java.util.Locale

data class SignalHistoryFilter(
    val symbolQuery: String = "",
    val directionFilter: String = "ALL", // ALL, STRONG BUY, BUY, SELL, STRONG SELL, WAIT
    val timeframeFilter: String = "ALL", // ALL, 5m, 15m, 30m, 1h, 1D
    val dateKeyFilter: String = ""       // Optional yyyy-MM-dd prefix match in IST
)

/**
 * Signal History Filtering, Deduplication & RFC-4180 CSV Exporter.
 * Protects exported CSV cells against spreadsheet formula injection (=, +, -, @).
 */
object SignalCsvExporter {

    private val CSV_HEADERS = listOf(
        "Signal ID",
        "Deduplication Key",
        "Generated At (IST)",
        "Candle Timestamp (IST)",
        "Symbol",
        "Segment",
        "Timeframe",
        "Direction",
        "Lifecycle",
        "Option Contract",
        "Entry Price",
        "Stop Loss",
        "Target 1",
        "Target 2",
        "Target 3",
        "Risk Reward",
        "Rule Confirmation Score (0-100)",
        "Data Quality Status",
        "Data Source",
        "Expires At (IST)",
        "Explanation"
    )

    fun deduplicateHistory(signals: List<FiveMinuteSignal>): List<FiveMinuteSignal> {
        val seen = LinkedHashMap<String, FiveMinuteSignal>()
        for (sig in signals) {
            val key = sig.deduplicationKey.ifBlank { sig.id }
            val existing = seen[key]
            if (existing == null || sig.generatedAtEpochMs >= existing.generatedAtEpochMs) {
                seen[key] = sig
            }
        }
        return seen.values.sortedByDescending { it.generatedAtEpochMs }
    }

    fun filterHistory(
        signals: List<FiveMinuteSignal>,
        filter: SignalHistoryFilter
    ): List<FiveMinuteSignal> {
        val sym = filter.symbolQuery.trim().uppercase(Locale.US)
        val dir = filter.directionFilter.trim().uppercase(Locale.US)
        val tf = filter.timeframeFilter.trim().uppercase(Locale.US)
        val datePrefix = filter.dateKeyFilter.trim()

        return deduplicateHistory(signals).filter { sig ->
            val matchSym = sym.isEmpty() || sig.instrument.symbol.uppercase(Locale.US).contains(sym)
            val matchDir = dir == "ALL" || dir.isEmpty() || sig.action.label.uppercase(Locale.US) == dir
            val matchTf = tf == "ALL" || tf.isEmpty() || sig.timeframe.label.uppercase(Locale.US) == tf
            val matchDate = datePrefix.isEmpty() ||
                IndianMarketClock.formatIstDateKey(sig.generatedAtEpochMs).startsWith(datePrefix)
            matchSym && matchDir && matchTf && matchDate
        }
    }

    fun exportToCsv(signals: List<FiveMinuteSignal>): String {
        val deduped = deduplicateHistory(signals)
        val sb = StringBuilder()
        sb.appendLine(CSV_HEADERS.joinToString(",") { escapeCsvCell(it) })
        for (sig in deduped) {
            val optDesc = if (sig.strikePrice != null && sig.optionType.label.isNotBlank()) {
                "${sig.strikePrice.toInt()} ${sig.optionType.label} (${sig.expiryDateIst.orEmpty()})"
            } else {
                "-"
            }
            val row = listOf(
                sig.id,
                sig.deduplicationKey,
                sig.generatedAtIst,
                sig.candleTimestampIst,
                sig.instrument.symbol,
                sig.segmentLabel,
                sig.timeframe.label,
                sig.action.label,
                sig.lifecycle.label,
                optDesc,
                sig.entryPrice?.toString() ?: "",
                sig.stopLoss?.toString() ?: "",
                sig.target1?.toString() ?: "",
                sig.target2?.toString() ?: "",
                sig.target3?.toString() ?: "",
                sig.riskRewardRatio?.toString() ?: "",
                sig.ruleConfirmationScore.toString(),
                sig.dataQualityStatus.label,
                sig.dataSource,
                sig.expiresAtIst,
                sig.explanation
            )
            sb.appendLine(row.joinToString(",") { escapeCsvCell(it) })
        }
        return sb.toString()
    }

    internal fun escapeCsvCell(raw: String): String {
        val clean = raw.replace("\r", " ").replace("\n", " ")
        val neutralized = if (clean.isNotEmpty() && clean[0] in listOf('=', '+', '-', '@')) {
            "'$clean"
        } else {
            clean
        }
        val escaped = neutralized.replace("\"", "\"\"")
        return "\"$escaped\""
    }
}
