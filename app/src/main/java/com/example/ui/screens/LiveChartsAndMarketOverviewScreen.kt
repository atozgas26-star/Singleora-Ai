package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.components.OfficialTradingViewWidgetCard
import com.example.ui.components.TradingViewWidgetType
import com.example.ui.theme.CharcoalBg
import com.example.ui.theme.CharcoalBorder
import com.example.ui.theme.CharcoalSurfaceElevated
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.HoldGrey
import com.example.ui.theme.PureWhite
import com.example.ui.theme.RoyalIndigo

@Composable
fun MarketOverviewWidgetsScreen(
    onOpenLiveCharts: (String) -> Unit,
    onOpenDataStatus: () -> Unit,
    onBack: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("market_overview_widgets_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Market Overview (Free Mode)", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Bold)
                    Text("Official TradingView Widgets • NSE/BSE Indices & Macro Calendar", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(onClick = onBack, modifier = Modifier.testTag("market_overview_back_btn")) { Text("Back") }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { onOpenLiveCharts("NSE:NIFTY") },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = RoyalIndigo)
                ) {
                    Text("TradingView Charts")
                }
                OutlinedButton(
                    onClick = onOpenDataStatus,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Import CSV / Manual")
                }
            }
        }

        item {
            OfficialTradingViewWidgetCard(
                widgetType = TradingViewWidgetType.MARKET_OVERVIEW,
                height = 380.dp
            )
        }

        item {
            OfficialTradingViewWidgetCard(
                widgetType = TradingViewWidgetType.MARKET_QUOTES,
                height = 340.dp
            )
        }

        item {
            OfficialTradingViewWidgetCard(
                widgetType = TradingViewWidgetType.ECONOMIC_CALENDAR,
                height = 340.dp
            )
        }
    }
}

@Composable
fun LiveChartsWidgetsScreen(
    initialSymbol: String = "NSE:NIFTY",
    onOpenDataStatus: () -> Unit,
    onBack: () -> Unit
) {
    var activeSymbol by remember { mutableStateOf(initialSymbol) }
    var customInput by remember { mutableStateOf(initialSymbol) }
    var activeInterval by remember { mutableStateOf("5") }

    val quickSymbols = listOf("NIFTY", "BANKNIFTY", "FINNIFTY", "SENSEX", "RELIANCE", "TCS", "HDFCBANK", "ICICIBANK", "INFY", "SBIN")
    val intervals = listOf("5" to "5m", "15" to "15m", "30" to "30m", "60" to "1h", "D" to "1D")

    val ext = com.example.ui.theme.LocalSignaloraColors.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("live_charts_widgets_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("TradingView Charts & Technical Widgets", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Bold)
                    Text("Official TradingView Embeds (Visualization Only)", style = MaterialTheme.typography.bodySmall, color = ElectricBlue)
                }
                OutlinedButton(onClick = onBack, modifier = Modifier.testTag("live_charts_back_btn")) { Text("Back") }
            }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    quickSymbols.forEach { sym ->
                        FilterChip(
                            selected = activeSymbol.endsWith(sym, ignoreCase = true),
                            onClick = {
                                activeSymbol = sym
                                customInput = sym
                            },
                            label = { Text(sym) }
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    intervals.forEach { (code, label) ->
                        FilterChip(
                            selected = activeInterval == code,
                            onClick = { activeInterval = code },
                            label = { Text(label) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = customInput,
                        onValueChange = { customInput = it },
                        label = { Text("Custom NSE/BSE Ticker") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { activeSymbol = customInput },
                        colors = ButtonDefaults.buttonColors(containerColor = RoyalIndigo)
                    ) {
                        Text("Load")
                    }
                }
            }
        }

        item {
            OfficialTradingViewWidgetCard(
                widgetType = TradingViewWidgetType.ADVANCED_CHART,
                symbol = activeSymbol,
                interval = activeInterval,
                height = 420.dp
            )
        }

        item {
            OfficialTradingViewWidgetCard(
                widgetType = TradingViewWidgetType.SYMBOL_OVERVIEW,
                symbol = activeSymbol,
                interval = activeInterval,
                height = 300.dp
            )
        }

        item {
            OfficialTradingViewWidgetCard(
                widgetType = TradingViewWidgetType.TECHNICAL_ANALYSIS,
                symbol = activeSymbol,
                interval = activeInterval,
                height = 340.dp
            )
        }

        item {
            OutlinedButton(
                onClick = onOpenDataStatus,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Need 5-Minute AI Signals? Import OHLCV CSV / Manual Snapshot")
            }
        }
    }
}
