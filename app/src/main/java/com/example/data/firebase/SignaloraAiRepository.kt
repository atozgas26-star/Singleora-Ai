package com.example.data.firebase

import android.graphics.Bitmap
import android.util.Log
import com.example.domain.analysis.AutomaticExitUpdate
import com.example.domain.analysis.GlobalBestSignalReport
import com.example.domain.analysis.PerformanceReport
import com.example.domain.analysis.SegmentResearchDecision
import com.example.domain.model.MarketQuote
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.SignalRecordDoc
import com.example.domain.model.TradingSignal
import com.example.domain.time.IndianMarketClock
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ImageSize
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

enum class StudioImageResolution(val label: String, val sdkSize: ImageSize) {
    RES_1K("1K", ImageSize.SIZE_1K),
    RES_2K("2K", ImageSize.SIZE_2K),
    RES_4K("4K", ImageSize.SIZE_4K)
}

enum class StudioAspectRatio(val label: String, val sdkRatio: AspectRatio) {
    SQUARE("1:1", AspectRatio.SQUARE_1x1),
    LANDSCAPE("16:9", AspectRatio.LANDSCAPE_16x9),
    PORTRAIT("9:16", AspectRatio.PORTRAIT_9x16),
    CARD("4:3", AspectRatio.LANDSCAPE_4x3)
}

/**
 * Firebase AI Logic integration for SIGNALORA AI PERSONAL TRADING ASSISTANT,
 * Signal Explainer, and Visual Studio (gemini-nano-banana-2.1).
 */
class SignaloraAiRepository {

    companion object {
        private const val TAG = "SignaloraAiRepo"
        private const val PRIMARY_MODEL = "gemini-4-hydrogen"
        private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
        private const val IMAGE_MODEL = "gemini-nano-banana-2.1"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L
        private const val IMAGE_TIMEOUT_MS = 60_000L

        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_PHRASES = listOf(
            "unavailable", "overloaded", "high demand",
            "resource exhausted", "resource_exhausted",
            "quota", "rate limit", "too many requests", "deadline exceeded"
        )

        /**
         * Builds the verified institutional context passed to the Personal AI Trading Assistant
         * across all three independent market engines, Global Best Signal, option chains, active
         * positions/invalidations, and historical performance.
         */
        fun buildGroundedAssistantContext(
            groundedQuotes: List<MarketQuote>,
            globalReport: GlobalBestSignalReport? = null,
            optionChains: Map<String, OptionChainSnapshot> = emptyMap(),
            activeRecords: List<SignalRecordDoc> = emptyList(),
            exitAlerts: List<AutomaticExitUpdate> = emptyList(),
            performanceReport: PerformanceReport? = null,
            fiveMinuteSignals: List<com.example.domain.analysis.FiveMinuteSignal> = emptyList()
        ): String {
            val nowIst = IndianMarketClock.formatIstClock()
            val marketStatus = IndianMarketClock.getMarketStatus()
            return buildString {
                appendLine("Current IST Time: $nowIst | NSE/BSE Status: ${marketStatus.label}")
                appendLine("Operating Mode: FREE MODE (Official TradingView Widgets + Validated Manual/CSV/Historical) | Signal Timeframe: 5m")
                appendLine("Execution Policy: MANUAL EXECUTION ONLY — SIGNALS ONLY (Broker integration and auto-trading permanently disabled — no guaranteed profits).")
                appendLine()

                if (fiveMinuteSignals.isNotEmpty()) {
                    appendLine("=== 5-MINUTE FREE MODE SIGNALS (BUY / SELL / WAIT) ===")
                    fiveMinuteSignals.take(10).forEach { sig ->
                        val contractLabel = if (sig.strikePrice != null && sig.optionType != com.example.domain.model.OptionContractType.NONE) {
                            "${sig.instrument.symbol} ${sig.strikePrice.toInt()} ${sig.optionType.name} (${sig.expiryDateIst ?: "N/A"})"
                        } else {
                            "${sig.instrument.symbol} (${sig.instrument.exchange.name})"
                        }
                        appendLine(
                            "- $contractLabel | ${sig.timeframe.label} | Action=${sig.action.label} | Score=${sig.ruleConfirmationScore}/100 | " +
                                "Entry=${sig.entryPrice ?: "N/A"} | SL=${sig.stopLoss ?: "N/A"} | T1=${sig.target1 ?: "N/A"} | T2=${sig.target2 ?: "N/A"} | " +
                                "R:R=${sig.riskRewardRatio ?: "N/A"} | Source=${sig.dataSource} (${sig.dataQualityStatus.label}) | CandleIST=${sig.candleTimestampIst} | " +
                                "Note=${sig.waitOrRejectionReason ?: sig.explanation}"
                        )
                    }
                    appendLine()
                }

                if (globalReport != null) {
                    appendLine("=== GLOBAL BEST SIGNAL AI ===")
                    appendLine("Winner: ${globalReport.globalBest.contractHeadline} | Engine: ${globalReport.globalBest.engine.label} | Qualified: ${globalReport.hasQualifiedGlobalTrade}")
                    appendLine("Selection Rationale: ${globalReport.selectionRationale}")
                    appendLine("Market Breadth: ${globalReport.marketBreadthSummary}")
                    appendLine()
                    appendLine("=== THREE INDEPENDENT ENGINE SNAPSHOTS ===")
                    appendSegmentSummary("Engine A (Equity Stocks)", globalReport.equityBest)
                    appendSegmentSummary("Engine B (Stock Options F&O)", globalReport.stockOptionsBest)
                    appendSegmentSummary("Engine C (Index Options F&O)", globalReport.indexOptionsBest)
                    if (globalReport.allIndexEvaluations.isNotEmpty()) {
                        appendLine("6-Index Watch: " + globalReport.allIndexEvaluations.joinToString(" | ") { idx ->
                            "${idx.displayName}: ${idx.decision.label} (${idx.marketDirection}, Conf ${idx.confidenceScore}%, ${idx.freshness.label})"
                        })
                    }
                    if (globalReport.rejectedCandidates.isNotEmpty()) {
                        appendLine("Rejected Candidates (Top 5):")
                        globalReport.rejectedCandidates.take(5).forEach { r ->
                            appendLine("- [${r.engine.shortLabel}] ${r.displayName} (${r.candidateDecision.label}, Conf ${r.confidenceScore}%): ${r.rejectionReason}")
                        }
                    }
                    appendLine()
                }

                if (optionChains.isNotEmpty()) {
                    appendLine("=== OPTION CHAIN SNAPSHOT (OI / ChgOI / Vol / IV / Greeks) ===")
                    optionChains.entries.take(6).forEach { (sym, chain) ->
                        val atm = chain.strikes.firstOrNull()
                        appendLine(
                            "- $sym (${chain.freshness.label}, Expiry=${chain.expiryDateIst}, Lot=${chain.contractLotSize ?: "UNVERIFIED"}, PCR=${chain.pcr ?: "N/A"}, VIX=${chain.indiaVix ?: "N/A"}): " +
                                if (atm != null) {
                                    "Sample Strike ${atm.strikePrice.toInt()} | CE LTP=${atm.callLtp ?: "N/A"} OI=${atm.callOi ?: "N/A"} ChgOI=${atm.callChangeOi ?: "N/A"} IV=${atm.callIv ?: "N/A"} Delta=${atm.callDelta ?: "N/A"} | PE LTP=${atm.putLtp ?: "N/A"} OI=${atm.putOi ?: "N/A"} ChgOI=${atm.putChangeOi ?: "N/A"} IV=${atm.putIv ?: "N/A"} Delta=${atm.putDelta ?: "N/A"}"
                                } else {
                                    chain.statusMessage
                                }
                        )
                    }
                    appendLine()
                }

                appendLine("=== ACTIVE SIGNALS & INVALIDATION MONITOR ===")
                if (activeRecords.isEmpty()) {
                    appendLine("- No open active signals currently tracked.")
                } else {
                    activeRecords.take(6).forEach { rec ->
                        val label = if (rec.strikePrice != null && rec.optionType != "NONE") {
                            "${rec.symbol} ${rec.strikePrice.toInt()} ${rec.optionType}"
                        } else {
                            rec.symbol
                        }
                        appendLine("- $label (${rec.signalType}, Status=${rec.status}): Entry ₹${rec.entryLow}-₹${rec.entryHigh}, SL ₹${rec.stopLoss}, T1 ₹${rec.target1}, T2 ₹${rec.target2}, Generated ${rec.generatedAtIst}")
                    }
                }
                if (exitAlerts.isNotEmpty()) {
                    appendLine("Recent EXIT / Invalidation Alerts:")
                    exitAlerts.take(4).forEach { ex ->
                        appendLine("- ${ex.symbol}: ${ex.newStatus.label} at ₹${ex.outcomePrice} — ${ex.exitReason} (${ex.timestampIst})")
                    }
                }
                appendLine()

                if (performanceReport != null) {
                    appendLine("=== SIGNAL HISTORY & PERFORMANCE ANALYTICS ===")
                    appendLine("Total Signals=${performanceReport.totalSignals}, Active=${performanceReport.activeSignals}, TargetsHit=${performanceReport.targetAchievedCount}, StopLossHit=${performanceReport.stopLossHitCount}, WinRate=${"%.1f".format(performanceReport.winRatePercent)}%, AvgRR=${"%.2f".format(performanceReport.averageRiskReward)}")
                    appendLine()
                }

                appendLine("=== VERIFIED MARKET QUOTES ===")
                if (groundedQuotes.isEmpty()) {
                    appendLine("- No live market quotes loaded yet.")
                } else {
                    for (q in groundedQuotes) {
                        appendLine(
                            "- ${q.instrument.symbol} (${q.instrument.exchange.name}, ${q.instrument.segment.displayName}): " +
                                "LTP=${q.lastPrice ?: "UNAVAILABLE"}, Chg%=${q.changePercent ?: "N/A"}, " +
                                "Open=${q.open ?: "N/A"}, High=${q.high ?: "N/A"}, Low=${q.low ?: "N/A"}, " +
                                "PrevClose=${q.previousClose ?: "N/A"}, Vol=${q.volume ?: "N/A"}, " +
                                "Freshness=${q.freshness.label}, ExchangeTimeIST=${q.exchangeTimestampIst}"
                        )
                    }
                }
            }
        }

        private fun StringBuilder.appendSegmentSummary(label: String, d: SegmentResearchDecision) {
            appendLine(
                "- $label -> ${d.decision.label} | ${d.displayName} (${d.exchange.name}) | Dir=${d.marketDirection} | Conf=${d.confidenceScore}% | " +
                    "Entry=${d.entryPrice ?: "N/A"} | SL=${d.stopLoss ?: "N/A"} | T1=${d.target1 ?: "N/A"} | T2=${d.target2 ?: "N/A"} | " +
                    "R:R=${d.riskReward ?: "N/A"} | Lot=${d.lotSize ?: "N/A"} | Expiry=${d.expiryDateIst ?: "N/A"} | " +
                    "Freshness=${d.freshness.label} | ValidUntil=${d.signalValidityIst} | Reason=${d.reasoning}"
            )
        }
    }

    private val assistantSystemInstruction: Content by lazy {
        content {
            text(
                """
                You are SIGNALORA AI PERSONAL TRADING ASSISTANT, an institutional market research assistant for Indian equities and derivatives (NSE & BSE) operating strictly in IST (Asia/Kolkata).
                You understand all three independent SIGNALORA engines:
                1. Engine A: Equity Stocks (NSE & BSE) — BUY / SELL / NO TRADE
                2. Engine B: Stock Options F&O (eligible NSE/BSE stock derivatives) — BUY CE / BUY PE / NO TRADE
                3. Engine C: Index Options F&O (NIFTY, BANKNIFTY, FINNIFTY, MIDCPNIFTY, SENSEX, BANKEX) — BUY CE / BUY PE / NO TRADE
                Plus the central Global Best Signal AI selector, AI Risk Guardian, active signal invalidation monitor, and signal history analytics.

                Mandatory rules:
                1. Ground EVERY price, OI, Change in OI, Volume, IV, Greeks, entry, stop loss, target, timestamp, and win rate ONLY in the verified context supplied in the prompt.
                2. Explain BUY, SELL, BUY CE, BUY PE, and NO TRADE decisions transparently—including why Global Best Signal won over rejected candidates and any active signal invalidations or risk warnings.
                3. NEVER invent live market prices, option premiums, OI, IV, Greeks, or lot sizes, and NEVER claim delayed or offline data is real-time. If data is UNAVAILABLE or DELAYED, state that clearly.
                4. Organize answers concisely under:
                   - Market Intelligence & Freshness
                   - Segment & Option-Chain Breakdown (OI / IV / Greeks / Levels)
                   - Risk Warnings & Manual Action Notes
                5. Never promise guaranteed profits, zero losses, or guaranteed accuracy. Affirm manual execution only—Owner remains responsible for every trade.
                """.trimIndent()
            )
        }
    }

    private fun createTextModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = assistantSystemInstruction
        )

    private val primaryTextModel by lazy {
        createTextModel(PRIMARY_MODEL, ThinkingLevel.LOW)
    }

    private val fallbackTextModel by lazy {
        createTextModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL)
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryTextModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; falling back to $FALLBACK_MODEL", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary model transient error; falling back to $FALLBACK_MODEL", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackTextModel) }
    }

    fun streamMarketAssistantReply(
        userQuestion: String,
        groundedQuotes: List<MarketQuote>,
        history: List<Pair<String, String>>,
        globalReport: GlobalBestSignalReport? = null,
        optionChains: Map<String, OptionChainSnapshot> = emptyMap(),
        activeRecords: List<SignalRecordDoc> = emptyList(),
        exitAlerts: List<AutomaticExitUpdate> = emptyList(),
        performanceReport: PerformanceReport? = null,
        fiveMinuteSignals: List<com.example.domain.analysis.FiveMinuteSignal> = emptyList()
    ): Flow<String> = flow {
        val contextSummary = buildGroundedAssistantContext(
            groundedQuotes = groundedQuotes,
            globalReport = globalReport,
            optionChains = optionChains,
            activeRecords = activeRecords,
            exitAlerts = exitAlerts,
            performanceReport = performanceReport,
            fiveMinuteSignals = fiveMinuteSignals
        )

        val chatHistory = history.map { (role, msg) ->
            content(role) { text(msg) }
        }

        val fullPrompt = "$contextSummary\nOwner Question: $userQuestion"

        val finalChunks = mutableListOf<String>()
        runWithFallback { model ->
            finalChunks.clear()
            val chat = model.startChat(history = chatHistory)
            chat.sendMessageStream(fullPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    finalChunks.add(delta)
                }
            }
        }
        val combined = finalChunks.joinToString("")
        if (combined.isBlank()) {
            throw IllegalStateException("AI assistant returned an empty response.")
        }
        emit(combined)
    }

    suspend fun explainSignal(signal: TradingSignal): Result<String> {
        return try {
            val ind = signal.indicators
            val prompt = """
                Explain this verified ${signal.instrument.exchange.name} trading signal in concise institutional language:
                Instrument: ${signal.instrument.name} (${signal.instrument.symbol}) | Segment: ${signal.instrument.segment.displayName} | Timeframe: ${signal.timeframe.label}
                Signal: ${signal.signalType.label} | Confidence: ${signal.confidenceScore}% | Risk/Reward: ${signal.riskReward}:1
                Entry Range: ${signal.entryLow} - ${signal.entryHigh} | Stop-Loss: ${signal.stopLoss} | T1: ${signal.target1}, T2: ${signal.target2}, T3: ${signal.target3}
                Generated IST: ${signal.generatedAtIst} | Data Timestamp IST: ${signal.marketDataTimestampIst} | Freshness: ${signal.freshness.label}
                Calculated Indicators: RSI(14)=${"%.2f".format(ind.rsi14)}, MACD=${"%.2f".format(ind.macdLine)} (Sig ${"%.2f".format(ind.macdSignal)}), EMA9=${"%.2f".format(ind.ema9)}, EMA20=${"%.2f".format(ind.ema20)}, EMA50=${"%.2f".format(ind.ema50)}, VWAP=${"%.2f".format(ind.vwap)}, Supertrend=${"%.2f".format(ind.supertrendValue)} (${if (ind.supertrendBullish) "BULLISH" else "BEARISH"}), ADX(14)=${"%.2f".format(ind.adx14)}, ATR(14)=${"%.2f".format(ind.atr14)}, S1=${"%.2f".format(ind.support1)}, R1=${"%.2f".format(ind.resistance1)}.
                Deterministic Rationale: ${signal.technicalExplanation}
            """.trimIndent()

            val responseText = runWithFallback { model ->
                val sb = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    sb.append(chunk.text.orEmpty())
                }
                sb.toString()
            }
            if (responseText.isBlank()) {
                Result.failure(IllegalStateException("AI model returned empty explanation."))
            } else {
                Result.success(responseText)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "explainSignal failed", e)
            Result.failure(e)
        }
    }

    suspend fun explainFiveMinuteSignal(signal: com.example.domain.analysis.FiveMinuteSignal): Result<String> {
        return try {
            val ind = signal.indicatorSnapshot
            val prompt = """
                Explain this verified ${signal.instrument.exchange.name} 5-minute (${signal.timeframe.label}) SIGNALORA AI Free Mode recommendation in clear, concise language:
                Instrument: ${signal.instrument.name} (${signal.instrument.symbol}) | Segment: ${signal.segmentLabel} | Option: ${signal.optionType.name} ${signal.strikePrice?.toInt() ?: ""} ${signal.expiryDateIst ?: ""}
                Recommendation: ${signal.action.label} | Rule Confirmation Score: ${signal.ruleConfirmationScore}/100 | R:R: ${signal.riskRewardRatio ?: "N/A"}
                Entry: ${signal.entryPrice ?: "N/A"} | Stop-Loss: ${signal.stopLoss ?: "N/A"} | T1: ${signal.target1 ?: "N/A"} | T2: ${signal.target2 ?: "N/A"} | T3: ${signal.target3 ?: "N/A"}
                Data Source: ${signal.dataSource} (${signal.dataQualityStatus.label}) | Market Candle IST: ${signal.candleTimestampIst} | Generated IST: ${signal.generatedAtIst}
                Indicators: RSI(14)=${ind.rsi14?.let { "%.2f".format(it) } ?: "N/A"}, MACD=${ind.macdLine?.let { "%.2f".format(it) } ?: "N/A"}, EMA9=${ind.ema9?.let { "%.2f".format(it) } ?: "N/A"}, EMA21=${ind.ema21?.let { "%.2f".format(it) } ?: "N/A"}, EMA50=${ind.ema50?.let { "%.2f".format(it) } ?: "N/A"}, VWAP=${ind.intradayVwap?.let { "%.2f".format(it) } ?: "N/A"}, ADX(14)=${ind.adx14?.let { "%.2f".format(it) } ?: "N/A"}, ATR(14)=${ind.atr14?.let { "%.2f".format(it) } ?: "N/A"}.
                Deterministic Rationale: ${signal.waitOrRejectionReason ?: signal.explanation}
                Rules: Never invent live prices, never claim simulated or historical CSV data is live, and affirm manual execution only (signals only).
            """.trimIndent()

            val responseText = runWithFallback { model ->
                val sb = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    sb.append(chunk.text.orEmpty())
                }
                sb.toString()
            }
            if (responseText.isBlank()) {
                Result.failure(IllegalStateException("AI model returned empty 5-minute signal explanation."))
            } else {
                Result.success(responseText)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "explainFiveMinuteSignal failed", e)
            Result.failure(e)
        }
    }

    suspend fun explainOptionSignal(
        insight: com.example.domain.model.NextBestOptionInsight,
        evaluation: com.example.domain.model.IndexOptionEvaluation?,
        shield: com.example.domain.model.EventShieldStatus?
    ): Result<String> {
        return try {
            val prompt = """
                Provide a crisp, simple-language 4-sentence trader interpretation of this Indian Index Option scan in IST.
                Strictly use ONLY the verified data below. Never invent missing values—say DATA UNAVAILABLE if absent. Never promise profits.
                Index: ${insight.indexName} | Option: ${insight.optionType.label} | Strike: ${insight.strikePrice ?: "DATA UNAVAILABLE"}
                Status: ${insight.status.label} | Reason: ${insight.statusReason}
                Expiry: ${insight.expiryDateIst} | Spot: ${evaluation?.spotPrice ?: "DATA UNAVAILABLE"} | PCR: ${evaluation?.selectedPcr ?: "DATA UNAVAILABLE"}
                OI: ${evaluation?.selectedOi ?: "DATA UNAVAILABLE"} | ChgOI: ${evaluation?.selectedChangeInOi ?: "DATA UNAVAILABLE"} | Vol: ${evaluation?.selectedVolume ?: "DATA UNAVAILABLE"} | IV: ${evaluation?.selectedIv ?: "DATA UNAVAILABLE"} | Spread%: ${evaluation?.selectedSpreadPct ?: "DATA UNAVAILABLE"}
                Entry: ${insight.entryLow ?: "DATA UNAVAILABLE"} - ${insight.entryHigh ?: "DATA UNAVAILABLE"} | SL: ${insight.stopLoss ?: "DATA UNAVAILABLE"} | T1: ${insight.target1 ?: "DATA UNAVAILABLE"} | R:R: ${insight.riskReward ?: "DATA UNAVAILABLE"}
                Event Shield: ${shield?.riskLevel?.label ?: "NORMAL"} (${shield?.summary ?: ""})
            """.trimIndent()

            val responseText = runWithFallback { model ->
                val sb = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    sb.append(chunk.text.orEmpty())
                }
                sb.toString()
            }
            if (responseText.isBlank()) {
                Result.failure(IllegalStateException("AI model returned empty option explanation."))
            } else {
                Result.success(responseText)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "explainOptionSignal failed", e)
            Result.failure(e)
        }
    }

    /**
     * Generates a visual market briefing or chart graphic using gemini-nano-banana-2.1
     * with user-selected 1K / 2K / 4K resolution and aspect ratio.
     */
    suspend fun generateMarketVisual(
        prompt: String,
        resolution: StudioImageResolution,
        aspectRatio: StudioAspectRatio
    ): Result<Bitmap> {
        return try {
            val imageConfig = ImageConfig.builder()
                .setAspectRatio(aspectRatio.sdkRatio)
                .setImageSize(resolution.sdkSize)
                .build()

            val genConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
                this.imageConfig = imageConfig
            }

            val model = Firebase.ai.generativeModel(
                modelName = IMAGE_MODEL,
                generationConfig = genConfig
            )

            val bitmap = withTimeout(IMAGE_TIMEOUT_MS) {
                val response = model.generateContent(prompt)
                response.candidates.firstOrNull()
                    ?.content?.parts?.filterIsInstance<ImagePart>()
                    ?.firstOrNull()?.image
            }

            if (bitmap != null) {
                Result.success(bitmap)
            } else {
                Result.failure(IllegalStateException("Model $IMAGE_MODEL returned no image output."))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Image generation failed ($IMAGE_MODEL, ${resolution.label})", e)
            Result.failure(e)
        }
    }
}
