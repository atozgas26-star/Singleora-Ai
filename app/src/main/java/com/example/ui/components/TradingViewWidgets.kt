package com.example.ui.components

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ui.theme.CharcoalBorder
import com.example.ui.theme.CharcoalSurfaceElevated
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.HoldGrey
import com.example.ui.theme.PureWhite
import com.example.ui.theme.WarningAmber
import java.util.Locale

enum class TradingViewWidgetType(val title: String, val scriptUrl: String) {
    ADVANCED_CHART(
        title = "TradingView Advanced Chart",
        scriptUrl = "https://s3.tradingview.com/external-embedding/embed-widget-advanced-chart.js"
    ),
    MARKET_OVERVIEW(
        title = "TradingView Market Overview",
        scriptUrl = "https://s3.tradingview.com/external-embedding/embed-widget-market-overview.js"
    ),
    MARKET_QUOTES(
        title = "TradingView Market Quotes",
        scriptUrl = "https://s3.tradingview.com/external-embedding/embed-widget-market-quotes.js"
    ),
    SYMBOL_OVERVIEW(
        title = "TradingView Symbol Overview",
        scriptUrl = "https://s3.tradingview.com/external-embedding/embed-widget-symbol-overview.js"
    ),
    TECHNICAL_ANALYSIS(
        title = "TradingView Technical Analysis",
        scriptUrl = "https://s3.tradingview.com/external-embedding/embed-widget-technical-analysis.js"
    ),
    ECONOMIC_CALENDAR(
        title = "TradingView Economic Calendar",
        scriptUrl = "https://s3.tradingview.com/external-embedding/embed-widget-events.js"
    )
}

data class TradingViewSymbolResolution(
    val isSupported: Boolean,
    val resolvedSymbol: String,
    val message: String
)

/**
 * Official TradingView Widget HTML Builder & Symbol Validator.
 *
 * Compliance guarantees:
 * - Uses ONLY official TradingView external-embedding widget scripts on `https://s3.tradingview.com`.
 * - Strictly for visualization ONLY — NEVER scrapes widget DOM, iframes, or hidden endpoints.
 * - Sanitizes all symbols with a strict allowlist regex and handles unsupported symbols gracefully.
 */
object TradingViewWidgetFactory {

    private val ALLOWED_HOSTS = setOf(
        "s3.tradingview.com",
        "www.tradingview.com",
        "tradingview.com",
        "s.tradingview.com",
        "www.tradingview-widget.com",
        "tradingview-widget.com",
        "s.tradingview-widget.com"
    )

    private val SYMBOL_REGEX = Regex("^[A-Z0-9:_&\\-]{1,32}$")

    private val KNOWN_INDEX_MAP = mapOf(
        "NIFTY" to "NSE:NIFTY",
        "NIFTY50" to "NSE:NIFTY",
        "BANKNIFTY" to "NSE:BANKNIFTY",
        "FINNIFTY" to "NSE:CNXFINANCE",
        "MIDCPNIFTY" to "NSE:NIFTY_MIDCAP_100",
        "SENSEX" to "BSE:SENSEX",
        "INDIAVIX" to "NSE:INDIAVIX"
    )

    fun isAllowedTradingViewUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        if (url == "about:blank") return true
        val parsed = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        val scheme = parsed.scheme?.lowercase(Locale.US) ?: return false
        if (scheme != "https") return false
        val host = parsed.host?.lowercase(Locale.US) ?: return false
        return host in ALLOWED_HOSTS ||
            host.endsWith(".tradingview.com") ||
            host.endsWith(".tradingview-widget.com")
    }

    fun resolveSymbol(rawSymbol: String, exchangePrefix: String = "NSE"): TradingViewSymbolResolution {
        val cleaned = rawSymbol.trim().uppercase(Locale.US)
        if (cleaned.isBlank()) {
            return TradingViewSymbolResolution(false, "NSE:NIFTY", "Empty symbol. Showing NSE:NIFTY fallback.")
        }
        // Reject option/futures contract strings (e.g., NIFTY24500CE, BANKNIFTY52000PE, NIFTY25APRFUT)
        // while preserving valid NSE equities like RELIANCE, BAJFINANCE, etc.
        val isOptionOrFutureContract = Regex(".*\\d+(CE|PE)$").matches(cleaned) ||
            Regex(".*\\d+[A-Z]*FUT$").matches(cleaned) ||
            cleaned.endsWith(" CE") ||
            cleaned.endsWith(" PE") ||
            cleaned.endsWith(" FUT")
        if (isOptionOrFutureContract) {
            val base = cleaned.takeWhile { it.isLetter() }
            val mappedBase = KNOWN_INDEX_MAP[base] ?: "$exchangePrefix:$base"
            return TradingViewSymbolResolution(
                isSupported = false,
                resolvedSymbol = mappedBase,
                message = "Option/Futures contract '$cleaned' is not directly supported in free TradingView widgets. Showing underlying '$mappedBase' instead."
            )
        }
        if (!SYMBOL_REGEX.matches(cleaned)) {
            return TradingViewSymbolResolution(
                isSupported = false,
                resolvedSymbol = "NSE:NIFTY",
                message = "Unsupported symbol format '$rawSymbol'. Only alphanumeric NSE/BSE tickers are supported."
            )
        }
        KNOWN_INDEX_MAP[cleaned]?.let {
            return TradingViewSymbolResolution(true, it, "Official TradingView symbol: $it")
        }
        val finalSymbol = if (cleaned.contains(":")) cleaned else "$exchangePrefix:$cleaned"
        return TradingViewSymbolResolution(true, finalSymbol, "Official TradingView symbol: $finalSymbol")
    }

    fun buildWidgetHtml(
        type: TradingViewWidgetType,
        symbol: String = "NSE:NIFTY",
        interval: String = "5",
        heightPx: Int = 380
    ): String {
        val resolution = resolveSymbol(symbol)
        val safeSym = resolution.resolvedSymbol
        val safeInterval = interval.filter { it.isLetterOrDigit() }.ifBlank { "5" }

        val configJson = when (type) {
            TradingViewWidgetType.ADVANCED_CHART -> """
                {
                  "autosize": true,
                  "symbol": "$safeSym",
                  "interval": "$safeInterval",
                  "timezone": "Asia/Kolkata",
                  "theme": "dark",
                  "style": "1",
                  "locale": "en",
                  "allow_symbol_change": true,
                  "calendar": false,
                  "support_host": "https://www.tradingview.com"
                }
            """.trimIndent()

            TradingViewWidgetType.MARKET_OVERVIEW -> """
                {
                  "colorTheme": "dark",
                  "dateRange": "1D",
                  "showChart": true,
                  "locale": "en",
                  "width": "100%",
                  "height": "$heightPx",
                  "isTransparent": true,
                  "tabs": [
                    {
                      "title": "Indian Indices",
                      "symbols": [
                        {"s": "NSE:NIFTY", "d": "NIFTY 50"},
                        {"s": "NSE:BANKNIFTY", "d": "BANK NIFTY"},
                        {"s": "NSE:CNXFINANCE", "d": "FINNIFTY"},
                        {"s": "BSE:SENSEX", "d": "SENSEX"},
                        {"s": "NSE:INDIAVIX", "d": "INDIA VIX"}
                      ]
                    },
                    {
                      "title": "NSE Large Cap",
                      "symbols": [
                        {"s": "NSE:RELIANCE", "d": "Reliance"},
                        {"s": "NSE:TCS", "d": "TCS"},
                        {"s": "NSE:HDFCBANK", "d": "HDFC Bank"},
                        {"s": "NSE:ICICIBANK", "d": "ICICI Bank"},
                        {"s": "NSE:INFY", "d": "Infosys"},
                        {"s": "NSE:SBIN", "d": "SBI"}
                      ]
                    }
                  ]
                }
            """.trimIndent()

            TradingViewWidgetType.MARKET_QUOTES -> """
                {
                  "width": "100%",
                  "height": "$heightPx",
                  "symbolsGroups": [
                    {
                      "name": "NSE Indices & Leaders",
                      "symbols": [
                        {"name": "NSE:NIFTY", "displayName": "NIFTY 50"},
                        {"name": "NSE:BANKNIFTY", "displayName": "BANK NIFTY"},
                        {"name": "NSE:RELIANCE", "displayName": "RELIANCE"},
                        {"name": "NSE:HDFCBANK", "displayName": "HDFCBANK"},
                        {"name": "NSE:TCS", "displayName": "TCS"},
                        {"name": "NSE:INFY", "displayName": "INFY"}
                      ]
                    }
                  ],
                  "showSymbolLogo": true,
                  "isTransparent": true,
                  "colorTheme": "dark",
                  "locale": "en"
                }
            """.trimIndent()

            TradingViewWidgetType.SYMBOL_OVERVIEW -> """
                {
                  "symbols": [["$safeSym", "$safeSym|1D"]],
                  "chartOnly": false,
                  "width": "100%",
                  "height": "$heightPx",
                  "locale": "en",
                  "colorTheme": "dark",
                  "autosize": true,
                  "showVolume": true,
                  "timezone": "Asia/Kolkata"
                }
            """.trimIndent()

            TradingViewWidgetType.TECHNICAL_ANALYSIS -> """
                {
                  "interval": "5m",
                  "width": "100%",
                  "isTransparent": true,
                  "height": "$heightPx",
                  "symbol": "$safeSym",
                  "showIntervalTabs": true,
                  "displayMode": "single",
                  "locale": "en",
                  "colorTheme": "dark"
                }
            """.trimIndent()

            TradingViewWidgetType.ECONOMIC_CALENDAR -> """
                {
                  "colorTheme": "dark",
                  "isTransparent": true,
                  "width": "100%",
                  "height": "$heightPx",
                  "locale": "en",
                  "importanceFilter": "0,1",
                  "countryFilter": "in,us"
                }
            """.trimIndent()
        }

        return """
            <!DOCTYPE html>
            <html>
              <head>
                <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                <style>
                  html, body { margin: 0; padding: 0; background-color: #0B1221; width: 100%; height: 100%; overflow: hidden; }
                  .tradingview-widget-container { width: 100%; height: 100%; min-height: ${heightPx}px; }
                  .tradingview-widget-container__widget { width: 100%; height: 100%; min-height: ${heightPx}px; }
                </style>
              </head>
              <body>
                <div class="tradingview-widget-container" style="height:100%;width:100%">
                  <div class="tradingview-widget-container__widget" style="height:100%;width:100%"></div>
                  <script type="text/javascript" src="${type.scriptUrl}" async>
                    $configJson
                  </script>
                </div>
              </body>
            </html>
        """.trimIndent()
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun OfficialTradingViewWidgetCard(
    widgetType: TradingViewWidgetType,
    symbol: String = "NSE:NIFTY",
    interval: String = "5",
    height: Dp = 360.dp,
    modifier: Modifier = Modifier
) {
    val resolution = remember(symbol) { TradingViewWidgetFactory.resolveSymbol(symbol) }
    val widgetTag = remember(widgetType, resolution.resolvedSymbol, interval) {
        "${widgetType.name}|${resolution.resolvedSymbol}|$interval"
    }
    val html = remember(widgetType, resolution.resolvedSymbol, interval, height) {
        TradingViewWidgetFactory.buildWidgetHtml(
            type = widgetType,
            symbol = resolution.resolvedSymbol,
            interval = interval,
            heightPx = height.value.toInt().coerceAtLeast(240)
        )
    }
    var loadErrorMessage by androidx.compose.runtime.remember(widgetTag) {
        androidx.compose.runtime.mutableStateOf<String?>(null)
    }
    val ext = com.example.ui.theme.LocalSignaloraColors.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, ext.cardBorder, RoundedCornerShape(16.dp))
            .padding(12.dp)
            .testTag("tv_widget_${widgetType.name.lowercase(Locale.US)}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = widgetType.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "VISUALIZATION ONLY",
                style = MaterialTheme.typography.labelSmall,
                color = ElectricBlue,
                fontWeight = FontWeight.SemiBold
            )
        }

        if (!resolution.isSupported) {
            Text(
                text = resolution.message,
                style = MaterialTheme.typography.bodySmall,
                color = WarningAmber
            )
        } else {
            Text(
                text = "Official TradingView embed (${resolution.resolvedSymbol}) — never scraped by the Signal Engine.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        loadErrorMessage?.let { err ->
            Text(
                text = err,
                style = MaterialTheme.typography.labelSmall,
                color = WarningAmber
            )
        }

        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF0B1221)),
            factory = { ctx ->
                WebView(ctx).apply {
                    setBackgroundColor(android.graphics.Color.parseColor("#0B1221"))
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        allowFileAccess = false
                        allowContentAccess = false
                        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        builtInZoomControls = false
                        displayZoomControls = false
                    }
                    webChromeClient = android.webkit.WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val target = request?.url?.toString()
                            return !TradingViewWidgetFactory.isAllowedTradingViewUrl(target)
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: android.webkit.WebResourceError?
                        ) {
                            if (request?.isForMainFrame == true) {
                                loadErrorMessage = "Unable to reach TradingView widget host. Check internet connection."
                            }
                        }
                    }
                    tag = widgetTag
                    loadDataWithBaseURL("https://www.tradingview.com", html, "text/html", "UTF-8", null)
                }
            },
            update = { webView ->
                if (webView.tag != widgetTag) {
                    webView.tag = widgetTag
                    loadErrorMessage = null
                    webView.loadDataWithBaseURL("https://www.tradingview.com", html, "text/html", "UTF-8", null)
                }
            },
            onRelease = { webView ->
                runCatching {
                    webView.stopLoading()
                    webView.loadUrl("about:blank")
                    webView.destroy()
                }
            }
        )
    }
}
