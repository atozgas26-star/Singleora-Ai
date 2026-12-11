package com.example.ui.viewmodel

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.SignaloraAiRepository
import com.example.data.firebase.SignaloraRepository
import com.example.data.firebase.StudioAspectRatio
import com.example.data.firebase.StudioImageResolution
import com.example.data.local.LocalAppPreferences
import com.example.data.local.PreferencesRepository
import com.example.data.market.IndianMarketCatalog
import com.example.data.market.MarketDataProvider
import com.example.domain.analysis.AutomaticExitUpdate
import com.example.domain.analysis.AutomaticSignalEngine
import com.example.domain.analysis.PerformanceAnalyticsEngine
import com.example.domain.analysis.PerformanceReport
import com.example.domain.analysis.SignalGeneratorEngine
import com.example.domain.analysis.TechnicalIndicatorEngine
import com.example.domain.model.AdminRoleDoc
import com.example.domain.model.AlertItemDoc
import com.example.domain.model.AuditLogDoc
import com.example.domain.model.AutomaticScanOutcome
import com.example.domain.model.AutomaticScanStatus
import com.example.domain.model.Exchange
import com.example.domain.model.FuturesContract
import com.example.domain.model.IndexOptionEvaluation
import com.example.domain.model.MarketQuote
import com.example.domain.model.MarketSegment
import com.example.domain.model.MarketStatus
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.ProviderTelemetry
import com.example.domain.model.PublishedSignalDoc
import com.example.domain.model.ScannerPreset
import com.example.domain.model.ScannerResult
import com.example.domain.model.SignalRecordDoc
import com.example.domain.model.SignalStatus
import com.example.domain.model.StrikeMoneyness
import com.example.domain.model.SystemConfigDoc
import com.example.domain.model.TechnicalIndicators
import com.example.domain.model.Timeframe
import com.example.domain.model.TrackingMode
import com.example.domain.model.TradingSignal
import com.example.domain.model.UserProfile
import com.example.domain.model.UserRole
import com.example.domain.model.WatchlistDoc
import com.example.domain.time.IndianMarketClock
import com.example.ui.theme.AppThemeMode
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

sealed interface AiVisualState {
    data object Idle : AiVisualState
    data object Loading : AiVisualState
    data class Success(val bitmap: Bitmap, val resolutionLabel: String) : AiVisualState
    data class Error(val message: String) : AiVisualState
}

data class ChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val timestampIst: String
)

data class ScannerFilterState(
    val query: String = "",
    val preset: ScannerPreset = ScannerPreset.ALL,
    val exchangeFilter: Exchange? = null,
    val segmentFilter: MarketSegment? = null,
    val minRiskReward: Double = 0.0,
    val sortDescendingByChange: Boolean = true
)

class SignaloraViewModel(
    private val currentUserId: String,
    private val repository: SignaloraRepository,
    private val marketDataProvider: MarketDataProvider,
    private val aiRepository: SignaloraAiRepository,
    private val prefsRepository: PreferencesRepository
) : ViewModel() {

    companion object {
        private const val TAG = "SignaloraVM"
        private const val STOP_TIMEOUT_MS = 5000L
    }

    // Live IST Clock & Exchange Status
    private val _istClockText = MutableStateFlow(IndianMarketClock.formatIstClock())
    val istClockText: StateFlow<String> = _istClockText.asStateFlow()

    private val _marketStatus = MutableStateFlow(IndianMarketClock.getMarketStatus())
    val marketStatus: StateFlow<MarketStatus> = _marketStatus.asStateFlow()

    // User & System Firestore Streams
    val userProfileState: StateFlow<UiState<UserProfile?>> = repository.observeUserProfile(currentUserId)
        .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
        .catch { err -> emit(unwrapFlowError("profile", err)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val systemConfig: StateFlow<SystemConfigDoc> = repository.observeSystemConfig()
        .catch { err ->
            val fs = generateSequence(err) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fs == null && err is CancellationException) throw err
            emit(SystemConfigDoc())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), SystemConfigDoc())

    val watchlistsState: StateFlow<UiState<List<WatchlistDoc>>> = repository.observeWatchlists(currentUserId)
        .map<List<WatchlistDoc>, UiState<List<WatchlistDoc>>> { UiState.Success(it) }
        .catch { err -> emit(unwrapFlowError("watchlists", err)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val signalHistoryState: StateFlow<UiState<List<SignalRecordDoc>>> = repository.observeSignalRecords(currentUserId)
        .map<List<SignalRecordDoc>, UiState<List<SignalRecordDoc>>> { UiState.Success(it) }
        .catch { err -> emit(unwrapFlowError("signal_records", err)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val publishedSignals: StateFlow<List<PublishedSignalDoc>> = repository.observePublishedSignals()
        .catch { err ->
            val fs = generateSequence(err) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fs == null && err is CancellationException) throw err
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val alerts: StateFlow<List<AlertItemDoc>> = repository.observeAlerts(currentUserId)
        .catch { err ->
            val fs = generateSequence(err) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fs == null && err is CancellationException) throw err
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val localPreferences: StateFlow<LocalAppPreferences> = prefsRepository.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), LocalAppPreferences())

    // Admin Streams
    val adminsList: StateFlow<List<AdminRoleDoc>> = repository.observeAdmins()
        .catch { err ->
            val fs = generateSequence(err) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fs == null && err is CancellationException) throw err
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val allUsersList: StateFlow<List<UserProfile>> = repository.observeAllUsersForSuperAdmin()
        .catch { err ->
            val fs = generateSequence(err) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fs == null && err is CancellationException) throw err
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val auditLogsList: StateFlow<List<AuditLogDoc>> = repository.observeAuditLogs()
        .catch { err ->
            val fs = generateSequence(err) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fs == null && err is CancellationException) throw err
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    // Market Data & Automatic Signal Engine State
    private val _marketQuotes = MutableStateFlow<List<MarketQuote>>(emptyList())
    val marketQuotes: StateFlow<List<MarketQuote>> = _marketQuotes.asStateFlow()

    private val _isRefreshingMarket = MutableStateFlow(false)
    val isRefreshingMarket: StateFlow<Boolean> = _isRefreshingMarket.asStateFlow()

    private val _providerTelemetry = MutableStateFlow(marketDataProvider.getTelemetry())
    val providerTelemetry: StateFlow<ProviderTelemetry> = _providerTelemetry.asStateFlow()

    private val _autoStockSignals = MutableStateFlow<List<TradingSignal>>(emptyList())
    val autoStockSignals: StateFlow<List<TradingSignal>> = _autoStockSignals.asStateFlow()

    private val _autoScanOutcome = MutableStateFlow(
        AutomaticScanOutcome(
            status = AutomaticScanStatus.NO_TRADE,
            bestOpportunity = null,
            candidateSignals = emptyList(),
            noTradeReason = "Scanning NSE & BSE instruments for a validated opportunity...",
            isAutoPausedByProtection = false,
            isLegalGatePending = true
        )
    )
    val autoScanOutcome: StateFlow<AutomaticScanOutcome> = _autoScanOutcome.asStateFlow()

    private val _autoExitAlerts = MutableStateFlow<List<AutomaticExitUpdate>>(emptyList())
    val autoExitAlerts: StateFlow<List<AutomaticExitUpdate>> = _autoExitAlerts.asStateFlow()

    private val _indexOptionEvaluations = MutableStateFlow<List<IndexOptionEvaluation>>(emptyList())
    val indexOptionEvaluations: StateFlow<List<IndexOptionEvaluation>> = _indexOptionEvaluations.asStateFlow()

    private val _allOptionChains = MutableStateFlow<Map<String, OptionChainSnapshot>>(emptyMap())
    val allOptionChains: StateFlow<Map<String, OptionChainSnapshot>> = _allOptionChains.asStateFlow()

    private val _lastAutoScanIst = MutableStateFlow("Starting automatic scanner...")
    val lastAutoScanIst: StateFlow<String> = _lastAutoScanIst.asStateFlow()

    private val _selectedSymbol = MutableStateFlow("NIFTY50")
    val selectedSymbol: StateFlow<String> = _selectedSymbol.asStateFlow()

    private val _selectedTimeframe = MutableStateFlow(Timeframe.DAILY)
    val selectedTimeframe: StateFlow<Timeframe> = _selectedTimeframe.asStateFlow()

    private val _detailQuote = MutableStateFlow<MarketQuote?>(null)
    val detailQuote: StateFlow<MarketQuote?> = _detailQuote.asStateFlow()

    private val _detailIndicators = MutableStateFlow<TechnicalIndicators?>(null)
    val detailIndicators: StateFlow<TechnicalIndicators?> = _detailIndicators.asStateFlow()

    private val _generatedSignal = MutableStateFlow<TradingSignal?>(null)
    val generatedSignal: StateFlow<TradingSignal?> = _generatedSignal.asStateFlow()

    private val _signalStatusNotice = MutableStateFlow<String?>(null)
    val signalStatusNotice: StateFlow<String?> = _signalStatusNotice.asStateFlow()

    private val _aiSignalExplanation = MutableStateFlow<UiState<String>>(UiState.Success(""))
    val aiSignalExplanation: StateFlow<UiState<String>> = _aiSignalExplanation.asStateFlow()

    // Scanner State
    private val _scannerFilter = MutableStateFlow(ScannerFilterState())
    val scannerFilter: StateFlow<ScannerFilterState> = _scannerFilter.asStateFlow()

    private val _scannerResults = MutableStateFlow<List<ScannerResult>>(emptyList())
    val scannerResults: StateFlow<List<ScannerResult>> = _scannerResults.asStateFlow()

    // Derivatives (F&O) State
    private val _selectedDerivativesSymbol = MutableStateFlow("NIFTY50")
    val selectedDerivativesSymbol: StateFlow<String> = _selectedDerivativesSymbol.asStateFlow()

    private val _optionChain = MutableStateFlow<OptionChainSnapshot?>(null)
    val optionChain: StateFlow<OptionChainSnapshot?> = _optionChain.asStateFlow()

    private val _futuresContract = MutableStateFlow<FuturesContract?>(null)
    val futuresContract: StateFlow<FuturesContract?> = _futuresContract.asStateFlow()

    // Performance Report
    private val _selectedTrackingModeFilter = MutableStateFlow<TrackingMode?>(null)
    val selectedTrackingModeFilter: StateFlow<TrackingMode?> = _selectedTrackingModeFilter.asStateFlow()

    // AI Assistant Chat State
    private val _chatMessages = MutableStateFlow(
        listOf(
            ChatMessage(
                id = "welcome",
                isUser = false,
                text = "Namaste! I am SIGNALORA AI ASSISTANT. Ask about NIFTY 50, BANK NIFTY, SENSEX, CE/PE setups, momentum scans, support/resistance, or RSI/MACD. Every reply separates verified market data from AI interpretation.",
                timestampIst = IndianMarketClock.formatIstShort(System.currentTimeMillis())
            )
        )
    )
    val chatMessages: StateFlow<List<ChatMessage>> = _chatMessages.asStateFlow()

    private val _aiChatLoading = MutableStateFlow(false)
    val aiChatLoading: StateFlow<Boolean> = _aiChatLoading.asStateFlow()

    private val _aiChatError = MutableStateFlow<String?>(null)
    val aiChatError: StateFlow<String?> = _aiChatError.asStateFlow()

    // AI Visual Studio State (gemini-nano-banana-3 with 1K/2K/4K resolution)
    private val _selectedResolution = MutableStateFlow(StudioImageResolution.RES_1K)
    val selectedResolution: StateFlow<StudioImageResolution> = _selectedResolution.asStateFlow()

    private val _selectedAspectRatio = MutableStateFlow(StudioAspectRatio.LANDSCAPE)
    val selectedAspectRatio: StateFlow<StudioAspectRatio> = _selectedAspectRatio.asStateFlow()

    private val _visualStudioState = MutableStateFlow<AiVisualState>(AiVisualState.Idle)
    val visualStudioState: StateFlow<AiVisualState> = _visualStudioState.asStateFlow()

    // Toast / Feedback Banner
    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    private val processedOutcomeKeys = mutableSetOf<String>()
    private val persistedAutoSignalKeys = mutableSetOf<String>()

    init {
        startIstClockLoop()
        viewModelScope.launch {
            repository.ensureUserProfileExists()
        }
        viewModelScope.launch {
            systemConfig.collect { cfg ->
                marketDataProvider.updateProviderConfig(cfg.providerMode, cfg.providerBaseUrl)
                _providerTelemetry.value = marketDataProvider.getTelemetry()
            }
        }
        refreshMarketData()
        loadInstrumentDetail("NIFTY50", Timeframe.DAILY)
        loadDerivatives("NIFTY50")
        startAutomaticEngineScheduler()
    }

    private fun startIstClockLoop() {
        viewModelScope.launch {
            while (true) {
                val now = System.currentTimeMillis()
                _istClockText.value = IndianMarketClock.formatIstClock(now)
                _marketStatus.value = IndianMarketClock.getMarketStatus(epochMillis = now)
                delay(1000L)
            }
        }
    }

    private fun startAutomaticEngineScheduler() {
        viewModelScope.launch {
            while (true) {
                val waitSec = systemConfig.value.refreshIntervalSec.coerceIn(20L, 300L)
                delay(waitSec * 1000L)
                if (!systemConfig.value.signalEnginePaused && !_isRefreshingMarket.value) {
                    refreshMarketData()
                }
            }
        }
    }

    fun clearFeedback() {
        _feedbackMessage.value = null
    }

    fun refreshMarketData() {
        viewModelScope.launch {
            _isRefreshingMarket.value = true
            try {
                val quotes = marketDataProvider.fetchBatchQuotes(
                    IndianMarketCatalog.instruments,
                    Timeframe.DAILY
                )
                _marketQuotes.value = quotes
                _providerTelemetry.value = marketDataProvider.getTelemetry()

                // Fetch option chains for all supported Indian index option underlyings
                val chainsMap = coroutineScope {
                    IndianMarketCatalog.optionIndices.map { sym ->
                        async { sym to marketDataProvider.fetchOptionChain(sym) }
                    }.awaitAll().toMap()
                }
                _allOptionChains.value = chainsMap
                _optionChain.value = chainsMap[_selectedDerivativesSymbol.value] ?: _optionChain.value

                runAutomaticEngines(quotes, chainsMap)
                rebuildScannerResults(quotes)
            } finally {
                _isRefreshingMarket.value = false
            }
        }
    }

    private suspend fun runAutomaticEngines(
        quotes: List<MarketQuote>,
        chainsMap: Map<String, OptionChainSnapshot>
    ) {
        val cfg = systemConfig.value
        val now = System.currentTimeMillis()
        val nowIst = IndianMarketClock.formatIstShort(now)
        val todayPrefix = nowIst.substringBefore(",")

        val currentRecords = (signalHistoryState.value as? UiState.Success)?.data.orEmpty()
        val activeRecords = currentRecords.filter { !it.statusEnum().isTerminal() }
        val activeSymbols = activeRecords.map { "${it.symbol}_${it.timeframe}" }.toSet()
        val recentStopLossSymbols = currentRecords
            .filter { it.statusEnum() == SignalStatus.STOP_LOSS_HIT && it.generatedAtIst.startsWith(todayPrefix) }
            .map { it.symbol }
            .toSet()

        val indicatorsBySymbol = withContext(Dispatchers.Default) {
            quotes.mapNotNull { q ->
                if (q.candles.size >= 15) {
                    q.instrument.symbol to TechnicalIndicatorEngine.analyzeAll(q.candles)
                } else null
            }.toMap()
        }

        // 1. Automatic Index Options CE/PE Scan (NIFTY, BANKNIFTY, FINNIFTY, MIDCPNIFTY, SENSEX)
        val moneyness = enumValues<StrikeMoneyness>()
            .firstOrNull { it.name == cfg.preferredMoneyness } ?: StrikeMoneyness.ATM
        val optionEvals = if (cfg.indexOptionsAutoEnabled && !cfg.signalEnginePaused) {
            withContext(Dispatchers.Default) {
                IndianMarketCatalog.optionIndices.mapNotNull { idxSym ->
                    val q = quotes.firstOrNull { it.instrument.symbol == idxSym } ?: return@mapNotNull null
                    AutomaticSignalEngine.evaluateIndexOption(
                        indexQuote = q,
                        optionChain = chainsMap[idxSym],
                        preferredMoneyness = moneyness,
                        minOptionVolume = cfg.minOptionVolume,
                        minOptionOi = cfg.minOptionOi,
                        maxBidAskSpreadPct = cfg.maxBidAskSpreadPct,
                        minConfidenceThreshold = cfg.minConfidenceThreshold.toInt(),
                        minRiskReward = cfg.minRiskReward,
                        nowEpochMillis = now
                    )
                }
            }
        } else emptyList()

        // 2. Capital-Protected Free Mode Scan (enforces 1 best validated opportunity, NO TRADE, anti-martingale, and Legal Compliance Gate)
        val scanOutcome = if (cfg.autoScanEnabled || cfg.signalEnginePaused) {
            withContext(Dispatchers.Default) {
                AutomaticSignalEngine.runProtectedFreeModeScan(
                    quotes = quotes,
                    optionSignals = optionEvals.mapNotNull { it.validatedSignal },
                    timeframe = Timeframe.DAILY,
                    minConfidenceThreshold = cfg.minConfidenceThreshold.toInt(),
                    minRiskReward = cfg.minRiskReward,
                    existingActiveSymbols = activeSymbols,
                    activeOpenSignalsCount = activeRecords.size,
                    recentStopLossSymbols = recentStopLossSymbols,
                    enginePaused = cfg.signalEnginePaused,
                    singleBestSignalOnly = cfg.singleBestSignalOnly,
                    maxRiskPerTradePct = cfg.maxRiskPerTradePct,
                    noTradeOnStaleData = cfg.noTradeOnStaleData,
                    legalComplianceVerified = cfg.legalComplianceVerified,
                    sebiApprovalActive = cfg.sebiApprovalActive,
                    providerMode = cfg.providerMode,
                    nowEpochMillis = now
                )
            }
        } else {
            AutomaticScanOutcome(
                status = AutomaticScanStatus.NO_TRADE,
                bestOpportunity = null,
                candidateSignals = emptyList(),
                noTradeReason = "NO TRADE: Automatic stock scanner is disabled in Super Admin configuration.",
                isAutoPausedByProtection = false,
                isLegalGatePending = !cfg.legalComplianceVerified || !cfg.sebiApprovalActive
            )
        }

        // 3. Automatic Outcome & EXIT Alert Tracking on Open Records (always tracks losses & targets)
        val exitUpdates = withContext(Dispatchers.Default) {
            AutomaticSignalEngine.evaluateActiveRecordOutcomes(
                records = currentRecords,
                latestQuotesBySymbol = quotes.associateBy { it.instrument.symbol },
                indicatorsBySymbol = indicatorsBySymbol,
                nowEpochMillis = now
            )
        }

        _autoScanOutcome.value = scanOutcome
        _autoStockSignals.value = scanOutcome.candidateSignals
        _indexOptionEvaluations.value = optionEvals
        if (exitUpdates.isNotEmpty()) {
            _autoExitAlerts.value = (exitUpdates + _autoExitAlerts.value).distinctBy { "${it.recordId}_${it.newStatus.name}" }.take(25)
        }
        _lastAutoScanIst.value = when (scanOutcome.status) {
            AutomaticScanStatus.PAUSED_BY_ADMIN -> "Paused by Super Admin at $nowIst"
            AutomaticScanStatus.AUTO_PAUSED_DATA_RISK -> "Auto-Paused (Data/Risk Gate) at $nowIst"
            AutomaticScanStatus.NO_TRADE -> "NO TRADE (${quotes.size} scanned) at $nowIst"
            AutomaticScanStatus.LEGAL_GATE_PENDING -> "Compliance Gate Pending (${quotes.size} scanned) at $nowIst"
            AutomaticScanStatus.SIGNAL_READY -> "1 Best Opportunity Validated at $nowIst"
        }

        // Persist outcome updates & notify per granular preferences
        val prefs = localPreferences.value
        for (upd in exitUpdates) {
            val outcomeKey = "${upd.recordId}_${upd.newStatus.name}"
            if (processedOutcomeKeys.add(outcomeKey)) {
                repository.updateSignalStatus(
                    userId = currentUserId,
                    recordId = upd.recordId,
                    newStatus = upd.newStatus,
                    outcomePrice = upd.outcomePrice,
                    outcomeTimestampIst = upd.timestampIst,
                    exitReason = upd.exitReason
                )
                val shouldAlert = when (upd.newStatus) {
                    SignalStatus.TARGET_1_HIT, SignalStatus.TARGET_2_HIT, SignalStatus.TARGET_3_HIT, SignalStatus.TARGET_ACHIEVED -> prefs.alertTargetHit
                    SignalStatus.STOP_LOSS_HIT -> prefs.alertStopLoss
                    SignalStatus.EXIT_ALERT -> prefs.alertExitSignals
                    SignalStatus.EXPIRED -> prefs.alertExpiredSignals
                    else -> false
                }
                if (shouldAlert) {
                    repository.createAlert(
                        userId = currentUserId,
                        symbol = upd.symbol,
                        exchange = upd.exchange,
                        alertType = upd.newStatus.name,
                        targetPrice = upd.outcomePrice,
                        message = upd.exitReason
                    )
                }
            }
        }

        // Only auto-record live actionable recommendation when legal compliance gate & licensed feed are verified
        val existingTodayKeys = currentRecords.map { "${it.symbol}_${it.timeframe}_${it.generatedAtIst.substringBefore(",")}" }.toSet()
        if (scanOutcome.status == AutomaticScanStatus.SIGNAL_READY &&
            cfg.legalComplianceVerified &&
            cfg.sebiApprovalActive &&
            cfg.providerMode == "LICENSED_PROXY"
        ) {
            scanOutcome.bestOpportunity?.let { sig ->
                val key = "${sig.tradingSymbol}_${sig.timeframe.label}_$todayPrefix"
                if (!existingTodayKeys.contains(key) && persistedAutoSignalKeys.add(key)) {
                    repository.saveGeneratedSignal(currentUserId, sig)
                }
            }
        }
    }

    fun loadInstrumentDetail(symbol: String, timeframe: Timeframe = _selectedTimeframe.value) {
        _selectedSymbol.value = symbol
        _selectedTimeframe.value = timeframe
        _generatedSignal.value = null
        _signalStatusNotice.value = null
        _aiSignalExplanation.value = UiState.Success("")

        viewModelScope.launch {
            val inst = IndianMarketCatalog.findBySymbol(symbol) ?: return@launch
            val quote = marketDataProvider.fetchQuote(inst, timeframe)
            _detailQuote.value = quote
            _providerTelemetry.value = marketDataProvider.getTelemetry()

            if (quote.candles.size >= 15) {
                val ind = withContext(Dispatchers.Default) {
                    TechnicalIndicatorEngine.analyzeAll(quote.candles)
                }
                _detailIndicators.value = ind
                evaluateSignalForDetail(quote, timeframe, saveToHistory = false)
            } else {
                _detailIndicators.value = null
                _signalStatusNotice.value = quote.errorMessage
                    ?: "Insufficient historical candles (${quote.candles.size}) for technical indicators."
            }
        }
    }

    fun recordSignalManually(signal: TradingSignal) {
        viewModelScope.launch {
            val res = repository.saveGeneratedSignal(currentUserId, signal)
            _feedbackMessage.value = if (res.isSuccess) {
                "Signal saved to immutable IST history (${signal.actionHeadline()})."
            } else {
                "Failed to save signal: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun generateAndRecordSignal() {
        if (systemConfig.value.signalEnginePaused) {
            _signalStatusNotice.value = "Signal Engine is currently PAUSED by Super Admin."
            return
        }
        val quote = _detailQuote.value ?: return
        val tf = _selectedTimeframe.value
        evaluateSignalForDetail(quote, tf, saveToHistory = true)
    }

    private fun evaluateSignalForDetail(quote: MarketQuote, timeframe: Timeframe, saveToHistory: Boolean) {
        val cfg = systemConfig.value
        if (cfg.signalEnginePaused) {
            _generatedSignal.value = null
            _signalStatusNotice.value = "Signal Engine is PAUSED by Super Admin."
            return
        }
        val result = SignalGeneratorEngine.evaluateSignal(
            quote = quote,
            timeframe = timeframe,
            minConfidenceThreshold = cfg.minConfidenceThreshold.toInt(),
            minRiskReward = cfg.minRiskReward,
            enforceSessionGate = true
        )
        when (result) {
            is SignalGeneratorEngine.SignalGenerationResult.Generated -> {
                _generatedSignal.value = result.signal
                _signalStatusNotice.value = "Deterministic signal calculated at ${result.signal.generatedAtIst}."
                if (saveToHistory) {
                    viewModelScope.launch {
                        val res = repository.saveGeneratedSignal(currentUserId, result.signal)
                        if (res.isSuccess) {
                            _feedbackMessage.value = "Signal recorded to immutable history (${result.signal.signalType.label})."
                        } else {
                            _feedbackMessage.value = "Failed to record signal: ${res.exceptionOrNull()?.message}"
                        }
                    }
                }
            }
            is SignalGeneratorEngine.SignalGenerationResult.Rejected -> {
                _generatedSignal.value = null
                _signalStatusNotice.value = result.reason
            }
        }
    }

    fun explainCurrentSignalWithAi() {
        val signal = _generatedSignal.value ?: _autoStockSignals.value.firstOrNull() ?: return
        explainSpecificSignalWithAi(signal)
    }

    fun explainSpecificSignalWithAi(signal: TradingSignal) {
        viewModelScope.launch {
            _aiSignalExplanation.value = UiState.Loading
            val res = aiRepository.explainSignal(signal)
            _aiSignalExplanation.value = res.fold(
                onSuccess = { UiState.Success(it) },
                onFailure = { UiState.Error(it.localizedMessage ?: "AI explanation failed.") }
            )
        }
    }

    fun updateSignalStatus(recordId: String, status: SignalStatus) {
        viewModelScope.launch {
            val res = repository.updateSignalStatus(
                userId = currentUserId,
                recordId = recordId,
                newStatus = status,
                outcomeTimestampIst = IndianMarketClock.formatIstShort(System.currentTimeMillis())
            )
            _feedbackMessage.value = if (res.isSuccess) {
                "Signal status updated to ${status.label}."
            } else {
                "Update rejected: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    // --- SCANNER ---

    fun updateScannerFilter(transform: (ScannerFilterState) -> ScannerFilterState) {
        val updated = transform(_scannerFilter.value)
        _scannerFilter.value = updated
        viewModelScope.launch {
            prefsRepository.setSavedScannerPreset(updated.preset.name)
        }
    }

    fun filteredScannerResults(results: List<ScannerResult>, filter: ScannerFilterState): List<ScannerResult> {
        return results
            .filter { item ->
                val inst = item.quote.instrument
                val matchesQuery = filter.query.isBlank() ||
                    inst.symbol.contains(filter.query, ignoreCase = true) ||
                    inst.name.contains(filter.query, ignoreCase = true) ||
                    inst.sector.contains(filter.query, ignoreCase = true) ||
                    inst.indexGroup.contains(filter.query, ignoreCase = true)
                val matchesExch = filter.exchangeFilter == null || inst.exchange == filter.exchangeFilter
                val matchesSeg = filter.segmentFilter == null || inst.segment == filter.segmentFilter
                val matchesPreset = filter.preset == ScannerPreset.ALL || item.matchedTags.contains(filter.preset)
                val matchesRr = filter.minRiskReward <= 0.0 || (item.signal?.riskReward ?: 0.0) >= filter.minRiskReward
                matchesQuery && matchesExch && matchesSeg && matchesPreset && matchesRr
            }
            .let { list ->
                if (filter.sortDescendingByChange) {
                    list.sortedByDescending { it.quote.changePercent ?: Double.NEGATIVE_INFINITY }
                } else {
                    list.sortedBy { it.quote.changePercent ?: Double.POSITIVE_INFINITY }
                }
            }
    }

    private suspend fun rebuildScannerResults(quotes: List<MarketQuote>) {
        val cfg = systemConfig.value
        val results = withContext(Dispatchers.Default) {
            quotes.map { quote ->
                if (quote.candles.size >= 15 && quote.lastPrice != null) {
                    val ind = TechnicalIndicatorEngine.analyzeAll(quote.candles)
                    val sigRes = SignalGeneratorEngine.evaluateSignal(
                        quote = quote,
                        timeframe = Timeframe.DAILY,
                        minConfidenceThreshold = cfg.minConfidenceThreshold.toInt(),
                        minRiskReward = cfg.minRiskReward,
                        enforceSessionGate = false
                    )
                    val sig = (sigRes as? SignalGeneratorEngine.SignalGenerationResult.Generated)?.signal
                    val tags = SignalGeneratorEngine.matchScannerPresets(quote, ind, sig)
                    ScannerResult(quote, ind, sig, tags)
                } else {
                    ScannerResult(quote, null, null, emptyList())
                }
            }
        }
        _scannerResults.value = results
    }

    // --- DERIVATIVES ---

    fun loadDerivatives(symbol: String) {
        _selectedDerivativesSymbol.value = symbol
        viewModelScope.launch {
            val chain = marketDataProvider.fetchOptionChain(symbol)
            _optionChain.value = chain
            _allOptionChains.value = _allOptionChains.value + (symbol to chain)
            _futuresContract.value = marketDataProvider.fetchFuturesContract(symbol)
            _providerTelemetry.value = marketDataProvider.getTelemetry()
        }
    }

    // --- WATCHLIST & ALERTS ---

    fun createWatchlist(name: String, symbols: List<String>) {
        viewModelScope.launch {
            val res = repository.saveWatchlist(currentUserId, null, name, symbols)
            _feedbackMessage.value = if (res.isSuccess) "Watchlist created." else res.exceptionOrNull()?.message
        }
    }

    fun toggleSymbolInWatchlist(watchlist: WatchlistDoc, symbol: String) {
        viewModelScope.launch {
            val updated = if (watchlist.symbols.contains(symbol)) {
                watchlist.symbols - symbol
            } else {
                (watchlist.symbols + symbol).take(30)
            }
            repository.saveWatchlist(currentUserId, watchlist.id, watchlist.name, updated)
        }
    }

    fun deleteWatchlist(watchlistId: String) {
        viewModelScope.launch {
            repository.deleteWatchlist(currentUserId, watchlistId)
        }
    }

    fun createPriceAlert(symbol: String, exchange: String, targetPrice: Double) {
        viewModelScope.launch {
            val res = repository.createAlert(
                userId = currentUserId,
                symbol = symbol,
                exchange = exchange,
                alertType = "PRICE_ALERT",
                targetPrice = targetPrice,
                message = "Price alert set for $symbol ($exchange) at ₹${"%.2f".format(targetPrice)}"
            )
            _feedbackMessage.value = if (res.isSuccess) "Price alert saved." else res.exceptionOrNull()?.message
        }
    }

    fun markAlertRead(alertId: String) {
        viewModelScope.launch {
            repository.markAlertRead(currentUserId, alertId)
        }
    }

    fun updateNotificationPrefs(
        buy: Boolean,
        sell: Boolean,
        ceBuy: Boolean,
        peBuy: Boolean,
        target: Boolean,
        sl: Boolean,
        exit: Boolean,
        expired: Boolean,
        session: Boolean
    ) {
        viewModelScope.launch {
            prefsRepository.updateNotificationPrefs(
                buy = buy,
                sell = sell,
                ceBuy = ceBuy,
                peBuy = peBuy,
                target = target,
                sl = sl,
                exit = exit,
                expired = expired,
                session = session
            )
        }
    }

    // --- PERFORMANCE ---

    fun setTrackingModeFilter(mode: TrackingMode?) {
        _selectedTrackingModeFilter.value = mode
    }

    fun computePerformance(records: List<SignalRecordDoc>, mode: TrackingMode?): PerformanceReport {
        return PerformanceAnalyticsEngine.computeReport(records, mode)
    }

    // --- AI ASSISTANT ---

    fun sendAssistantMessage(prompt: String) {
        if (prompt.isBlank()) return
        val trimmed = prompt.trim()
        val nowIst = IndianMarketClock.formatIstShort(System.currentTimeMillis())
        val userMsg = ChatMessage("u_${System.currentTimeMillis()}", true, trimmed, nowIst)
        val priorHistory = _chatMessages.value.takeLast(8).map { msg ->
            (if (msg.isUser) "user" else "model") to msg.text
        }
        _chatMessages.value = _chatMessages.value + userMsg
        _aiChatError.value = null
        _aiChatLoading.value = true

        viewModelScope.launch {
            try {
                aiRepository.streamMarketAssistantReply(
                    userQuestion = trimmed,
                    groundedQuotes = _marketQuotes.value.take(10),
                    history = priorHistory
                ).collect { reply ->
                    val botMsg = ChatMessage(
                        id = "m_${System.currentTimeMillis()}",
                        isUser = false,
                        text = reply,
                        timestampIst = IndianMarketClock.formatIstShort(System.currentTimeMillis())
                    )
                    _chatMessages.value = _chatMessages.value + botMsg
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI Assistant failed", e)
                _aiChatError.value = e.localizedMessage ?: "AI Assistant request failed."
            } finally {
                _aiChatLoading.value = false
            }
        }
    }

    // --- AI VISUAL STUDIO (gemini-nano-banana-3 with 1K / 2K / 4K) ---

    fun setVisualResolution(res: StudioImageResolution) {
        _selectedResolution.value = res
    }

    fun setVisualAspectRatio(ratio: StudioAspectRatio) {
        _selectedAspectRatio.value = ratio
    }

    fun generateMarketVisual(prompt: String) {
        if (prompt.isBlank()) return
        val res = _selectedResolution.value
        val ratio = _selectedAspectRatio.value
        viewModelScope.launch {
            _visualStudioState.value = AiVisualState.Loading
            val result = aiRepository.generateMarketVisual(prompt.trim(), res, ratio)
            _visualStudioState.value = result.fold(
                onSuccess = { bmp -> AiVisualState.Success(bmp, res.label) },
                onFailure = { err -> AiVisualState.Error(err.localizedMessage ?: "Visual generation failed.") }
            )
        }
    }

    // --- PREFERENCES & ADMIN (100% FREE ACCESS MODE) ---

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch {
            prefsRepository.setThemeMode(mode)
            val profile = (userProfileState.value as? UiState.Success)?.data
            if (profile != null) {
                repository.updateUserPreferences(
                    userId = currentUserId,
                    displayName = profile.displayName,
                    sebiRiskAcknowledged = profile.sebiRiskAcknowledged,
                    notificationsEnabled = profile.notificationsEnabled,
                    preferredTheme = mode.name
                )
            }
        }
    }

    fun acknowledgeSebiRisk(acknowledged: Boolean) {
        viewModelScope.launch {
            val profile = (userProfileState.value as? UiState.Success)?.data ?: return@launch
            repository.updateUserPreferences(
                userId = currentUserId,
                displayName = profile.displayName,
                sebiRiskAcknowledged = acknowledged,
                notificationsEnabled = profile.notificationsEnabled,
                preferredTheme = profile.preferredTheme
            )
        }
    }

    fun toggleSignalEnginePaused() {
        val current = systemConfig.value
        val next = current.copy(signalEnginePaused = !current.signalEnginePaused)
        saveSystemConfigAsSuperAdmin(next)
    }

    fun saveSystemConfigAsSuperAdmin(config: SystemConfigDoc) {
        viewModelScope.launch {
            val res = repository.saveSystemConfigAsSuperAdmin(config)
            _feedbackMessage.value = if (res.isSuccess) {
                if (config.signalEnginePaused) "Signal Engine PAUSED globally." else "Free-Mode & Protection configuration saved."
            } else {
                "Admin update failed: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun upsertAdmin(uid: String, email: String, name: String, role: String, status: String) {
        viewModelScope.launch {
            val perms = if (role == UserRole.SUPER_ADMIN.name) {
                listOf("ALL_SUPER_ADMIN")
            } else {
                listOf("VIEW_STATS", "MONITOR_SIGNALS", "MANAGE_SUPPORT")
            }
            val res = repository.upsertAdminAsSuperAdmin(uid, email, name, role, status, perms)
            _feedbackMessage.value = if (res.isSuccess) "Admin role updated." else "Admin update failed: ${res.exceptionOrNull()?.message}"
        }
    }

    fun updateUserRoleAsSuperAdmin(targetUserId: String, role: String) {
        viewModelScope.launch {
            val res = repository.updateUserSubscriptionAsSuperAdmin(targetUserId, "FREE", "INACTIVE", role)
            _feedbackMessage.value = if (res.isSuccess) "User role updated (Free Equal Access preserved)." else res.exceptionOrNull()?.message
        }
    }

    fun publishActiveSignalAsAdmin() {
        val cfg = systemConfig.value
        if (!cfg.legalComplianceVerified || !cfg.sebiApprovalActive || cfg.providerMode != "LICENSED_PROXY") {
            _feedbackMessage.value = "Blocked by Legal Compliance Gate: verify Indian securities-law compliance, SEBI authorization, and licensed market data before publishing live actionable signals."
            return
        }
        val sig = _generatedSignal.value ?: _autoStockSignals.value.firstOrNull() ?: return
        viewModelScope.launch {
            val res = repository.publishSignalAsAdmin(sig, "FREE")
            _feedbackMessage.value = if (res.isSuccess) "Validated free signal published to all users." else res.exceptionOrNull()?.message
        }
    }

    fun deleteAccount(onComplete: () -> Unit) {
        viewModelScope.launch {
            val res = repository.deleteUserAccountRecord(currentUserId)
            if (res.isSuccess) onComplete()
            else _feedbackMessage.value = res.exceptionOrNull()?.message
        }
    }

    private fun unwrapFlowError(streamName: String, error: Throwable): UiState.Error {
        val fsError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (fsError == null && error is CancellationException) throw error
        val root = fsError ?: error
        Log.w(TAG, "Error observing $streamName", root)
        return UiState.Error(root.localizedMessage ?: "Failed to load $streamName")
    }
}
