package com.example.ui.screens

import android.speech.tts.TextToSpeech
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.ExperienceMode
import com.example.data.model.SignalSetup
import com.example.data.model.SupportedCurrency
import com.example.data.model.UserProfile
import com.example.data.model.WorkspaceMode
import com.example.data.model.enumOrDefault
import com.example.ui.components.CockpitCard
import com.example.ui.components.DirectionPill
import com.example.ui.components.FeedSourcePill
import com.example.ui.components.GradeBadge
import com.example.ui.components.NestedWell
import com.example.ui.components.SectionTitle
import com.example.ui.components.StatusPill
import com.example.ui.components.TabularText
import com.example.ui.components.convertFromKes
import com.example.ui.components.formatCurrency
import com.example.ui.theme.BearishRed
import com.example.ui.theme.BullishGreen
import com.example.ui.theme.CautionGold
import com.example.ui.theme.CockpitBorder
import com.example.ui.theme.CockpitCanvas
import com.example.ui.theme.CockpitDeepWell
import com.example.ui.theme.ElectricTeal
import com.example.ui.theme.InfoCyan
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.CockpitViewModel
import com.example.viewmodel.DataUiState
import java.util.Locale

@Composable
fun DashboardScreen(
    viewModel: CockpitViewModel,
    onOpenSignalsChart: (String) -> Unit,
    onNavigateToFinanceMpesa: () -> Unit
) {
    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val metrics by viewModel.dashboardMetrics.collectAsStateWithLifecycle()
    val topSetups by viewModel.topSetups.collectAsStateWithLifecycle()
    val marketSnapshot by viewModel.marketSnapshot.collectAsStateWithLifecycle()
    val walletsState by viewModel.walletsState.collectAsStateWithLifecycle()
    val macroCalendar by viewModel.macroCalendar.collectAsStateWithLifecycle()
    val serverAudit by viewModel.serverAuditSummary.collectAsStateWithLifecycle()

    val profile = (profileState as? DataUiState.Success<UserProfile?>)?.data
    val workspaceMode = enumOrDefault(profile?.workspaceMode, WorkspaceMode.ALL)
    val experienceMode = enumOrDefault(profile?.experienceMode, ExperienceMode.PRO)
    val activeCurrency = profile?.currency ?: "KES"
    val fxRates = marketSnapshot?.fxRatesFromUsd ?: mapOf("USD" to 1.0, "KES" to 129.45)

    val context = LocalContext.current
    var ttsReady by remember { mutableStateOf(false) }
    val tts = remember {
        var instance: TextToSpeech? = null
        instance = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                instance?.language = Locale.US
                ttsReady = true
            }
        }
        instance
    }
    DisposableEffect(Unit) {
        onDispose { tts.stop(); tts.shutdown() }
    }

    var fxInputAmount by remember { mutableStateOf("10000") }
    var fxTargetCode by remember { mutableStateOf("USD") }

    val nextRedNews = macroCalendar.firstOrNull { it.impact == "HIGH" && it.minutesUntil >= -5 }
    val isWalletsEmpty = (walletsState as? DataUiState.Success)?.data?.isEmpty() == true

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
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "MY app Cockpit",
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "Jambo, ${profile?.displayName?.substringBefore(" ") ?: "Trader"} · ${marketSnapshot?.primaryFeedLabel ?: "Connecting feeds…"}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
                val (feedBadge, feedColor) = when {
                    marketSnapshot?.tvScannerLive == true -> "TV LIVE" to BullishGreen
                    marketSnapshot?.fxLive == true -> "LIVE FEED" to InfoCyan
                    else -> "SYNCING" to CautionGold
                }
                StatusPill(
                    label = feedBadge,
                    color = feedColor
                )
            }
        }

        // Workspace Switcher & Experience Mode
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WorkspaceMode.entries.forEach { mode ->
                    val label = when (mode) {
                        WorkspaceMode.ALL -> "All"
                        WorkspaceMode.FINANCE -> "Finance Only"
                        WorkspaceMode.TRADING -> "Trading Only"
                    }
                    FilterChip(
                        selected = workspaceMode == mode,
                        onClick = { viewModel.setWorkspaceMode(mode) },
                        label = { Text(label) },
                        modifier = Modifier.testTag("workspace_${mode.name.lowercase()}"),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ElectricTeal.copy(alpha = 0.2f),
                            selectedLabelColor = ElectricTeal
                        )
                    )
                }
                Spacer(Modifier.width(6.dp))
                FilterChip(
                    selected = experienceMode == ExperienceMode.PRO,
                    onClick = {
                        val next = if (experienceMode == ExperienceMode.PRO) ExperienceMode.FOCUSED else ExperienceMode.PRO
                        viewModel.setExperienceMode(next)
                    },
                    label = { Text(if (experienceMode == ExperienceMode.PRO) "Mode: Pro" else "Mode: Focused") },
                    modifier = Modifier.testTag("experience_mode_chip"),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = InfoCyan.copy(alpha = 0.2f),
                        selectedLabelColor = InfoCyan
                    )
                )
            }
        }

        // Starter Template prompt if user has empty workspace
        if (isWalletsEmpty) {
            item {
                CockpitCard(borderColor = ElectricTeal.copy(alpha = 0.55f)) {
                    Text(
                        "Initialize Kenya Starter Workspace",
                        style = MaterialTheme.typography.titleMedium,
                        color = ElectricTeal
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Pre-load M-Pesa, KCB, Stima SACCO, Etica MMF, Kilimani Chama, KPLC bill, and MT5 Gold Scalper to explore with real Firestore sync.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { viewModel.seedStarterWorkspace() },
                        modifier = Modifier.fillMaxWidth().testTag("seed_workspace_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricTeal, contentColor = CockpitDeepWell)
                    ) {
                        Text("Load Starter Kenya Portfolio", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Executive Morning Briefing
        item {
            CockpitCard(borderColor = ElectricTeal.copy(alpha = 0.35f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Bolt, contentDescription = null, tint = ElectricTeal, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Executive Morning Briefing", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    }
                    IconButton(
                        onClick = {
                            if (ttsReady) {
                                val speech = "MY app Briefing. Daily safe to spend is ${metrics.dailySafeToSpend.toInt()} Kenyan Shillings. " +
                                    "You have ${metrics.openPositionsCount} open positions with floating PnL of ${metrics.floatingPnlUsd.toInt()} US dollars. " +
                                    (if (serverAudit.totalGraded > 0) "Scorecard win rate is ${serverAudit.winRatePct} percent. " else "") +
                                    (nextRedNews?.let { "Next red folder news: ${it.currency} ${it.title} in ${it.minutesUntil} minutes." } ?: "")
                                tts.speak(speech, TextToSpeech.QUEUE_FLUSH, null, "briefing")
                            }
                        },
                        modifier = Modifier.testTag("voice_briefing_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.RecordVoiceOver,
                            contentDescription = "Speak morning briefing",
                            tint = ElectricTeal
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NestedWell(modifier = Modifier.weight(1f)) {
                        Text("Safe-to-Spend Today", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        TabularText(
                            text = formatCurrency(convertFromKes(metrics.dailySafeToSpend, activeCurrency, fxRates), activeCurrency),
                            color = ElectricTeal,
                            fontSize = 17.sp
                        )
                    }
                    NestedWell(modifier = Modifier.weight(1f)) {
                        Text("Open Positions (${metrics.openPositionsCount})", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        TabularText(
                            text = "${if (metrics.floatingPnlUsd >= 0) "+" else ""}${formatCurrency(metrics.floatingPnlUsd, "USD", 2)}",
                            color = if (metrics.floatingPnlUsd >= 0) BullishGreen else BearishRed,
                            fontSize = 17.sp
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NestedWell(modifier = Modifier.weight(1f)) {
                        Text(
                            if (serverAudit.isRemoteBackend) "24/7 Server Win Rate" else "Tracked Win Rate",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                        TabularText(
                            if (serverAudit.totalGraded > 0) "${serverAudit.winRatePct}% (${serverAudit.totalR}R)"
                            else "0 graded yet",
                            color = if (serverAudit.totalGraded > 0) BullishGreen else TextSecondary,
                            fontSize = 14.sp
                        )
                    }
                    NestedWell(modifier = Modifier.weight(1f)) {
                        Text("Prop DD Buffer", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        val limit = profile?.propDrawdownLimitPct ?: 5.0
                        val buffer = (limit - metrics.dailyDrawdownUsedPct).coerceAtLeast(0.0)
                        TabularText("${"%.2f".format(buffer)}% left", color = CautionGold, fontSize = 14.sp)
                    }
                }
                if (nextRedNews != null) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(BearishRed.copy(alpha = 0.12f))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Red News: ${nextRedNews.currency} ${nextRedNews.title}",
                            color = BearishRed,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        TabularText("T-${nextRedNews.minutesUntil}m", color = BearishRed, fontSize = 12.sp)
                    }
                }
            }
        }

        // Finance KPI Grid (shown when Workspace is ALL or FINANCE)
        if (workspaceMode != WorkspaceMode.TRADING) {
            item {
                SectionTitle(
                    title = "Kenya Wealth & Cashflow",
                    subtitle = "Health Score ${metrics.healthScore}/100 · Currency: $activeCurrency",
                    trailing = {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("KES", "USD").forEach { code ->
                                StatusPill(
                                    label = code,
                                    color = if (activeCurrency == code) ElectricTeal else TextSecondary,
                                    modifier = Modifier.clickable { viewModel.setDisplayCurrency(code) }
                                )
                            }
                        }
                    }
                )
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        KpiTile(
                            label = "Net Worth",
                            value = formatCurrency(convertFromKes(metrics.netWorth, activeCurrency, fxRates), activeCurrency),
                            accent = ElectricTeal,
                            modifier = Modifier.weight(1f)
                        )
                        KpiTile(
                            label = "Emergency Runway",
                            value = "${"%.1f".format(metrics.emergencyRunwayMonths)} mo",
                            accent = if (metrics.emergencyRunwayMonths >= 3.0) BullishGreen else CautionGold,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        KpiTile(
                            label = "Monthly Income",
                            value = formatCurrency(convertFromKes(metrics.monthlyIncome, activeCurrency, fxRates), activeCurrency),
                            accent = BullishGreen,
                            modifier = Modifier.weight(1f)
                        )
                        KpiTile(
                            label = "Monthly Expenses",
                            value = formatCurrency(convertFromKes(metrics.monthlyExpenses, activeCurrency, fxRates), activeCurrency),
                            accent = BearishRed,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        KpiTile(
                            label = "Investments & Chama",
                            value = formatCurrency(convertFromKes(metrics.totalInvestments, activeCurrency, fxRates), activeCurrency),
                            accent = InfoCyan,
                            modifier = Modifier.weight(1f)
                        )
                        KpiTile(
                            label = "Savings Rate",
                            value = "${"%.1f".format(metrics.savingsRatePct)}%",
                            accent = if (metrics.savingsRatePct >= 20.0) BullishGreen else CautionGold,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Quick Actions: M-Pesa Parser + Live FX Converter
            item {
                CockpitCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.CurrencyExchange, contentDescription = null, tint = InfoCyan)
                            Spacer(Modifier.width(8.dp))
                            Text("Live KES FX Converter", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        }
                        OutlinedButton(
                            onClick = onNavigateToFinanceMpesa,
                            modifier = Modifier.testTag("quick_mpesa_parser_button")
                        ) {
                            Icon(Icons.Filled.Sms, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("M-Pesa SMS")
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = fxInputAmount,
                            onValueChange = { fxInputAmount = it },
                            label = { Text("Amount (KES)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f).testTag("fx_kes_input")
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.End
                        ) {
                            val kesAmt = fxInputAmount.toDoubleOrNull() ?: 0.0
                            val converted = convertFromKes(kesAmt, fxTargetCode, fxRates)
                            Text("Converted ($fxTargetCode)", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                            TabularText(
                                text = formatCurrency(converted, fxTargetCode, 2),
                                color = ElectricTeal,
                                fontSize = 18.sp
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SupportedCurrency.entries.filter { it.name != "KES" }.forEach { cur ->
                            FilterChip(
                                selected = fxTargetCode == cur.name,
                                onClick = { fxTargetCode = cur.name },
                                label = { Text(cur.name) }
                            )
                        }
                    }
                }
            }
        }

        // Wealth Profit Bridge Banner
        item {
            val bridgeEnabled = profile?.bridgeEnabled ?: true
            val bridgePct = profile?.bridgePct ?: 25.0
            CockpitCard(borderColor = BullishGreen.copy(alpha = 0.4f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.AccountBalance, contentDescription = null, tint = BullishGreen)
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Wealth Profit Bridge", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(
                            if (bridgeEnabled) "Auto-routing ${bridgePct.toInt()}% of closed trading profits to Emergency Fund & Goals"
                            else "Paused — enable in Copilot & Settings to auto-route profits",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                    StatusPill(
                        label = if (bridgeEnabled) "${bridgePct.toInt()}% ON" else "OFF",
                        color = if (bridgeEnabled) BullishGreen else TextSecondary
                    )
                }
            }
        }

        // Today's Top Verified Setups (shown when Workspace is ALL or TRADING)
        if (workspaceMode != WorkspaceMode.FINANCE) {
            item {
                SectionTitle(
                    title = "Today's Top Verified Setups",
                    subtitle = "1-tap chart inspection or Scorecard logging"
                )
            }
            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(topSetups, key = { it.pair }) { setup ->
                        TopSetupCard(
                            setup = setup,
                            decimals = marketSnapshot?.quotes?.get(setup.pair)?.decimals ?: 4,
                            onOpenChart = { onOpenSignalsChart(setup.pair) },
                            onLogScorecard = { viewModel.logSignalToScorecard(setup) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KpiTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    NestedWell(modifier = modifier) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        Spacer(Modifier.height(4.dp))
        TabularText(text = value, color = accent, fontSize = 17.sp)
    }
}

@Composable
private fun TopSetupCard(
    setup: SignalSetup,
    decimals: Int,
    onOpenChart: () -> Unit,
    onLogScorecard: () -> Unit
) {
    CockpitCard(
        modifier = Modifier.width(275.dp),
        borderColor = CockpitBorder
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(setup.pair, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Text("${setup.timeframe} · ${setup.archetype}", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            }
            GradeBadge(setup.grade)
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DirectionPill(setup.direction)
            FeedSourcePill(setup.feedSource)
        }
        Spacer(Modifier.height(10.dp))
        NestedWell {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Entry", color = TextSecondary, fontSize = 12.sp)
                TabularText("%.${decimals}f".format(setup.entryPrice), fontSize = 12.sp, color = InfoCyan)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Stop Loss", color = TextSecondary, fontSize = 12.sp)
                TabularText("%.${decimals}f".format(setup.stopLoss), fontSize = 12.sp, color = BearishRed)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("TP1 · Win Est.", color = TextSecondary, fontSize = 12.sp)
                TabularText("%.${decimals}f (${setup.winRateEstimate}%)".format(setup.tp1), fontSize = 12.sp, color = BullishGreen)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onOpenChart,
                modifier = Modifier.weight(1f).testTag("open_chart_${setup.pair}")
            ) {
                Icon(Icons.AutoMirrored.Filled.TrendingUp, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Chart", fontSize = 12.sp)
            }
            Button(
                onClick = onLogScorecard,
                modifier = Modifier.weight(1f).testTag("log_signal_${setup.pair}"),
                colors = ButtonDefaults.buttonColors(containerColor = ElectricTeal, contentColor = CockpitDeepWell)
            ) {
                Text("Track", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
