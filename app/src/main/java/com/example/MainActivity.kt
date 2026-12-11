package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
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
import com.example.data.firebase.SignaloraAiRepository
import com.example.data.firebase.SignaloraRepository
import com.example.data.firebase.configureAppCheck
import com.example.data.local.PreferencesRepository
import com.example.data.market.HybridIndianMarketDataProvider
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOut
import com.example.ui.screens.AdminPanelScreen
import com.example.ui.screens.AiAssistantAndStudioScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.ScannerAndDerivativesScreen
import com.example.ui.screens.SignalsAndChartScreen
import com.example.ui.screens.WatchlistAndAlertsScreen
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.SignaloraTheme
import com.example.ui.viewmodel.SignaloraViewModel
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

object SignaloraRoutes {
    const val HOME = "home"
    const val SIGNALS = "signals"
    const val SIGNALS_HISTORY = "signals_history"
    const val SCANNER = "scanner"
    const val DERIVATIVES = "derivatives"
    const val WATCHLIST = "watchlist"
    const val ALERTS = "alerts"
    const val PROFILE = "profile"
    const val AI_ASSISTANT = "ai_assistant"
    const val VISUAL_STUDIO = "visual_studio"
    const val ADMIN_PANEL = "admin_panel"
}

private data class MainNavTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val MAIN_TABS = listOf(
    MainNavTab(SignaloraRoutes.HOME, "Home", Icons.Filled.Home, Icons.Outlined.Home),
    MainNavTab(SignaloraRoutes.SIGNALS, "Signals", Icons.Filled.Bolt, Icons.Outlined.Bolt),
    MainNavTab(SignaloraRoutes.SCANNER, "Scanner", Icons.Filled.Radar, Icons.Outlined.Radar),
    MainNavTab(SignaloraRoutes.WATCHLIST, "Watchlist", Icons.Filled.Bookmark, Icons.Outlined.BookmarkBorder),
    MainNavTab(SignaloraRoutes.PROFILE, "Profile", Icons.Filled.Person, Icons.Outlined.Person)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // STEP 1: Mandatory App Check configuration BEFORE setContent or ViewModels
        configureAppCheck(this, intent)

        setContent {
            SignaloraRootApp()
        }
    }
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
        SignaloraTheme(themeMode = AppThemeMode.DARK) {
            FirebaseConfigMissingScreen()
        }
        return
    }

    var currentUser by remember {
        mutableStateOf(runCatching { Firebase.auth.currentUser }.getOrNull())
    }

    DisposableEffect(Unit) {
        val auth = runCatching { Firebase.auth }.getOrNull()
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUser = firebaseAuth.currentUser
        }
        auth?.addAuthStateListener(listener)
        onDispose { auth?.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        SignaloraTheme(themeMode = AppThemeMode.DARK) {
            AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
        }
    } else {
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
                            prefsRepository = PreferencesRepository(app.applicationContext)
                        )
                    }
                }
            )
            val localPrefs by viewModel.localPreferences.collectAsStateWithLifecycle()
            SignaloraTheme(themeMode = localPrefs.themeMode) {
                SignaloraMainShell(viewModel = viewModel)
            }
        }
    }
}

@Composable
fun SignaloraMainShell(viewModel: SignaloraViewModel) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val snackbarHostState = remember { SnackbarHostState() }
    val feedback by viewModel.feedbackMessage.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }

    LaunchedEffect(feedback) {
        feedback?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearFeedback()
        }
    }

    fun navigateTopTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (!useRail) {
                    NavigationBar {
                        MAIN_TABS.forEach { tab ->
                            val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTopTab(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("nav_${tab.route}")
                            )
                        }
                    }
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
                        MAIN_TABS.forEach { tab ->
                            val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopTab(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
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
                            onOpenSymbol = { sym ->
                                viewModel.loadInstrumentDetail(sym)
                                navigateTopTab(SignaloraRoutes.SIGNALS)
                            },
                            onNavigateOptions = { navController.navigate(SignaloraRoutes.DERIVATIVES) },
                            onNavigateAiAssistant = { navController.navigate(SignaloraRoutes.AI_ASSISTANT) },
                            onNavigateVisualStudio = { navController.navigate(SignaloraRoutes.VISUAL_STUDIO) },
                            onNavigateHistory = { navController.navigate(SignaloraRoutes.SIGNALS_HISTORY) },
                            onNavigateAlerts = { navController.navigate(SignaloraRoutes.ALERTS) },
                            onNavigateScanner = { navigateTopTab(SignaloraRoutes.SCANNER) }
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
                                navigateTopTab(SignaloraRoutes.SIGNALS)
                            }
                        )
                    }
                    composable(SignaloraRoutes.DERIVATIVES) {
                        ScannerAndDerivativesScreen(
                            viewModel = viewModel,
                            initialTab = 1,
                            onOpenSymbol = { sym ->
                                viewModel.loadInstrumentDetail(sym)
                                navigateTopTab(SignaloraRoutes.SIGNALS)
                            }
                        )
                    }
                    composable(SignaloraRoutes.WATCHLIST) {
                        WatchlistAndAlertsScreen(
                            viewModel = viewModel,
                            initialTab = 0,
                            onOpenSymbol = { sym ->
                                viewModel.loadInstrumentDetail(sym)
                                navigateTopTab(SignaloraRoutes.SIGNALS)
                            }
                        )
                    }
                    composable(SignaloraRoutes.ALERTS) {
                        WatchlistAndAlertsScreen(
                            viewModel = viewModel,
                            initialTab = 1,
                            onOpenSymbol = { sym ->
                                viewModel.loadInstrumentDetail(sym)
                                navigateTopTab(SignaloraRoutes.SIGNALS)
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
                            onSignOut = {
                                signOut(credentialManager = credentialManager, scope = scope)
                            }
                        )
                    }
                    composable(SignaloraRoutes.ADMIN_PANEL) {
                        AdminPanelScreen(
                            viewModel = viewModel,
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

