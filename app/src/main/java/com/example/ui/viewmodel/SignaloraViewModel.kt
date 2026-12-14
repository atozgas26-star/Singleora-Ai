package com.example.ui.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.AppCheckDiagnosticReport
import com.example.data.firebase.RecordedSignalPerformanceSummary
import com.example.data.firebase.SignalHistoryRepository
import com.example.data.firebase.SignaloraAiRepository
import com.example.data.firebase.SignaloraRepository
import com.example.data.firebase.StudioAspectRatio
import com.example.data.firebase.StudioImageResolution
import com.example.data.firebase.verifyAndRefreshAppCheckToken
import com.example.data.local.LocalAppPreferences
import com.example.data.local.OwnerDataConfiguration
import com.example.data.local.PreferencesRepository
import com.example.data.market.HybridIndianMarketDataProvider
import com.example.data.market.IndependentProviderConfig
import com.example.data.market.IndianMarketCatalog
import com.example.data.market.InstrumentMasterRepository
import com.example.data.market.InstrumentMasterSyncReport
import com.example.data.market.LiveMarketTick
import com.example.data.market.MarketDataProvider
import com.example.data.market.WebSocketFeedMetrics
import com.example.domain.analysis.AutomaticExitUpdate
import com.example.domain.analysis.AutomaticSignalEngine
import com.example.domain.analysis.BacktestAndValidationEngine
import com.example.domain.analysis.BestOpportunitySignal
import com.example.domain.analysis.BestSignalAction
import com.example.domain.analysis.BestSignalSelector
import com.example.domain.analysis.FeedHealthMonitor
import com.example.domain.analysis.FeedHealthReport
import com.example.domain.analysis.FnoDashboardBundle
import com.example.domain.analysis.FnoOptionChainSignalEngine
import com.example.domain.analysis.FnoSignalAction
import com.example.domain.analysis.FuturesAndOptionsIntelligenceEngine
import com.example.domain.analysis.GlobalBestSignalReport
import com.example.domain.analysis.LiveDataValidationEngine
import com.example.domain.analysis.NewsEventShieldEngine
import com.example.domain.analysis.SingleBestFnoSignal
import com.example.domain.analysis.OptionSignalExplainer
import com.example.domain.analysis.PerformanceAnalyticsEngine
import com.example.domain.analysis.PerformanceReport
import com.example.domain.analysis.SignalGeneratorEngine
import com.example.domain.analysis.StrictEvidenceScoringEngine
import com.example.domain.analysis.TechnicalIndicatorEngine
import com.example.domain.analysis.ThreeSegmentGlobalSignalEngine
import com.example.domain.validation.MarketDataValidationReport
import com.example.domain.validation.MarketDataValidator
import com.example.domain.model.AdminRoleDoc
import com.example.domain.model.AlertItemDoc
import com.example.domain.model.AuditLogDoc
import com.example.domain.model.AutomaticScanOutcome
import com.example.domain.model.AutomaticScanStatus
import com.example.domain.model.CapitalProtectionConfig
import com.example.domain.model.CapitalProtectionStatus
import com.example.domain.model.DailyRiskStatus
import com.example.domain.model.DashboardOptionStatus
import com.example.domain.model.DetectedSignalError
import com.example.domain.model.ErrorLogDoc
import com.example.domain.model.EventShieldStatus
import com.example.domain.model.Exchange
import com.example.domain.model.FeedConnectionDashboardState
import com.example.domain.model.FeedConnectionStatus
import com.example.domain.model.FeedHealthLogEntry
import com.example.domain.model.FuturesContract
import com.example.domain.model.FuturesIntelligenceReport
import com.example.domain.model.IndependentMarketProvider
import com.example.domain.model.IndexOptionEvaluation
import com.example.domain.model.LiveProviderDiagnosticsState
import com.example.domain.model.ManualReviewedTradeRecord
import com.example.domain.model.MarketQuote
import com.example.domain.model.MarketSegment
import com.example.domain.model.MarketStatus
import com.example.domain.model.NextBestOptionInsight
import com.example.domain.model.NextBestTradeOpportunity
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.OptionContractType
import com.example.domain.model.ProviderTelemetry
import com.example.domain.model.PublishedSignalDoc
import com.example.domain.model.RbacTier
import com.example.domain.model.ScannerPreset
import com.example.domain.model.ScannerResult
import com.example.domain.model.SignalRecordDoc
import com.example.domain.model.SignalStatus
import com.example.domain.model.SignalType
import com.example.domain.model.StrikeMoneyness
import com.example.domain.model.SystemConfigDoc
import com.example.domain.model.TechnicalIndicators
import com.example.domain.model.Timeframe
import com.example.domain.model.TrackingMode
import com.example.domain.model.TradingSignal
import com.example.domain.model.TwelvePointOptionExplanation
import com.example.domain.model.UserProfile
import com.example.data.firebase.AuthSessionUser
import com.example.data.firebase.FirebaseAuthGateway
import com.example.data.firebase.SignaloraAuthGateway
import com.example.domain.model.UserRole
import com.example.domain.model.WalkForwardBacktestReport
import com.example.domain.model.WatchlistDoc
import com.example.domain.security.AuthSecurityManager
import com.example.domain.time.IndianMarketClock
import com.example.domain.validation.ConfigHistoryEntry
import com.example.domain.validation.SettingsSecurityValidators
import com.example.notifications.SignalAlertChannel
import com.example.notifications.SignalNotificationDispatcher
import com.example.ui.theme.AppThemeMode
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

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
    private val prefsRepository: PreferencesRepository,
    private val notificationDispatcher: SignalNotificationDispatcher? = null,
    private val authEmailOverride: String? = null,
    private val authEmailVerifiedOverride: Boolean? = null,
    private val isNetworkOnlineProvider: () -> Boolean = { true },
    private val networkOnlineFlow: StateFlow<Boolean>? = null,
    private val authGateway: SignaloraAuthGateway = FirebaseAuthGateway(),
    private val ownerDataConfig: OwnerDataConfiguration? = null
) : ViewModel() {

    companion object {
        private const val TAG = "SignaloraVM"
        private const val STOP_TIMEOUT_MS = 5000L

        fun computeRbacTier(
            profile: UserProfile?,
            adminDoc: AdminRoleDoc?,
            authIdentity: Pair<String?, Boolean>
        ): RbacTier {
            val (authEmail, authVerified) = authIdentity
            val isBootstrappedOwner = authEmail != null &&
                authVerified &&
                authEmail.equals(SignaloraRepository.BOOTSTRAPPED_SUPER_ADMIN_EMAIL, ignoreCase = true)
            if (isBootstrappedOwner) return RbacTier.OWNER

            if (adminDoc != null && adminDoc.status.equals("ACTIVE", ignoreCase = true)) {
                when (adminDoc.role.uppercase(Locale.US)) {
                    UserRole.SUPER_ADMIN.name -> return RbacTier.OWNER
                    UserRole.ADMIN.name -> return RbacTier.ADMIN
                    UserRole.STAFF.name -> return RbacTier.STAFF
                }
            }

            return when (profile?.roleEnum()) {
                UserRole.SUPER_ADMIN -> {
                    val profEmail = profile.email.trim()
                    if (authEmail == null && profEmail.equals(SignaloraRepository.BOOTSTRAPPED_SUPER_ADMIN_EMAIL, ignoreCase = true)) {
                        RbacTier.OWNER
                    } else {
                        RbacTier.NON_OWNER
                    }
                }
                UserRole.ADMIN -> RbacTier.ADMIN
                UserRole.STAFF -> RbacTier.STAFF
                else -> RbacTier.NON_OWNER
            }
        }

        fun resolveEffectiveProviderMode(
            selectedMarketProvider: String
        ): String = IndependentMarketProvider.fromId(selectedMarketProvider).id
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

    val myAdminRoleState: StateFlow<AdminRoleDoc?> = repository.observeMyAdminRole(currentUserId)
        .catch { err ->
            val fs = generateSequence(err) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fs == null && err is CancellationException) throw err
            emit(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    private val _authIdentity = MutableStateFlow(readInitialAuthIdentity())

    private val _authSessionUser = MutableStateFlow(runCatching { authGateway.currentSessionUser() }.getOrNull())
    val authSessionUser: StateFlow<AuthSessionUser?> = _authSessionUser.asStateFlow()

    private val _isUpdatingPassword = MutableStateFlow(false)
    val isUpdatingPassword: StateFlow<Boolean> = _isUpdatingPassword.asStateFlow()

    private fun readInitialAuthIdentity(): Pair<String?, Boolean> {
        if (authEmailOverride != null) {
            return authEmailOverride.trim().ifBlank { null } to (authEmailVerifiedOverride ?: false)
        }
        val u = runCatching { Firebase.auth.currentUser }.getOrNull()
        return u?.email?.trim()?.ifBlank { null } to (u?.isEmailVerified ?: false)
    }

    val rbacTier: StateFlow<RbacTier> = combine(
        userProfileState,
        myAdminRoleState,
        _authIdentity
    ) { profileState, adminDoc, authIdentity ->
        val profile = (profileState as? UiState.Success)?.data
        computeRbacTier(profile, adminDoc, authIdentity)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        computeRbacTier(null, null, _authIdentity.value)
    )

    val isOwnerVerified: StateFlow<Boolean> = rbacTier
        .map { it == RbacTier.OWNER }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            rbacTier.value == RbacTier.OWNER
        )

    // Owner-Only Admin Streams (strictly gated on verified Owner RBAC to avoid unauthorized listeners)
    @OptIn(ExperimentalCoroutinesApi::class)
    val adminsList: StateFlow<List<AdminRoleDoc>> = isOwnerVerified
        .flatMapLatest { isOwner ->
            if (!isOwner) {
                flowOf(emptyList())
            } else {
                repository.observeAdmins().catch { err ->
                    val fs = generateSequence(err) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fs == null && err is CancellationException) throw err
                    emit(emptyList())
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val allUsersList: StateFlow<List<UserProfile>> = isOwnerVerified
        .flatMapLatest { isOwner ->
            if (!isOwner) {
                flowOf(emptyList())
            } else {
                repository.observeAllUsersForSuperAdmin().catch { err ->
                    val fs = generateSequence(err) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fs == null && err is CancellationException) throw err
                    emit(emptyList())
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val auditLogsList: StateFlow<List<AuditLogDoc>> = isOwnerVerified
        .flatMapLatest { isOwner ->
            if (!isOwner) {
                flowOf(emptyList())
            } else {
                repository.observeAuditLogs().catch { err ->
                    val fs = generateSequence(err) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fs == null && err is CancellationException) throw err
                    emit(emptyList())
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val errorLogsList: StateFlow<List<ErrorLogDoc>> = isOwnerVerified
        .flatMapLatest { isOwner ->
            if (!isOwner) {
                flowOf(emptyList())
            } else {
                repository.observeErrorLogs().catch { err ->
                    val fs = generateSequence(err) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fs == null && err is CancellationException) throw err
                    emit(emptyList())
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val dailyRiskStatus: StateFlow<DailyRiskStatus> = combine(
        signalHistoryState,
        localPreferences,
        systemConfig
    ) { histState, prefs, cfg ->
        val records = (histState as? UiState.Success)?.data.orEmpty()
        AutomaticSignalEngine.computeDailyRiskStatus(
            records = records,
            userCapitalInr = prefs.userCapitalInr,
            maxRiskPerSignalPct = cfg.maxRiskPerTradePct,
            maxDailyRiskPct = cfg.maxDailyRiskPct
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        AutomaticSignalEngine.computeDailyRiskStatus(emptyList())
    )

    val capitalProtectionStatus: StateFlow<CapitalProtectionStatus> = combine(
        signalHistoryState,
        localPreferences
    ) { histState, prefs ->
        val records = (histState as? UiState.Success)?.data.orEmpty()
        val now = System.currentTimeMillis()
        val todayManual = prefs.manualReviewedTrades.count {
            IndianMarketClock.isTodayIst(it.reviewedAtIst, now)
        }
        StrictEvidenceScoringEngine.evaluateCapitalProtectionStatus(
            config = prefs.capitalProtectionConfig,
            records = records,
            manualTradesTodayCount = todayManual,
            nowEpochMillis = now
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        StrictEvidenceScoringEngine.evaluateCapitalProtectionStatus(CapitalProtectionConfig(), emptyList())
    )

    val manualReviewedTrades: StateFlow<List<ManualReviewedTradeRecord>> = localPreferences
        .map { it.manualReviewedTrades }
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

    private val _allFuturesContracts = MutableStateFlow<Map<String, FuturesContract>>(emptyMap())
    val allFuturesContracts: StateFlow<Map<String, FuturesContract>> = _allFuturesContracts.asStateFlow()

    private val _futuresReports = MutableStateFlow<Map<String, FuturesIntelligenceReport>>(emptyMap())
    val futuresReports: StateFlow<Map<String, FuturesIntelligenceReport>> = _futuresReports.asStateFlow()

    private val _feedConnectionState = MutableStateFlow(
        LiveDataValidationEngine.buildConnectionDashboardState(
            providerMode = systemConfig.value.providerMode,
            endpointConfigured = marketDataProvider.getTelemetry().endpointConfigured,
            telemetry = marketDataProvider.getTelemetry(),
            quotes = emptyList(),
            optionChains = emptyMap(),
            futuresMap = emptyMap(),
            reconnectAttempts = marketDataProvider.getReconnectAttemptCount(),
            instrumentBreakdown = marketDataProvider.getInstrumentMasterBreakdown(),
            diagnosticsState = null
        )
    )
    val feedConnectionState: StateFlow<FeedConnectionDashboardState> = _feedConnectionState.asStateFlow()

    private val _eventShieldStatus = MutableStateFlow(NewsEventShieldEngine.evaluateEventRisk(emptyList()))
    val eventShieldStatus: StateFlow<EventShieldStatus> = _eventShieldStatus.asStateFlow()

    private val _nextBestOptionInsight = MutableStateFlow(
        AutomaticSignalEngine.buildNextBestOptionInsight(emptyList(), isScanning = true)
    )
    val nextBestOptionInsight: StateFlow<NextBestOptionInsight> = _nextBestOptionInsight.asStateFlow()

    private val _nextBestTradeOpportunity = MutableStateFlow<NextBestTradeOpportunity?>(null)
    val nextBestTradeOpportunity: StateFlow<NextBestTradeOpportunity?> = _nextBestTradeOpportunity.asStateFlow()

    private val _globalBestSignalReport = MutableStateFlow(
        ThreeSegmentGlobalSignalEngine.evaluateGlobalBestSignal(
            quotes = emptyList(),
            optionChainsBySymbol = emptyMap(),
            activeRecords = emptyList(),
            eventShield = null,
            enginePaused = false,
            dailyRiskCapReached = false
        )
    )
    val globalBestSignalReport: StateFlow<GlobalBestSignalReport> = _globalBestSignalReport.asStateFlow()

    private val _fnoDashboardBundle = MutableStateFlow(
        FnoOptionChainSignalEngine.buildDashboardBundle(
            selectedSymbol = "NIFTY50",
            quotes = emptyList(),
            optionChains = emptyMap(),
            futuresMap = emptyMap(),
            feedState = _feedConnectionState.value,
            activeRecords = emptyList(),
            eventShield = null,
            enginePaused = false,
            dailyRiskCapReached = false
        )
    )
    val fnoDashboardBundle: StateFlow<FnoDashboardBundle> = _fnoDashboardBundle.asStateFlow()

    private val _appCheckDiagnostic = MutableStateFlow<AppCheckDiagnosticReport?>(null)
    val appCheckDiagnostic: StateFlow<AppCheckDiagnosticReport?> = _appCheckDiagnostic.asStateFlow()

    private val _isCheckingAppCheck = MutableStateFlow(false)
    val isCheckingAppCheck: StateFlow<Boolean> = _isCheckingAppCheck.asStateFlow()

    private val _selectedOpportunityForReview = MutableStateFlow<NextBestTradeOpportunity?>(null)
    val selectedOpportunityForReview: StateFlow<NextBestTradeOpportunity?> = _selectedOpportunityForReview.asStateFlow()

    private val _walkForwardBacktestReport = MutableStateFlow<WalkForwardBacktestReport?>(null)
    val walkForwardBacktestReport: StateFlow<WalkForwardBacktestReport?> = _walkForwardBacktestReport.asStateFlow()

    private val _lastDetectedErrors = MutableStateFlow<List<DetectedSignalError>>(emptyList())
    val lastDetectedErrors: StateFlow<List<DetectedSignalError>> = _lastDetectedErrors.asStateFlow()

    private val _twelvePointOptionExplanation = MutableStateFlow(
        OptionSignalExplainer.buildTwelvePointExplanation(
            insight = _nextBestOptionInsight.value,
            evaluation = null,
            spotQuote = null,
            eventShieldStatus = _eventShieldStatus.value
        )
    )
    val twelvePointOptionExplanation: StateFlow<TwelvePointOptionExplanation> = _twelvePointOptionExplanation.asStateFlow()

    private val _isExplainingOptionAi = MutableStateFlow(false)
    val isExplainingOptionAi: StateFlow<Boolean> = _isExplainingOptionAi.asStateFlow()

    private val _lastOptionAiNarrative = MutableStateFlow<String?>(null)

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

    private val _aiSignalExplanations = MutableStateFlow<Map<String, UiState<String>>>(emptyMap())
    val aiSignalExplanations: StateFlow<Map<String, UiState<String>>> = _aiSignalExplanations.asStateFlow()

    val aiSignalExplanation: StateFlow<UiState<String>> = combine(
        _aiSignalExplanations,
        _generatedSignal
    ) { map, sig ->
        if (sig != null) {
            map[sig.id] ?: UiState.Success("")
        } else {
            map.values.lastOrNull() ?: UiState.Success("")
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UiState.Success(""))

    // Scanner State
    private val _scannerFilter = MutableStateFlow(ScannerFilterState())
    val scannerFilter: StateFlow<ScannerFilterState> = _scannerFilter.asStateFlow()

    private val _scannerResults = MutableStateFlow<List<ScannerResult>>(emptyList())
    val scannerResults: StateFlow<List<ScannerResult>> = _scannerResults.asStateFlow()

    // Derivatives (F&O) State
    private val _selectedDerivativesSymbol = MutableStateFlow("NIFTY50")
    val selectedDerivativesSymbol: StateFlow<String> = _selectedDerivativesSymbol.asStateFlow()

    private val _selectedOptionExpiry = MutableStateFlow<String?>(null)
    val selectedOptionExpiry: StateFlow<String?> = _selectedOptionExpiry.asStateFlow()

    private val _optionChain = MutableStateFlow<OptionChainSnapshot?>(null)
    val optionChain: StateFlow<OptionChainSnapshot?> = _optionChain.asStateFlow()

    private val _futuresContract = MutableStateFlow<FuturesContract?>(null)
    val futuresContract: StateFlow<FuturesContract?> = _futuresContract.asStateFlow()

    private val _instrumentMasterCount = MutableStateFlow(0)
    val instrumentMasterCount: StateFlow<Int> = _instrumentMasterCount.asStateFlow()

    private val _feedHealthLogs = MutableStateFlow<List<FeedHealthLogEntry>>(emptyList())
    val feedHealthLogs: StateFlow<List<FeedHealthLogEntry>> = _feedHealthLogs.asStateFlow()

    private val _liveProviderDiagnostics = MutableStateFlow(LiveProviderDiagnosticsState())
    val liveProviderDiagnostics: StateFlow<LiveProviderDiagnosticsState> = _liveProviderDiagnostics.asStateFlow()

    private val _isLiveServiceRunning = MutableStateFlow(false)
    val isLiveServiceRunning: StateFlow<Boolean> = _isLiveServiceRunning.asStateFlow()

    private val _isNetworkOnline = MutableStateFlow(isNetworkOnlineProvider())
    val isNetworkOnline: StateFlow<Boolean> = _isNetworkOnline.asStateFlow()

    val webSocketMetrics: StateFlow<WebSocketFeedMetrics> = marketDataProvider.webSocketMetrics

    private val fallbackInstrumentMasterRepo = InstrumentMasterRepository()

    private val _dataValidationReport = MutableStateFlow(
        MarketDataValidationReport(
            isValidForActionableSignals = false,
            marketStatus = IndianMarketClock.getMarketStatus(),
            issues = emptyList(),
            validatedAtIst = IndianMarketClock.formatIstShort(System.currentTimeMillis()),
            summary = "FREE MODE ACTIVE: Official TradingView widgets ready. Import Manual Snapshot / OHLCV CSV or configure verified Real-Time provider."
        )
    )
    val dataValidationReport: StateFlow<MarketDataValidationReport> = _dataValidationReport.asStateFlow()

    private val _feedHealthReport = MutableStateFlow(
        FeedHealthReport(
            overallStatus = FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED,
            restApiHealth = "FREE MODE READY",
            webSocketHealth = "OFFLINE (Free Mode)",
            dataApiSubscriptionStatus = "Free Mode active (No API subscription required)",
            tokenExpirationStatus = "Not required in Free Mode",
            instrumentMasterStatus = "Core NSE/BSE IDs loaded",
            feedLatencyMs = 0L,
            lastUpdateAgeSec = null,
            lastSuccessfulUpdateIst = "Free Mode Ready",
            deliveryNote = "Free Mode: Official TradingView widgets + Manual/CSV/Historical (Upgradeable to TrueData or DhanHQ)",
            reconnectionHistory = emptyList(),
            errorLogs = emptyList(),
            isHealthyForLiveTradingResearch = false
        )
    )
    val feedHealthReport: StateFlow<FeedHealthReport> = _feedHealthReport.asStateFlow()

    private val _bestOpportunitySignal = MutableStateFlow(
        BestOpportunitySignal(
            action = BestSignalAction.NO_TRADE,
            instrumentName = "SIGNALORA AI Research Gate",
            instrumentSymbol = "NO_TRADE",
            instrumentType = "NONE",
            generationTimeIst = IndianMarketClock.formatIstShort(System.currentTimeMillis()),
            signalExpiryIst = IndianMarketClock.formatIstShort(System.currentTimeMillis()),
            dataFreshness = com.example.domain.model.DataFreshness.UNAVAILABLE,
            technicalConfirmationSummary = "Import validated Manual/CSV candles or verify Real-Time feed",
            optionsConfirmationSummary = "Import validated Option Chain CSV or verify Real-Time feed",
            volumeConfirmationSummary = "Awaiting validated OHLCV volume data",
            marketStructureSummary = "No directional alignment yet",
            orderFlowProxySummary = "Not available in Free Mode",
            confidenceScore = 0,
            factorBreakdown = emptyList(),
            invalidationConditions = listOf("Import validated OHLCV CSV / Manual Snapshot in Data & CSV or configure verified TrueData/DhanHQ feed."),
            volatilityRiskNote = "Capital preservation active — WAIT / NO TRADE",
            statusReason = "FREE MODE READY: Import validated Manual Snapshot or OHLCV CSV to generate 5-minute deterministic signals."
        )
    )
    val bestOpportunitySignal: StateFlow<BestOpportunitySignal> = _bestOpportunitySignal.asStateFlow()

    val recordedPerformanceSummary: StateFlow<RecordedSignalPerformanceSummary> = signalHistoryState
        .map { state ->
            val docs = (state as? UiState.Success)?.data.orEmpty()
            SignalHistoryRepository.computePerformanceSummary(docs)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), RecordedSignalPerformanceSummary())

    val configHistory: StateFlow<List<ConfigHistoryEntry>> = combine(
        localPreferences,
        auditLogsList
    ) { prefs, audits ->
        val auditEntries = audits.filter { it.category in setOf("SYSTEM", "ADMIN", "AUTH") }.map { a ->
            ConfigHistoryEntry(
                id = a.id,
                timestampIst = IndianMarketClock.formatIstShort(a.createdAt?.toDate()?.time ?: System.currentTimeMillis()),
                section = a.targetPath.ifBlank { a.category },
                actorEmail = a.actorEmail.ifBlank { "Owner" },
                summary = "${a.action}: ${a.details}"
            )
        }
        (prefs.configHistory + auditEntries)
            .distinctBy { it.id }
            .take(50)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val maskedCredentialSummary: StateFlow<String> = combine(
        localPreferences,
        _liveProviderDiagnostics,
        _providerTelemetry
    ) { prefs, diag, tel ->
        val restValid = SettingsSecurityValidators.validateProviderRestUrl(prefs.providerRestBaseUrl, allowBlank = false).isValid
        val wsValid = SettingsSecurityValidators.validateProviderWebSocketUrl(prefs.providerWebSocketUrl, allowBlank = false).isValid
        val providerCfg = buildProviderConfig(prefs)
        val hasApiKey = providerCfg.apiKey.isNotBlank()
        val hasToken = providerCfg.accessToken.isNotBlank() || diag.authStatus.contains("Authenticated", ignoreCase = true)
        val masked = SettingsSecurityValidators.formatMaskedProviderCredentialStatus(
            hasApiKey = hasApiKey,
            hasAccessToken = hasToken,
            hasValidRestUrl = restValid || providerCfg.hasValidRestEndpoint || tel.endpointConfigured,
            hasValidWsUrl = wsValid || providerCfg.hasValidWebSocketEndpoint
        )
        if (prefs.maskSensitiveValuesInUi) masked else "$masked (Secrets Protected)"
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        "Provider Credentials Not Configured"
    )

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

    // AI Visual Studio State (gemini-nano-banana-2.1 with 1K/2K/4K resolution)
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
    private val loggedErrorKeys = mutableSetOf<String>()
    private val dispatchedNotificationKeys = mutableSetOf<String>()
    private var previousFeedStatus: FeedConnectionStatus? = null
    private var previousMarketStatus: MarketStatus? = null
    private var cumulativeScanned = 0L
    private var cumulativeGenerated = 0L
    private var cumulativeRejected = 0L
    private val uiEventSeq = AtomicInteger(0)

    private var lastTickAiEvalMs = 0L

    private fun effectiveProviderMode(prefs: LocalAppPreferences): String =
        resolveEffectiveProviderMode(prefs.selectedMarketProvider)

    private fun buildProviderConfig(prefs: LocalAppPreferences): IndependentProviderConfig {
        val vault = ownerDataConfig?.load()
        val buildRestUrl = runCatching { com.example.BuildConfig.MARKET_DATA_REST_URL }.getOrDefault("").trim()
            .takeUnless { it.isBlank() || it == "MARKET_DATA_REST_URL_DEFAULT_VALUE" }.orEmpty()
        val buildWsUrl = runCatching { com.example.BuildConfig.MARKET_DATA_WS_URL }.getOrDefault("").trim()
            .takeUnless { it.isBlank() || it == "MARKET_DATA_WS_URL_DEFAULT_VALUE" }.orEmpty()
        val buildBackendRest = runCatching { com.example.BuildConfig.MARKET_DATA_BACKEND_REST_URL }.getOrDefault("").trim()
            .takeUnless { it.isBlank() || it == "MARKET_DATA_BACKEND_REST_URL_DEFAULT_VALUE" }.orEmpty()
        val buildBackendWs = runCatching { com.example.BuildConfig.MARKET_DATA_BACKEND_WS_URL }.getOrDefault("").trim()
            .takeUnless { it.isBlank() || it == "MARKET_DATA_BACKEND_WS_URL_DEFAULT_VALUE" }.orEmpty()
        val buildAccessToken = runCatching { com.example.BuildConfig.MARKET_DATA_ACCESS_TOKEN }.getOrDefault("").trim()
            .takeUnless { it.isBlank() || it == "MARKET_DATA_ACCESS_TOKEN_DEFAULT_VALUE" }.orEmpty()
        val buildClientId = runCatching { com.example.BuildConfig.MARKET_DATA_CLIENT_ID }.getOrDefault("").trim()
            .takeUnless { it.isBlank() || it == "MARKET_DATA_CLIENT_ID_DEFAULT_VALUE" }.orEmpty()

        val rawRest = prefs.providerRestBaseUrl.ifBlank { vault?.restBaseUrl.orEmpty() }.ifBlank { buildRestUrl }
        val rawWs = prefs.providerWebSocketUrl.ifBlank { vault?.webSocketUrl.orEmpty() }.ifBlank { buildWsUrl }
        val selectedProviderEnum = IndependentMarketProvider.fromId(prefs.selectedMarketProvider)
        val isTrueDataHost = rawRest.contains("truedata.in", ignoreCase = true) || rawWs.contains("truedata.in", ignoreCase = true)
        val isCustomBackendRest = rawRest.startsWith("https://", ignoreCase = true) &&
            !rawRest.contains("api.dhan.co", ignoreCase = true) &&
            !isTrueDataHost
        val isCustomBackendWs = rawWs.startsWith("wss://", ignoreCase = true) &&
            !rawWs.contains("api-feed.dhan.co", ignoreCase = true) &&
            !isTrueDataHost

        val effectiveBackendRest = if (selectedProviderEnum == IndependentMarketProvider.FREE_MODE ||
            selectedProviderEnum == IndependentMarketProvider.TRUEDATA_FUTURE
        ) {
            ""
        } else {
            vault?.backendRestUrl?.ifBlank { null }
                ?: if (isCustomBackendRest) rawRest else buildBackendRest
        }
        val effectiveBackendWs = if (selectedProviderEnum == IndependentMarketProvider.FREE_MODE ||
            selectedProviderEnum == IndependentMarketProvider.TRUEDATA_FUTURE
        ) {
            ""
        } else {
            vault?.backendWsUrl?.ifBlank { null }
                ?: if (isCustomBackendWs) rawWs else buildBackendWs
        }

        val providerId = when {
            selectedProviderEnum == IndependentMarketProvider.FREE_MODE -> IndependentMarketProvider.FREE_MODE.id
            selectedProviderEnum == IndependentMarketProvider.TRUEDATA_FUTURE -> IndependentMarketProvider.TRUEDATA_FUTURE.id
            effectiveBackendRest.isNotBlank() || effectiveBackendWs.isNotBlank() ||
                selectedProviderEnum == IndependentMarketProvider.DHAN_SECURE_BACKEND ->
                IndependentMarketProvider.DHAN_SECURE_BACKEND.id
            else -> selectedProviderEnum.id
        }

        val resolvedClientId = vault?.clientId?.ifBlank { null }
            ?: prefs.providerClientId.ifBlank { buildClientId }
        val resolvedToken = vault?.accessToken?.ifBlank { null }
            ?: prefs.providerAccessToken.ifBlank { buildAccessToken }

        val defaultRest = if (providerId == IndependentMarketProvider.TRUEDATA_FUTURE.id) {
            IndependentMarketProvider.TRUEDATA_FUTURE.defaultRestBaseUrl
        } else {
            IndependentMarketProvider.DHAN_HQ_LIVE.defaultRestBaseUrl
        }
        val defaultWs = if (providerId == IndependentMarketProvider.TRUEDATA_FUTURE.id) {
            IndependentMarketProvider.TRUEDATA_FUTURE.defaultWebSocketUrl
        } else {
            IndependentMarketProvider.DHAN_HQ_LIVE.defaultWebSocketUrl
        }

        return IndependentProviderConfig(
            providerId = providerId,
            restBaseUrl = if (isCustomBackendRest) defaultRest else rawRest.ifBlank { defaultRest },
            webSocketUrl = if (isCustomBackendWs) defaultWs else rawWs.ifBlank { defaultWs },
            apiKey = "",
            accessToken = resolvedToken,
            clientId = resolvedClientId,
            backendRestUrl = effectiveBackendRest,
            backendWsUrl = effectiveBackendWs
        )
    }

    private fun buildSubscribedSymbols(): Set<String> {
        val core = listOf("NIFTY50", "BANKNIFTY", "FINNIFTY", "SENSEX", "MIDCPNIFTY", "BANKEX")
        val fnoEquities = listOf("RELIANCE", "HDFCBANK", "ICICIBANK", "SBIN", "TCS", "INFY", "BHARTIARTL", "LT")
        return (core + fnoEquities + _selectedSymbol.value + _selectedDerivativesSymbol.value).toSet()
    }

    private val authStateListener: FirebaseAuth.AuthStateListener? = if (authEmailOverride == null) {
        FirebaseAuth.AuthStateListener { firebaseAuth ->
            val u = firebaseAuth.currentUser
            _authIdentity.value = u?.email?.trim()?.ifBlank { null } to (u?.isEmailVerified ?: false)
        }
    } else {
        null
    }

    // =========================================================================
    // MASTER PLATFORM UPGRADE: FREE-FIRST, 5-MINUTE ENGINE, PAPER TRADING, CSV
    // =========================================================================

    private val _operatingMode = MutableStateFlow(com.example.domain.model.SignaloraOperatingMode.FREE_MODE)
    val operatingMode: StateFlow<com.example.domain.model.SignaloraOperatingMode> = _operatingMode.asStateFlow()

    private val _dataQualityStatus = MutableStateFlow(com.example.domain.model.DataQualityStatus.UNAVAILABLE)
    val dataQualityStatus: StateFlow<com.example.domain.model.DataQualityStatus> = _dataQualityStatus.asStateFlow()

    private val _dataQualityReason = MutableStateFlow(
        "FREE MODE ACTIVE: Official TradingView widgets ready for live visualization. Import Manual Snapshot or OHLCV CSV to run 5-minute deterministic signals (zero broker API keys required)."
    )
    val dataQualityReason: StateFlow<String> = _dataQualityReason.asStateFlow()

    private val _fiveMinuteSignals = MutableStateFlow<List<com.example.domain.analysis.FiveMinuteSignal>>(emptyList())
    val fiveMinuteSignals: StateFlow<List<com.example.domain.analysis.FiveMinuteSignal>> = _fiveMinuteSignals.asStateFlow()

    private val _fiveMinuteTimeframe = MutableStateFlow(Timeframe.M5)
    val fiveMinuteTimeframe: StateFlow<Timeframe> = _fiveMinuteTimeframe.asStateFlow()

    private val _lastFiveMinuteAnalysisIst = MutableStateFlow("Not run yet")
    val lastFiveMinuteAnalysisIst: StateFlow<String> = _lastFiveMinuteAnalysisIst.asStateFlow()

    private val _importedDatasetsCount = MutableStateFlow(0)
    val importedDatasetsCount: StateFlow<Int> = _importedDatasetsCount.asStateFlow()

    private val _lastFiveMinuteBacktest = MutableStateFlow<com.example.domain.analysis.FiveMinuteBacktestReport?>(null)
    val lastFiveMinuteBacktest: StateFlow<com.example.domain.analysis.FiveMinuteBacktestReport?> = _lastFiveMinuteBacktest.asStateFlow()

    private val _paperTrades = MutableStateFlow<List<com.example.domain.analysis.PaperTradeRecord>>(emptyList())
    val paperTrades: StateFlow<List<com.example.domain.analysis.PaperTradeRecord>> = _paperTrades.asStateFlow()

    private val _paperPortfolioSummary = MutableStateFlow(
        com.example.domain.analysis.PaperTradingEngine.summarize(emptyList())
    )
    val paperPortfolioSummary: StateFlow<com.example.domain.analysis.PaperPortfolioSummary> = _paperPortfolioSummary.asStateFlow()

    private val deliveredAlertKeys = LinkedHashSet<String>()

    init {
        authStateListener?.let { listener ->
            runCatching { Firebase.auth.addAuthStateListener(listener) }
        }
        startIstClockLoop()
        viewModelScope.launch {
            val res = repository.ensureUserProfileExists()
            res.onFailure { err ->
                Log.w(TAG, "ensureUserProfileExists failed", err)
            }
        }
        // Automatic connectivity monitoring & network recovery
        networkOnlineFlow?.let { netFlow ->
            viewModelScope.launch {
                var wasOnline = netFlow.value
                netFlow.collect { online ->
                    _isNetworkOnline.value = online
                    rebuildFeedConnectionDashboardState()
                    if (!wasOnline && online && _isLiveServiceRunning.value) {
                        appendFeedHealthLog(
                            status = FeedConnectionStatus.RECONNECTING,
                            providerName = IndependentMarketProvider.fromId(localPreferences.value.selectedMarketProvider).displayName,
                            message = "Internet connectivity restored — automatically reconnecting live market feed."
                        )
                        reconnectMarketFeed()
                    } else if (wasOnline && !online) {
                        appendFeedHealthLog(
                            status = FeedConnectionStatus.OFFLINE,
                            providerName = IndependentMarketProvider.fromId(localPreferences.value.selectedMarketProvider).displayName,
                            message = "Network connectivity lost — live feed switched to OFFLINE."
                        )
                    }
                    wasOnline = online
                }
            }
        }
        // Observe live provider configuration changes
        viewModelScope.launch {
            combine(systemConfig, localPreferences) { cfg, prefs -> cfg to prefs }
                .collect { (_, prefs) ->
                    val providerCfg = buildProviderConfig(prefs)
                    marketDataProvider.updateProviderConfig(providerCfg)
                    _operatingMode.value = if (providerCfg.provider == IndependentMarketProvider.FREE_MODE || !marketDataProvider.isConnectionConfigured()) {
                        com.example.domain.model.SignaloraOperatingMode.FREE_MODE
                    } else {
                        com.example.domain.model.SignaloraOperatingMode.FUTURE_REAL_TIME_MODE
                    }
                    _providerTelemetry.value = marketDataProvider.getTelemetry()
                    _liveProviderDiagnostics.value = _liveProviderDiagnostics.value.copy(
                        providerSelected = providerCfg.providerId,
                        liveStreamEnabled = _isLiveServiceRunning.value,
                        restEndpointStatus = if (providerCfg.provider == IndependentMarketProvider.FREE_MODE) {
                            "Free Mode (No REST key required)"
                        } else if (providerCfg.hasValidRestEndpoint) "Configured (HTTPS)" else "Not configured",
                        webSocketEndpointStatus = if (providerCfg.provider == IndependentMarketProvider.FREE_MODE) {
                            "Free Mode (Widgets + CSV/Manual)"
                        } else if (providerCfg.hasValidWebSocketEndpoint) "Configured (WSS)" else "Not configured",
                        credentialsStatus = if (providerCfg.provider == IndependentMarketProvider.FREE_MODE) {
                            "No broker API credentials required in Free Mode"
                        } else if (providerCfg.hasCredentials) "Credentials saved locally (masked)" else "API credentials not configured yet"
                    )
                    rebuildFeedConnectionDashboardState(effModeOverride = providerCfg.providerId)
                }
        }
        // Observe live WebSocket metrics changes
        viewModelScope.launch {
            marketDataProvider.webSocketMetrics.collect {
                rebuildFeedConnectionDashboardState()
            }
        }
        // Process genuine incoming live WebSocket ticks in real time
        viewModelScope.launch {
            marketDataProvider.liveTickFlow.collect { tick ->
                handleIncomingLiveTick(tick)
            }
        }
        // Automatic Live Startup Pipeline (8 steps)
        startLiveFeed(isAutoStartup = true)
        loadInstrumentDetail("NIFTY50", Timeframe.DAILY)
        loadDerivatives("NIFTY50")
        startAutomaticEngineScheduler()
    }

    private fun handleIncomingLiveTick(tick: LiveMarketTick) {
        val currentQuotes = _marketQuotes.value
        val updatedQuotes = if (tick.optionType == OptionContractType.NONE) {
            currentQuotes.map { q ->
                if (q.instrument.symbol.equals(tick.symbol, ignoreCase = true)) {
                    HybridIndianMarketDataProvider.applyLiveTickToQuote(q, tick)
                } else q
            }
        } else currentQuotes

        if (updatedQuotes !== currentQuotes) {
            _marketQuotes.value = updatedQuotes
            if (_selectedSymbol.value.equals(tick.symbol, ignoreCase = true)) {
                updatedQuotes.firstOrNull { it.instrument.symbol.equals(tick.symbol, ignoreCase = true) }?.let {
                    _detailQuote.value = it
                }
            }
        }

        val currentChains = _allOptionChains.value
        val targetUnderlying = tick.underlyingSymbol ?: tick.symbol
        val existingChain = currentChains[targetUnderlying]
        if (existingChain != null) {
            val updatedChain = HybridIndianMarketDataProvider.applyLiveTickToOptionChain(existingChain, tick)
            if (updatedChain !== existingChain) {
                val nextMap = currentChains.toMutableMap().apply { put(targetUnderlying, updatedChain) }
                _allOptionChains.value = nextMap
                if (_selectedDerivativesSymbol.value.equals(targetUnderlying, ignoreCase = true)) {
                    _optionChain.value = updatedChain
                }
            }
        }

        rebuildFeedConnectionDashboardState()

        val now = System.currentTimeMillis()
        if (now - lastTickAiEvalMs >= 2_500L && !systemConfig.value.signalEnginePaused) {
            lastTickAiEvalMs = now
            viewModelScope.launch {
                runAutomaticEngines(_marketQuotes.value, _allOptionChains.value, _allFuturesContracts.value)
            }
        }
    }

    /**
     * 8-Step Automatic Live Startup Pipeline:
     * 1. Start market-data service
     * 2. Check internet connectivity
     * 3. Configure & authenticate provider
     * 4. Establish WebSocket (when authorized provider + wss:// configured)
     * 5. Subscribe to selected NSE/BSE instruments
     * 6. Receive genuine market ticks
     * 7. Update live dashboard
     * 8. Activate AI analysis
     */
    fun startLiveFeed(isAutoStartup: Boolean = false) {
        _isLiveServiceRunning.value = true
        val online = isNetworkOnlineProvider()
        _isNetworkOnline.value = online
        val prefs = localPreferences.value
        val providerCfg = buildProviderConfig(prefs)
        marketDataProvider.updateProviderConfig(providerCfg)

        if (!online) {
            rebuildFeedConnectionDashboardState()
            if (!isAutoStartup) {
                _feedbackMessage.value = "OFFLINE: Internet connection required to start live market stream."
            }
            return
        }

        if (providerCfg.provider.supportsLiveWebSocket && providerCfg.hasValidWebSocketEndpoint && providerCfg.hasCredentials) {
            marketDataProvider.startLiveStream(buildSubscribedSymbols())
        } else {
            marketDataProvider.stopLiveStream()
        }

        rebuildFeedConnectionDashboardState()
        if (!isAutoStartup) {
            _feedbackMessage.value = if (providerCfg.isReadyForLiveStreaming) {
                "Starting ${providerCfg.provider.displayName} live stream & initial snapshots..."
            } else {
                "Live service started on ${providerCfg.provider.displayName}."
            }
        }
        refreshMarketData()
    }

    fun stopLiveFeed() {
        _isLiveServiceRunning.value = false
        marketDataProvider.stopLiveStream()
        rebuildFeedConnectionDashboardState()
        appendFeedHealthLog(
            status = FeedConnectionStatus.OFFLINE,
            providerName = IndependentMarketProvider.fromId(localPreferences.value.selectedMarketProvider).displayName,
            message = "Owner stopped live market streaming service."
        )
        _feedbackMessage.value = "Live market stream stopped."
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
            _nextBestOptionInsight.value = AutomaticSignalEngine.buildNextBestOptionInsight(
                evaluations = _indexOptionEvaluations.value,
                isScanning = true
            )
            try {
                val quotes = marketDataProvider.fetchBatchQuotes(
                    IndianMarketCatalog.instruments,
                    Timeframe.DAILY
                )
                _marketQuotes.value = quotes
                _providerTelemetry.value = marketDataProvider.getTelemetry()

                // Fetch option chains & futures contracts for all supported Indian indices (+ top NSE F&O stocks when authorized live provider is configured)
                val providerCfgNow = buildProviderConfig(localPreferences.value)
                val liveFnoAuthorized = providerCfgNow.isReadyForLiveStreaming
                val topFnoStocks = if (liveFnoAuthorized) {
                    listOf("RELIANCE", "HDFCBANK", "ICICIBANK", "SBIN", "TCS", "INFY")
                } else emptyList()
                val chainTargetSymbols = (IndianMarketCatalog.optionIndices + topFnoStocks + _selectedDerivativesSymbol.value).distinct()

                val chainsMap = coroutineScope {
                    chainTargetSymbols.map { sym ->
                        async { sym to marketDataProvider.fetchOptionChain(sym) }
                    }.awaitAll().toMap()
                }
                _allOptionChains.value = chainsMap
                _optionChain.value = chainsMap[_selectedDerivativesSymbol.value] ?: _optionChain.value

                val futuresTargetSymbols = (IndianMarketCatalog.optionIndices + _selectedDerivativesSymbol.value).distinct()
                val futuresMap = coroutineScope {
                    futuresTargetSymbols.map { sym ->
                        async { sym to marketDataProvider.fetchFuturesContract(sym) }
                    }.awaitAll().toMap()
                }
                _allFuturesContracts.value = futuresMap
                _futuresContract.value = futuresMap[_selectedDerivativesSymbol.value] ?: _futuresContract.value

                val quoteMap = quotes.associateBy { it.instrument.symbol }
                _futuresReports.value = futuresMap.mapValues { (sym, fut) ->
                    FuturesAndOptionsIntelligenceEngine.analyzeFuturesContract(fut, quoteMap[sym])
                }

                runAutomaticEngines(quotes, chainsMap, futuresMap)
                rebuildScannerResults(quotes)

                val selectedQuote = quoteMap[_selectedSymbol.value] ?: quotes.firstOrNull()
                if (selectedQuote != null) {
                    val costPct = localPreferences.value.capitalProtectionConfig.slippagePct * 2.0 + 0.1
                    _walkForwardBacktestReport.value = withContext(Dispatchers.Default) {
                        BacktestAndValidationEngine.runWalkForwardBacktest(
                            quote = selectedQuote,
                            timeframe = _selectedTimeframe.value,
                            costAndSlippageRoundTripPct = costPct
                        )
                    }
                }
            } finally {
                _isRefreshingMarket.value = false
            }
        }
    }

    fun reconnectMarketFeed() {
        viewModelScope.launch {
            _isRefreshingMarket.value = true
            marketDataProvider.reconnectFeed()
            _providerTelemetry.value = marketDataProvider.getTelemetry()
            _feedbackMessage.value = "Reconnection attempt #${marketDataProvider.getReconnectAttemptCount()} completed."
            _isRefreshingMarket.value = false
            refreshMarketData()
        }
    }

    private fun isCurrentUserOwner(): Boolean {
        return rbacTier.value == RbacTier.OWNER ||
            computeRbacTier(
                profile = (userProfileState.value as? UiState.Success)?.data,
                adminDoc = myAdminRoleState.value,
                authIdentity = _authIdentity.value
            ) == RbacTier.OWNER
    }

    private suspend fun runAutomaticEngines(
        quotes: List<MarketQuote>,
        chainsMap: Map<String, OptionChainSnapshot>,
        futuresMap: Map<String, FuturesContract> = _allFuturesContracts.value
    ) {
        val cfg = systemConfig.value
        val now = System.currentTimeMillis()
        val nowIst = IndianMarketClock.formatIstShort(now)
        val todayPrefix = nowIst.substringBefore(",")
        val prefs = localPreferences.value

        val currentRecords = (signalHistoryState.value as? UiState.Success)?.data.orEmpty()
        val activeRecords = currentRecords.filter { !it.statusEnum().isTerminal() }
        val activeSymbols = activeRecords.map { "${it.symbol}_${it.timeframe}" }.toSet()
        val recentStopLossSymbols = currentRecords
            .filter { it.statusEnum() == SignalStatus.STOP_LOSS_HIT && it.generatedAtIst.startsWith(todayPrefix) }
            .map { it.symbol }
            .toSet()

        // 0. News & Event Shield + Daily Loss Protection checks
        val effMode = effectiveProviderMode(prefs)
        val providerCfg = buildProviderConfig(prefs)
        val authorizedEvents = runCatching { marketDataProvider.fetchMarketEvents() }.getOrDefault(emptyList())
        val indiaVix = chainsMap.values.firstNotNullOfOrNull { it.indiaVix }
        val shield = NewsEventShieldEngine.evaluateEventRisk(
            benchmarkQuotes = quotes.filter { it.instrument.isIndex },
            indiaVix = indiaVix,
            authorizedEvents = authorizedEvents,
            eventShieldEnabled = cfg.eventShieldEnabled,
            forcePauseByOwner = cfg.eventShieldForcePause,
            providerMode = effMode,
            nowEpochMillis = now
        )
        _eventShieldStatus.value = shield

        val dailyRisk = AutomaticSignalEngine.computeDailyRiskStatus(
            records = currentRecords,
            userCapitalInr = prefs.userCapitalInr,
            maxRiskPerSignalPct = cfg.maxRiskPerTradePct,
            maxDailyRiskPct = cfg.maxDailyRiskPct,
            nowEpochMillis = now
        )

        val isOwner = isCurrentUserOwner()
        val blockedByPrivateTesting = cfg.privateOwnerTestingMode && !isOwner
        val isAuthorizedLiveFeed = providerCfg.isReadyForLiveStreaming
        val releaseGateReady = cfg.legalComplianceVerified &&
            cfg.sebiApprovalActive &&
            cfg.privacyPolicyReviewed &&
            cfg.termsReviewed &&
            cfg.securityTested &&
            isAuthorizedLiveFeed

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
        val optionEvals = if (cfg.indexOptionsAutoEnabled && !cfg.signalEnginePaused && !blockedByPrivateTesting) {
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
                        nowEpochMillis = now,
                        existingActiveSymbols = activeSymbols,
                        enforceSessionGate = true
                    )
                }
            }
        } else emptyList()

        // 2. Capital-Protected One Best Signal Orchestrator with AI Risk Guardian + 16-Point Error Detector
        val detectedErrorsBatch = mutableListOf<DetectedSignalError>()
        val scanOutcome = when {
            blockedByPrivateTesting -> AutomaticScanOutcome(
                status = AutomaticScanStatus.PAUSED_BY_ADMIN,
                bestOpportunity = null,
                candidateSignals = emptyList(),
                noTradeReason = "PRIVATE OWNER TESTING MODE ACTIVE: Live signal publishing is restricted to the verified owner (${SignaloraRepository.BOOTSTRAPPED_SUPER_ADMIN_EMAIL}) until public release checks are complete.",
                isAutoPausedByProtection = false,
                isLegalGatePending = !releaseGateReady
            )
            cfg.autoScanEnabled || cfg.signalEnginePaused -> withContext(Dispatchers.Default) {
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
                    legalComplianceVerified = cfg.legalComplianceVerified && cfg.privacyPolicyReviewed && cfg.termsReviewed && cfg.securityTested,
                    sebiApprovalActive = cfg.sebiApprovalActive,
                    providerMode = effMode,
                    nowEpochMillis = now,
                    maxDailyRiskPct = cfg.maxDailyRiskPct,
                    usedDailyRiskPct = dailyRisk.usedDailyRiskPct,
                    eventShieldStatus = shield,
                    optionEvaluations = optionEvals,
                    onValidationErrors = { errs ->
                        detectedErrorsBatch.addAll(errs)
                    }
                )
            }
            else -> AutomaticScanOutcome(
                status = AutomaticScanStatus.NO_TRADE,
                bestOpportunity = null,
                candidateSignals = emptyList(),
                noTradeReason = "${AutomaticSignalEngine.EXACT_NO_TRADE_MESSAGE} Automatic stock scanner is disabled in Owner Control Centre.",
                isAutoPausedByProtection = false,
                isLegalGatePending = !releaseGateReady
            )
        }

        _lastDetectedErrors.value = detectedErrorsBatch
        if (detectedErrorsBatch.isNotEmpty()) {
            cumulativeRejected += detectedErrorsBatch.size
            for (err in detectedErrorsBatch) {
                val errKey = "${todayPrefix}_${err.symbol}_${err.code.code}"
                if (loggedErrorKeys.add(errKey)) {
                    viewModelScope.launch {
                        repository.recordErrorLog(
                            symbol = err.symbol,
                            errorCode = err.code.code,
                            severity = err.severity,
                            source = "GUARDIAN_16_POINT_DETECTOR",
                            message = err.message,
                            timestampIst = err.timestampIst
                        )
                    }
                }
            }
        }

        // Build Next Best Index Option Insight & 12-Point Explainer
        val rawInsight = AutomaticSignalEngine.buildNextBestOptionInsight(
            evaluations = optionEvals,
            isScanning = false,
            enginePaused = cfg.signalEnginePaused || blockedByPrivateTesting,
            eventShieldStatus = shield,
            dailyRiskStatus = dailyRisk,
            nowEpochMillis = now
        )
        val insight = if (blockedByPrivateTesting) {
            rawInsight.copy(
                status = DashboardOptionStatus.NO_TRADE,
                statusReason = "PRIVATE OWNER TESTING MODE ACTIVE: Option contract publishing restricted to verified owner until public release checks pass."
            )
        } else {
            rawInsight
        }
        _nextBestOptionInsight.value = insight
        _twelvePointOptionExplanation.value = OptionSignalExplainer.buildTwelvePointExplanation(
            insight = insight,
            evaluation = insight.selectedEvaluation,
            spotQuote = quotes.firstOrNull { it.instrument.symbol == insight.indexName },
            eventShieldStatus = shield,
            aiNarrativeOverlay = _lastOptionAiNarrative.value,
            nowEpochMillis = now
        )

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

        val latestPrefs = localPreferences.value
        val latestProviderCfg = buildProviderConfig(latestPrefs)
        val latestTelemetry = marketDataProvider.getTelemetry()
        val feedState = LiveDataValidationEngine.buildConnectionDashboardState(
            providerMode = latestProviderCfg.providerId,
            endpointConfigured = latestProviderCfg.hasValidRestEndpoint || latestProviderCfg.hasValidWebSocketEndpoint || latestTelemetry.endpointConfigured,
            telemetry = latestTelemetry,
            quotes = quotes,
            optionChains = chainsMap,
            futuresMap = futuresMap,
            reconnectAttempts = marketDataProvider.getReconnectAttemptCount(),
            nowEpochMillis = now,
            isNetworkOnline = _isNetworkOnline.value,
            isLiveServiceRunning = _isLiveServiceRunning.value,
            webSocketMetrics = marketDataProvider.webSocketMetrics.value,
            instrumentMasterCount = _instrumentMasterCount.value,
            instrumentBreakdown = marketDataProvider.getInstrumentMasterBreakdown(),
            diagnosticsState = _liveProviderDiagnostics.value
        )
        _feedConnectionState.value = feedState
        recordFeedAndSessionTransitions(feedState, prefs, nowIst, todayPrefix)

        val todayManualCount = prefs.manualReviewedTrades.count {
            IndianMarketClock.isTodayIst(it.reviewedAtIst, now)
        }
        val cpStatus = StrictEvidenceScoringEngine.evaluateCapitalProtectionStatus(
            config = prefs.capitalProtectionConfig,
            records = currentRecords,
            manualTradesTodayCount = todayManualCount,
            nowEpochMillis = now
        )
        val candidatePool = (optionEvals.mapNotNull { it.validatedSignal } + scanOutcome.candidateSignals)
            .distinctBy { it.tradingSymbol }

        _nextBestTradeOpportunity.value = withContext(Dispatchers.Default) {
            FuturesAndOptionsIntelligenceEngine.selectNextBestOpportunity(
                quotes = quotes,
                optionEvaluations = optionEvals,
                optionChains = chainsMap,
                futuresMap = futuresMap,
                candidateSignals = candidatePool,
                eventShield = shield,
                protectionStatus = cpStatus,
                feedState = feedState,
                activeOpenSignalsCount = activeRecords.size,
                nowEpochMillis = now
            )
        }

        // 4. Three Independent AI Market Engines (Equity Stocks, Stock Options F&O, Index Options F&O)
        //    + Central Global Best Signal AI Selector
        _globalBestSignalReport.value = withContext(Dispatchers.Default) {
            ThreeSegmentGlobalSignalEngine.evaluateGlobalBestSignal(
                quotes = quotes,
                optionChainsBySymbol = chainsMap,
                activeRecords = currentRecords,
                eventShield = shield,
                enginePaused = cfg.signalEnginePaused || blockedByPrivateTesting,
                dailyRiskCapReached = dailyRisk.isDailyCapReached || cpStatus.isRiskLocked,
                minConfidenceThreshold = maxOf(cfg.minConfidenceThreshold.toInt(), prefs.aiSignalMinConfidence),
                minRiskReward = cfg.minRiskReward,
                requireRealTimeEquities = false,
                nowEpochMillis = now
            )
        }

        // 5. Advanced F&O Option Chain Analysis & Single Best F&O Trade Signal Engine (7-Pillar Confirmation)
        _fnoDashboardBundle.value = withContext(Dispatchers.Default) {
            FnoOptionChainSignalEngine.buildDashboardBundle(
                selectedSymbol = _selectedDerivativesSymbol.value,
                quotes = quotes,
                optionChains = chainsMap,
                futuresMap = futuresMap,
                feedState = feedState,
                activeRecords = currentRecords,
                eventShield = shield,
                enginePaused = cfg.signalEnginePaused || blockedByPrivateTesting,
                dailyRiskCapReached = dailyRisk.isDailyCapReached || cpStatus.isRiskLocked,
                allowOptionSellingStrategies = true,
                minConfidence = maxOf(cfg.minConfidenceThreshold.toInt(), prefs.aiSignalMinConfidence),
                minRiskReward = cfg.minRiskReward,
                nowEpochMillis = now
            )
        }

        // 6. Strict DhanHQ MarketDataValidator + FeedHealthMonitor + BestSignalSelector (Single Best Opportunity)
        val hybridProvider = marketDataProvider as? HybridIndianMarketDataProvider
        val masterRepo = hybridProvider?.instrumentMasterRepository ?: fallbackInstrumentMasterRepo
        val validationReport = MarketDataValidator.runFullValidation(
            isNetworkOnline = _isNetworkOnline.value,
            isConnectionConfigured = latestProviderCfg.isReadyForLiveStreaming || latestTelemetry.endpointConfigured,
            profileVerification = marketDataProvider.getLastProfileVerification(),
            telemetry = latestTelemetry,
            webSocketMetrics = marketDataProvider.webSocketMetrics.value,
            quotes = quotes,
            optionChains = chainsMap,
            instrumentMasterRepository = masterRepo,
            nowEpochMillis = now
        )
        _dataValidationReport.value = validationReport
        _feedHealthReport.value = FeedHealthMonitor.buildReport(
            isNetworkOnline = _isNetworkOnline.value,
            isConnectionConfigured = latestProviderCfg.isReadyForLiveStreaming || latestTelemetry.endpointConfigured,
            profileVerification = marketDataProvider.getLastProfileVerification(),
            telemetry = latestTelemetry,
            webSocketMetrics = marketDataProvider.webSocketMetrics.value,
            instrumentSyncReport = masterRepo.getLastSyncReport(),
            quotes = quotes,
            nowEpochMillis = now
        )
        _bestOpportunitySignal.value = withContext(Dispatchers.Default) {
            BestSignalSelector.selectBestOpportunity(
                validationReport = validationReport,
                quotes = quotes,
                optionChains = chainsMap,
                futuresMap = futuresMap,
                optionChainRepository = hybridProvider?.optionChainRepository,
                timeframe = _selectedTimeframe.value,
                nowEpochMillis = now
            )
        }

        if (exitUpdates.isNotEmpty()) {
            _autoExitAlerts.value = (exitUpdates + _autoExitAlerts.value).distinctBy { "${it.recordId}_${it.newStatus.name}" }.take(25)
        }
        _lastAutoScanIst.value = when {
            blockedByPrivateTesting -> "Private Owner Testing Mode ($nowIst)"
            scanOutcome.status == AutomaticScanStatus.PAUSED_BY_ADMIN -> "Paused by Owner Control Centre at $nowIst"
            scanOutcome.status == AutomaticScanStatus.AUTO_PAUSED_DATA_RISK -> "Auto-Paused (Data/Event/Risk Shield) at $nowIst"
            scanOutcome.status == AutomaticScanStatus.NO_TRADE -> "NO TRADE (${quotes.size} scanned) at $nowIst"
            scanOutcome.status == AutomaticScanStatus.LEGAL_GATE_PENDING -> "Release & Legal Gate Pending (${quotes.size} scanned) at $nowIst"
            else -> "1 Best Opportunity Validated at $nowIst"
        }

        // Persist outcome updates & dispatch Smart Push Notifications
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
                    notificationDispatcher?.notifyAlert(
                        channel = SignalAlertChannel.EXIT_AND_TARGETS,
                        title = "${upd.symbol}: ${upd.newStatus.label}",
                        body = upd.exitReason,
                        notificationId = outcomeKey.hashCode()
                    )
                }
            }
        }

        // Notify for new validated BUY / SELL / CE / PE opportunities (deduped)
        val validatedCandidate = scanOutcome.bestOpportunity ?: insight.validatedSignal
        if (!blockedByPrivateTesting && scanOutcome.status == AutomaticScanStatus.SIGNAL_READY && validatedCandidate != null) {
            val shouldSend = when {
                validatedCandidate.optionType == OptionContractType.CE -> prefs.alertCeBuySignals
                validatedCandidate.optionType == OptionContractType.PE -> prefs.alertPeBuySignals
                validatedCandidate.signalType == SignalType.BUY || validatedCandidate.signalType == SignalType.STRONG_BUY -> prefs.alertBuySignals
                validatedCandidate.signalType == SignalType.SELL || validatedCandidate.signalType == SignalType.STRONG_SELL -> prefs.alertSellSignals
                else -> false
            }
            val notifKey = "sig_${validatedCandidate.tradingSymbol}_${validatedCandidate.timeframe.label}_$todayPrefix"
            if (shouldSend && dispatchedNotificationKeys.add(notifKey)) {
                notificationDispatcher?.notifyAlert(
                    channel = SignalAlertChannel.VALIDATED_SIGNALS,
                    title = "Signalora Validated: ${validatedCandidate.actionHeadline()}",
                    body = "Entry ₹${validatedCandidate.entryLow}-${validatedCandidate.entryHigh} | SL ₹${validatedCandidate.stopLoss} | T1 ₹${validatedCandidate.target1} | Conf ${validatedCandidate.confidenceScore}%",
                    notificationId = notifKey.hashCode()
                )
            }
        } else if (!blockedByPrivateTesting && (shield.isPausedForNewSignals || dailyRisk.isDailyCapReached)) {
            val pauseKey = "pause_${shield.riskLevel.name}_${dailyRisk.isDailyCapReached}_$todayPrefix"
            if (prefs.alertSystemPause && dispatchedNotificationKeys.add(pauseKey)) {
                val msg = if (dailyRisk.isDailyCapReached) dailyRisk.safeguardNotice else shield.summary
                notificationDispatcher?.notifyAlert(
                    channel = SignalAlertChannel.SYSTEM_AND_PAUSES,
                    title = "Signalora Capital Protection Pause",
                    body = msg,
                    notificationId = pauseKey.hashCode()
                )
            }
        } else if (!blockedByPrivateTesting && scanOutcome.status == AutomaticScanStatus.NO_TRADE && prefs.alertNoTradeUpdates) {
            val noTradeKey = "notrade_${scanOutcome.noTradeReason?.hashCode()}_$todayPrefix"
            if (dispatchedNotificationKeys.add(noTradeKey)) {
                notificationDispatcher?.notifyAlert(
                    channel = SignalAlertChannel.SYSTEM_AND_PAUSES,
                    title = AutomaticSignalEngine.EXACT_NO_TRADE_MESSAGE,
                    body = scanOutcome.noTradeReason ?: AutomaticSignalEngine.EXACT_NO_TRADE_MESSAGE,
                    notificationId = noTradeKey.hashCode()
                )
            }
        }

        // Persist live actionable recommendation only when all release checks & compliance gates pass
        val existingTodayKeys = currentRecords.map { "${it.symbol}_${it.timeframe}_${it.generatedAtIst.substringBefore(",")}" }.toSet()
        if (!blockedByPrivateTesting && scanOutcome.status == AutomaticScanStatus.SIGNAL_READY && releaseGateReady) {
            scanOutcome.bestOpportunity?.let { sig ->
                val key = "${sig.tradingSymbol}_${sig.timeframe.label}_$todayPrefix"
                if (!existingTodayKeys.contains(key) && persistedAutoSignalKeys.add(key)) {
                    cumulativeGenerated += 1
                    repository.saveGeneratedSignal(
                        userId = currentUserId,
                        signal = sig,
                        plannedRiskPct = cfg.maxRiskPerTradePct,
                        estimatedChargesPct = PerformanceAnalyticsEngine.DEFAULT_COST_AND_SLIPPAGE_PCT,
                        validationSummary = "AI Risk Guardian + 16-Point Audit Passed"
                    )
                }
            }
        } else if (scanOutcome.candidateSignals.isNotEmpty()) {
            cumulativeGenerated += scanOutcome.candidateSignals.size
        }

        // Owner-only scanner telemetry persistence
        cumulativeScanned += quotes.size
        if (isOwner) {
            repository.updateScannerTelemetryAsOwner(
                lastScanAtIst = nowIst,
                instrumentsScannedCount = cumulativeScanned,
                signalsGeneratedCount = cumulativeGenerated,
                rejectedSignalsCount = cumulativeRejected
            )
        }
    }

    fun loadInstrumentDetail(symbol: String, timeframe: Timeframe = _selectedTimeframe.value) {
        _selectedSymbol.value = symbol
        _selectedTimeframe.value = timeframe
        _generatedSignal.value = null
        _signalStatusNotice.value = null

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
            _aiSignalExplanations.value = _aiSignalExplanations.value + (signal.id to UiState.Loading)
            val res = aiRepository.explainSignal(signal)
            val state = res.fold(
                onSuccess = { UiState.Success(it) },
                onFailure = { UiState.Error(it.localizedMessage ?: "AI explanation failed.") }
            )
            _aiSignalExplanations.value = _aiSignalExplanations.value + (signal.id to state)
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

    fun loadDerivatives(symbol: String, expiryDate: String? = null) {
        _selectedDerivativesSymbol.value = symbol
        _selectedOptionExpiry.value = expiryDate
        viewModelScope.launch {
            val chain = marketDataProvider.fetchOptionChain(symbol, expiryDate)
            _optionChain.value = chain
            val updatedChains = _allOptionChains.value + (symbol to chain)
            _allOptionChains.value = updatedChains
            val fut = marketDataProvider.fetchFuturesContract(symbol)
            _futuresContract.value = fut
            val updatedFutures = _allFuturesContracts.value + (symbol to fut)
            _allFuturesContracts.value = updatedFutures
            val quoteMap = _marketQuotes.value.associateBy { it.instrument.symbol }
            _futuresReports.value = _futuresReports.value + (
                symbol to FuturesAndOptionsIntelligenceEngine.analyzeFuturesContract(fut, quoteMap[symbol])
            )
            _providerTelemetry.value = marketDataProvider.getTelemetry()

            val currentRecords = (signalHistoryState.value as? UiState.Success)?.data.orEmpty()
            val cfg = systemConfig.value
            val prefs = localPreferences.value
            _fnoDashboardBundle.value = withContext(Dispatchers.Default) {
                FnoOptionChainSignalEngine.buildDashboardBundle(
                    selectedSymbol = symbol,
                    quotes = _marketQuotes.value,
                    optionChains = updatedChains,
                    futuresMap = updatedFutures,
                    feedState = _feedConnectionState.value,
                    activeRecords = currentRecords,
                    eventShield = _eventShieldStatus.value,
                    enginePaused = cfg.signalEnginePaused,
                    dailyRiskCapReached = false,
                    allowOptionSellingStrategies = true,
                    minConfidence = maxOf(cfg.minConfidenceThreshold.toInt(), prefs.aiSignalMinConfidence),
                    minRiskReward = cfg.minRiskReward
                )
            }
        }
    }

    fun selectOptionChainExpiry(expiry: String?) {
        loadDerivatives(_selectedDerivativesSymbol.value, expiry)
    }

    /**
     * Manual user action to log a confirmed Single Best F&O Signal into Signal History.
     * Strictly research/signal logging only — zero automatic broker execution.
     */
    fun saveSingleBestFnoSignalToHistory(signal: SingleBestFnoSignal) {
        if (!signal.action.isActionable || signal.entryPrice == null || signal.stopLoss == null || signal.target1 == null) {
            _feedbackMessage.value = "Cannot save: Only confirmed actionable F&O signals can be recorded."
            return
        }
        val inst = IndianMarketCatalog.findBySymbol(signal.underlyingSymbol)
            ?: IndianMarketCatalog.instruments.first()
        val quote = _marketQuotes.value.firstOrNull { it.instrument.symbol == signal.underlyingSymbol }
        val indicators = if (quote != null && quote.candles.size >= 15) {
            TechnicalIndicatorEngine.analyzeAll(quote.candles)
        } else {
            TechnicalIndicators(
                rsi14 = 50.0, macdLine = 0.0, macdSignal = 0.0, macdHistogram = 0.0,
                ema9 = signal.entryPrice, ema20 = signal.entryPrice, ema50 = signal.entryPrice, ema200 = signal.entryPrice,
                sma20 = signal.entryPrice, sma50 = signal.entryPrice, vwap = signal.entryPrice,
                supertrendValue = signal.entryPrice, supertrendBullish = signal.action.isBullishView,
                bollingerUpper = signal.target2 ?: signal.target1, bollingerMiddle = signal.entryPrice,
                bollingerLower = signal.stopLoss, atr14 = kotlin.math.abs(signal.entryPrice - signal.stopLoss),
                adx14 = 22.0, plusDi = 22.0, minusDi = 18.0,
                support1 = signal.stopLoss, support2 = signal.stopLoss,
                resistance1 = signal.target1, resistance2 = signal.target2 ?: signal.target1,
                pivot = signal.entryPrice, fib382 = signal.entryPrice, fib500 = signal.entryPrice,
                fib618 = signal.entryPrice, volumeRatio = 1.0,
                candlestickPatterns = emptyList(), trendSummary = signal.action.label
            )
        }
        val mappedSignalType = when (signal.action) {
            FnoSignalAction.BUY_CE, FnoSignalAction.SELL_PE -> SignalType.STRONG_BUY
            FnoSignalAction.BUY_PE, FnoSignalAction.SELL_CE -> SignalType.STRONG_SELL
            else -> SignalType.HOLD
        }
        val tradingSignal = com.example.domain.model.TradingSignal(
            id = "fno_${signal.underlyingSymbol}_${signal.strikePrice?.toInt() ?: 0}_${signal.optionType.label}_${System.currentTimeMillis()}",
            instrument = inst,
            signalType = mappedSignalType,
            optionType = signal.optionType,
            strikePrice = signal.strikePrice,
            expiryDateIst = signal.expiryDateIst,
            tradingSymbol = signal.contractHeadline,
            entryLow = signal.entryPrice,
            entryHigh = signal.entryPrice,
            stopLoss = signal.stopLoss,
            target1 = signal.target1,
            target2 = signal.target2 ?: signal.target1,
            target3 = signal.target3 ?: signal.target2 ?: signal.target1,
            riskReward = signal.riskReward ?: 1.5,
            confidenceScore = signal.confidenceScore,
            timeframe = Timeframe.M15,
            generatedAtIst = signal.generatedAtIst,
            expiresAtIst = signal.signalValidityIst,
            marketDataTimestampIst = signal.generatedAtIst,
            freshness = signal.freshness,
            indicators = indicators,
            technicalExplanation = signal.detailedReasoning,
            riskDisclosure = "Signals & research only. Manual execution required. No guaranteed profits."
        )
        recordSignalManually(tradingSignal)
    }

    // --- INDEPENDENT LIVE MARKET DATA PROVIDER CONTROLS (OWNER CONTROL CENTRE) ---

    fun setSelectedMarketProvider(providerId: String) {
        if (!rbacTier.value.canOperateDiagnostics) {
            _feedbackMessage.value = "Restricted: Admin or Owner access required to switch market data provider."
            return
        }
        val provider = IndependentMarketProvider.fromId(providerId)
        viewModelScope.launch {
            prefsRepository.setSelectedMarketProvider(provider.id)
            val nextPrefs = localPreferences.value.copy(selectedMarketProvider = provider.id)
            val providerCfg = buildProviderConfig(nextPrefs)
            marketDataProvider.updateProviderConfig(providerCfg)
            if (provider.supportsLiveWebSocket && providerCfg.hasValidWebSocketEndpoint && providerCfg.hasCredentials && _isLiveServiceRunning.value) {
                marketDataProvider.startLiveStream(buildSubscribedSymbols())
            } else {
                marketDataProvider.stopLiveStream()
            }
            _providerTelemetry.value = marketDataProvider.getTelemetry()
            rebuildFeedConnectionDashboardState(effModeOverride = provider.id)
            recordConfigHistory("Market Data Provider", "Switched provider to ${provider.displayName}")
            appendFeedHealthLog(
                status = _feedConnectionState.value.connectionStatus,
                providerName = provider.displayName,
                message = "Owner selected market data provider: ${provider.displayName}"
            )
            _feedbackMessage.value = "Market provider switched to ${provider.displayName}."
            if (!_isRefreshingMarket.value) refreshMarketData()
        }
    }

    fun saveProviderCredentialsAsOwner(
        restBaseUrl: String,
        webSocketUrl: String,
        apiKey: String,
        accessToken: String,
        clientId: String
    ) {
        if (!rbacTier.value.canManageAdminsAndSystemConfig) {
            _feedbackMessage.value = "Restricted: Verified Owner access required to configure DhanHQ credentials."
            return
        }
        val restCheck = SettingsSecurityValidators.validateProviderRestUrl(restBaseUrl, allowBlank = true)
        if (!restCheck.isValid) {
            _feedbackMessage.value = restCheck.errorMessage ?: "Invalid REST URL (must use https://)."
            return
        }
        val wsCheck = SettingsSecurityValidators.validateProviderWebSocketUrl(webSocketUrl, allowBlank = true)
        if (!wsCheck.isValid) {
            _feedbackMessage.value = wsCheck.errorMessage ?: "Invalid WebSocket URL (must use wss://)."
            return
        }
        viewModelScope.launch {
            val isTrueDataEndpoint = restCheck.normalizedUrl.contains("truedata.in", ignoreCase = true) ||
                wsCheck.normalizedUrl.contains("truedata.in", ignoreCase = true)
            val isBackendRest = restCheck.normalizedUrl.isNotBlank() &&
                !restCheck.normalizedUrl.contains("api.dhan.co", ignoreCase = true) &&
                !isTrueDataEndpoint
            val isBackendWs = wsCheck.normalizedUrl.isNotBlank() &&
                !wsCheck.normalizedUrl.contains("api-feed.dhan.co", ignoreCase = true) &&
                !isTrueDataEndpoint
            val targetProviderId = when {
                isTrueDataEndpoint -> IndependentMarketProvider.TRUEDATA_FUTURE.id
                isBackendRest || isBackendWs -> IndependentMarketProvider.DHAN_SECURE_BACKEND.id
                else -> IndependentMarketProvider.DHAN_HQ_LIVE.id
            }

            // Persist secrets encrypted at rest via Android Keystore AES-256-GCM vault
            ownerDataConfig?.saveOwnerConfiguration(
                providerId = targetProviderId,
                restBaseUrl = if (isBackendRest) IndependentMarketProvider.DHAN_HQ_LIVE.defaultRestBaseUrl else restCheck.normalizedUrl,
                webSocketUrl = if (isBackendWs) IndependentMarketProvider.DHAN_HQ_LIVE.defaultWebSocketUrl else wsCheck.normalizedUrl,
                backendRestUrl = if (isBackendRest) restCheck.normalizedUrl else "",
                backendWsUrl = if (isBackendWs) wsCheck.normalizedUrl else "",
                clientId = clientId.trim().ifBlank { null },
                accessToken = accessToken.trim().ifBlank { null }
            )

            // Store non-secret endpoint metadata in preferences (do NOT duplicate raw token when vault is active)
            prefsRepository.setSelectedMarketProvider(targetProviderId)
            prefsRepository.saveProviderCredentials(
                restBaseUrl = restCheck.normalizedUrl,
                webSocketUrl = wsCheck.normalizedUrl,
                apiKey = "",
                accessToken = if (ownerDataConfig != null) "" else accessToken.trim(),
                clientId = if (ownerDataConfig != null) "" else clientId.trim()
            )
            val nextPrefs = localPreferences.value.copy(
                selectedMarketProvider = targetProviderId,
                providerRestBaseUrl = restCheck.normalizedUrl,
                providerWebSocketUrl = wsCheck.normalizedUrl,
                providerApiKey = "",
                providerAccessToken = if (ownerDataConfig != null) "" else accessToken.trim(),
                providerClientId = if (ownerDataConfig != null) "" else clientId.trim()
            )
            val cfg = buildProviderConfig(nextPrefs)
            marketDataProvider.updateProviderConfig(cfg)
            recordConfigHistory(
                "DhanHQ Configuration",
                "Saved ${cfg.provider.displayName} (Encrypted at rest • REST=${if (cfg.hasValidRestEndpoint) "HTTPS" else "Default"}, WS=${if (cfg.hasValidWebSocketEndpoint) "WSS" else "Default"})"
            )
            _feedbackMessage.value = "DhanHQ configuration encrypted & saved. Raw token hidden after save."
            testProviderConnection()
            if (_isLiveServiceRunning.value && cfg.isReadyForLiveStreaming) {
                marketDataProvider.startLiveStream(buildSubscribedSymbols())
            }
        }
    }

    fun refreshDhanTokenAsOwner(newAccessToken: String) {
        if (!rbacTier.value.canManageAdminsAndSystemConfig) {
            _feedbackMessage.value = "Restricted: Verified Owner access required to refresh DhanHQ token."
            return
        }
        val cleaned = newAccessToken.trim()
        if (cleaned.length < 10) {
            _feedbackMessage.value = "Enter a valid DhanHQ Access Token (minimum 10 characters)."
            return
        }
        viewModelScope.launch {
            ownerDataConfig?.updateAccessTokenOnly(cleaned)
            if (ownerDataConfig == null) {
                val p = localPreferences.value
                prefsRepository.saveProviderCredentials(
                    restBaseUrl = p.providerRestBaseUrl,
                    webSocketUrl = p.providerWebSocketUrl,
                    apiKey = "",
                    accessToken = cleaned,
                    clientId = p.providerClientId
                )
            }
            val cfg = buildProviderConfig(localPreferences.value)
            marketDataProvider.updateProviderConfig(cfg)
            recordConfigHistory("DhanHQ Token", "Owner rotated encrypted DhanHQ Access Token")
            _feedbackMessage.value = "DhanHQ Access Token refreshed & encrypted. Verifying connection..."
            testProviderConnection()
            if (_isLiveServiceRunning.value && cfg.isReadyForLiveStreaming) {
                marketDataProvider.reconnectFeed()
            }
        }
    }

    fun runFullDataValidation() {
        if (!rbacTier.value.canOperateDiagnostics) {
            _feedbackMessage.value = "Restricted: Admin or Owner access required to run data validation."
            return
        }
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val prefs = localPreferences.value
            val cfg = buildProviderConfig(prefs)
            val tel = marketDataProvider.getTelemetry()
            val hybrid = marketDataProvider as? HybridIndianMarketDataProvider
            val masterRepo = hybrid?.instrumentMasterRepository ?: fallbackInstrumentMasterRepo
            val report = MarketDataValidator.runFullValidation(
                isNetworkOnline = isNetworkOnlineProvider(),
                isConnectionConfigured = cfg.isReadyForLiveStreaming || tel.endpointConfigured,
                profileVerification = marketDataProvider.getLastProfileVerification(),
                telemetry = tel,
                webSocketMetrics = marketDataProvider.webSocketMetrics.value,
                quotes = _marketQuotes.value,
                optionChains = _allOptionChains.value,
                instrumentMasterRepository = masterRepo,
                nowEpochMillis = now
            )
            _dataValidationReport.value = report
            _feedHealthReport.value = FeedHealthMonitor.buildReport(
                isNetworkOnline = isNetworkOnlineProvider(),
                isConnectionConfigured = cfg.isReadyForLiveStreaming || tel.endpointConfigured,
                profileVerification = marketDataProvider.getLastProfileVerification(),
                telemetry = tel,
                webSocketMetrics = marketDataProvider.webSocketMetrics.value,
                instrumentSyncReport = masterRepo.getLastSyncReport(),
                quotes = _marketQuotes.value,
                nowEpochMillis = now
            )
            _bestOpportunitySignal.value = BestSignalSelector.selectBestOpportunity(
                validationReport = report,
                quotes = _marketQuotes.value,
                optionChains = _allOptionChains.value,
                futuresMap = _allFuturesContracts.value,
                optionChainRepository = hybrid?.optionChainRepository,
                timeframe = _selectedTimeframe.value,
                nowEpochMillis = now
            )
            _liveProviderDiagnostics.value = _liveProviderDiagnostics.value.copy(
                lastDiagnosticMessage = report.summary,
                lastCheckedIst = report.validatedAtIst
            )
            appendFeedHealthLog(
                status = _feedConnectionState.value.connectionStatus,
                providerName = "DhanHQ Data Validator",
                message = report.summary
            )
            _feedbackMessage.value = report.summary
        }
    }

    fun clearProviderCredentialsAsOwner() {
        if (!rbacTier.value.canManageAdminsAndSystemConfig) {
            _feedbackMessage.value = "Restricted: Verified Owner access required."
            return
        }
        viewModelScope.launch {
            marketDataProvider.stopLiveStream()
            ownerDataConfig?.clearSecrets()
            prefsRepository.clearProviderCredentials()
            prefsRepository.setSelectedMarketProvider(IndependentMarketProvider.DEFAULT_PRIMARY.id)
            recordConfigHistory("DhanHQ Configuration", "Cleared encrypted DhanHQ credentials & stopped stream")
            rebuildFeedConnectionDashboardState(effModeOverride = IndependentMarketProvider.DEFAULT_PRIMARY.id)
            _feedbackMessage.value = "DhanHQ credentials cleared. Configure Dhan Data API credentials or secure backend to resume."
        }
    }

    private fun rebuildFeedConnectionDashboardState(
        effModeOverride: String? = null
    ) {
        val prefs = localPreferences.value
        val effMode = effModeOverride ?: effectiveProviderMode(prefs)
        val providerCfg = buildProviderConfig(prefs.copy(selectedMarketProvider = effMode))
        val telemetry = marketDataProvider.getTelemetry()
        _providerTelemetry.value = telemetry
        _feedConnectionState.value = LiveDataValidationEngine.buildConnectionDashboardState(
            providerMode = effMode,
            endpointConfigured = providerCfg.isReadyForLiveStreaming || telemetry.endpointConfigured,
            telemetry = telemetry,
            quotes = _marketQuotes.value,
            optionChains = _allOptionChains.value,
            futuresMap = _allFuturesContracts.value,
            reconnectAttempts = marketDataProvider.getReconnectAttemptCount(),
            isNetworkOnline = _isNetworkOnline.value,
            isLiveServiceRunning = _isLiveServiceRunning.value,
            webSocketMetrics = marketDataProvider.webSocketMetrics.value,
            instrumentMasterCount = _instrumentMasterCount.value,
            instrumentBreakdown = marketDataProvider.getInstrumentMasterBreakdown(),
            diagnosticsState = _liveProviderDiagnostics.value
        )
    }

    fun testProviderConnection() {
        if (!rbacTier.value.canOperateDiagnostics) {
            _feedbackMessage.value = "Restricted: Admin or Owner access required to test connection."
            return
        }
        viewModelScope.launch {
            val online = isNetworkOnlineProvider()
            _isNetworkOnline.value = online
            val prefs = localPreferences.value
            val providerCfg = buildProviderConfig(prefs)
            marketDataProvider.updateProviderConfig(providerCfg)
            _liveProviderDiagnostics.value = _liveProviderDiagnostics.value.copy(isRunningCheck = true)
            val result = marketDataProvider.testProviderConnection(isNetworkOnline = online)
            val nowIst = IndianMarketClock.formatIstShort(System.currentTimeMillis())
            ownerDataConfig?.updateVerificationMetadata(
                tokenExpiryIst = result.tokenValidityStatus,
                dataApiSubscriptionStatus = result.subscriptionPermissions
            )
            _liveProviderDiagnostics.value = _liveProviderDiagnostics.value.copy(
                providerSelected = providerCfg.providerId,
                liveStreamEnabled = _isLiveServiceRunning.value,
                credentialsStatus = if (providerCfg.usesSecureBackend) {
                    "Secure Server-Side Dhan Backend Configured"
                } else if (providerCfg.hasCredentials) {
                    "Owner Dhan Credentials Encrypted & Hidden"
                } else {
                    "CONNECTION NOT CONFIGURED"
                },
                authStatus = when {
                    result.ok -> "Authenticated + Data API Active (${result.latencyMs}ms)"
                    result.authenticated -> "Authenticated — Data API Inactive"
                    else -> result.code
                },
                subscriptionPermissionStatus = result.subscriptionPermissions,
                tokenExpirationStatus = result.tokenValidityStatus,
                restEndpointStatus = if (providerCfg.hasValidRestEndpoint) providerCfg.effectiveRestBaseUrl else "Not configured",
                webSocketEndpointStatus = if (providerCfg.hasValidWebSocketEndpoint || result.webSocketConfigured) providerCfg.effectiveWebSocketUrl else "Not configured",
                instrumentMasterCount = maxOf(_instrumentMasterCount.value, result.instrumentCount),
                lastDiagnosticMessage = result.message,
                lastCheckedIst = nowIst,
                isRunningCheck = false
            )
            rebuildFeedConnectionDashboardState()
            appendFeedHealthLog(
                status = mapDiagnosticCodeToStatus(result.code),
                providerName = providerCfg.provider.displayName,
                message = "${result.code}: ${result.message}"
            )
            _feedbackMessage.value = "${result.code}: ${result.message}"
        }
    }

    fun syncExchangeInstrumentMaster() {
        if (!rbacTier.value.canOperateDiagnostics) {
            _feedbackMessage.value = "Restricted: Admin or Owner access required to sync instruments."
            return
        }
        viewModelScope.launch {
            _liveProviderDiagnostics.value = _liveProviderDiagnostics.value.copy(isRunningCheck = true)
            val res = marketDataProvider.syncExchangeInstrumentMaster()
            val nowIst = IndianMarketClock.formatIstShort(System.currentTimeMillis())
            res.onSuccess { list ->
                val breakdown = marketDataProvider.getInstrumentMasterBreakdown()
                val totalCount = maxOf(list.size, breakdown.total)
                _instrumentMasterCount.value = totalCount
                _liveProviderDiagnostics.value = _liveProviderDiagnostics.value.copy(
                    instrumentMasterCount = totalCount,
                    instrumentBreakdown = breakdown,
                    lastDiagnosticMessage = "Synced $totalCount NSE/BSE contracts (NSE ${breakdown.nseCount} / BSE ${breakdown.bseCount} • Cash ${breakdown.cashCount} / F&O ${breakdown.fnoCount}).",
                    lastCheckedIst = nowIst,
                    isRunningCheck = false
                )
                rebuildFeedConnectionDashboardState()
                appendFeedHealthLog(
                    status = _feedConnectionState.value.connectionStatus,
                    providerName = "Exchange Instrument Master",
                    message = "Synced $totalCount NSE/BSE contracts."
                )
                _feedbackMessage.value = "Synced $totalCount exchange contracts."
            }.onFailure { err ->
                _liveProviderDiagnostics.value = _liveProviderDiagnostics.value.copy(
                    lastDiagnosticMessage = "Instrument sync failed: ${err.localizedMessage}",
                    lastCheckedIst = nowIst,
                    isRunningCheck = false
                )
                rebuildFeedConnectionDashboardState()
                _feedbackMessage.value = "Instrument sync failed: ${err.localizedMessage}"
            }
        }
    }

    private fun mapDiagnosticCodeToStatus(code: String): FeedConnectionStatus = when (code.uppercase(Locale.US)) {
        "LIVE_AUTHENTICATED", "WS_READY", "CONNECTED" -> FeedConnectionStatus.LIVE
        "TOKEN_EXPIRED" -> FeedConnectionStatus.TOKEN_EXPIRED
        "AUTHENTICATION_FAILED", "INVALID_TOKEN", "DATA_API_SUBSCRIPTION_REQUIRED", "AUTH_MISSING" -> FeedConnectionStatus.AUTHENTICATION_FAILED
        "CONNECTION_NOT_CONFIGURED", "NOT_CONFIGURED" -> FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED
        "OFFLINE" -> FeedConnectionStatus.OFFLINE
        else -> FeedConnectionStatus.OFFLINE
    }

    private fun appendFeedHealthLog(
        status: FeedConnectionStatus,
        providerName: String,
        message: String
    ) {
        val now = System.currentTimeMillis()
        val entry = FeedHealthLogEntry(
            id = "log_${now}_${uiEventSeq.incrementAndGet()}",
            timestampIst = IndianMarketClock.formatIstShort(now),
            status = status,
            providerName = providerName,
            message = message
        )
        _feedHealthLogs.value = (listOf(entry) + _feedHealthLogs.value).take(50)
    }

    private fun recordFeedAndSessionTransitions(
        feedState: FeedConnectionDashboardState,
        prefs: LocalAppPreferences,
        nowIst: String,
        todayPrefix: String
    ) {
        val prevFeed = previousFeedStatus
        if (prevFeed != feedState.connectionStatus) {
            appendFeedHealthLog(
                status = feedState.connectionStatus,
                providerName = feedState.providerName,
                message = "Feed status -> ${feedState.connectionStatus.label}" +
                    (feedState.feedErrors.firstOrNull()?.let { " ($it)" }.orEmpty())
            )
            if (prefs.alertSystemPause) {
                if (feedState.connectionStatus == FeedConnectionStatus.FEED_DISCONNECTED ||
                    feedState.connectionStatus == FeedConnectionStatus.AUTHENTICATION_FAILED
                ) {
                    val key = "feed_disc_${feedState.connectionStatus.name}_$nowIst"
                    if (dispatchedNotificationKeys.add(key)) {
                        notificationDispatcher?.notifyAlert(
                            channel = SignalAlertChannel.SYSTEM_AND_PAUSES,
                            title = "Feed Alert: ${feedState.connectionStatus.label}",
                            body = feedState.feedErrors.firstOrNull() ?: "Market feed interrupted. Monitoring automatically.",
                            notificationId = key.hashCode()
                        )
                    }
                } else if (prevFeed in setOf(FeedConnectionStatus.FEED_DISCONNECTED, FeedConnectionStatus.AUTHENTICATION_FAILED) &&
                    (feedState.connectionStatus == FeedConnectionStatus.LIVE || feedState.connectionStatus == FeedConnectionStatus.DELAYED)
                ) {
                    val key = "feed_restored_${feedState.connectionStatus.name}_$nowIst"
                    if (dispatchedNotificationKeys.add(key)) {
                        notificationDispatcher?.notifyAlert(
                            channel = SignalAlertChannel.SYSTEM_AND_PAUSES,
                            title = "Feed Restored: ${feedState.connectionStatus.label}",
                            body = "${feedState.providerName} connection healthy at $nowIst.",
                            notificationId = key.hashCode()
                        )
                    }
                }
            }
            previousFeedStatus = feedState.connectionStatus
        }

        val prevMkt = previousMarketStatus
        if (prevMkt != feedState.marketStatus) {
            val isOpenTransition = prevMkt != null &&
                (feedState.marketStatus == MarketStatus.MARKET_OPEN || feedState.marketStatus == MarketStatus.MARKET_CLOSED)
            if (isOpenTransition && prefs.alertMarketSession) {
                val key = "mkt_${feedState.marketStatus.name}_$todayPrefix"
                if (dispatchedNotificationKeys.add(key)) {
                    notificationDispatcher?.notifyAlert(
                        channel = SignalAlertChannel.SYSTEM_AND_PAUSES,
                        title = "Indian Exchange: ${feedState.marketStatus.label}",
                        body = "NSE/BSE session status updated at $nowIst.",
                        notificationId = key.hashCode()
                    )
                }
            }
            previousMarketStatus = feedState.marketStatus
        }
    }

    // --- WATCHLIST & ALERTS ---

    fun createWatchlist(name: String, symbols: List<String>) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            _feedbackMessage.value = "Watchlist name is required."
            return
        }
        viewModelScope.launch {
            val res = repository.saveWatchlist(currentUserId, null, trimmed, symbols)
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
        val normalized = symbol.trim().uppercase(Locale.US)
        val matched = IndianMarketCatalog.findBySymbol(normalized)
        if (matched == null) {
            _feedbackMessage.value = "Unknown symbol '$symbol'. Select a valid NSE/BSE symbol from catalog."
            return
        }
        if (targetPrice <= 0.0 || targetPrice.isNaN() || targetPrice.isInfinite()) {
            _feedbackMessage.value = "Target price must be greater than ₹0."
            return
        }
        viewModelScope.launch {
            val res = repository.createAlert(
                userId = currentUserId,
                symbol = matched.symbol,
                exchange = matched.exchange.name,
                alertType = "PRICE_ALERT",
                targetPrice = targetPrice,
                message = "Price alert set for ${matched.symbol} (${matched.exchange.name}) at ₹${"%.2f".format(targetPrice)}"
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
        session: Boolean,
        systemPause: Boolean = localPreferences.value.alertSystemPause,
        noTrade: Boolean = localPreferences.value.alertNoTradeUpdates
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
                session = session,
                systemPause = systemPause,
                noTrade = noTrade
            )
        }
    }

    fun setUserCapitalInr(capitalInr: Double) {
        viewModelScope.launch {
            prefsRepository.setUserCapitalInr(capitalInr)
            val updated = localPreferences.value.capitalProtectionConfig.copy(capitalInr = capitalInr)
            prefsRepository.saveCapitalProtectionConfig(updated)
            _feedbackMessage.value = "Capital risk baseline updated to ₹${String.format(Locale.US, "%,.0f", capitalInr.coerceIn(1_000.0, 100_000_000.0))}."
        }
    }

    fun updateCapitalProtectionConfig(config: CapitalProtectionConfig) {
        viewModelScope.launch {
            prefsRepository.saveCapitalProtectionConfig(config)
            _feedbackMessage.value = "Capital Protection Guardian rules saved."
        }
    }

    fun toggleEmergencyStop() {
        viewModelScope.launch {
            val next = !localPreferences.value.capitalProtectionConfig.emergencyStopActive
            prefsRepository.setEmergencyStop(next)
            _feedbackMessage.value = if (next) {
                "EMERGENCY STOP ACTIVATED — New trade setups locked."
            } else {
                "Emergency Stop released — Guardian resumed monitoring."
            }
        }
    }

    fun openTradeReview(opportunity: NextBestTradeOpportunity) {
        _selectedOpportunityForReview.value = opportunity
    }

    fun submitTradeReviewAndConfirm(
        opportunity: NextBestTradeOpportunity,
        actualManualEntryPrice: Double? = null,
        actualManualExitPrice: Double? = null,
        actualQuantity: Int? = null,
        notes: String = ""
    ) {
        val now = System.currentTimeMillis()
        val nowIst = IndianMarketClock.formatIstShort(now)
        val entryPlanned = opportunity.entryZoneLow ?: opportunity.currentMarketPrice ?: 0.0
        val record = ManualReviewedTradeRecord(
            id = "REV_${opportunity.tradingSymbol}_$now",
            symbol = opportunity.instrumentSymbol,
            tradingSymbol = opportunity.tradingSymbol,
            actionLabel = opportunity.actionType.label,
            plannedEntry = entryPlanned,
            plannedStopLoss = opportunity.stopLoss ?: 0.0,
            plannedTarget1 = opportunity.target1 ?: 0.0,
            evidenceScore = opportunity.evidenceBreakdown.totalScore,
            reviewedAtIst = nowIst,
            actualManualEntryPrice = actualManualEntryPrice,
            actualManualExitPrice = actualManualExitPrice,
            actualQuantity = actualQuantity ?: opportunity.suggestedQuantity,
            notes = notes.ifBlank { "Reviewed & Confirmed in Signalora AI (No broker order execution)." }
        )
        viewModelScope.launch {
            prefsRepository.addOrUpdateManualReviewedTrade(record)
            _feedbackMessage.value = "Trade Review saved (${record.actionLabel} • ${record.tradingSymbol}). No broker order executed."
        }
    }

    fun runWalkForwardBacktest(symbol: String = _selectedSymbol.value, timeframe: Timeframe = _selectedTimeframe.value) {
        viewModelScope.launch {
            val inst = IndianMarketCatalog.findBySymbol(symbol) ?: return@launch
            val quote = _marketQuotes.value.firstOrNull {
                it.instrument.symbol == symbol && timeframe == Timeframe.DAILY && it.candles.size >= 40
            } ?: marketDataProvider.fetchQuote(inst, timeframe)
            val costPct = localPreferences.value.capitalProtectionConfig.slippagePct * 2.0 + 0.1
            _walkForwardBacktestReport.value = withContext(Dispatchers.Default) {
                BacktestAndValidationEngine.runWalkForwardBacktest(
                    quote = quote,
                    timeframe = timeframe,
                    costAndSlippageRoundTripPct = costPct
                )
            }
        }
    }

    fun explainNextBestOptionWithAi() {
        val insight = _nextBestOptionInsight.value
        val eval = insight.selectedEvaluation
        val shield = _eventShieldStatus.value
        val spotQuote = _marketQuotes.value.firstOrNull { it.instrument.symbol == insight.indexName }
        viewModelScope.launch {
            _isExplainingOptionAi.value = true
            val res = aiRepository.explainOptionSignal(insight, eval, shield)
            res.onSuccess { narrative ->
                _lastOptionAiNarrative.value = narrative
                _twelvePointOptionExplanation.value = OptionSignalExplainer.buildTwelvePointExplanation(
                    insight = insight,
                    evaluation = eval,
                    spotQuote = spotQuote,
                    eventShieldStatus = shield,
                    aiNarrativeOverlay = narrative
                )
            }.onFailure { err ->
                _feedbackMessage.value = err.localizedMessage ?: "AI narrative unavailable."
            }
            _isExplainingOptionAi.value = false
        }
    }

    // --- PERFORMANCE ---

    fun setTrackingModeFilter(mode: TrackingMode?) {
        _selectedTrackingModeFilter.value = mode
    }

    fun computePerformance(records: List<SignalRecordDoc>, mode: TrackingMode?): PerformanceReport {
        return PerformanceAnalyticsEngine.computeReport(records, mode)
    }

    // --- FIREBASE APP CHECK DIAGNOSTICS ---

    fun refreshAppCheckDiagnostics(context: Context, forceRefresh: Boolean = false) {
        viewModelScope.launch {
            _isCheckingAppCheck.value = true
            try {
                val report = verifyAndRefreshAppCheckToken(context.applicationContext, forceRefresh = forceRefresh)
                _appCheckDiagnostic.value = report
                _feedbackMessage.value = "App Check (${report.tokenStatus.label}): ${report.providerModeLabel}"
            } finally {
                _isCheckingAppCheck.value = false
            }
        }
    }

    // --- AI ASSISTANT ---

    fun sendAssistantMessage(prompt: String) {
        if (prompt.isBlank()) return
        val trimmed = prompt.trim()
        val nowIst = IndianMarketClock.formatIstShort(System.currentTimeMillis())
        val userMsg = ChatMessage("u_${System.currentTimeMillis()}_${uiEventSeq.incrementAndGet()}", true, trimmed, nowIst)
        val priorHistory = _chatMessages.value.takeLast(8).map { msg ->
            (if (msg.isUser) "user" else "model") to msg.text
        }
        _chatMessages.value = _chatMessages.value + userMsg
        _aiChatError.value = null
        _aiChatLoading.value = true

        val recordsSnapshot = (signalHistoryState.value as? UiState.Success)?.data.orEmpty()
        val activeRecs = recordsSnapshot.filter { !it.statusEnum().isTerminal() }
        val perfSnapshot = PerformanceAnalyticsEngine.computeReport(recordsSnapshot, null)

        viewModelScope.launch {
            try {
                aiRepository.streamMarketAssistantReply(
                    userQuestion = trimmed,
                    groundedQuotes = _marketQuotes.value.take(15),
                    history = priorHistory,
                    globalReport = _globalBestSignalReport.value,
                    optionChains = _allOptionChains.value,
                    activeRecords = activeRecs,
                    exitAlerts = _autoExitAlerts.value,
                    performanceReport = perfSnapshot
                ).collect { reply ->
                    val botMsg = ChatMessage(
                        id = "m_${System.currentTimeMillis()}_${uiEventSeq.incrementAndGet()}",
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

    // --- AI VISUAL STUDIO (gemini-nano-banana-2.1 with 1K / 2K / 4K) ---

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
            recordConfigHistory("Appearance", "Theme switched to ${mode.name}")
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

    fun updateUserDisplayName(displayName: String) {
        val cleaned = displayName.trim()
        if (cleaned.length < 2 || cleaned.length > 60) {
            _feedbackMessage.value = "Display name must be between 2 and 60 characters."
            return
        }
        viewModelScope.launch {
            val profile = (userProfileState.value as? UiState.Success)?.data ?: return@launch
            val res = repository.updateUserPreferences(
                userId = currentUserId,
                displayName = cleaned,
                sebiRiskAcknowledged = profile.sebiRiskAcknowledged,
                notificationsEnabled = profile.notificationsEnabled,
                preferredTheme = profile.preferredTheme
            )
            if (res.isSuccess) {
                recordConfigHistory("Account", "Display name updated to $cleaned")
                _feedbackMessage.value = "Profile display name updated."
            } else {
                _feedbackMessage.value = res.exceptionOrNull()?.message ?: "Unable to update profile."
            }
        }
    }

    fun saveLanguagePreference(language: String) {
        val cleaned = language.trim()
        if (cleaned.isBlank()) {
            _feedbackMessage.value = "Select a valid language option."
            return
        }
        viewModelScope.launch {
            prefsRepository.setPreferredLanguage(cleaned)
            recordConfigHistory("Language", "Language set to $cleaned")
            _feedbackMessage.value = "Language updated to $cleaned."
        }
    }

    fun saveAiPreferences(
        minConfidence: Int,
        horizon: String,
        includeIndexOptions: Boolean,
        includeEquities: Boolean,
        includeFutures: Boolean
    ) {
        if (minConfidence !in 40..95) {
            _feedbackMessage.value = "Minimum AI confidence must be between 40% and 95%."
            return
        }
        if (!includeIndexOptions && !includeEquities && !includeFutures) {
            _feedbackMessage.value = "Select at least one signal asset class for AI scanning."
            return
        }
        viewModelScope.launch {
            prefsRepository.saveAiSignalPreferences(
                minConfidence = minConfidence,
                horizon = horizon,
                includeIndexOptions = includeIndexOptions,
                includeEquities = includeEquities,
                includeFutures = includeFutures
            )
            recordConfigHistory("AI Preferences", "MinConf=$minConfidence%, Horizon=$horizon")
            _feedbackMessage.value = "AI Signal Preferences saved."
        }
    }

    fun saveTradingInstrumentsPrefs(exchanges: Set<String>, segments: Set<String>) {
        if (exchanges.isEmpty() || segments.isEmpty()) {
            _feedbackMessage.value = "Select at least one exchange (NSE/BSE) and one trading segment."
            return
        }
        viewModelScope.launch {
            prefsRepository.saveTradingInstrumentsPrefs(exchanges, segments)
            recordConfigHistory("Instruments", "Exchanges=${exchanges.joinToString("/")} • Segments=${segments.joinToString("/")}")
            _feedbackMessage.value = "Trading instrument filters updated."
        }
    }

    fun saveSecurityPrivacyPrefs(requireConfirm: Boolean, maskSensitiveValues: Boolean) {
        viewModelScope.launch {
            prefsRepository.saveSecurityPrivacyPrefs(requireConfirm, maskSensitiveValues)
            recordConfigHistory("Security & Privacy", "ConfirmActions=$requireConfirm, MaskSecrets=$maskSensitiveValues")
            _feedbackMessage.value = "Security & Privacy settings updated."
        }
    }

    fun resetUserSettingsToDefault() {
        viewModelScope.launch {
            prefsRepository.resetUserSettingsToDefault()
            recordConfigHistory("Settings Hub", "User preferences reset to factory defaults")
            _feedbackMessage.value = "All personal settings reset to default values."
        }
    }

    fun resetOwnerSystemConfigToDefault() {
        if (!rbacTier.value.canManageAdminsAndSystemConfig) {
            _feedbackMessage.value = "Restricted: Verified Owner access required to reset global settings."
            return
        }
        val defaults = SystemConfigDoc(
            providerMode = IndependentMarketProvider.DEFAULT_PRIMARY.id,
            providerBaseUrl = "",
            privateOwnerTestingMode = true
        )
        viewModelScope.launch {
            marketDataProvider.stopLiveStream()
            prefsRepository.setSelectedMarketProvider(IndependentMarketProvider.DEFAULT_PRIMARY.id)
            prefsRepository.clearProviderCredentials()
            recordConfigHistory("Owner Control Centre", "System config reset to safe defaults (Private Mode ON)")
        }
        saveSystemConfigAsSuperAdmin(defaults)
    }

    private suspend fun recordConfigHistory(section: String, summary: String) {
        val now = System.currentTimeMillis()
        val entry = ConfigHistoryEntry(
            id = "cfg_${now}_${uiEventSeq.incrementAndGet()}",
            timestampIst = IndianMarketClock.formatIstShort(now),
            section = section,
            actorEmail = _authIdentity.value.first ?: "Trader",
            summary = summary
        )
        prefsRepository.appendConfigHistory(entry)
        if (isCurrentUserOwner()) {
            repository.recordSettingsAudit(section, "CONFIG_UPDATED", summary)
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
            recordConfigHistory("Compliance", "Market risk disclosure acknowledged=$acknowledged")
        }
    }

    fun toggleSignalEnginePaused() {
        val tier = rbacTier.value
        if (!tier.canEditEngineControls) {
            _feedbackMessage.value = "Restricted: Admin or Owner access required to pause or resume the signal engine."
            return
        }
        val current = systemConfig.value
        val next = current.copy(signalEnginePaused = !current.signalEnginePaused)
        if (tier.canManageAdminsAndSystemConfig) {
            saveSystemConfigAsSuperAdmin(next)
        } else {
            updateEngineStateAsAdmin(next.signalEnginePaused, next.autoScanEnabled, next.eventShieldForcePause)
        }
    }

    fun emergencyShutdownEngine() {
        val tier = rbacTier.value
        if (!tier.canEditEngineControls) {
            _feedbackMessage.value = "Restricted: Admin or Owner access required for emergency shutdown."
            return
        }
        val next = systemConfig.value.copy(
            signalEnginePaused = true,
            autoScanEnabled = false
        )
        if (tier.canManageAdminsAndSystemConfig) {
            saveSystemConfigAsSuperAdmin(next)
        } else {
            updateEngineStateAsAdmin(next.signalEnginePaused, next.autoScanEnabled, next.eventShieldForcePause)
        }
    }

    fun restartEngineAfterValidation() {
        val tier = rbacTier.value
        if (!tier.canEditEngineControls) {
            _feedbackMessage.value = "Restricted: Admin or Owner access required to restart the engine."
            return
        }
        val cfg = systemConfig.value
        val telemetry = marketDataProvider.getTelemetry()
        val hasValidRiskBounds = cfg.maxRiskPerTradePct in 0.1..5.0 && cfg.maxDailyRiskPct >= cfg.maxRiskPerTradePct
        val providerHealthy = !telemetry.connectionStatus.startsWith("Degraded")
        if (!hasValidRiskBounds || !providerHealthy) {
            _feedbackMessage.value = "Restart blocked by Safety Validation: verify risk bounds (0.1–5.0%) and healthy market data provider."
            return
        }
        val next = cfg.copy(
            signalEnginePaused = false,
            autoScanEnabled = true,
            eventShieldForcePause = false
        )
        if (tier.canManageAdminsAndSystemConfig) {
            saveSystemConfigAsSuperAdmin(next)
        } else {
            updateEngineStateAsAdmin(next.signalEnginePaused, next.autoScanEnabled, next.eventShieldForcePause)
        }
        refreshMarketData()
    }

    private fun updateEngineStateAsAdmin(
        signalEnginePaused: Boolean,
        autoScanEnabled: Boolean,
        eventShieldForcePause: Boolean
    ) {
        viewModelScope.launch {
            val res = repository.updateEngineStateAsAdmin(signalEnginePaused, autoScanEnabled, eventShieldForcePause)
            _feedbackMessage.value = if (res.isSuccess) {
                if (signalEnginePaused) "Signal Engine PAUSED globally." else "Signal Engine state updated."
            } else {
                "Admin engine update failed: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun saveSystemConfigAsSuperAdmin(config: SystemConfigDoc) {
        if (!rbacTier.value.canManageAdminsAndSystemConfig) {
            _feedbackMessage.value = "Restricted: Verified Owner access required to save global system configuration."
            return
        }
        val urlCheck = SettingsSecurityValidators.validateProviderRestUrl(config.providerBaseUrl, allowBlank = true)
        if (!urlCheck.isValid) {
            _feedbackMessage.value = "Validation failed: ${urlCheck.errorMessage}"
            return
        }
        if (config.maxRiskPerTradePct !in 0.25..10.0 || config.maxDailyRiskPct !in 0.25..25.0 || config.maxDailyRiskPct < config.maxRiskPerTradePct) {
            _feedbackMessage.value = "Validation failed: Daily Risk Cap must be >= Signal Risk % within valid safety bounds."
            return
        }
        val activeProviderId = IndependentMarketProvider.fromId(localPreferences.value.selectedMarketProvider).id
        val sanitized = config.copy(
            providerMode = activeProviderId,
            providerBaseUrl = urlCheck.normalizedUrl
        )
        viewModelScope.launch {
            val res = repository.saveSystemConfigAsSuperAdmin(sanitized)
            if (res.isSuccess) {
                recordConfigHistory(
                    "Owner Control",
                    "Saved engine controls: paused=${sanitized.signalEnginePaused}, private=${sanitized.privateOwnerTestingMode}"
                )
            }
            _feedbackMessage.value = if (res.isSuccess) {
                if (sanitized.signalEnginePaused) "Signal Engine PAUSED globally." else "Owner Control & Capital Protection configuration saved."
            } else {
                "Admin update failed: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun upsertAdmin(uid: String, email: String, name: String, role: String, status: String) {
        if (!rbacTier.value.canManageAdminsAndSystemConfig) {
            _feedbackMessage.value = "Restricted: Verified Owner access required to manage staff/admin roles."
            return
        }
        viewModelScope.launch {
            val perms = when (role.uppercase(Locale.US)) {
                UserRole.SUPER_ADMIN.name -> listOf("ALL_SUPER_ADMIN")
                UserRole.ADMIN.name -> listOf("VIEW_STATS", "MONITOR_SIGNALS", "MANAGE_SUPPORT", "RUN_DIAGNOSTICS", "PAUSE_ENGINE")
                else -> listOf("VIEW_STATS", "MONITOR_SIGNALS")
            }
            val res = repository.upsertAdminAsSuperAdmin(uid, email, name, role.uppercase(Locale.US), status, perms)
            _feedbackMessage.value = if (res.isSuccess) "Role assignment updated." else "Role update failed: ${res.exceptionOrNull()?.message}"
        }
    }

    fun updateUserRoleAsSuperAdmin(targetUserId: String, role: String) {
        if (!rbacTier.value.canManageAdminsAndSystemConfig) {
            _feedbackMessage.value = "Restricted: Verified Owner access required to update user roles."
            return
        }
        viewModelScope.launch {
            val res = repository.updateUserSubscriptionAsSuperAdmin(targetUserId, "FREE", "INACTIVE", role)
            _feedbackMessage.value = if (res.isSuccess) "User role updated (Free Equal Access preserved)." else res.exceptionOrNull()?.message
        }
    }

    fun publishActiveSignalAsAdmin() {
        if (!rbacTier.value.canEditEngineControls) {
            _feedbackMessage.value = "Restricted: Admin or Owner access required to publish signals."
            return
        }
        val cfg = systemConfig.value
        val prefs = localPreferences.value
        val hasAuthorizedLiveFeed = buildProviderConfig(prefs).isReadyForLiveStreaming
        if (cfg.privateOwnerTestingMode) {
            _feedbackMessage.value = "Blocked by Private Owner Testing Mode: disable Private Owner Testing Mode in Owner Control Centre before public publishing."
            return
        }
        if (!cfg.legalComplianceVerified || !cfg.sebiApprovalActive || !cfg.privacyPolicyReviewed || !cfg.termsReviewed || !cfg.securityTested || !hasAuthorizedLiveFeed) {
            _feedbackMessage.value = "Blocked by Release Compliance Gate: verify legal compliance, SEBI authorization, Privacy Policy, Terms, security checks, and an authorized live market data provider before publishing live actionable signals."
            return
        }
        val sig = _generatedSignal.value ?: _autoStockSignals.value.firstOrNull() ?: return
        viewModelScope.launch {
            val res = repository.publishSignalAsAdmin(sig, "FREE")
            _feedbackMessage.value = if (res.isSuccess) "Validated free signal published to all users." else res.exceptionOrNull()?.message
        }
    }

    override fun onCleared() {
        marketDataProvider.stopLiveStream()
        authStateListener?.let { listener ->
            runCatching { Firebase.auth.removeAuthStateListener(listener) }
        }
        super.onCleared()
    }

    fun changeAccountPassword(
        currentPassword: String,
        newPassword: String,
        confirmNewPassword: String,
        onSuccess: () -> Unit = {}
    ) {
        if (currentPassword.isBlank()) {
            _feedbackMessage.value = "Enter your current password to verify your identity."
            return
        }
        val email = _authSessionUser.value?.email
            ?: (userProfileState.value as? UiState.Success)?.data?.email
            ?: ""
        val validation = AuthSecurityManager.validatePasswordPolicy(newPassword, email)
        if (!validation.isValid) {
            _feedbackMessage.value = validation.primaryError ?: "New password does not meet security requirements."
            return
        }
        if (newPassword == currentPassword) {
            _feedbackMessage.value = "New password must be different from your current password."
            return
        }
        if (confirmNewPassword != newPassword) {
            _feedbackMessage.value = "Confirm new password does not match."
            return
        }
        viewModelScope.launch {
            _isUpdatingPassword.value = true
            val res = authGateway.changePassword(currentPassword, newPassword)
            _isUpdatingPassword.value = false
            res.onSuccess {
                _authSessionUser.value = runCatching { authGateway.currentSessionUser() }.getOrNull()
                recordConfigHistory("Security", "Account password updated securely")
                _feedbackMessage.value = "Password updated securely via Firebase Authentication."
                onSuccess()
            }.onFailure { err ->
                _feedbackMessage.value = err.message ?: "Unable to change password right now."
            }
        }
    }

    fun linkEmailPasswordAccount(
        newPassword: String,
        confirmNewPassword: String,
        onSuccess: () -> Unit = {}
    ) {
        val email = _authSessionUser.value?.email
            ?: (userProfileState.value as? UiState.Success)?.data?.email
            ?: ""
        val idCheck = AuthSecurityManager.normalizeAndValidateIdentifier(email)
        if (!idCheck.isValid) {
            _feedbackMessage.value = "A verified account email is required before setting an account password."
            return
        }
        val validation = AuthSecurityManager.validatePasswordPolicy(newPassword, idCheck.normalizedEmail)
        if (!validation.isValid) {
            _feedbackMessage.value = validation.primaryError ?: "Password does not meet security requirements."
            return
        }
        if (confirmNewPassword != newPassword) {
            _feedbackMessage.value = "Confirm password does not match."
            return
        }
        viewModelScope.launch {
            _isUpdatingPassword.value = true
            val res = authGateway.linkEmailPasswordToCurrentUser(idCheck.normalizedEmail, newPassword)
            _isUpdatingPassword.value = false
            res.onSuccess {
                _authSessionUser.value = runCatching { authGateway.currentSessionUser() }.getOrNull()
                recordConfigHistory("Security", "Email/Password login enabled on existing account")
                _feedbackMessage.value = "Account password linked securely. You can now sign in with Email & Password or Google."
                onSuccess()
            }.onFailure { err ->
                _feedbackMessage.value = err.message ?: "Unable to set account password right now."
            }
        }
    }

    fun sendAccountPasswordResetEmail() {
        val email = _authSessionUser.value?.email
            ?: (userProfileState.value as? UiState.Success)?.data?.email
            ?: ""
        val idCheck = AuthSecurityManager.normalizeAndValidateIdentifier(email)
        if (!idCheck.isValid) {
            _feedbackMessage.value = "No valid email address found on this account."
            return
        }
        viewModelScope.launch {
            val res = authGateway.sendPasswordResetEmail(idCheck.normalizedEmail)
            res.onSuccess {
                recordConfigHistory("Security", "Password reset email requested")
                _feedbackMessage.value = "Secure password reset link sent to ${idCheck.normalizedEmail}. Existing passwords are never exposed."
            }.onFailure { err ->
                _feedbackMessage.value = err.message ?: "Unable to send password reset email."
            }
        }
    }

    fun sendAccountEmailVerification() {
        viewModelScope.launch {
            val res = authGateway.sendEmailVerification()
            res.onSuccess {
                _feedbackMessage.value = "Verification email sent. Verify your inbox, then tap Refresh Status."
            }.onFailure { err ->
                _feedbackMessage.value = err.message ?: "Unable to send verification email."
            }
        }
    }

    fun refreshAuthSessionIdentity() {
        viewModelScope.launch {
            val reloaded = authGateway.reloadCurrentUser().getOrNull()
            _authSessionUser.value = reloaded ?: runCatching { authGateway.currentSessionUser() }.getOrNull()
            if (authEmailOverride == null) {
                val u = runCatching { Firebase.auth.currentUser }.getOrNull()
                _authIdentity.value = u?.email?.trim()?.ifBlank { null } to (u?.isEmailVerified ?: false)
            }
            _feedbackMessage.value = "Account verification status refreshed."
        }
    }

    fun updateSessionExpiryHours(hours: Long) {
        val safeHours = hours.coerceIn(1L, 168L)
        viewModelScope.launch {
            prefsRepository.updateSessionExpiryHours(safeHours)
            recordConfigHistory("Security", "Automatic session expiry set to ${safeHours}h")
            _feedbackMessage.value = "Automatic session expiration updated to ${safeHours} hour(s)."
        }
    }

    fun updateRememberMeSetting(enabled: Boolean) {
        val email = _authSessionUser.value?.email
            ?: (userProfileState.value as? UiState.Success)?.data?.email
            ?: ""
        viewModelScope.launch {
            prefsRepository.updateRememberMePreference(enabled, email)
            recordConfigHistory("Security", "Remember Me ${if (enabled) "enabled" else "disabled"}")
            _feedbackMessage.value = if (enabled) {
                "Remember Me enabled — session stays signed in until automatic expiration or logout."
            } else {
                "Remember Me disabled — login will be required when you reopen SIGNALORA AI."
            }
        }
    }

    fun prepareForLocalLogout() {
        marketDataProvider.stopLiveStream()
        viewModelScope.launch {
            runCatching { prefsRepository.clearLocalSessionOnLogout(preserveRememberedEmail = true) }
        }
    }

    fun logoutAllDevices(onComplete: () -> Unit) {
        marketDataProvider.stopLiveStream()
        viewModelScope.launch {
            val nowMs = System.currentTimeMillis()
            val revokeRes = repository.revokeAllDeviceSessions(currentUserId, nowMs)
            runCatching { prefsRepository.clearLocalSessionOnLogout(preserveRememberedEmail = false) }
            if (revokeRes.isFailure) {
                Log.w(TAG, "Remote session revocation warning: ${revokeRes.exceptionOrNull()?.message}")
            }
            onComplete()
        }
    }

    fun touchActiveSession() {
        viewModelScope.launch {
            runCatching { prefsRepository.touchSessionActivity(System.currentTimeMillis()) }
        }
    }

    fun deleteAccount(onComplete: () -> Unit) {
        viewModelScope.launch {
            val res = repository.deleteUserAccountRecord(currentUserId)
            if (res.isSuccess) onComplete()
            else _feedbackMessage.value = res.exceptionOrNull()?.message
        }
    }

    // =========================================================================
    // MASTER PLATFORM UPGRADE: FREE-FIRST, 5-MINUTE ENGINE, PAPER TRADING, CSV
    // =========================================================================

    fun setFiveMinuteTimeframe(timeframe: Timeframe) {
        _fiveMinuteTimeframe.value = timeframe
    }

    fun selectOperatingMode(mode: com.example.domain.model.SignaloraOperatingMode): String {
        if (mode == com.example.domain.model.SignaloraOperatingMode.FUTURE_REAL_TIME_MODE && !marketDataProvider.isConnectionConfigured()) {
            _operatingMode.value = com.example.domain.model.SignaloraOperatingMode.FREE_MODE
            return "Cannot activate Future Real-Time Mode yet: Owner must configure & verify authorized TrueData or DhanHQ credentials + active Data API subscription first."
        }
        _operatingMode.value = mode
        return if (mode == com.example.domain.model.SignaloraOperatingMode.FREE_MODE) {
            "Switched to FREE MODE (TradingView widgets + Manual/CSV/Historical)."
        } else {
            "Switched to FUTURE REAL-TIME MODE (Authorized verified feed)."
        }
    }

    fun importManualMarketSnapshot(input: com.example.data.market.ManualMarketSnapshotInput): String {
        val existing = com.example.data.market.FreeModeMarketDataImporter
            .getValidatedQuote(input.symbol)?.payload?.candles.orEmpty()
        val result = com.example.data.market.FreeModeMarketDataImporter.importManualSnapshot(
            input = input,
            existingCandles = existing
        )
        _dataQualityStatus.value = result.record.status
        _dataQualityReason.value = result.record.validationReason
        _importedDatasetsCount.value = com.example.data.market.FreeModeMarketDataImporter.getAllValidatedQuotes().size
        if (result.success && result.record.payload != null) {
            val quote = result.record.payload
            val existingList = _marketQuotes.value
            val replaced = if (existingList.any { it.instrument.symbol.equals(quote.instrument.symbol, ignoreCase = true) }) {
                existingList.map { if (it.instrument.symbol.equals(quote.instrument.symbol, ignoreCase = true)) quote else it }
            } else {
                listOf(quote) + existingList
            }
            _marketQuotes.value = replaced
            if (_selectedSymbol.value.equals(quote.instrument.symbol, ignoreCase = true)) {
                _detailQuote.value = quote
            }
            runFiveMinuteSignalScanNow()
            rebuildFeedConnectionDashboardState()
            viewModelScope.launch {
                runCatching {
                    repository.saveMarketSnapshotMetadata(
                        userId = currentUserId,
                        symbol = quote.instrument.symbol,
                        status = result.record.status,
                        source = result.record.source,
                        ltp = quote.lastPrice ?: 0.0,
                        barsCount = result.rowsImported
                    )
                }
            }
            return "Manual snapshot validated for ${quote.instrument.symbol} (${result.record.status.label}, ${result.rowsImported} bar(s))."
        }
        return "Rejected: ${result.record.validationReason}"
    }

    fun importOhlcvCsvDataset(symbol: String, csvContent: String): String {
        val result = com.example.data.market.FreeModeMarketDataImporter.importOhlcvCsv(
            symbol = symbol,
            timeframe = _fiveMinuteTimeframe.value,
            csvContent = csvContent
        )
        _dataQualityStatus.value = result.record.status
        _dataQualityReason.value = result.record.validationReason
        _importedDatasetsCount.value = com.example.data.market.FreeModeMarketDataImporter.getAllValidatedQuotes().size
        if (result.success && result.record.payload != null) {
            val quote = result.record.payload
            val existingList = _marketQuotes.value
            val replaced = if (existingList.any { it.instrument.symbol.equals(quote.instrument.symbol, ignoreCase = true) }) {
                existingList.map { if (it.instrument.symbol.equals(quote.instrument.symbol, ignoreCase = true)) quote else it }
            } else {
                listOf(quote) + existingList
            }
            _marketQuotes.value = replaced
            if (_selectedSymbol.value.equals(quote.instrument.symbol, ignoreCase = true)) {
                _detailQuote.value = quote
            }
            runFiveMinuteSignalScanNow()
            rebuildFeedConnectionDashboardState()
            viewModelScope.launch {
                runCatching {
                    repository.saveMarketSnapshotMetadata(
                        userId = currentUserId,
                        symbol = quote.instrument.symbol,
                        status = result.record.status,
                        source = result.record.source,
                        ltp = quote.lastPrice ?: 0.0,
                        barsCount = result.rowsImported
                    )
                }
            }
            return "Imported ${result.rowsImported} validated OHLCV candles for ${quote.instrument.symbol} (${result.record.status.label}). 5-minute signal evaluation complete."
        }
        return result.record.validationReason
    }

    fun importOptionChainCsvDataset(symbol: String, spotPrice: Double?, csvContent: String): String {
        val result = com.example.data.market.FreeModeMarketDataImporter.importOptionChainCsv(
            underlyingSymbol = symbol,
            spotPrice = spotPrice,
            csvContent = csvContent
        )
        if (result.success && result.record.payload != null) {
            val snap = result.record.payload
            _dataQualityStatus.value = result.record.status
            _dataQualityReason.value = result.record.validationReason
            _allOptionChains.value = _allOptionChains.value + (snap.underlyingSymbol to snap)
            if (_selectedDerivativesSymbol.value.equals(snap.underlyingSymbol, ignoreCase = true)) {
                _optionChain.value = snap
            }
            runFiveMinuteSignalScanNow()
            rebuildFeedConnectionDashboardState()
            return "Imported Option Chain CSV for ${snap.underlyingSymbol} (${snap.strikes.size} strikes, PCR=${snap.pcr ?: "N/A"}, MaxPain=${snap.maxPainStrike ?: "N/A"})."
        }
        return result.record.validationReason
    }

    fun runFiveMinuteSignalScanNow() {
        val nowMs = System.currentTimeMillis()
        val existingHistory = _fiveMinuteSignals.value
        val existingKeys = existingHistory.map { it.deduplicationKey }.toMutableSet()
        val newlyEvaluated = mutableListOf<com.example.domain.analysis.FiveMinuteSignal>()

        val validatedRecords = com.example.data.market.FreeModeMarketDataImporter.getAllValidatedQuotes()
        val liveQuotes = marketQuotes.value.filter { it.lastPrice != null && it.candles.isNotEmpty() }

        for (rec in validatedRecords) {
            val q = rec.payload ?: continue
            val completed = com.example.domain.analysis.FiveMinuteCandleBuilder
                .buildFromCandles(q.candles).completedCandles
            val chain = com.example.data.market.FreeModeMarketDataImporter
                .getValidatedOptionChain(q.instrument.symbol)?.payload
            val sig = com.example.domain.analysis.FiveMinuteSignalEngine.evaluateCompletedCandles(
                instrument = q.instrument,
                completedCandles = completed,
                dataQualityStatus = rec.status,
                dataSource = rec.source,
                timeframe = _fiveMinuteTimeframe.value,
                existingDeduplicationKeys = existingKeys,
                optionChain = chain,
                nowEpochMs = nowMs
            )
            newlyEvaluated += sig
            existingKeys += sig.deduplicationKey
            dispatchSmartSignalAlertIfEligible(sig, nowMs)
            if (sig.action != com.example.domain.analysis.FiveMinuteSignalAction.WAIT) {
                viewModelScope.launch {
                    runCatching { repository.saveFiveMinuteSignalToHistory(currentUserId, sig) }
                }
            }
        }

        for (q in liveQuotes) {
            if (validatedRecords.any { it.instrumentId.equals(q.instrument.symbol, ignoreCase = true) }) continue
            val evalRec = com.example.domain.validation.DataQualityEngine.evaluateQuote(
                quote = q,
                source = q.sourceLabel,
                nowEpochMs = nowMs
            )
            val completed = com.example.domain.analysis.FiveMinuteCandleBuilder
                .buildFromCandles(q.candles).completedCandles
            val sig = com.example.domain.analysis.FiveMinuteSignalEngine.evaluateCompletedCandles(
                instrument = q.instrument,
                completedCandles = completed,
                dataQualityStatus = evalRec.status,
                dataSource = evalRec.source,
                timeframe = _fiveMinuteTimeframe.value,
                existingDeduplicationKeys = existingKeys,
                nowEpochMs = nowMs
            )
            newlyEvaluated += sig
            existingKeys += sig.deduplicationKey
        }

        _fiveMinuteSignals.value = com.example.domain.analysis.SignalCsvExporter
            .deduplicateHistory(newlyEvaluated + existingHistory)
        _lastFiveMinuteAnalysisIst.value = IndianMarketClock.formatIstShort(nowMs)
    }

    private fun dispatchSmartSignalAlertIfEligible(
        signal: com.example.domain.analysis.FiveMinuteSignal,
        nowMs: Long
    ) {
        val alertsEnabled = (userProfileState.value as? UiState.Success)?.data?.notificationsEnabled ?: true
        val decision = com.example.notifications.SignalAlertPolicyEngine.evaluateSignalAlert(
            signal = signal,
            prefs = com.example.notifications.NotificationPreferences(
                enabled = alertsEnabled
            ),
            alreadyDeliveredKeys = deliveredAlertKeys,
            nowEpochMs = nowMs
        )
        if (decision.shouldDeliver && decision.eventType != null) {
            deliveredAlertKeys += decision.deduplicationKey
            viewModelScope.launch {
                runCatching {
                    repository.saveNotificationLog(
                        userId = currentUserId,
                        title = decision.title,
                        body = decision.body,
                        eventType = decision.eventType.name
                    )
                }
            }
        }
    }

    fun runFiveMinuteHistoricalBacktest(
        symbol: String,
        slippagePct: Double,
        brokeragePct: Double
    ): String {
        val clean = symbol.trim().uppercase(Locale.US)
        val record = com.example.data.market.FreeModeMarketDataImporter.getValidatedQuote(clean)
        val quote = record?.payload
        if (quote == null || quote.candles.isEmpty()) {
            return "No validated OHLCV candles found for $clean. Import an OHLCV CSV first in the 'OHLCV CSV' tab."
        }
        val report = com.example.domain.analysis.FiveMinuteBacktestEngine.runBacktest(
            instrument = quote.instrument,
            historicalCandles = quote.candles,
            config = com.example.domain.analysis.BacktestConfig(
                brokerageAndTaxesPct = brokeragePct.coerceIn(0.0, 2.0),
                slippagePct = slippagePct.coerceIn(0.0, 2.0)
            )
        )
        _lastFiveMinuteBacktest.value = report
        return "Backtest complete for ${report.symbol}: ${report.totalTrades} simulated trades | Win Rate ${report.winRatePct}% | PF ${report.profitFactor}."
    }

    fun simulatePaperTradeFromSignal(
        signal: com.example.domain.analysis.FiveMinuteSignal,
        quantity: Int = 25
    ) {
        val trade = com.example.domain.analysis.PaperTradingEngine.createSimulatedTradeFromSignal(
            signal = signal,
            quantity = quantity
        ) ?: run {
            _feedbackMessage.value = "Cannot open simulated paper trade on WAIT signal."
            return
        }
        val next = listOf(trade) + _paperTrades.value
        _paperTrades.value = next
        _paperPortfolioSummary.value = com.example.domain.analysis.PaperTradingEngine.summarize(next)
        _feedbackMessage.value = "Opened SIMULATED paper trade: ${trade.direction} ${trade.symbol} Qty ${trade.quantity} @ ₹${trade.entryPrice}."
        viewModelScope.launch {
            runCatching { repository.savePaperTrade(currentUserId, trade) }
        }
    }

    fun closePaperTradeManually(tradeId: String, exitPrice: Double) {
        var updatedTrade: com.example.domain.analysis.PaperTradeRecord? = null
        val next = _paperTrades.value.map { tr ->
            if (tr.id == tradeId) {
                com.example.domain.analysis.PaperTradingEngine.closeManually(tr, exitPrice).also {
                    updatedTrade = it
                }
            } else tr
        }
        _paperTrades.value = next
        _paperPortfolioSummary.value = com.example.domain.analysis.PaperTradingEngine.summarize(next)
        updatedTrade?.let { tr ->
            _feedbackMessage.value = "Closed SIMULATED paper trade ${tr.symbol} @ ₹${tr.currentOrExitPrice} (Virtual P&L ₹${tr.unrealizedOrRealizedPnlInr})."
            viewModelScope.launch {
                runCatching { repository.savePaperTrade(currentUserId, tr) }
            }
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
