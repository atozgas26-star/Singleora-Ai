package com.example.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.market.IndianMarketCatalog
import com.example.domain.model.WatchlistDoc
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
    var editingWatchlist by remember { mutableStateOf<WatchlistDoc?>(null) }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(modifier = Modifier.widthIn(max = 840.dp).fillMaxSize()) {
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
                        LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("MY WATCHLISTS (${lists.size})", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Button(onClick = { showCreateDialog = true }, modifier = Modifier.testTag("create_watchlist_button")) {
                                        Icon(Icons.Default.Add, contentDescription = null)
                                        Spacer(Modifier.width(6.dp))
                                        Text("New List")
                                    }
                                }
                            }

                            items(lists, key = { it.id }) { wl ->
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(16.dp))
                                ) {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Text(wl.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                            Row {
                                                TextButton(onClick = { editingWatchlist = wl }) { Text("Edit Symbols") }
                                                IconButton(onClick = { viewModel.deleteWatchlist(wl.id) }) {
                                                    Icon(Icons.Default.Delete, contentDescription = "Delete Watchlist")
                                                }
                                            }
                                        }

                                        if (wl.symbols.isEmpty()) {
                                            Text("No instruments added yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        } else {
                                            wl.symbols.forEach { sym ->
                                                val quote = quotes.firstOrNull { it.instrument.symbol == sym }
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().clickable { onOpenSymbol(sym) }.padding(vertical = 6.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column {
                                                        Text(sym, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                                        Text(quote?.instrument?.exchange?.name ?: "NSE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    }
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Text(quote?.lastPrice?.let { "₹${String.format(Locale.US, "%,.2f", it)}" } ?: "UNAVAILABLE", style = SignaloraMonoSmall, fontWeight = FontWeight.Bold)
                                                        Spacer(Modifier.width(10.dp))
                                                        val chg = quote?.changePercent
                                                        Text(chg?.let { "${if (it >= 0) "+" else ""}${String.format(Locale.US, "%.2f", it)}%" } ?: "—", style = SignaloraMonoSmall, color = if ((chg ?: 0.0) >= 0) ext.buy else ext.sell)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(16.dp))
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("SIGNAL & EXIT ALERT PREFERENCES", style = MaterialTheme.typography.labelMedium, color = ext.electricBlue)
                                PrefToggleRow("BUY / Strong BUY Signals", prefs.alertBuySignals) { v ->
                                    viewModel.updateNotificationPrefs(v, prefs.alertSellSignals, prefs.alertCeBuySignals, prefs.alertPeBuySignals, prefs.alertTargetHit, prefs.alertStopLoss, prefs.alertExitSignals, prefs.alertExpiredSignals, prefs.alertMarketSession)
                                }
                                PrefToggleRow("SELL / Strong SELL Signals", prefs.alertSellSignals) { v ->
                                    viewModel.updateNotificationPrefs(prefs.alertBuySignals, v, prefs.alertCeBuySignals, prefs.alertPeBuySignals, prefs.alertTargetHit, prefs.alertStopLoss, prefs.alertExitSignals, prefs.alertExpiredSignals, prefs.alertMarketSession)
                                }
                                PrefToggleRow("Index Options CE BUY Alerts", prefs.alertCeBuySignals) { v ->
                                    viewModel.updateNotificationPrefs(prefs.alertBuySignals, prefs.alertSellSignals, v, prefs.alertPeBuySignals, prefs.alertTargetHit, prefs.alertStopLoss, prefs.alertExitSignals, prefs.alertExpiredSignals, prefs.alertMarketSession)
                                }
                                PrefToggleRow("Index Options PE BUY Alerts", prefs.alertPeBuySignals) { v ->
                                    viewModel.updateNotificationPrefs(prefs.alertBuySignals, prefs.alertSellSignals, prefs.alertCeBuySignals, v, prefs.alertTargetHit, prefs.alertStopLoss, prefs.alertExitSignals, prefs.alertExpiredSignals, prefs.alertMarketSession)
                                }
                                PrefToggleRow("Target 1/2/3 Hit Alerts", prefs.alertTargetHit) { v ->
                                    viewModel.updateNotificationPrefs(prefs.alertBuySignals, prefs.alertSellSignals, prefs.alertCeBuySignals, prefs.alertPeBuySignals, v, prefs.alertStopLoss, prefs.alertExitSignals, prefs.alertExpiredSignals, prefs.alertMarketSession)
                                }
                                PrefToggleRow("Stop-Loss Hit Alerts", prefs.alertStopLoss) { v ->
                                    viewModel.updateNotificationPrefs(prefs.alertBuySignals, prefs.alertSellSignals, prefs.alertCeBuySignals, prefs.alertPeBuySignals, prefs.alertTargetHit, v, prefs.alertExitSignals, prefs.alertExpiredSignals, prefs.alertMarketSession)
                                }
                                PrefToggleRow("Technical Reversal EXIT Alerts", prefs.alertExitSignals) { v ->
                                    viewModel.updateNotificationPrefs(prefs.alertBuySignals, prefs.alertSellSignals, prefs.alertCeBuySignals, prefs.alertPeBuySignals, prefs.alertTargetHit, prefs.alertStopLoss, v, prefs.alertExpiredSignals, prefs.alertMarketSession)
                                }
                                PrefToggleRow("Signal Expiry Alerts", prefs.alertExpiredSignals) { v ->
                                    viewModel.updateNotificationPrefs(prefs.alertBuySignals, prefs.alertSellSignals, prefs.alertCeBuySignals, prefs.alertPeBuySignals, prefs.alertTargetHit, prefs.alertStopLoss, prefs.alertExitSignals, v, prefs.alertMarketSession)
                                }
                                PrefToggleRow("NSE/BSE Market Open & Close", prefs.alertMarketSession) { v ->
                                    viewModel.updateNotificationPrefs(prefs.alertBuySignals, prefs.alertSellSignals, prefs.alertCeBuySignals, prefs.alertPeBuySignals, prefs.alertTargetHit, prefs.alertStopLoss, prefs.alertExitSignals, prefs.alertExpiredSignals, v)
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
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create Watchlist") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Watchlist Name") }, singleLine = true) },
            confirmButton = {
                Button(onClick = {
                    viewModel.createWatchlist(name, listOf("NIFTY50", "RELIANCE"))
                    showCreateDialog = false
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") } }
        )
    }

    editingWatchlist?.let { wl ->
        AlertDialog(
            onDismissRequest = { editingWatchlist = null },
            title = { Text("Toggle Symbols in ${wl.name}") },
            text = {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IndianMarketCatalog.instruments.forEach { inst ->
                        val active = wl.symbols.contains(inst.symbol)
                        FilterChip(
                            selected = active,
                            onClick = {
                                viewModel.toggleSymbolInWatchlist(wl, inst.symbol)
                                editingWatchlist = null
                            },
                            label = { Text(inst.symbol) }
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { editingWatchlist = null }) { Text("Done") } }
        )
    }

    if (showAddAlertDialog) {
        var sym by remember { mutableStateOf("RELIANCE") }
        var priceText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddAlertDialog = false },
            title = { Text("Create Price Alert") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = sym, onValueChange = { sym = it.uppercase() }, label = { Text("Symbol (e.g. RELIANCE, NIFTY50)") }, singleLine = true)
                    OutlinedTextField(value = priceText, onValueChange = { priceText = it }, label = { Text("Target Price (INR)") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val price = priceText.toDoubleOrNull() ?: 0.0
                    val inst = IndianMarketCatalog.findBySymbol(sym)
                    viewModel.createPriceAlert(sym, inst?.exchange?.name ?: "NSE", price)
                    showAddAlertDialog = false
                }) { Text("Save Alert") }
            },
            dismissButton = { TextButton(onClick = { showAddAlertDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun PrefToggleRow(label: String, checked: Boolean, onChanged: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChanged)
    }
}
