package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.TradeOrBot
import com.example.ui.components.CockpitCard
import com.example.ui.components.NestedWell
import com.example.ui.components.SectionTitle
import com.example.ui.components.StatusPill
import com.example.ui.components.TabularText
import com.example.ui.components.formatCurrency
import com.example.ui.components.formatFixed
import com.example.ui.theme.BearishRed
import com.example.ui.theme.BullishGreen
import com.example.ui.theme.CautionGold
import com.example.ui.theme.CockpitCanvas
import com.example.ui.theme.CockpitDeepWell
import com.example.ui.theme.ElectricTeal
import com.example.ui.theme.InfoCyan
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.CockpitViewModel
import com.example.viewmodel.DataUiState

@Composable
fun TradingCockpitScreen(viewModel: CockpitViewModel) {
    var subTab by remember { mutableIntStateOf(0) } // 0 = Paper & Prop, 1 = Bot Studio, 2 = Quant Suite

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CockpitCanvas)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("Paper & Prop", "Bot Studio", "Quant Suite").forEachIndexed { idx, label ->
                FilterChip(
                    selected = subTab == idx,
                    onClick = { subTab = idx },
                    label = { Text(label) },
                    modifier = Modifier.testTag("trading_subtab_$idx"),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ElectricTeal.copy(alpha = 0.2f),
                        selectedLabelColor = ElectricTeal
                    )
                )
            }
        }

        when (subTab) {
            0 -> PaperAndPropTab(viewModel)
            1 -> BotStudioTab(viewModel)
            else -> QuantSuiteTab(viewModel)
        }
    }
}

@Composable
private fun PaperAndPropTab(viewModel: CockpitViewModel) {
    val tradesState by viewModel.tradesState.collectAsStateWithLifecycle()
    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val metrics by viewModel.dashboardMetrics.collectAsStateWithLifecycle()
    val marketSnapshot by viewModel.marketSnapshot.collectAsStateWithLifecycle()

    val profile = (profileState as? DataUiState.Success)?.data
    val paperEquity = profile?.paperBalanceUsd ?: 10_000.0
    val ddLimit = (profile?.propDrawdownLimitPct ?: 5.0).coerceAtLeast(0.1)
    val allRecords = (tradesState as? DataUiState.Success)?.data.orEmpty()
    val openTrades = allRecords.filter { it.recordKind == "TRADE" && (it.status == "OPEN" || it.status == "BREAKEVEN") }
    val closedTrades = allRecords.filter { it.recordKind == "TRADE" && it.status == "CLOSED" }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            CockpitCard(borderColor = ElectricTeal.copy(alpha = 0.4f)) {
                Text("Prop Firm & Paper Equity", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NestedWell(Modifier.weight(1f)) {
                        Text("Account Equity", color = TextSecondary, fontSize = 11.sp)
                        TabularText(formatCurrency(paperEquity, "USD", 2), color = ElectricTeal, fontSize = 17.sp)
                    }
                    NestedWell(Modifier.weight(1f)) {
                        Text("Floating PnL", color = TextSecondary, fontSize = 11.sp)
                        TabularText(
                            "${if (metrics.floatingPnlUsd >= 0) "+" else ""}${formatCurrency(metrics.floatingPnlUsd, "USD", 2)}",
                            color = if (metrics.floatingPnlUsd >= 0) BullishGreen else BearishRed,
                            fontSize = 17.sp
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Daily Drawdown Guard (${formatFixed(ddLimit, 1)}% max)", color = TextSecondary, fontSize = 12.sp)
                    TabularText("${formatFixed(metrics.dailyDrawdownUsedPct, 2)}% used", color = CautionGold, fontSize = 12.sp)
                }
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { (metrics.dailyDrawdownUsedPct / ddLimit).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(7.dp),
                    color = if (metrics.dailyDrawdownUsedPct > ddLimit * 0.7) BearishRed else BullishGreen
                )
            }
        }

        item {
            SectionTitle("Open Positions (${openTrades.size})", "Auto-Breakeven & Wealth Profit Bridge active")
        }

        if (openTrades.isEmpty()) {
            item {
                CockpitCard {
                    Text("No open paper positions", color = TextPrimary, fontWeight = FontWeight.SemiBold)
                    Text("Open a trade from the Signals tab to simulate execution and Profit Bridge routing.", color = TextSecondary)
                }
            }
        } else {
            itemsIndexed(openTrades, key = { idx, tr -> "open_${tr.id}_$idx" }) { _, tr ->
                val live = marketSnapshot?.quotes?.get(tr.pair)?.last ?: tr.entryPrice
                val decimals = (marketSnapshot?.quotes?.get(tr.pair)?.decimals ?: 4).coerceIn(0, 8)
                val diff = if (tr.side == "BUY") live - tr.entryPrice else tr.entryPrice - live
                val mult = when {
                    tr.pair.contains("JPY") -> 700.0
                    tr.pair.contains("XAU") -> 100.0
                    tr.pair.contains("BTC") || tr.pair.contains("NAS") || tr.pair.contains("US30") -> 1.0
                    else -> 100_000.0
                }
                val livePnl = diff * tr.lotSize * mult
                CockpitCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text("${tr.pair} · ${tr.side} ${tr.lotSize}L", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            Text("${tr.accountMode} · ${tr.status}", color = TextSecondary, fontSize = 12.sp)
                        }
                        TabularText(
                            text = "${if (livePnl >= 0) "+" else ""}${formatCurrency(livePnl, "USD", 2)}",
                            color = if (livePnl >= 0) BullishGreen else BearishRed,
                            fontSize = 16.sp
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    TabularText(
                        "Entry ${formatFixed(tr.entryPrice, decimals)} · SL ${formatFixed(tr.stopLoss, decimals)} · TP1 ${formatFixed(tr.tp1, decimals)}",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (tr.status != "BREAKEVEN") {
                            OutlinedButton(
                                onClick = { viewModel.moveTradeToBreakeven(tr) },
                                modifier = Modifier.weight(1f)
                            ) { Text("Auto-BE", fontSize = 12.sp) }
                        }
                        Button(
                            onClick = { viewModel.closePaperTrade(tr) },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricTeal, contentColor = CockpitDeepWell)
                        ) { Text("Close & Bridge", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }

        item {
            SectionTitle("Closed Trade Journal (${closedTrades.size})")
        }
        itemsIndexed(closedTrades, key = { idx, tr -> "closed_${tr.id}_$idx" }) { _, tr ->
            CockpitCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${tr.pair} · ${tr.side} ${tr.lotSize}L", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        if (tr.routedToWealthKes > 0) {
                            Text(
                                "Profit Bridge routed ${formatCurrency(tr.routedToWealthKes, "KES")} to Emergency Reserve",
                                color = BullishGreen,
                                fontSize = 12.sp
                            )
                        }
                    }
                    TabularText(
                        "${if (tr.pnlUsd >= 0) "+" else ""}${formatCurrency(tr.pnlUsd, "USD", 2)}",
                        color = if (tr.pnlUsd >= 0) BullishGreen else BearishRed
                    )
                }
            }
        }
    }
}

@Composable
private fun BotStudioTab(viewModel: CockpitViewModel) {
    val tradesState by viewModel.tradesState.collectAsStateWithLifecycle()
    var showDeployDialog by remember { mutableStateOf(false) }
    val bots = (tradesState as? DataUiState.Success)?.data
        ?.filter { it.recordKind == "BOT" }
        .orEmpty()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionTitle(
                title = "MT5 & Deriv Scalper Studio",
                subtitle = "Automated Gold, JPY Carry & Prop Guardrail Bots",
                trailing = {
                    Button(
                        onClick = { showDeployDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricTeal, contentColor = CockpitDeepWell)
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("New Bot", fontWeight = FontWeight.Bold)
                    }
                }
            )
        }

        if (bots.isEmpty()) {
            item {
                CockpitCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.SmartToy, contentDescription = null, tint = InfoCyan)
                        Spacer(Modifier.width(8.dp))
                        Text("No algorithmic bots configured", color = TextPrimary, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Deploy a Gold Scalper (MT5) or Deriv Volatility Scalper preset with prop firm drawdown limits.", color = TextSecondary)
                }
            }
        } else {
            itemsIndexed(bots, key = { idx, bot -> "bot_${bot.id}_$idx" }) { _, bot ->
                val isActive = bot.status == "BOT_ACTIVE"
                CockpitCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(bot.botName ?: "${bot.pair} Scalper", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            Text("${bot.pair} · ${bot.timeframe} · ${bot.archetype ?: "Algo"}", color = TextSecondary, fontSize = 12.sp)
                            TabularText(
                                "Risk ${bot.riskPercent}% · Max DD ${bot.maxDrawdownPercent}%",
                                color = InfoCyan,
                                fontSize = 12.sp
                            )
                        }
                        Switch(
                            checked = isActive,
                            onCheckedChange = { viewModel.toggleBot(bot) },
                            colors = SwitchDefaults.colors(checkedThumbColor = CockpitDeepWell, checkedTrackColor = BullishGreen)
                        )
                        IconButton(onClick = { viewModel.deleteTradeOrBot(bot.id) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete bot", tint = TextSecondary)
                        }
                    }
                }
            }
        }
    }

    if (showDeployDialog) {
        var name by remember { mutableStateOf("MT5 Gold London Scalper") }
        var pair by remember { mutableStateOf("XAU/USD") }
        var tf by remember { mutableStateOf("15m") }
        var risk by remember { mutableStateOf("0.75") }

        AlertDialog(
            onDismissRequest = { showDeployDialog = false },
            title = { Text("Deploy Algorithmic Bot") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Bot Name") }, singleLine = true)
                    OutlinedTextField(value = pair, onValueChange = { pair = it }, label = { Text("Instrument (XAU/USD, NAS100, BTC/USD)") }, singleLine = true)
                    OutlinedTextField(value = tf, onValueChange = { tf = it }, label = { Text("Timeframe (15m, 1H)") }, singleLine = true)
                    OutlinedTextField(value = risk, onValueChange = { risk = it }, label = { Text("Risk % per Trade") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) {
                        viewModel.addCustomBot(name, pair, "SMC Automated", tf, risk.toDoubleOrNull() ?: 1.0)
                        showDeployDialog = false
                    }
                }) { Text("Deploy") }
            },
            dismissButton = { TextButton(onClick = { showDeployDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun QuantSuiteTab(viewModel: CockpitViewModel) {
    val strengths by viewModel.currencyStrengths.collectAsStateWithLifecycle()
    val calendar by viewModel.macroCalendar.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            CockpitCard {
                SectionTitle("Currency Strength Meter (CSM)", subtitle = "Cross-pair relative momentum (G10 + KES)")
                Spacer(Modifier.height(10.dp))
                strengths.forEach { cs ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TabularText(cs.code, modifier = Modifier.width(44.dp), fontSize = 13.sp)
                        LinearProgressIndicator(
                            progress = { (cs.score / 100.0).toFloat().coerceIn(0f, 1f) },
                            modifier = Modifier.weight(1f).height(8.dp),
                            color = if (cs.score >= 55) BullishGreen else if (cs.score >= 48) InfoCyan else BearishRed
                        )
                        Spacer(Modifier.width(8.dp))
                        TabularText("${cs.score.toInt()}", modifier = Modifier.width(32.dp), fontSize = 12.sp)
                    }
                }
            }
        }

        item {
            CockpitCard {
                SectionTitle("Macro Economic Calendar", subtitle = "Live ForexFactory red/orange volatility monitor")
                Spacer(Modifier.height(8.dp))
                if (calendar.isEmpty()) {
                    NestedWell {
                        Text(
                            "No upcoming High/Medium macro releases loaded right now.",
                            color = TextSecondary,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                } else {
                    calendar.forEach { ev ->
                        NestedWell(modifier = Modifier.padding(vertical = 4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${ev.currency} · ${ev.title}", fontWeight = FontWeight.SemiBold, color = TextPrimary, modifier = Modifier.weight(1f))
                                val badge = when {
                                    ev.minutesUntil <= 0 -> "NOW"
                                    ev.minutesUntil >= 60 -> "T-${ev.minutesUntil / 60}h"
                                    else -> "T-${ev.minutesUntil}m"
                                }
                                StatusPill(
                                    label = badge,
                                    color = if (ev.impact == "HIGH") BearishRed else CautionGold
                                )
                            }
                            TabularText("Forecast: ${ev.forecast}  |  Previous: ${ev.previous}", fontSize = 11.sp, color = TextSecondary)
                        }
                    }
                }
            }
        }
    }
}
