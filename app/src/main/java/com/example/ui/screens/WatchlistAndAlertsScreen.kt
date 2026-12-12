package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CandlestickChart
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.market.IndianMarketCatalog
import com.example.domain.model.DataFreshness
import com.example.domain.model.MarketQuote
import com.example.domain.model.WatchlistDoc
import com.example.notifications.AndroidSignalNotificationDispatcher
import com.example.ui.components.DataFreshnessChip
import com.example.ui.theme.LocalSignaloraColors
import com.example.ui.theme.SignaloraMonoSmall
import com.example.ui.viewmodel.SignaloraViewModel
import com.example.ui.viewmodel.UiState
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WatchlistAndAlertsScreen(
    viewModel: SignaloraViewModel,
    initialTab: Int = 0,
    onOpenSymbol: (String) -> Unit
) {
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) }
    val watchlistsState by viewModel.watchlistsState.collectAsStateWithLifecycle()
    val quotes by viewModel.marketQuotes.collectAsStateWithLifecycle()
    val alerts by viewModel.alerts.collectAsStateWithLifecycle()
    val prefs by viewModel.localPreferences.collectAsStateWithLifecycle()
    val ext = LocalSignaloraColors.current

    var showCreateDialog by remember { mutableStateOf(false) }
    var showAddAlertDialog by remember { mutableStateOf(false) }
    var editingWatchlistId by remember { mutableStateOf<String?>(null) }
    var selectedWatchlistId by remember { mutableStateOf<String?>(null) }
    var quickAddQuery by remember { mutableStateOf("") }
    var expandedDepthSymbol by remember { mutableStateOf<String?>(null) }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(modifier = Modifier.widthIn(max = 880.dp).fillMaxSize()) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Watchlists") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Alerts (${alerts.count { !it.readFlag }})") })
            }

            if (selectedTab == 0) {
                when (val state = watchlistsState) {
                    is UiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    is UiState.Error -> Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                        Text(state.message, color = MaterialTheme.colorScheme.error)
                    }
                    is UiState.Success -> {
                        val lists = state.data
                        val activeList = lists.firstOrNull { it.id == selectedWatchlistId } ?: lists.firstOrNull()
                        val matchingCatalog = remember(quickAddQuery) {
                            if (quickAddQuery.isBlank()) emptyList()
                            else IndianMarketCatalog.instruments.filter {
                                it.symbol.contains(quickAddQuery, ignoreCase = true) ||
                                    it.name.contains(quickAddQuery, ignoreCase = true)
                            }.take(6)
                        }

                        LazyColumn(
                            contentPadding = PaddingValues(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Stoxkart-style multi-watchlist pill switcher + New button
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "MY WATCHLISTS (${lists.size})",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Button(
                                        onClick = { showCreateDialog = true },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.testTag("create_watchlist_button")
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("New List")
                                    }
                                }
                                if (lists.isNotEmpty()) {
                                    Spacer(Modifier.height(8.dp))
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(lists, key = { it.id }) { wl ->
                                            FilterChip(
                                                selected = activeList?.id == wl.id,
                                                onClick = { selectedWatchlistId = wl.id },
                                                label = { Text("${wl.name} (${wl.symbols.size})") }
                                            )
                                        }
                                    }
                                }
                            }

                            if (activeList == null) {
                                item {
                                    Card(
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                                    ) {
                                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text("No Watchlists Yet", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                            Text("Create your first NSE/BSE watchlist to monitor live/delayed quotes, % changes, market depth, and charts.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            } else {
                                // Quick Search & Add to Active Watchlist + Manage actions
                                item {
                                    Card(
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(activeList.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    TextButton(onClick = { editingWatchlistId = activeList.id }) {
                                                        Text("Browse All")
                                                    }
                                                    IconButton(onClick = {
                                                        if (editingWatchlistId == activeList.id) editingWatchlistId = null
                                                        selectedWatchlistId = null
                                                        viewModel.deleteWatchlist(activeList.id)
                                                    }) {
                                                        Icon(Icons.Default.Delete, contentDescription = "Delete Watchlist", tint = ext.sell)
                                                    }
                                                }
                                            }
                                            OutlinedTextField(
                                                value = quickAddQuery,
                                                onValueChange = { quickAddQuery = it },
                                                placeholder = { Text("Add symbol to ${activeList.name} (e.g. RELIANCE, NIFTY50)") },
                                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                                singleLine = true,
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.fillMaxWidth().testTag("watchlist_symbol_search")
                                            )
                                            if (matchingCatalog.isNotEmpty()) {
                                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    matchingCatalog.forEach { inst ->
                                                        val inList = activeList.symbols.contains(inst.symbol)
                                                        FilterChip(
                                                            selected = inList,
                                                            onClick = {
                                                                viewModel.toggleSymbolInWatchlist(activeList, inst.symbol)
                                                                quickAddQuery = ""
                                                            },
                                                            label = { Text(if (inList) "✓ ${inst.symbol}" else "+ ${inst.symbol}") }
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                if (activeList.symbols.isEmpty()) {
                                    item {
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceVariant,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = "No instruments in ${activeList.name}. Search above or tap Browse All to add NSE/BSE stocks & indices.",
                                                style = MaterialTheme.typography.bodySmall,
                                                modifier = Modifier.padding(14.dp)
                                            )
                                        }
                                    }
                                } else {
                                    items(activeList.symbols, key = { "${activeList.id}_$it" }) { sym ->
                                        val quote = quotes.firstOrNull { it.instrument.symbol == sym }
                                        val isExpanded = expandedDepthSymbol == sym
                                        WatchlistInstrumentCard(
                                            symbol = sym,
                                            quote = quote,
                                            isExpanded = isExpanded,
                                            onToggleDepth = {
                                                expandedDepthSymbol = if (isExpanded) null else sym
                                            },
                                            onOpenChart = { onOpenSymbol(sym) },
                                            onRemove = { viewModel.toggleSymbolInWatchlist(activeList, sym) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        val ctx = LocalContext.current
                        var notifGranted by remember {
                            mutableStateOf(AndroidSignalNotificationDispatcher.hasNotificationPermission(ctx))
                        }
                        val permLauncher = rememberLauncherForActivityResult(
                            contract = ActivityResultContracts.RequestPermission()
                        ) { granted -> notifGranted = granted }

                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (!notifGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    Surface(color = ext.warningContainer, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                "Enable Android notifications for real-time BUY/SELL/EXIT & Risk Pause alerts.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = ext.warning,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            OutlinedButton(onClick = { permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                                                Text("Allow")
                                            }
                                        }
                                    }
                                }
                                Text("SIGNAL, EXIT & RISK PUSH PREFERENCES", style = MaterialTheme.typography.labelMedium, color = ext.electricBlue)
                                PrefToggleRow("BUY / Strong BUY Signals", prefs.alertBuySignals) { v ->
                                    viewModel.updateNotificationPrefs(v, prefs.alertSellSignals, prefs.alertCeBuySignals, prefs.alertPeBuySignals, prefs.alertTargetHit, prefs.alertStopLoss, prefs.alertExitSignals, prefs.alertExpiredSignals, prefs.alertMarketSession, prefs.alertSystemPause, prefs.alertNoTradeUpdates)
                                }
                                PrefToggleRow("SELL / Strong SELL Signals", prefs.alertSellSignals) { v ->
                                    viewModel.updateNotificationPrefs(prefs.alertBuySignals, v, prefs.alertCeBuySignals, prefs.alertPeBuySignals, prefs.alertTargetHit, prefs.alertStopLoss, prefs.alertExitSignals, prefs.alertExpiredSignals, prefs.alertMarketSession, prefs.alertSystemPause, prefs.alertNoTradeUpdates)
                                }
                                PrefToggleRow("Index Options CE BUY Alerts", prefs.alertCeBuySignals) { v ->
                                    viewModel.updateNotificationPrefs(prefs.alertBuySignals, prefs.alertSellSignals, v, prefs.alertPeBuySignals, prefs.alertTargetHit, prefs.alertStopLoss, prefs.alertExitSignals, prefs.alertExpiredSignals, prefs.alertMarketSession, prefs.alertSystemPause, prefs.alertNoTradeUpdates)
                                }
                                PrefToggleRow("Index Options PE BUY Alerts", prefs.alertPeBuySignals) { v ->
                                    viewModel.updateNotificationPrefs(prefs.alertBuySignals, prefs.alertSellSignals, prefs.alertCeBuySignals, v, prefs.alertTargetHit, prefs.alertStopLoss, prefs.alertExitSignals, prefs.alertExpiredSignals, prefs.alertMarketSession, prefs.alertSystemPause, prefs.alertNoTradeUpdates)
                                }
                                PrefToggleRow("Target 1/2/3 Hit Alerts", prefs.alertTargetHit) { v ->
                                    viewModel.updateNotificationPrefs(prefs.alertBuySignals, prefs.alertSellSignals, prefs.alertCeBuySignals, prefs.alertPeBuySignals, v, prefs.alertStopLoss, prefs.alertExitSignals, prefs.alertExpiredSignals, prefs.alertMarketSession, prefs.alertSystemPause, prefs.alertNoTradeUpdates)
                                }
                                PrefToggleRow("Stop-Loss Hit Alerts", prefs.alertStopLoss) { v ->
                                    viewModel.updateNotificationPrefs(prefs.alertBuySignals, prefs.alertSellSignals, prefs.alertCeBuySignals, prefs.alertPeBuySignals, prefs.alertTargetHit, v, prefs.alertExitSignals, prefs.alertExpiredSignals, prefs.alertMarketSession, prefs.alertSystemPause, prefs.alertNoTradeUpdates)
                                }
                                PrefToggleRow("Technical Reversal EXIT Alerts", prefs.alertExitSignals) { v ->
                                    viewModel.updateNotificationPrefs(prefs.alertBuySignals, prefs.alertSellSignals, prefs.alertCeBuySignals, prefs.alertPeBuySignals, prefs.alertTargetHit, prefs.alertStopLoss, v, prefs.alertExpiredSignals, prefs.alertMarketSession, prefs.alertSystemPause, prefs.alertNoTradeUpdates)
                                }
                                PrefToggleRow("Signal Expiry Alerts", prefs.alertExpiredSignals) { v ->
                                    viewModel.updateNotificationPrefs(prefs.alertBuySignals, prefs.alertSellSignals, prefs.alertCeBuySignals, prefs.alertPeBuySignals, prefs.alertTargetHit, prefs.alertStopLoss, prefs.alertExitSignals, v, prefs.alertMarketSession, prefs.alertSystemPause, prefs.alertNoTradeUpdates)
                                }
                                PrefToggleRow("NSE/BSE Market Open & Close", prefs.alertMarketSession) { v ->
                                    viewModel.updateNotificationPrefs(prefs.alertBuySignals, prefs.alertSellSignals, prefs.alertCeBuySignals, prefs.alertPeBuySignals, prefs.alertTargetHit, prefs.alertStopLoss, prefs.alertExitSignals, prefs.alertExpiredSignals, v, prefs.alertSystemPause, prefs.alertNoTradeUpdates)
                                }
                                PrefToggleRow("System Risk Pauses & Provider Failures", prefs.alertSystemPause) { v ->
                                    viewModel.updateNotificationPrefs(prefs.alertBuySignals, prefs.alertSellSignals, prefs.alertCeBuySignals, prefs.alertPeBuySignals, prefs.alertTargetHit, prefs.alertStopLoss, prefs.alertExitSignals, prefs.alertExpiredSignals, prefs.alertMarketSession, v, prefs.alertNoTradeUpdates)
                                }
                                PrefToggleRow("NO TRADE Status Updates", prefs.alertNoTradeUpdates) { v ->
                                    viewModel.updateNotificationPrefs(prefs.alertBuySignals, prefs.alertSellSignals, prefs.alertCeBuySignals, prefs.alertPeBuySignals, prefs.alertTargetHit, prefs.alertStopLoss, prefs.alertExitSignals, prefs.alertExpiredSignals, prefs.alertMarketSession, prefs.alertSystemPause, v)
                                }
                            }
                        }
                    }

                    item {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("ALERTS & EXIT LOG (${alerts.size})", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Button(onClick = { showAddAlertDialog = true }, modifier = Modifier.testTag("add_price_alert_button")) {
                                Icon(Icons.Default.NotificationsActive, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Price Alert")
                            }
                        }
                    }

                    if (alerts.isEmpty()) {
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                                Text("No alerts triggered yet. Automatic Target/SL/EXIT events and price alerts appear here in IST.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp))
                            }
                        }
                    } else {
                        items(alerts, key = { it.id }) { al ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                            ) {
                                Row(modifier = Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${al.symbol} (${al.exchange}) • ${al.alertType}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        Text(al.message, style = MaterialTheme.typography.bodySmall)
                                        Text("IST: ${al.triggeredAtIst}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (!al.readFlag) {
                                        OutlinedButton(onClick = { viewModel.markAlertRead(al.id) }) { Text("Mark Read") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        var showNameError by remember { mutableStateOf(false) }
        val trimmedName = name.trim()
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create Watchlist") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = {
                            name = it
                            if (showNameError) showNameError = false
                        },
                        label = { Text("Watchlist Name") },
                        isError = showNameError && trimmedName.isEmpty(),
                        singleLine = true,
                        modifier = Modifier.testTag("create_watchlist_name_input")
                    )
                    if (showNameError && trimmedName.isEmpty()) {
                        Text(
                            text = "Enter a watchlist name (e.g. Momentum Picks).",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = trimmedName.isNotEmpty(),
                    onClick = {
                        if (trimmedName.isEmpty()) {
                            showNameError = true
                        } else {
                            viewModel.createWatchlist(trimmedName, listOf("NIFTY50", "RELIANCE"))
                            showCreateDialog = false
                        }
                    }
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") } }
        )
    }

    val editingWatchlist = (watchlistsState as? UiState.Success)?.data
        ?.firstOrNull { it.id == editingWatchlistId }
    editingWatchlist?.let { wl ->
        AlertDialog(
            onDismissRequest = { editingWatchlistId = null },
            title = { Text("Manage Symbols in ${wl.name}") },
            text = {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IndianMarketCatalog.instruments.forEach { inst ->
                        val active = wl.symbols.contains(inst.symbol)
                        FilterChip(
                            selected = active,
                            onClick = {
                                viewModel.toggleSymbolInWatchlist(wl, inst.symbol)
                            },
                            label = { Text(inst.symbol) }
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { editingWatchlistId = null }) { Text("Done") } }
        )
    }

    if (showAddAlertDialog) {
        var sym by remember { mutableStateOf("RELIANCE") }
        var priceText by remember { mutableStateOf("") }
        val normalizedSym = sym.trim().uppercase(Locale.US)
        val matchedInstrument = remember(normalizedSym) { IndianMarketCatalog.findBySymbol(normalizedSym) }
        val parsedPrice = priceText.trim().toDoubleOrNull()
        val isSymbolValid = matchedInstrument != null
        val isPriceValid = parsedPrice != null && parsedPrice > 0.0
        AlertDialog(
            onDismissRequest = { showAddAlertDialog = false },
            title = { Text("Create Price Alert") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = sym,
                        onValueChange = { sym = it.uppercase(Locale.US) },
                        label = { Text("Symbol (e.g. RELIANCE, NIFTY50)") },
                        isError = normalizedSym.isNotEmpty() && !isSymbolValid,
                        singleLine = true,
                        modifier = Modifier.testTag("alert_symbol_input")
                    )
                    if (normalizedSym.isNotEmpty() && !isSymbolValid) {
                        Text(
                            text = "Unknown NSE/BSE symbol. Choose a supported catalog symbol (e.g. RELIANCE, TCS, NIFTY50).",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    OutlinedTextField(
                        value = priceText,
                        onValueChange = { priceText = it },
                        label = { Text("Target Price (INR > 0)") },
                        isError = priceText.isNotEmpty() && !isPriceValid,
                        singleLine = true,
                        modifier = Modifier.testTag("alert_price_input")
                    )
                    if (priceText.isNotEmpty() && !isPriceValid) {
                        Text(
                            text = "Enter a valid positive INR target price.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = isSymbolValid && isPriceValid,
                    onClick = {
                        val inst = matchedInstrument ?: return@Button
                        val price = parsedPrice ?: return@Button
                        viewModel.createPriceAlert(inst.symbol, inst.exchange.name, price)
                        showAddAlertDialog = false
                    }
                ) { Text("Save Alert") }
            },
            dismissButton = { TextButton(onClick = { showAddAlertDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun WatchlistInstrumentCard(
    symbol: String,
    quote: MarketQuote?,
    isExpanded: Boolean,
    onToggleDepth: () -> Unit,
    onOpenChart: () -> Unit,
    onRemove: () -> Unit
) {
    val ext = LocalSignaloraColors.current
    val chg = quote?.changePercent
    val chgColor = when {
        chg == null -> ext.hold
        chg >= 0 -> ext.buy
        else -> ext.sell
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleDepth),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(symbol, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        DataFreshnessChip(freshness = quote?.freshness ?: DataFreshness.UNAVAILABLE)
                    }
                    Text(
                        text = quote?.let { "${it.instrument.exchange.name} • ${it.instrument.name}" } ?: "NSE • Syncing...",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = quote?.lastPrice?.let { "₹${String.format(Locale.US, "%,.2f", it)}" } ?: "UNAVAILABLE",
                            style = SignaloraMonoSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = chg?.let { "${if (it >= 0) "+" else ""}${String.format(Locale.US, "%.2f", it)}%" } ?: "—",
                            style = SignaloraMonoSmall,
                            color = chgColor,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Icon(
                        imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = "Toggle Market Depth",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (isExpanded) {
                HorizontalDivider(color = ext.cardBorder.copy(alpha = 0.7f))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("MARKET QUOTE & OHLC DEPTH", style = MaterialTheme.typography.labelSmall, color = ext.electricBlue, fontWeight = FontWeight.Bold)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Open: ${quote?.open?.let { "₹$it" } ?: "N/A"}", style = SignaloraMonoSmall)
                        Text("High: ${quote?.high?.let { "₹$it" } ?: "N/A"}", style = SignaloraMonoSmall, color = ext.buy)
                        Text("Low: ${quote?.low?.let { "₹$it" } ?: "N/A"}", style = SignaloraMonoSmall, color = ext.sell)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Prev Close: ${quote?.previousClose?.let { "₹$it" } ?: "N/A"}", style = SignaloraMonoSmall)
                        Text("Volume: ${quote?.volume ?: "N/A"}", style = SignaloraMonoSmall)
                    }
                    Text(
                        text = "Source: ${quote?.sourceLabel ?: "Syncing"} • TS: ${quote?.exchangeTimestampIst ?: "N/A"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Level-2 Bid/Ask Order Book is shown only when supported by a licensed exchange feed.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onOpenChart,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.CandlestickChart, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open Chart")
                    }
                    OutlinedButton(
                        onClick = onRemove,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Remove Symbol", tint = ext.sell, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Remove", color = ext.sell)
                    }
                }
            }
        }
    }
}

@Composable
private fun PrefToggleRow(label: String, checked: Boolean, onChanged: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChanged)
    }
}
