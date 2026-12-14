package com.example

import android.Manifest
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CandlestickChart
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CandlestickChart
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.compose.runtime.produceState
import com.example.data.firebase.FirebaseAuthGateway
import com.example.data.firebase.SignaloraAiRepository
import com.example.data.firebase.SignaloraRepository
import com.example.data.firebase.configureAppCheck
import com.example.data.local.LocalAppPreferences
import com.example.data.local.OwnerDataConfiguration
import com.example.data.local.PreferencesRepository
import com.example.data.market.HybridIndianMarketDataProvider
import com.example.domain.security.AuthSecurityManager
import com.example.domain.security.SessionValidityStatus
import com.example.notifications.AndroidSignalNotificationDispatcher
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOut
import com.example.ui.viewmodel.UiState
import com.example.ui.screens.AdminPanelScreen
import com.example.ui.screens.AiAssistantAndStudioScreen
import com.example.ui.screens.CapitalGuardianSettingsScreen
import com.example.ui.screens.ConnectionDashboardScreen
import com.example.ui.screens.FreeDataAndBacktestScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.IndexAndStockFnoHubScreen
import com.example.ui.screens.LiveChartsWidgetsScreen
import com.example.ui.screens.MarketOverviewWidgetsScreen
import com.example.ui.screens.MoreHubScreen
import com.example.ui.screens.MultiScannerCenterScreen
import com.example.ui.screens.OrdersScreen
import com.example.ui.screens.PaperTradingScreen
import com.example.ui.screens.PortfolioScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.ResearchScreen
import com.example.ui.screens.ScannerAndDerivativesScreen
import com.example.ui.screens.SettingsHubScreen
import com.example.ui.screens.SignalHistoryCenterScreen
import com.example.ui.screens.SignalsAndChartScreen
import com.example.ui.screens.TradeReviewScreen
import com.example.ui.screens.WatchlistAndAlertsScreen
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.CharcoalBg
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.HighlightCyan
import com.example.ui.theme.PureWhite
import com.example.ui.theme.RoyalIndigo
import com.example.ui.theme.SignaloraTheme
import com.example.ui.viewmodel.SignaloraViewModel
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object SignaloraRoutes {
    const val HOME = "home"
    const val WATCHLIST = "watchlist"
    const val PORTFOLIO = "portfolio"
    const val ORDERS = "orders"
    const val RESEARCH = "research"
    const val MORE = "more"
    const val TRADE_REVIEW = "trade_review"
    const val CONNECTION_DASHBOARD = "connection_dashboard"
    const val CAPITAL_GUARDIAN = "capital_guardian"
    const val SIGNALS = "signals"
    const val SIGNALS_HISTORY = "signals_history"
    const val SCANNER = "scanner"
    const val DERIVATIVES = "derivatives"
    const val ALERTS = "alerts"
    const val PROFILE = "profile"
    const val SETTINGS = "settings"
    const val AI_ASSISTANT = "ai_assistant"
    const val VISUAL_STUDIO = "visual_studio"
    const val ADMIN_PANEL = "admin_panel"
    const val DATA_STATUS = "data_status"
    const val PAPER_TRADING = "paper_trading"
    const val SIGNAL_HISTORY_CENTER = "signal_history_center"
    const val MARKET_OVERVIEW_WIDGETS = "market_overview_widgets"
    const val LIVE_CHARTS = "live_charts"
    const val MULTI_SCANNER = "multi_scanner"
    const val INDEX_FNO_HUB = "index_fno_hub"
    const val STOCK_FNO_HUB = "stock_fno_hub"
}

data class MainNavTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

val SIGNALORA_MAIN_TABS = listOf(
    MainNavTab(SignaloraRoutes.HOME, "Home", Icons.Filled.Home, Icons.Outlined.Home),
    MainNavTab(SignaloraRoutes.DERIVATIVES, "Markets", Icons.Filled.CandlestickChart, Icons.Outlined.CandlestickChart),
    MainNavTab(SignaloraRoutes.SIGNALS, "Signals", Icons.Filled.Bolt, Icons.Outlined.Bolt),
    MainNavTab(SignaloraRoutes.PORTFOLIO, "Portfolio", Icons.Filled.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet),
    MainNavTab(SignaloraRoutes.SETTINGS, "Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Mandatory App Check configuration BEFORE setContent or ViewModels
        configureAppCheck(this, intent)

        setContent {
            var showSplash by remember { mutableStateOf(true) }
            LaunchedEffect(Unit) {
                delay(750)
                showSplash = false
            }
            Box(modifier = Modifier.fillMaxSize()) {
                SignaloraRootApp()
                AnimatedVisibility(
                    visible = showSplash,
                    exit = fadeOut()
                ) {
                    SignaloraSplashOverlay()
                }
            }
        }
    }
}

@Composable
private fun SignaloraSplashOverlay() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(CharcoalBg, RoyalIndigo.copy(alpha = 0.85f), CharcoalBg)
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(24.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(RoyalIndigo, ElectricBlue))),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ShowChart,
                    contentDescription = "Signalora AI",
                    tint = HighlightCyan,
                    modifier = Modifier.size(38.dp)
                )
            }
            Text(
                text = "SIGNALORA AI",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = PureWhite
            )
            Text(
                text = "ADVANCED MARKET INTELLIGENCE",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = HighlightCyan
            )
        }
    }
}

private object SignaloraProcessSessionState {
    var hasCompletedColdStartGate: Boolean = false
    var hasAuthenticatedInProcess: Boolean = false
    var explicitlyLoggedOut: Boolean = false
}

@Composable
fun SignaloraRootApp() {
    val context = LocalContext.current
    val isFirebaseInitialized = remember(context) {
        runCatching {
            FirebaseApp.getApps(context).isNotEmpty() || FirebaseApp.initializeApp(context) != null
        }.getOrDefault(false)
    }

    if (!isFirebaseInitialized) {
        SignaloraTheme(themeMode = AppThemeMode.LIGHT) {
            FirebaseConfigMissingScreen()
        }
        return
    }

    val prefsRepository = remember(context) { PreferencesRepository(context.applicationContext) }
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val rootScope = rememberCoroutineScope()

    val loadedPrefs by produceState<LocalAppPreferences?>(initialValue = null, prefsRepository) {
        prefsRepository.preferencesFlow.collect { value = it }
    }

    var currentUser by remember {
        mutableStateOf(runCatching { Firebase.auth.currentUser }.getOrNull())
    }
    var authNotice by remember { mutableStateOf<String?>(null) }
    var isInteractiveAuthInProgress by remember { mutableStateOf(false) }
    var coldStartGateEvaluated by remember { mutableStateOf(SignaloraProcessSessionState.hasCompletedColdStartGate) }

    DisposableEffect(Unit) {
        val auth = runCatching { Firebase.auth }.getOrNull()
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUser = firebaseAuth.currentUser
        }
        auth?.addAuthStateListener(listener)
        onDispose { auth?.removeAuthStateListener(listener) }
    }

    val prefsSnapshot = loadedPrefs
    if (prefsSnapshot == null) {
        // Hold authentication gate briefly until DataStore session prefs load (prevents flashing protected screens)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CharcoalBg)
        )
        return
    }

    // Evaluate cold-start Remember Me & session expiration ONCE on process launch (never mid-login!)
    LaunchedEffect(Unit) {
        if (!SignaloraProcessSessionState.hasCompletedColdStartGate) {
            val existingUser = runCatching { Firebase.auth.currentUser }.getOrNull()
            if (existingUser != null) {
                val status = AuthSecurityManager.evaluateSessionValidity(
                    hasAuthenticatedInProcess = SignaloraProcessSessionState.hasAuthenticatedInProcess,
                    rememberMeEnabled = prefsSnapshot.rememberMeEnabled,
                    sessionStartedAtEpochMs = prefsSnapshot.sessionStartedAtEpochMs,
                    sessionLastActiveAtEpochMs = prefsSnapshot.sessionLastActiveAtEpochMs,
                    sessionRevokedAfterEpochMs = 0L,
                    sessionExpiryHours = prefsSnapshot.sessionExpiryHours,
                    nowEpochMs = System.currentTimeMillis()
                )
                if (status != SessionValidityStatus.VALID) {
                    authNotice = status.noticeMessage
                    SignaloraProcessSessionState.hasAuthenticatedInProcess = false
                    SignaloraProcessSessionState.explicitlyLoggedOut = true
                    signOut(
                        credentialManager = credentialManager,
                        scope = rootScope,
                        preferencesRepository = prefsRepository,
                        preserveRememberedEmail = true
                    )
                } else {
                    SignaloraProcessSessionState.hasAuthenticatedInProcess = true
                }
            }
            SignaloraProcessSessionState.hasCompletedColdStartGate = true
            coldStartGateEvaluated = true
        }
    }

    if (!coldStartGateEvaluated) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CharcoalBg)
        )
        return
    }

    val user = currentUser
    if (user == null || isInteractiveAuthInProgress) {
        SignaloraTheme(themeMode = AppThemeMode.DARK) {
            AuthScreen(
                initialNotice = authNotice,
                allowSilentGoogleAutoSignIn = prefsSnapshot.rememberMeEnabled && !SignaloraProcessSessionState.explicitlyLoggedOut,
                preferencesRepository = prefsRepository,
                initialPrefs = prefsSnapshot,
                onAuthAttemptStarted = {
                    isInteractiveAuthInProgress = true
                },
                onAuthAttemptFinished = {
                    isInteractiveAuthInProgress = false
                },
                onAuthSuccess = { _, _ ->
                    SignaloraProcessSessionState.hasAuthenticatedInProcess = true
                    SignaloraProcessSessionState.explicitlyLoggedOut = false
                    authNotice = null
                    currentUser = runCatching { Firebase.auth.currentUser }.getOrNull()
                    isInteractiveAuthInProgress = false
                }
            )
        }
    } else {
        val networkOnlineState = remember(context) { MutableStateFlow(isDeviceNetworkOnline(context)) }
        DisposableEffect(context) {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    networkOnlineState.value = isDeviceNetworkOnline(context)
                }
                override fun onLost(network: Network) {
                    networkOnlineState.value = isDeviceNetworkOnline(context)
                }
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    networkOnlineState.value = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                }
            }
            runCatching { cm?.registerDefaultNetworkCallback(callback) }
            onDispose {
                runCatching { cm?.unregisterNetworkCallback(callback) }
            }
        }
        val uid = user.uid
        key(uid) {
            val viewModel: SignaloraViewModel = viewModel(
                key = uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY])
                        val dbId = app.getString(R.string.firestore_database_id)
                        val db = FirebaseFirestore.getInstance(dbId)
                        SignaloraViewModel(
                            currentUserId = uid,
                            repository = SignaloraRepository(db),
                            marketDataProvider = HybridIndianMarketDataProvider(),
                            aiRepository = SignaloraAiRepository(),
                            prefsRepository = PreferencesRepository(app.applicationContext),
                            notificationDispatcher = AndroidSignalNotificationDispatcher(app.applicationContext),
                            isNetworkOnlineProvider = { isDeviceNetworkOnline(app.applicationContext) },
                            networkOnlineFlow = networkOnlineState.asStateFlow(),
                            authGateway = FirebaseAuthGateway(app.applicationContext),
                            ownerDataConfig = OwnerDataConfiguration(app.applicationContext)
                        )
                    }
                }
            )
            val localPrefs by viewModel.localPreferences.collectAsStateWithLifecycle()
            SignaloraTheme(themeMode = localPrefs.themeMode) {
                SignaloraMainShell(
                    viewModel = viewModel,
                    preferencesRepository = prefsRepository,
                    loadedSessionPrefs = prefsSnapshot,
                    onSessionTerminated = { notice ->
                        SignaloraProcessSessionState.hasAuthenticatedInProcess = false
                        SignaloraProcessSessionState.explicitlyLoggedOut = true
                        authNotice = notice
                    }
                )
            }
        }
    }
}

private fun isDeviceNetworkOnline(context: Context): Boolean {
    return runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val activeNetwork = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(activeNetwork) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(true)
}

@Composable
fun SignaloraBottomBar(
    currentRoute: String?,
    onSelectRoute: (String) -> Unit
) {
    val ext = com.example.ui.theme.LocalSignaloraColors.current
    Column {
        HorizontalDivider(color = ext.cardBorder.copy(alpha = 0.7f), thickness = 1.dp)
        NavigationBar(
            containerColor = if (ext.isDark) ext.glassSurface else MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp
        ) {
            SIGNALORA_MAIN_TABS.forEach { tab ->
                val selected = currentRoute == tab.route
                NavigationBarItem(
                    selected = selected,
                    onClick = { onSelectRoute(tab.route) },
                    icon = {
                        Icon(
                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = tab.label
                        )
                    },
                    label = {
                        Text(
                            text = tab.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = ext.electricBlue,
                        selectedTextColor = ext.electricBlue,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        indicatorColor = ext.electricBlue.copy(alpha = if (ext.isDark) 0.18f else 0.12f)
                    ),
                    modifier = Modifier.testTag("nav_${tab.route}")
                )
            }
        }
    }
}

@Composable
fun SignaloraMainShell(
    viewModel: SignaloraViewModel,
    preferencesRepository: PreferencesRepository? = null,
    loadedSessionPrefs: LocalAppPreferences? = null,
    onSessionTerminated: (notice: String?) -> Unit = {}
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val snackbarHostState = remember { SnackbarHostState() }
    val feedback by viewModel.feedbackMessage.collectAsStateWithLifecycle()
    val vmPrefs by viewModel.localPreferences.collectAsStateWithLifecycle()
    val sessionPrefs = loadedSessionPrefs ?: vmPrefs
    val profileState by viewModel.userProfileState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }

    fun performSingleDeviceLogout(notice: String? = "Signed out securely.") {
        viewModel.prepareForLocalLogout()
        onSessionTerminated(notice)
        signOut(
            credentialManager = credentialManager,
            scope = scope,
            preferencesRepository = preferencesRepository,
            preserveRememberedEmail = true
        )
    }

    fun performLogoutAllDevices() {
        viewModel.logoutAllDevices {
            onSessionTerminated("Signed out from all devices securely.")
            signOut(
                credentialManager = credentialManager,
                scope = scope,
                preferencesRepository = preferencesRepository,
                preserveRememberedEmail = false
            )
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    LaunchedEffect(Unit) {
        viewModel.touchActiveSession()
        AndroidSignalNotificationDispatcher.ensureChannelsCreated(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !AndroidSignalNotificationDispatcher.hasNotificationPermission(context)
        ) {
            runCatching {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // Reactive cross-device revocation check (Logout from All Devices)
    val remoteRevokedAfterMs = (profileState as? UiState.Success)?.data?.sessionRevokedAfterEpochMs ?: 0L
    LaunchedEffect(remoteRevokedAfterMs, sessionPrefs.sessionStartedAtEpochMs) {
        if (sessionPrefs.sessionStartedAtEpochMs <= 0L) return@LaunchedEffect
        val status = AuthSecurityManager.evaluateSessionValidity(
            hasAuthenticatedInProcess = true,
            rememberMeEnabled = sessionPrefs.rememberMeEnabled,
            sessionStartedAtEpochMs = sessionPrefs.sessionStartedAtEpochMs,
            sessionLastActiveAtEpochMs = sessionPrefs.sessionLastActiveAtEpochMs,
            sessionRevokedAfterEpochMs = remoteRevokedAfterMs,
            sessionExpiryHours = sessionPrefs.sessionExpiryHours,
            nowEpochMs = System.currentTimeMillis()
        )
        if (status != SessionValidityStatus.VALID) {
            performSingleDeviceLogout(status.noticeMessage)
        }
    }

    // Periodic automatic session expiration heartbeat
    LaunchedEffect(sessionPrefs.sessionStartedAtEpochMs, sessionPrefs.sessionExpiryHours, sessionPrefs.rememberMeEnabled) {
        while (true) {
            delay(30_000L)
            if (sessionPrefs.sessionStartedAtEpochMs <= 0L) continue
            val status = AuthSecurityManager.evaluateSessionValidity(
                hasAuthenticatedInProcess = true,
                rememberMeEnabled = sessionPrefs.rememberMeEnabled,
                sessionStartedAtEpochMs = sessionPrefs.sessionStartedAtEpochMs,
                sessionLastActiveAtEpochMs = sessionPrefs.sessionLastActiveAtEpochMs,
                sessionRevokedAfterEpochMs = remoteRevokedAfterMs,
                sessionExpiryHours = sessionPrefs.sessionExpiryHours,
                nowEpochMs = System.currentTimeMillis()
            )
            if (status != SessionValidityStatus.VALID) {
                performSingleDeviceLogout(status.noticeMessage)
                break
            }
        }
    }

    LaunchedEffect(feedback) {
        feedback?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearFeedback()
        }
    }

    var homeScrollToTopTrigger by remember { mutableIntStateOf(0) }

    val activeMainRoute = SIGNALORA_MAIN_TABS.firstOrNull { tab ->
        currentDestination?.hierarchy?.any { it.route == tab.route } == true
    }?.route

    fun navigateSingle(route: String) {
        if (currentDestination?.route == route) return
        navController.navigate(route) {
            launchSingleTop = true
        }
    }

    fun navigateTopTab(route: String) {
        if (route == SignaloraRoutes.HOME) {
            if (currentDestination?.route == SignaloraRoutes.HOME) {
                homeScrollToTopTrigger += 1
                return
            }
            val poppedToHome = navController.popBackStack(SignaloraRoutes.HOME, inclusive = false)
            if (!poppedToHome) {
                navController.navigate(SignaloraRoutes.HOME) {
                    popUpTo(navController.graph.findStartDestination().id) {
                        inclusive = true
                        saveState = false
                    }
                    launchSingleTop = true
                    restoreState = false
                }
            }
            return
        }
        val preserveCurrentTabState = activeMainRoute != null && activeMainRoute != SignaloraRoutes.HOME
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = preserveCurrentTabState
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = if (useRail) WindowInsets.safeDrawing else WindowInsets.statusBars,
            bottomBar = {
                if (!useRail) {
                    SignaloraBottomBar(
                        currentRoute = activeMainRoute,
                        onSelectRoute = ::navigateTopTab
                    )
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail {
                        SIGNALORA_MAIN_TABS.forEach { tab ->
                            val selected = activeMainRoute == tab.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopTab(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label, maxLines = 1) },
                                modifier = Modifier.testTag("rail_${tab.route}")
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = SignaloraRoutes.HOME,
                    modifier = Modifier.weight(1f).fillMaxSize()
                ) {
                    composable(SignaloraRoutes.HOME) {
                        HomeDashboardScreen(
                            viewModel = viewModel,
                            scrollToTopTrigger = homeScrollToTopTrigger,
                            onOpenSymbol = { sym ->
                                viewModel.loadInstrumentDetail(sym)
                                navigateSingle(SignaloraRoutes.SIGNALS)
                            },
                            onNavigateOptions = { navigateSingle(SignaloraRoutes.DERIVATIVES) },
                            onNavigateOptionsFor = { underlying ->
                                viewModel.loadDerivatives(underlying)
                                navigateSingle(SignaloraRoutes.DERIVATIVES)
                            },
                            onNavigateSearch = { navigateSingle(SignaloraRoutes.SCANNER) },
                            onNavigateProfile = { navigateSingle(SignaloraRoutes.SETTINGS) },
                            onNavigateResearch = { navigateTopTab(SignaloraRoutes.RESEARCH) },
                            onNavigateWatchlist = { navigateSingle(SignaloraRoutes.WATCHLIST) },
                            onNavigateAiAssistant = { navigateSingle(SignaloraRoutes.AI_ASSISTANT) },
                            onNavigateVisualStudio = { navigateSingle(SignaloraRoutes.VISUAL_STUDIO) },
                            onNavigateHistory = { navigateSingle(SignaloraRoutes.SIGNALS_HISTORY) },
                            onNavigateAlerts = { navigateSingle(SignaloraRoutes.ALERTS) },
                            onNavigateScanner = { navigateSingle(SignaloraRoutes.SCANNER) },
                            onNavigatePortfolio = { navigateSingle(SignaloraRoutes.PORTFOLIO) },
                            onNavigateConnectionDashboard = { navigateSingle(SignaloraRoutes.CONNECTION_DASHBOARD) },
                            onNavigateCapitalGuardian = { navigateSingle(SignaloraRoutes.CAPITAL_GUARDIAN) },
                            onOpenTradeReview = { opp ->
                                viewModel.openTradeReview(opp)
                                navigateSingle(SignaloraRoutes.TRADE_REVIEW)
                            },
                            onNavigateMarketOverview = { navigateSingle(SignaloraRoutes.MARKET_OVERVIEW_WIDGETS) },
                            onNavigateLiveCharts = { navigateSingle(SignaloraRoutes.LIVE_CHARTS) },
                            onNavigateMultiScanner = { navigateSingle(SignaloraRoutes.MULTI_SCANNER) },
                            onNavigateIndexFno = { navigateSingle(SignaloraRoutes.INDEX_FNO_HUB) },
                            onNavigateStockFno = { navigateSingle(SignaloraRoutes.STOCK_FNO_HUB) },
                            onNavigatePaperTrading = { navigateSingle(SignaloraRoutes.PAPER_TRADING) },
                            onNavigateSignalHistoryCenter = { navigateSingle(SignaloraRoutes.SIGNAL_HISTORY_CENTER) },
                            onNavigateDataStatus = { navigateSingle(SignaloraRoutes.DATA_STATUS) },
                            onNavigateOwnerControl = { navigateSingle(SignaloraRoutes.ADMIN_PANEL) }
                        )
                    }
                    composable(SignaloraRoutes.WATCHLIST) {
                        WatchlistAndAlertsScreen(
                            viewModel = viewModel,
                            initialTab = 0,
                            onOpenSymbol = { sym ->
                                viewModel.loadInstrumentDetail(sym)
                                navController.navigate(SignaloraRoutes.SIGNALS)
                            }
                        )
                    }
                    composable(SignaloraRoutes.PORTFOLIO) {
                        PortfolioScreen(
                            viewModel = viewModel,
                            onOpenSymbol = { sym ->
                                viewModel.loadInstrumentDetail(sym)
                                navController.navigate(SignaloraRoutes.SIGNALS)
                            }
                        )
                    }
                    composable(SignaloraRoutes.ORDERS) {
                        OrdersScreen(
                            viewModel = viewModel,
                            onOpenSymbol = { sym ->
                                viewModel.loadInstrumentDetail(sym)
                                navController.navigate(SignaloraRoutes.SIGNALS)
                            },
                            onOpenPortfolio = { navController.navigate(SignaloraRoutes.PORTFOLIO) }
                        )
                    }
                    composable(SignaloraRoutes.RESEARCH) {
                        ResearchScreen(
                            viewModel = viewModel,
                            onOpenSymbol = { sym ->
                                viewModel.loadInstrumentDetail(sym)
                                navController.navigate(SignaloraRoutes.SIGNALS)
                            },
                            onOpenOptionChain = { navController.navigate(SignaloraRoutes.DERIVATIVES) }
                        )
                    }
                    composable(SignaloraRoutes.MORE) {
                        MoreHubScreen(
                            viewModel = viewModel,
                            onNavigateWatchlist = { navController.navigate(SignaloraRoutes.WATCHLIST) },
                            onNavigatePortfolio = { navController.navigate(SignaloraRoutes.PORTFOLIO) },
                            onNavigateConnectionDashboard = { navController.navigate(SignaloraRoutes.CONNECTION_DASHBOARD) },
                            onNavigateCapitalGuardian = { navController.navigate(SignaloraRoutes.CAPITAL_GUARDIAN) },
                            onNavigateScanner = { navController.navigate(SignaloraRoutes.SCANNER) },
                            onNavigateDerivatives = { navController.navigate(SignaloraRoutes.DERIVATIVES) },
                            onNavigateAlerts = { navController.navigate(SignaloraRoutes.ALERTS) },
                            onNavigateAiAssistant = { navController.navigate(SignaloraRoutes.AI_ASSISTANT) },
                            onNavigateVisualStudio = { navController.navigate(SignaloraRoutes.VISUAL_STUDIO) },
                            onNavigateProfile = { navController.navigate(SignaloraRoutes.PROFILE) },
                            onNavigateAdminPanel = { navController.navigate(SignaloraRoutes.ADMIN_PANEL) },
                            onNavigateSettings = { navController.navigate(SignaloraRoutes.SETTINGS) }
                        )
                    }
                    composable(SignaloraRoutes.TRADE_REVIEW) {
                        val selectedOpp by viewModel.selectedOpportunityForReview.collectAsStateWithLifecycle()
                        val cpStatus by viewModel.capitalProtectionStatus.collectAsStateWithLifecycle()
                        TradeReviewScreen(
                            opportunity = selectedOpp,
                            protectionStatus = cpStatus,
                            onBack = { navController.popBackStack() },
                            onConfirmReview = { entry, exit, qty, notes ->
                                selectedOpp?.let {
                                    viewModel.submitTradeReviewAndConfirm(it, entry, exit, qty, notes)
                                }
                                navController.popBackStack()
                            }
                        )
                    }
                    composable(SignaloraRoutes.CONNECTION_DASHBOARD) {
                        ConnectionDashboardScreen(
                            viewModel = viewModel,
                            onBack = { navController.popBackStack() },
                            onOpenAdminPanel = { navController.navigate(SignaloraRoutes.ADMIN_PANEL) }
                        )
                    }
                    composable(SignaloraRoutes.CAPITAL_GUARDIAN) {
                        CapitalGuardianSettingsScreen(
                            viewModel = viewModel,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(SignaloraRoutes.SIGNALS) {
                        SignalsAndChartScreen(viewModel = viewModel, initialTab = 0)
                    }
                    composable(SignaloraRoutes.SIGNALS_HISTORY) {
                        SignalsAndChartScreen(viewModel = viewModel, initialTab = 1)
                    }
                    composable(SignaloraRoutes.SCANNER) {
                        ScannerAndDerivativesScreen(
                            viewModel = viewModel,
                            initialTab = 0,
                            onOpenSymbol = { sym ->
                                viewModel.loadInstrumentDetail(sym)
                                navController.navigate(SignaloraRoutes.SIGNALS)
                            },
                            onNavigateAiAssistant = { navigateSingle(SignaloraRoutes.AI_ASSISTANT) },
                            onNavigateHistory = { navigateSingle(SignaloraRoutes.SIGNALS_HISTORY) }
                        )
                    }
                    composable(SignaloraRoutes.DERIVATIVES) {
                        ScannerAndDerivativesScreen(
                            viewModel = viewModel,
                            initialTab = 1,
                            onOpenSymbol = { sym ->
                                viewModel.loadInstrumentDetail(sym)
                                navController.navigate(SignaloraRoutes.SIGNALS)
                            },
                            onNavigateAiAssistant = { navigateSingle(SignaloraRoutes.AI_ASSISTANT) },
                            onNavigateHistory = { navigateSingle(SignaloraRoutes.SIGNALS_HISTORY) }
                        )
                    }
                    composable(SignaloraRoutes.ALERTS) {
                        WatchlistAndAlertsScreen(
                            viewModel = viewModel,
                            initialTab = 1,
                            onOpenSymbol = { sym ->
                                viewModel.loadInstrumentDetail(sym)
                                navController.navigate(SignaloraRoutes.SIGNALS)
                            }
                        )
                    }
                    composable(SignaloraRoutes.AI_ASSISTANT) {
                        AiAssistantAndStudioScreen(viewModel = viewModel, initialTab = 0)
                    }
                    composable(SignaloraRoutes.VISUAL_STUDIO) {
                        AiAssistantAndStudioScreen(viewModel = viewModel, initialTab = 1)
                    }
                    composable(SignaloraRoutes.PROFILE) {
                        ProfileScreen(
                            viewModel = viewModel,
                            onOpenAdminPanel = { navController.navigate(SignaloraRoutes.ADMIN_PANEL) },
                            onSignOut = { performSingleDeviceLogout() },
                            onLogoutAllDevices = { performLogoutAllDevices() }
                        )
                    }
                    composable(SignaloraRoutes.SETTINGS) {
                        SettingsHubScreen(
                            viewModel = viewModel,
                            onBack = {
                                if (!navController.popBackStack()) {
                                    navigateTopTab(SignaloraRoutes.HOME)
                                }
                            },
                            onOpenAdminPanel = { navController.navigate(SignaloraRoutes.ADMIN_PANEL) },
                            onOpenConnectionDashboard = { navController.navigate(SignaloraRoutes.CONNECTION_DASHBOARD) },
                            onSignOut = { performSingleDeviceLogout() },
                            onLogoutAllDevices = { performLogoutAllDevices() }
                        )
                    }
                    composable(SignaloraRoutes.ADMIN_PANEL) {
                        AdminPanelScreen(
                            viewModel = viewModel,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(SignaloraRoutes.DATA_STATUS) {
                        val opMode by viewModel.operatingMode.collectAsStateWithLifecycle()
                        val dqStatus by viewModel.dataQualityStatus.collectAsStateWithLifecycle()
                        val dqReason by viewModel.dataQualityReason.collectAsStateWithLifecycle()
                        val importedCount by viewModel.importedDatasetsCount.collectAsStateWithLifecycle()
                        val lastBt by viewModel.lastFiveMinuteBacktest.collectAsStateWithLifecycle()
                        FreeDataAndBacktestScreen(
                            operatingModeLabel = opMode.label,
                            dataQualityStatus = dqStatus,
                            dataQualityReason = dqReason,
                            importedSymbolsCount = importedCount,
                            lastBacktestReport = lastBt,
                            onImportManualSnapshot = { viewModel.importManualMarketSnapshot(it) },
                            onImportOhlcvCsv = { sym, csv -> viewModel.importOhlcvCsvDataset(sym, csv) },
                            onImportOptionChainCsv = { sym, spot, csv -> viewModel.importOptionChainCsvDataset(sym, spot, csv) },
                            onRunFiveMinuteBacktest = { sym, slip, brok -> viewModel.runFiveMinuteHistoricalBacktest(sym, slip, brok) },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(SignaloraRoutes.PAPER_TRADING) {
                        val summary by viewModel.paperPortfolioSummary.collectAsStateWithLifecycle()
                        val trades by viewModel.paperTrades.collectAsStateWithLifecycle()
                        PaperTradingScreen(
                            summary = summary,
                            trades = trades,
                            onClosePaperTrade = { id, price -> viewModel.closePaperTradeManually(id, price) },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(SignaloraRoutes.SIGNAL_HISTORY_CENTER) {
                        val history by viewModel.fiveMinuteSignals.collectAsStateWithLifecycle()
                        SignalHistoryCenterScreen(
                            historySignals = history,
                            onSimulatePaperTrade = { viewModel.simulatePaperTradeFromSignal(it) },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(SignaloraRoutes.MARKET_OVERVIEW_WIDGETS) {
                        MarketOverviewWidgetsScreen(
                            onOpenLiveCharts = { navigateSingle(SignaloraRoutes.LIVE_CHARTS) },
                            onOpenDataStatus = { navigateSingle(SignaloraRoutes.DATA_STATUS) },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(SignaloraRoutes.LIVE_CHARTS) {
                        LiveChartsWidgetsScreen(
                            initialSymbol = "NSE:NIFTY",
                            onOpenDataStatus = { navigateSingle(SignaloraRoutes.DATA_STATUS) },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(SignaloraRoutes.MULTI_SCANNER) {
                        val sigs by viewModel.fiveMinuteSignals.collectAsStateWithLifecycle()
                        MultiScannerCenterScreen(
                            signals = sigs,
                            onRunFiveMinuteScanNow = { viewModel.runFiveMinuteSignalScanNow() },
                            onSimulatePaperTrade = { viewModel.simulatePaperTradeFromSignal(it) },
                            onOpenDataStatus = { navigateSingle(SignaloraRoutes.DATA_STATUS) },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(SignaloraRoutes.INDEX_FNO_HUB) {
                        val sigs by viewModel.fiveMinuteSignals.collectAsStateWithLifecycle()
                        val tf by viewModel.fiveMinuteTimeframe.collectAsStateWithLifecycle()
                        IndexAndStockFnoHubScreen(
                            isIndexMode = true,
                            signals = sigs,
                            onSelectTimeframe = { viewModel.setFiveMinuteTimeframe(it) },
                            selectedTimeframe = tf,
                            onRunFiveMinuteScanNow = { viewModel.runFiveMinuteSignalScanNow() },
                            onSimulatePaperTrade = { viewModel.simulatePaperTradeFromSignal(it) },
                            onOpenOptionChain = { sym ->
                                viewModel.loadDerivatives(sym)
                                navigateSingle(SignaloraRoutes.DERIVATIVES)
                            },
                            onOpenDataStatus = { navigateSingle(SignaloraRoutes.DATA_STATUS) },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(SignaloraRoutes.STOCK_FNO_HUB) {
                        val sigs by viewModel.fiveMinuteSignals.collectAsStateWithLifecycle()
                        val tf by viewModel.fiveMinuteTimeframe.collectAsStateWithLifecycle()
                        IndexAndStockFnoHubScreen(
                            isIndexMode = false,
                            signals = sigs,
                            onSelectTimeframe = { viewModel.setFiveMinuteTimeframe(it) },
                            selectedTimeframe = tf,
                            onRunFiveMinuteScanNow = { viewModel.runFiveMinuteSignalScanNow() },
                            onSimulatePaperTrade = { viewModel.simulatePaperTradeFromSignal(it) },
                            onOpenOptionChain = { sym ->
                                viewModel.loadDerivatives(sym)
                                navigateSingle(SignaloraRoutes.DERIVATIVES)
                            },
                            onOpenDataStatus = { navigateSingle(SignaloraRoutes.DATA_STATUS) },
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FirebaseConfigMissingScreen() {
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = "Firebase configuration missing",
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(56.dp)
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = "Firebase Configuration Missing",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "This APK was built without google-services.json. Configure GOOGLE_SERVICES_JSON_BASE64 in GitHub Actions Secrets and rebuild the APK to enable authentication and market sync.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 460.dp)
            )
        }
    }
}
