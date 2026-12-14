package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.market.FreeModeMarketDataImporter
import com.example.data.market.ManualMarketSnapshotInput
import com.example.domain.analysis.BacktestConfig
import com.example.domain.analysis.FiveMinuteBacktestReport
import com.example.domain.model.DataQualityStatus
import com.example.domain.model.Exchange
import com.example.domain.model.Timeframe
import com.example.ui.theme.BuyGreen
import com.example.ui.theme.CharcoalBg
import com.example.ui.theme.CharcoalBorder
import com.example.ui.theme.CharcoalSurfaceElevated
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.HoldGrey
import com.example.ui.theme.PureWhite
import com.example.ui.theme.RoyalIndigo
import com.example.ui.theme.SellRed
import com.example.ui.theme.WarningAmber

@Composable
fun FreeDataAndBacktestScreen(
    operatingModeLabel: String,
    dataQualityStatus: DataQualityStatus,
    dataQualityReason: String,
    importedSymbolsCount: Int,
    lastBacktestReport: FiveMinuteBacktestReport?,
    onImportManualSnapshot: (ManualMarketSnapshotInput) -> String,
    onImportOhlcvCsv: (symbol: String, csv: String) -> String,
    onImportOptionChainCsv: (symbol: String, spot: Double?, csv: String) -> String,
    onRunFiveMinuteBacktest: (symbol: String, slippagePct: Double, brokeragePct: Double) -> String,
    onBack: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Manual Input", "OHLCV CSV", "Option CSV", "5m Backtest")

    // Manual snapshot fields
    var manSymbol by remember { mutableStateOf("NIFTY50") }
    var manOpen by remember { mutableStateOf("24450.0") }
    var manHigh by remember { mutableStateOf("24540.0") }
    var manLow by remember { mutableStateOf("24420.0") }
    var manClose by remember { mutableStateOf("24510.0") }
    var manLtp by remember { mutableStateOf("24510.0") }
    var manVol by remember { mutableStateOf("185000") }
    var manSource by remember { mutableStateOf("NSE Website / Broker Terminal") }

    // OHLCV CSV fields
    var csvSymbol by remember { mutableStateOf("NIFTY50") }
    var csvContent by remember { mutableStateOf("") }

    // Option Chain CSV fields
    var optSymbol by remember { mutableStateOf("NIFTY50") }
    var optSpot by remember { mutableStateOf("24500.0") }
    var optCsv by remember { mutableStateOf("") }

    // Backtest fields
    var btSymbol by remember { mutableStateOf("NIFTY50") }
    var btSlippage by remember { mutableStateOf("0.05") }
    var btBrokerage by remember { mutableStateOf("0.05") }

    var feedbackMessage by remember { mutableStateOf<String?>(null) }

    val statusColor = when (dataQualityStatus) {
        DataQualityStatus.REAL_TIME_VERIFIED -> BuyGreen
        DataQualityStatus.MANUAL_INPUT, DataQualityStatus.HISTORICAL -> ElectricBlue
        DataQualityStatus.DELAYED -> WarningAmber
        DataQualityStatus.STALE, DataQualityStatus.UNAVAILABLE, DataQualityStatus.INVALID -> SellRed
    }

    val ext = com.example.ui.theme.LocalSignaloraColors.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("data_status_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Data Status & Free-First Hub",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "$operatingModeLabel • Asia/Kolkata (IST) Validated",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("data_status_back_btn")
                ) {
                    Text("Back")
                }
            }
        }

        // 7-State Data Quality Status Card
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, statusColor.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "DATA QUALITY: ${dataQualityStatus.label}",
                        style = MaterialTheme.typography.titleSmall,
                        color = statusColor,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Loaded Datasets: $importedSymbolsCount",
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricBlue
                    )
                }
                Text(
                    text = dataQualityReason,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Supported statuses: REAL_TIME_VERIFIED, DELAYED, MANUAL_INPUT, HISTORICAL, STALE, UNAVAILABLE, INVALID. Stale/Invalid/Unavailable blocks BUY/SELL -> WAIT.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface
            ) {
                tabs.forEachIndexed { idx, title ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = { Text(title, maxLines = 1) },
                        modifier = Modifier.testTag("data_tab_$idx")
                    )
                }
            }
        }

        if (!feedbackMessage.isNullOrBlank()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(RoyalIndigo.copy(alpha = if (ext.isDark) 0.25f else 0.12f))
                        .border(1.dp, ElectricBlue.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                        .padding(12.dp)
                ) {
                    Text(
                        text = feedbackMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        when (selectedTab) {
            0 -> item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, ext.cardBorder, RoundedCornerShape(16.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Manual Market Snapshot (MANUAL_INPUT)",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Enter validated NSE OHLC + LTP + Volume. Strictly tagged MANUAL_INPUT — never labeled as live exchange feed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(value = manSymbol, onValueChange = { manSymbol = it }, label = { Text("Symbol (e.g. NIFTY50, RELIANCE)") }, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = manOpen, onValueChange = { manOpen = it }, label = { Text("Open") }, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = manHigh, onValueChange = { manHigh = it }, label = { Text("High") }, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = manLow, onValueChange = { manLow = it }, label = { Text("Low") }, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = manClose, onValueChange = { manClose = it }, label = { Text("Close") }, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = manLtp, onValueChange = { manLtp = it }, label = { Text("LTP") }, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = manVol, onValueChange = { manVol = it }, label = { Text("Volume") }, modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(value = manSource, onValueChange = { manSource = it }, label = { Text("Data Source Label") }, modifier = Modifier.fillMaxWidth())
                    Button(
                        onClick = {
                            val input = ManualMarketSnapshotInput(
                                symbol = manSymbol,
                                exchange = Exchange.NSE,
                                open = manOpen.toDoubleOrNull() ?: -1.0,
                                high = manHigh.toDoubleOrNull() ?: -1.0,
                                low = manLow.toDoubleOrNull() ?: -1.0,
                                close = manClose.toDoubleOrNull() ?: -1.0,
                                ltp = manLtp.toDoubleOrNull() ?: -1.0,
                                volume = manVol.toLongOrNull() ?: -1L,
                                timestampEpochSec = System.currentTimeMillis() / 1000L,
                                timeframe = Timeframe.M5,
                                dataSource = manSource
                            )
                            feedbackMessage = onImportManualSnapshot(input)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("submit_manual_snapshot_btn"),
                        colors = ButtonDefaults.buttonColors(containerColor = RoyalIndigo, contentColor = PureWhite)
                    ) {
                        Text("Validate & Save Manual Snapshot")
                    }
                }
            }

            1 -> item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, ext.cardBorder, RoundedCornerShape(16.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "OHLCV Historical CSV Import",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Required format: Timestamp,Open,High,Low,Close,Volume (strictly ascending). Rejects missing fields, negative prices, impossible OHLC, and duplicates.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(value = csvSymbol, onValueChange = { csvSymbol = it }, label = { Text("Symbol") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        value = csvContent,
                        onValueChange = { csvContent = it },
                        label = { Text("Paste OHLCV CSV rows") },
                        minLines = 6,
                        maxLines = 10,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                csvContent = FreeModeMarketDataImporter.buildSampleHistorical5mCsvTemplate()
                                feedbackMessage = "Loaded sample 65-bar historical 5m CSV template (tagged HISTORICAL when imported — never labeled live)."
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("load_sample_ohlcv_btn")
                        ) {
                            Text("Load 5m Sample")
                        }
                        Button(
                            onClick = {
                                feedbackMessage = onImportOhlcvCsv(csvSymbol, csvContent)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("import_ohlcv_csv_btn"),
                            colors = ButtonDefaults.buttonColors(containerColor = RoyalIndigo, contentColor = PureWhite)
                        ) {
                            Text("Validate & Analyze")
                        }
                    }
                }
            }

            2 -> item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, ext.cardBorder, RoundedCornerShape(16.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "User-Provided Option Chain CSV Import",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Columns: Strike,CE_LTP,PE_LTP,CE_OI,PE_OI,CE_CHG_OI,PE_CHG_OI,CE_VOL,PE_VOL,CE_IV,PE_IV,Expiry. Missing OI/IV/Greeks remain unavailable (never fabricated).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = optSymbol, onValueChange = { optSymbol = it }, label = { Text("Underlying") }, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = optSpot, onValueChange = { optSpot = it }, label = { Text("Spot Price") }, modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(
                        value = optCsv,
                        onValueChange = { optCsv = it },
                        label = { Text("Paste Option Chain CSV") },
                        minLines = 6,
                        maxLines = 10,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                optCsv = FreeModeMarketDataImporter.buildSampleOptionChainCsvTemplate()
                                feedbackMessage = "Loaded Option Chain CSV template (user CSV input — not a live exchange feed)."
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("load_sample_opt_csv_btn")
                        ) {
                            Text("Load Sample CSV")
                        }
                        Button(
                            onClick = {
                                feedbackMessage = onImportOptionChainCsv(optSymbol, optSpot.toDoubleOrNull(), optCsv)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("import_opt_csv_btn"),
                            colors = ButtonDefaults.buttonColors(containerColor = RoyalIndigo, contentColor = PureWhite)
                        ) {
                            Text("Import Option Chain")
                        }
                    }
                }
            }

            3 -> item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, ext.cardBorder, RoundedCornerShape(16.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Historical 5-Minute Backtester (Zero Look-Ahead)",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Evaluates completed 5m candles with strict no-look-ahead simulation, slippage, and brokerage.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(value = btSymbol, onValueChange = { btSymbol = it }, label = { Text("Imported Symbol to Backtest") }, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = btSlippage, onValueChange = { btSlippage = it }, label = { Text("Slippage %") }, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = btBrokerage, onValueChange = { btBrokerage = it }, label = { Text("Brokerage/Cost %") }, modifier = Modifier.weight(1f))
                    }
                    Button(
                        onClick = {
                            feedbackMessage = onRunFiveMinuteBacktest(
                                btSymbol,
                                btSlippage.toDoubleOrNull() ?: BacktestConfig().slippagePct,
                                btBrokerage.toDoubleOrNull() ?: BacktestConfig().brokerageAndTaxesPct
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("run_5m_backtest_btn"),
                        colors = ButtonDefaults.buttonColors(containerColor = RoyalIndigo, contentColor = PureWhite)
                    ) {
                        Text("Run 5-Minute Historical Backtest")
                    }

                    lastBacktestReport?.let { rep ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.background)
                                .border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Backtest Result: ${rep.symbol} (${rep.sampleSizeCandles} 5m bars)",
                                style = MaterialTheme.typography.titleSmall,
                                color = ElectricBlue,
                                fontWeight = FontWeight.Bold
                            )
                            Text("Trades: ${rep.totalTrades} (Wins ${rep.wins} / Losses ${rep.losses})", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodySmall)
                            Text("Win Rate: ${rep.winRatePct}% • Avg R:R: ${rep.averageRiskReward}:1", color = BuyGreen, style = MaterialTheme.typography.bodySmall)
                            Text("Max Drawdown: ${rep.maxDrawdownPct}% • Profit Factor: ${rep.profitFactor} • Net Return: ${rep.totalNetReturnPct}%", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodySmall)
                            if (rep.monthlyStats.isNotEmpty()) {
                                rep.monthlyStats.forEach { m ->
                                    Text("Month ${m.monthKey}: ${m.trades} trades | Win ${m.winRatePct}% | Net ${m.netReturnPct}%", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            Text(rep.disclaimer, color = WarningAmber, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}
