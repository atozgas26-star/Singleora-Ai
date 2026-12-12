package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.firebase.StudioAspectRatio
import com.example.data.firebase.StudioImageResolution
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.LocalSignaloraColors
import com.example.ui.theme.PureWhite
import com.example.ui.theme.RoyalIndigo
import com.example.ui.viewmodel.AiVisualState
import com.example.ui.viewmodel.SignaloraViewModel

@Composable
fun AiAssistantAndStudioScreen(
    viewModel: SignaloraViewModel,
    initialTab: Int = 0
) {
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxSize()
        ) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("AI Assistant") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Visual Studio (1K–4K)") })
            }

            if (selectedTab == 0) {
                AiAssistantTab(viewModel = viewModel)
            } else {
                VisualStudioTab(viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun AiAssistantTab(viewModel: SignaloraViewModel) {
    val messages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val isLoading by viewModel.aiChatLoading.collectAsStateWithLifecycle()
    val errorMsg by viewModel.aiChatError.collectAsStateWithLifecycle()
    val globalReport by viewModel.globalBestSignalReport.collectAsStateWithLifecycle()
    val exitAlerts by viewModel.autoExitAlerts.collectAsStateWithLifecycle()
    var inputText by remember { mutableStateOf("") }
    val ext = LocalSignaloraColors.current

    val quickPrompts = listOf(
        "Explain Global Best Signal vs rejected setups",
        "Why is NO TRADE or BUY active right now?",
        "Analyze NIFTY, BANKNIFTY & SENSEX direction",
        "Explain option chain OI, Change in OI, IV & Greeks",
        "Review Stock Options F&O & Equity Stocks candidates",
        "Check active signal invalidations & risk warnings",
        "Summarize my signal history & win-rate analytics"
    )

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp))
                        .border(1.dp, ext.royalIndigo.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                        .padding(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(id = R.drawable.img_ai_assistant_orb_1796987031897),
                            contentDescription = "Signalora Personal AI Trading Assistant",
                            modifier = Modifier.size(44.dp).clip(CircleShape),
                            contentScale = ContentScale.Crop
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "SIGNALORA PERSONAL AI ASSISTANT",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = "Equity Stocks • Stock Options F&O • Index Options F&O • Manual Execution Only",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Surface(
                        color = ext.royalIndigoContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = "Global Best: ${globalReport.globalBest.contractHeadline} (${globalReport.globalBest.freshness.label})",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = ext.electricBlue
                            )
                            Text(
                                text = "${globalReport.marketBreadthSummary} • ${globalReport.rejectedCandidates.size} rejected candidates tracked",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (exitAlerts.isNotEmpty()) {
                        val latest = exitAlerts.first()
                        Surface(
                            color = ext.sellContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Invalidation / EXIT Alert: ${latest.symbol} (${latest.newStatus.label}) — ${latest.exitReason}",
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.sell,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(quickPrompts) { qp ->
                        FilterChip(
                            selected = false,
                            onClick = { viewModel.sendAssistantMessage(qp) },
                            label = { Text(qp) }
                        )
                    }
                }
            }

            items(messages, key = { it.id }) { msg ->
                val bg = if (msg.isUser) RoyalIndigo else MaterialTheme.colorScheme.surface
                val fg = if (msg.isUser) PureWhite else MaterialTheme.colorScheme.onSurface
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = if (msg.isUser) Alignment.CenterEnd else Alignment.CenterStart
                ) {
                    Surface(
                        color = bg,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .widthIn(max = 520.dp)
                            .border(1.dp, if (msg.isUser) RoyalIndigo else ext.cardBorder, RoundedCornerShape(16.dp))
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(msg.text, style = MaterialTheme.typography.bodyMedium, color = fg)
                            Spacer(Modifier.height(4.dp))
                            Text(msg.timestampIst, style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.7f))
                        }
                    }
                }
            }

            if (isLoading) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Analyzing verified market data...", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            if (errorMsg != null) {
                item {
                    Surface(color = ext.sellContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "AI Error: $errorMsg",
                            color = ext.sell,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = { Text("Ask about NIFTY, RSI, options, or signals...") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f).testTag("ai_chat_input")
            )
            Spacer(Modifier.width(8.dp))
            IconButton(
                onClick = {
                    val q = inputText
                    inputText = ""
                    viewModel.sendAssistantMessage(q)
                },
                enabled = !isLoading && inputText.isNotBlank(),
                modifier = Modifier.testTag("ai_chat_send_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send Question", tint = ElectricBlue)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VisualStudioTab(viewModel: SignaloraViewModel) {
    val resolution by viewModel.selectedResolution.collectAsStateWithLifecycle()
    val aspectRatio by viewModel.selectedAspectRatio.collectAsStateWithLifecycle()
    val visualState by viewModel.visualStudioState.collectAsStateWithLifecycle()
    val ext = LocalSignaloraColors.current

    var prompt by remember {
        mutableStateOf("Editorial fintech briefing card showing NIFTY 50 bullish momentum wave in royal indigo and electric blue over dark charcoal, crisp vector style")
    }

    val presetPrompts = listOf(
        "NIFTY 50 breakout technical briefing infographic, royal indigo and electric blue, dark luxury fintech",
        "Indian stock market bull & bear momentum visual emblem, clean geometric vector on charcoal",
        "Options chain volatility wave illustration, luminous blue and emerald nodes on dark background"
    )

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Brush, contentDescription = null, tint = ext.electricBlue)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text("SIGNALORA VISUAL STUDIO", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text("Powered by gemini-nano-banana-2.1 via Firebase AI Logic", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

                    Text("Output Image Size (Resolution)", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StudioImageResolution.entries.forEach { res ->
                            FilterChip(
                                selected = resolution == res,
                                onClick = { viewModel.setVisualResolution(res) },
                                label = { Text(res.label) },
                                modifier = Modifier.testTag("image_size_${res.label}")
                            )
                        }
                    }

                    Text("Aspect Ratio", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StudioAspectRatio.entries.forEach { ratio ->
                            FilterChip(
                                selected = aspectRatio == ratio,
                                onClick = { viewModel.setVisualAspectRatio(ratio) },
                                label = { Text(ratio.label) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = prompt,
                        onValueChange = { prompt = it },
                        label = { Text("Market Visual Prompt") },
                        minLines = 3,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().testTag("visual_studio_prompt_input")
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(presetPrompts) { p ->
                            FilterChip(selected = false, onClick = { prompt = p }, label = { Text(p.take(34) + "...") })
                        }
                    }

                    Button(
                        onClick = { viewModel.generateMarketVisual(prompt) },
                        enabled = visualState !is AiVisualState.Loading && prompt.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = PureWhite),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("generate_visual_button")
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Generate ${resolution.label} Market Artwork")
                    }
                }
            }
        }

        item {
            when (val st = visualState) {
                is AiVisualState.Idle -> {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(16.dp))
                    ) {
                        Text(
                            text = "Select 1K, 2K, or 4K resolution and tap Generate to synthesize custom Signalora AI research visuals.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
                is AiVisualState.Loading -> {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            CircularProgressIndicator()
                            Spacer(Modifier.height(10.dp))
                            Text("Generating ${resolution.label} image with gemini-nano-banana-2.1 (may take 30–60s)...", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                is AiVisualState.Success -> {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().border(1.dp, ext.electricBlue, RoundedCornerShape(16.dp))
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("Generated Market Visual (${st.resolutionLabel})", style = MaterialTheme.typography.labelMedium, color = ext.buy)
                            Spacer(Modifier.height(8.dp))
                            Image(
                                bitmap = st.bitmap.asImageBitmap(),
                                contentDescription = "Generated Signalora AI Market Visual",
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)),
                                contentScale = ContentScale.FillWidth
                            )
                        }
                    }
                }
                is AiVisualState.Error -> {
                    Surface(color = ext.sellContainer, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Image Generation Error: ${st.message}",
                            color = ext.sell,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }
        }
    }
}
