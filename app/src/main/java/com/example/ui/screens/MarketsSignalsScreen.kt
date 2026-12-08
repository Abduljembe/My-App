package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.market.SignalEngine
import com.example.data.model.AccountMode
import com.example.data.model.FeedSource
import com.example.data.model.SignalGrade
import com.example.data.model.SignalStatus
import com.example.data.model.TrackedSignal
import com.example.ui.components.CandlestickSmcChart
import com.example.ui.components.CockpitCard
import com.example.ui.components.DirectionPill
import com.example.ui.components.FeedSourcePill
import com.example.ui.components.GradeBadge
import com.example.ui.components.NestedWell
import com.example.ui.components.SectionTitle
import com.example.ui.components.StatusPill
import com.example.ui.components.TabularText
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
fun MarketsSignalsScreen(
    viewModel: CockpitViewModel
) {
    val selectedPair by viewModel.selectedPair.collectAsStateWithLifecycle()
    val selectedTf by viewModel.selectedTimeframe.collectAsStateWithLifecycle()
    val candles by viewModel.candles.collectAsStateWithLifecycle()
    val setup by viewModel.activeSignalSetup.collectAsStateWithLifecycle()
    val marketSnapshot by viewModel.marketSnapshot.collectAsStateWithLifecycle()
    val signalsState by viewModel.signalsState.collectAsStateWithLifecycle()
    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val serverAudit by viewModel.serverAuditSummary.collectAsStateWithLifecycle()

    var subTab by remember { mutableIntStateOf(0) } // 0 = Signal Radar, 1 = 24/7 Scorecard
    var riskPct by remember { mutableFloatStateOf(1.0f) }
    var copiedNotice by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val quote = marketSnapshot?.quotes?.get(selectedPair)
    val decimals = (quote?.decimals ?: 4).coerceIn(0, 8)
    val paperEquity = (profileState as? DataUiState.Success)?.data?.paperBalanceUsd ?: 10_000.0

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(CockpitCanvas),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = subTab == 0,
                    onClick = { subTab = 0 },
                    label = { Text("Pro Signal Radar") },
                    modifier = Modifier.testTag("tab_signal_radar"),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ElectricTeal.copy(alpha = 0.2f),
                        selectedLabelColor = ElectricTeal
                    )
                )
                FilterChip(
                    selected = subTab == 1,
                    onClick = { subTab = 1 },
                    label = { Text("24/7 Scorecard") },
                    modifier = Modifier.testTag("tab_signal_scorecard"),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ElectricTeal.copy(alpha = 0.2f),
                        selectedLabelColor = ElectricTeal
                    )
                )
            }
        }

        if (subTab == 0) {
            // Pair Selector Strip
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    viewModel.supportedPairs.forEach { pair ->
                        FilterChip(
                            selected = selectedPair == pair,
                            onClick = { viewModel.selectPairAndTimeframe(pair, selectedTf) },
                            label = { Text(pair, fontSize = 12.sp) },
                            modifier = Modifier.testTag("pair_chip_$pair")
                        )
                    }
                }
            }

            // Live Price Header + Timeframes
            item {
                CockpitCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(selectedPair, style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                            TabularText(
                                text = quote?.let { formatFixed(it.last, decimals) } ?: "--",
                                fontSize = 24.sp,
                                color = ElectricTeal
                            )
                            if (quote != null) {
                                val sign = if (quote.changePct >= 0.0) "+" else ""
                                Text(
                                    text = "${quote.sourceLabel.ifBlank { quote.archetype }} · $sign${formatFixed(quote.changePct, 2)}%",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (quote.changePct >= 0.0) BullishGreen else BearishRed
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            setup?.let { active ->
                                FeedSourcePill(active.feedSource)
                            }
                            Spacer(Modifier.height(4.dp))
                            IconButton(onClick = { viewModel.refreshCandles() }) {
                                Icon(Icons.Filled.Refresh, contentDescription = "Refresh chart", tint = InfoCyan)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("15m", "1H", "4H", "1D").forEach { tf ->
                            FilterChip(
                                selected = selectedTf == tf,
                                onClick = { viewModel.selectPairAndTimeframe(selectedPair, tf) },
                                label = { Text(tf) },
                                modifier = Modifier.testTag("tf_chip_$tf")
                            )
                        }
                    }
                }
            }

            // Candlestick SMC Overlay Chart
            setup?.let { activeSetup ->
                item {
                    CandlestickSmcChart(
                        candles = candles,
                        smcZones = activeSetup.smcZones,
                        entryPrice = activeSetup.entryPrice,
                        stopLoss = activeSetup.stopLoss,
                        tp1 = activeSetup.tp1,
                        tp2 = activeSetup.tp2,
                        decimals = decimals
                    )
                }

                // Live-Only Guardrail Banner when on Fallback
                if (activeSetup.feedSource == FeedSource.FALLBACK) {
                    item {
                        NestedWell {
                            Text(
                                text = "Live-Only Guardrail Active: Fallback Quote",
                                color = CautionGold,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "This instrument is using a fallback quote. Grade is capped at C · Early Bias and will not resolve Grade A+/A outcomes.",
                                color = TextSecondary,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }

                // Signal Engine Output + Risk Lot Calculator
                item {
                    val lotSize = SignalEngine.calculateLotSize(
                        accountBalanceUsd = paperEquity,
                        riskPercent = riskPct.toDouble(),
                        entryPrice = activeSetup.entryPrice,
                        stopLoss = activeSetup.stopLoss,
                        pair = activeSetup.pair
                    )
                    CockpitCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            DirectionPill(activeSetup.direction)
                            GradeBadge(activeSetup.grade)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(activeSetup.rationale, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        if (!activeSetup.newsHazardNote.isNullOrBlank()) {
                            Spacer(Modifier.height(6.dp))
                            StatusPill("News Hazard: ${activeSetup.newsHazardNote}", BearishRed)
                        }
                        Spacer(Modifier.height(10.dp))

                        // Indicators Grid
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            NestedWell(Modifier.weight(1f)) {
                                Text("RSI(14) / ADX", color = TextSecondary, fontSize = 11.sp)
                                TabularText("${activeSetup.indicators.rsi14.toInt()} / ${activeSetup.indicators.adx14.toInt()}", fontSize = 14.sp)
                            }
                            NestedWell(Modifier.weight(1f)) {
                                Text("R:R · Conf.", color = TextSecondary, fontSize = 11.sp)
                                TabularText("1:${formatFixed(activeSetup.rrRatio, 1)} · ${activeSetup.confidence}%", color = ElectricTeal, fontSize = 14.sp)
                            }
                        }
                        Spacer(Modifier.height(8.dp))

                        // Multi-Timeframe Alignment
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            activeSetup.mtfAlignment.forEach { (tf, dir) ->
                                val isBull = dir.name.contains("BUY")
                                StatusPill(
                                    label = "$tf ${if (isBull) "↑" else "↓"}",
                                    color = if (isBull) BullishGreen else BearishRed,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        NestedWell {
                            Text("Lot Size & Risk Calculator (Equity $${paperEquity.toInt()})", color = TextSecondary, fontSize = 12.sp)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TabularText("Risk: ${formatFixed(riskPct.toDouble(), 1)}% ($${formatFixed(paperEquity * riskPct / 100.0, 0)})", fontSize = 13.sp)
                                TabularText("Suggested: $lotSize lots", color = ElectricTeal, fontSize = 15.sp)
                            }
                            Slider(
                                value = riskPct,
                                onValueChange = { riskPct = it },
                                valueRange = 0.25f..3.0f,
                                colors = SliderDefaults.colors(thumbColor = ElectricTeal, activeTrackColor = ElectricTeal)
                            )
                            Text(activeSetup.autoBreakevenRule, color = BullishGreen, fontSize = 11.sp)
                        }

                        Spacer(Modifier.height(12.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        val msg = """
                                            MY app ${activeSetup.grade.label} ${activeSetup.direction.name} ${activeSetup.pair} (${activeSetup.timeframe})
                                            Entry: ${SignalEngine.formatPrice(activeSetup.entryPrice, decimals)}
                                            SL: ${SignalEngine.formatPrice(activeSetup.stopLoss, decimals)}
                                            TP1: ${SignalEngine.formatPrice(activeSetup.tp1, decimals)} (Auto-BE)
                                            TP2: ${SignalEngine.formatPrice(activeSetup.tp2, decimals)}
                                            Lots: $lotSize (${formatFixed(riskPct.toDouble(), 1)}% risk)
                                        """.trimIndent()
                                        clipboard?.setPrimaryClip(ClipData.newPlainText("MY app Signal", msg))
                                        copiedNotice = true
                                    }
                                },
                                modifier = Modifier.weight(1f).testTag("copy_signal_button")
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (copiedNotice) "Copied!" else "MT5 Copy", fontSize = 12.sp)
                            }
                            Button(
                                onClick = { viewModel.logSignalToScorecard(activeSetup) },
                                modifier = Modifier.weight(1f).testTag("track_signal_button"),
                                colors = ButtonDefaults.buttonColors(containerColor = InfoCyan, contentColor = CockpitDeepWell)
                            ) {
                                Text("Log Setup", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = { viewModel.openPaperTradeFromSetup(activeSetup, lotSize, AccountMode.PAPER) },
                            modifier = Modifier.fillMaxWidth().testTag("execute_paper_trade_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricTeal, contentColor = CockpitDeepWell)
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Execute Paper Trade ($lotSize lots)", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        } else {
            // 24/7 Signal Scorecard & Leaderboard
            val audit = serverAudit
            item {
                CockpitCard(borderColor = ElectricTeal.copy(alpha = 0.4f)) {
                    SectionTitle(
                        title = if (audit.isRemoteBackend) "24/7 Server Signal Auditor" else "Scorecard Summary",
                        subtitle = audit.daemonStatus
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NestedWell(Modifier.weight(1f)) {
                            Text("Win Rate", color = TextSecondary, fontSize = 11.sp)
                            TabularText(
                                if (audit.totalGraded > 0) "${audit.winRatePct}%" else "--",
                                color = BullishGreen,
                                fontSize = 17.sp
                            )
                        }
                        NestedWell(Modifier.weight(1f)) {
                            Text("TP2 Rate", color = TextSecondary, fontSize = 11.sp)
                            TabularText(
                                if (audit.totalGraded > 0) "${audit.tp2RatePct}%" else "--",
                                color = ElectricTeal,
                                fontSize = 17.sp
                            )
                        }
                        NestedWell(Modifier.weight(1f)) {
                            Text("Profit Factor", color = TextSecondary, fontSize = 11.sp)
                            TabularText(
                                if (audit.totalGraded > 0) "${audit.profitFactor}" else "--",
                                color = InfoCyan,
                                fontSize = 17.sp
                            )
                        }
                    }
                }
            }

            item {
                SectionTitle(title = "Personal Tracked Setups", subtitle = "Compare against server grading (TP1 / TP2 / SL)")
            }

            when (val s = signalsState) {
                is DataUiState.Loading -> item { Text("Loading tracked signals…", color = TextSecondary) }
                is DataUiState.Error -> item { Text(s.message, color = BearishRed) }
                is DataUiState.Success -> {
                    if (s.data.isEmpty()) {
                        item {
                            CockpitCard {
                                Text("No tracked setups yet", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                Text("Tap 'Log Setup' on any live signal to track its TP1/TP2 outcome here.", color = TextSecondary)
                            }
                        }
                    } else {
                        itemsIndexed(s.data, key = { idx, sig -> "sig_${sig.id}_$idx" }) { _, sig ->
                            ScorecardSignalRow(
                                signal = sig,
                                onUpdateStatus = { newStatus -> viewModel.resolveSignalOutcome(sig, newStatus) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScorecardSignalRow(
    signal: TrackedSignal,
    onUpdateStatus: (SignalStatus) -> Unit
) {
    CockpitCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("${signal.pair} · ${signal.timeframe}", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Text("${signal.direction} · ${signal.session}", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            }
            GradeBadge(SignalGrade.fromWire(signal.grade))
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val statusColor = when (signal.status) {
                "TP1_HIT", "TP2_HIT" -> BullishGreen
                "STOPPED_OUT" -> BearishRed
                "EXPIRED" -> TextSecondary
                else -> InfoCyan
            }
            StatusPill(signal.status, statusColor)
            TabularText(
                text = "${if (signal.realizedR >= 0) "+" else ""}${formatFixed(signal.realizedR, 1)}R",
                color = statusColor,
                fontSize = 15.sp
            )
        }
        if (!signal.isTerminal) {
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (signal.status == "ACTIVE") {
                    OutlinedButton(
                        onClick = { onUpdateStatus(SignalStatus.TP1_HIT) },
                        modifier = Modifier.weight(1f)
                    ) { Text("TP1", fontSize = 11.sp, color = BullishGreen) }
                }
                OutlinedButton(
                    onClick = { onUpdateStatus(SignalStatus.TP2_HIT) },
                    modifier = Modifier.weight(1f)
                ) { Text("TP2", fontSize = 11.sp, color = ElectricTeal) }
                OutlinedButton(
                    onClick = { onUpdateStatus(SignalStatus.STOPPED_OUT) },
                    modifier = Modifier.weight(1f)
                ) { Text("SL", fontSize = 11.sp, color = BearishRed) }
            }
        }
    }
}
