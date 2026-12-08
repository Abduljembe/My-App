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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.BudgetBucket
import com.example.data.model.FinanceTransaction
import com.example.data.model.MpesaAiAuditResult
import com.example.data.model.TxType
import com.example.data.model.WalletOrBill
import com.example.data.model.WealthItem
import com.example.domain.kenya.KenyaFinanceEngine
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
import com.example.viewmodel.AiCopilotViewModel
import com.example.viewmodel.AiTaskState
import com.example.viewmodel.CockpitViewModel
import com.example.viewmodel.DataUiState

@Composable
fun FinanceHubScreen(
    viewModel: CockpitViewModel,
    aiViewModel: AiCopilotViewModel,
    initialSubTab: Int = 0
) {
    var subTab by remember { mutableIntStateOf(initialSubTab) }
    val sharedMpesa by viewModel.sharedMpesaText.collectAsStateWithLifecycle()

    LaunchedEffect(initialSubTab) {
        subTab = initialSubTab
    }
    LaunchedEffect(sharedMpesa) {
        if (sharedMpesa.isNotBlank()) subTab = 0
    }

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
            listOf("Ledger & M-Pesa", "Wallets & Bills", "Goals & Chamas", "Kenya Calc").forEachIndexed { idx, label ->
                FilterChip(
                    selected = subTab == idx,
                    onClick = { subTab = idx },
                    label = { Text(label) },
                    modifier = Modifier.testTag("finance_subtab_$idx"),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ElectricTeal.copy(alpha = 0.2f),
                        selectedLabelColor = ElectricTeal
                    )
                )
            }
        }

        when (subTab) {
            0 -> LedgerAndMpesaTab(viewModel, aiViewModel)
            1 -> WalletsAndBillsTab(viewModel)
            2 -> GoalsInvestmentsChamasTab(viewModel)
            else -> KenyaCalculatorsTab(viewModel)
        }
    }
}

@Composable
private fun LedgerAndMpesaTab(
    viewModel: CockpitViewModel,
    aiViewModel: AiCopilotViewModel
) {
    val txState by viewModel.transactionsState.collectAsStateWithLifecycle()
    val metrics by viewModel.dashboardMetrics.collectAsStateWithLifecycle()
    val auditState by aiViewModel.mpesaAuditState.collectAsStateWithLifecycle()
    val sharedMpesa by viewModel.sharedMpesaText.collectAsStateWithLifecycle()

    var smsInput by remember(sharedMpesa) { mutableStateOf(sharedMpesa) }
    var showAddDialog by remember { mutableStateOf(false) }

    val parsedPreview = remember(smsInput) {
        if (smsInput.isBlank()) null else KenyaFinanceEngine.parseMpesaSms(smsInput)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            CockpitCard {
                SectionTitle(
                    title = "M-Pesa SMS Parser",
                    subtitle = "Paste or Share Safaricom confirmation SMS",
                    trailing = {
                        TextButton(onClick = {
                            smsInput = "UKL891XZ2P Confirmed. Ksh3,500.00 paid to KPLC PREPAID on 7/12/26 at 4:15 PM. New M-PESA balance is Ksh44,977.00. Transaction cost, Ksh23.00."
                        }) {
                            Text("Sample", color = InfoCyan)
                        }
                    }
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = smsInput,
                    onValueChange = { smsInput = it },
                    placeholder = { Text("Paste Safaricom M-Pesa receipt…") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth().testTag("mpesa_sms_input")
                )
                if (parsedPreview != null) {
                    Spacer(Modifier.height(8.dp))
                    NestedWell {
                        Text(
                            "Ref ${parsedPreview.refCode} · ${parsedPreview.counterparty}",
                            fontWeight = FontWeight.Bold,
                            color = ElectricTeal
                        )
                        TabularText(
                            text = "${parsedPreview.txType.name} KES ${parsedPreview.amountKes.toInt()} (Fee KES ${parsedPreview.feeKes.toInt()}) · ${parsedPreview.category}",
                            fontSize = 13.sp,
                            color = TextPrimary
                        )
                        Spacer(Modifier.height(6.dp))
                        Button(
                            onClick = {
                                viewModel.addTransaction(
                                    FinanceTransaction(
                                        txType = parsedPreview.txType.name,
                                        title = parsedPreview.counterparty,
                                        amount = parsedPreview.amountKes,
                                        fee = parsedPreview.feeKes,
                                        currency = "KES",
                                        category = parsedPreview.category,
                                        paymentMethod = "M-Pesa",
                                        period = "2026-12",
                                        recurring = false,
                                        bucket = parsedPreview.bucket.name,
                                        mpesaRef = parsedPreview.refCode,
                                        counterparty = parsedPreview.counterparty
                                    )
                                )
                                smsInput = ""
                                viewModel.setSharedMpesaText("")
                            },
                            modifier = Modifier.fillMaxWidth().testTag("save_parsed_mpesa_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricTeal, contentColor = CockpitDeepWell)
                        ) {
                            Text("Log M-Pesa Receipt", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Gemini AI M-Pesa Ledger Audit
        item {
            val txs = (txState as? DataUiState.Success)?.data.orEmpty()
            CockpitCard(borderColor = InfoCyan.copy(alpha = 0.4f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = InfoCyan)
                        Spacer(Modifier.width(6.dp))
                        Text("AI M-Pesa Budget Audit", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    }
                    Button(
                        onClick = {
                            val summary = KenyaFinanceEngine.summarizeTransactionsForAi(
                                txs,
                                metrics.totalWallets,
                                metrics.emergencySaved
                            )
                            aiViewModel.runMpesaAiAudit(summary)
                        },
                        enabled = auditState !is AiTaskState.Loading,
                        modifier = Modifier.testTag("run_mpesa_audit_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = InfoCyan, contentColor = CockpitDeepWell)
                    ) {
                        if (auditState is AiTaskState.Loading) {
                            CircularProgressIndicator(Modifier.size(16.dp), color = CockpitDeepWell, strokeWidth = 2.dp)
                        } else {
                            Text("Audit", fontWeight = FontWeight.Bold)
                        }
                    }
                }
                when (val a = auditState) {
                    is AiTaskState.Error -> {
                        Spacer(Modifier.height(8.dp))
                        Text(a.message, color = BearishRed, style = MaterialTheme.typography.bodyMedium)
                    }
                    is AiTaskState.Success<MpesaAiAuditResult> -> {
                        val res = a.data
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StatusPill("Needs ${res.needsPct}%", InfoCyan, Modifier.weight(1f))
                            StatusPill("Wants ${res.wantsPct}%", CautionGold, Modifier.weight(1f))
                            StatusPill("Save ${res.savingsPct}%", BullishGreen, Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(res.healthVerdict, color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
                        res.topRecommendations.forEach { rec ->
                            Text("• $rec", color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    else -> {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Analyzes your M-Pesa fees, Needs/Wants/Savings split, and Kenyan MMF sweep opportunities.",
                            color = TextSecondary,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }

        item {
            SectionTitle(
                title = "Income & Expense Ledger",
                trailing = {
                    Button(
                        onClick = { showAddDialog = true },
                        modifier = Modifier.testTag("add_transaction_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricTeal, contentColor = CockpitDeepWell)
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Entry", fontWeight = FontWeight.Bold)
                    }
                }
            )
        }

        when (val s = txState) {
            is DataUiState.Loading -> item { Text("Loading ledger…", color = TextSecondary) }
            is DataUiState.Error -> item { Text(s.message, color = BearishRed) }
            is DataUiState.Success -> {
                if (s.data.isEmpty()) {
                    item {
                        CockpitCard {
                            Text("No transactions logged yet", color = TextPrimary, fontWeight = FontWeight.SemiBold)
                            Text("Paste an M-Pesa SMS above or tap + Entry to record income/expenses.", color = TextSecondary)
                        }
                    }
                } else {
                    itemsIndexed(s.data, key = { idx, tx -> "tx_${tx.id}_$idx" }) { _, tx ->
                        CockpitCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(tx.title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                    Text(
                                        "${tx.category} · ${tx.paymentMethod}${tx.mpesaRef?.let { " · $it" } ?: ""}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextSecondary
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    val amtColor = when (tx.txType) {
                                        "INCOME" -> BullishGreen
                                        "TRANSFER" -> InfoCyan
                                        else -> BearishRed
                                    }
                                    TabularText(
                                        text = "${if (tx.txType == "INCOME") "+" else "-"}${formatCurrency(tx.amount, tx.currency)}",
                                        color = amtColor
                                    )
                                    if (tx.fee > 0) {
                                        TabularText("Fee ${formatCurrency(tx.fee, tx.currency)}", fontSize = 11.sp, color = TextSecondary)
                                    }
                                }
                                IconButton(onClick = { viewModel.deleteTransaction(tx.id) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Delete transaction", tint = TextSecondary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddTransactionDialog(
            onDismiss = { showAddDialog = false },
            onSave = { tx ->
                viewModel.addTransaction(tx)
                showAddDialog = false
            }
        )
    }
}

@Composable
private fun WalletsAndBillsTab(viewModel: CockpitViewModel) {
    val walletsState by viewModel.walletsState.collectAsStateWithLifecycle()
    var showAddWallet by remember { mutableStateOf(false) }
    var showTransfer by remember { mutableStateOf(false) }

    val items = (walletsState as? DataUiState.Success)?.data.orEmpty()
    val wallets = items.filter { it.itemKind == "WALLET" }
    val bills = items.filter { it.itemKind == "BILL" }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionTitle(
                title = "Wallets & Accounts",
                subtitle = "M-Pesa, Bank, SACCO FOSA, Cash & Crypto",
                trailing = {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (wallets.size >= 2) {
                            OutlinedButton(onClick = { showTransfer = true }) {
                                Icon(Icons.Filled.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Transfer")
                            }
                        }
                        Button(
                            onClick = { showAddWallet = true },
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricTeal, contentColor = CockpitDeepWell)
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            )
        }

        itemsIndexed(wallets, key = { idx, w -> "wal_${w.id}_$idx" }) { _, wallet ->
            CockpitCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(wallet.title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text("${wallet.institution} · ${wallet.accountType}", color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                    }
                    TabularText(formatCurrency(wallet.balance, wallet.currency), color = ElectricTeal, fontSize = 16.sp)
                    IconButton(onClick = { viewModel.deleteWalletOrBill(wallet.id) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete wallet", tint = TextSecondary)
                    }
                }
            }
        }

        item {
            SectionTitle(title = "Recurring Bills", subtitle = "KPLC, Water, Fiber, Rent & Subscriptions")
        }

        itemsIndexed(bills, key = { idx, b -> "bill_${b.id}_$idx" }) { _, bill ->
            CockpitCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(bill.title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(
                            "Due Day ${bill.dueDay}${bill.paybillNumber?.let { " · Paybill $it" } ?: ""}",
                            color = TextSecondary,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    TabularText(formatCurrency(bill.balance, bill.currency), color = if (bill.paid) BullishGreen else CautionGold)
                    IconButton(onClick = { viewModel.toggleBillPaid(bill) }) {
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = "Toggle bill paid",
                            tint = if (bill.paid) BullishGreen else TextSecondary
                        )
                    }
                }
            }
        }
    }

    if (showAddWallet) {
        AddWalletOrBillDialog(
            onDismiss = { showAddWallet = false },
            onSave = { item ->
                viewModel.addWalletOrBill(item)
                showAddWallet = false
            }
        )
    }

    if (showTransfer && wallets.size >= 2) {
        WalletTransferDialog(
            wallets = wallets,
            onDismiss = { showTransfer = false },
            onTransfer = { from, to, amt, fee ->
                viewModel.transferBetweenWallets(from, to, amt, fee)
                showTransfer = false
            }
        )
    }
}

@Composable
private fun GoalsInvestmentsChamasTab(viewModel: CockpitViewModel) {
    val wealthState by viewModel.wealthState.collectAsStateWithLifecycle()
    val metrics by viewModel.dashboardMetrics.collectAsStateWithLifecycle()
    var showAddWealth by remember { mutableStateOf(false) }

    val items = (wealthState as? DataUiState.Success)?.data.orEmpty()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            CockpitCard(borderColor = BullishGreen.copy(alpha = 0.4f)) {
                Text("Emergency Runway (3–6 Month Target)", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TabularText(formatCurrency(metrics.emergencySaved, "KES"), color = BullishGreen, fontSize = 18.sp)
                    TabularText("${formatFixed(metrics.emergencyRunwayMonths, 1)} months", color = ElectricTeal, fontSize = 16.sp)
                }
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { (metrics.emergencyRunwayMonths / 6.0).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(8.dp),
                    color = BullishGreen
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { viewModel.updateEmergencyFund(metrics.emergencySaved + 10_000.0) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("+ KES 10,000 Top-up Emergency Reserve")
                }
            }
        }

        item {
            SectionTitle(
                title = "Budgets, Goals, MMF, Debts & Chamas",
                trailing = {
                    Button(
                        onClick = { showAddWealth = true },
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricTeal, contentColor = CockpitDeepWell)
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add", fontWeight = FontWeight.Bold)
                    }
                }
            )
        }

        itemsIndexed(items, key = { idx, item -> "wealth_${item.id}_$idx" }) { _, item ->
            val progress = if (item.targetAmount > 0) {
                (item.currentAmount / item.targetAmount).toFloat().coerceIn(0f, 1f)
            } else 0.5f
            val accent = when (item.itemKind) {
                "DEBT" -> BearishRed
                "INVESTMENT" -> InfoCyan
                "CHAMA" -> CautionGold
                "BUDGET" -> ElectricTeal
                else -> BullishGreen
            }
            CockpitCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        StatusPill(item.itemKind, accent)
                        Spacer(Modifier.height(4.dp))
                        Text(item.title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(
                            "${item.category}${if (item.ratePercent > 0) " · ${item.ratePercent}% APY" else ""} · ${item.scheduleNote}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                    IconButton(onClick = { viewModel.deleteWealthItem(item.id) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete item", tint = TextSecondary)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TabularText(formatCurrency(item.currentAmount, "KES"), color = accent)
                    TabularText("Target ${formatCurrency(item.targetAmount, "KES")}", color = TextSecondary, fontSize = 13.sp)
                }
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(7.dp),
                    color = accent
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { viewModel.incrementWealthItem(item, 5_000.0) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("+ KES 5,000 Progress")
                }
            }
        }
    }

    if (showAddWealth) {
        AddWealthItemDialog(
            onDismiss = { showAddWealth = false },
            onSave = { item ->
                viewModel.addWealthItem(item)
                showAddWealth = false
            }
        )
    }
}

@Composable
private fun KenyaCalculatorsTab(viewModel: CockpitViewModel) {
    var grossSalaryText by remember { mutableStateOf("180000") }
    var mmfPrincipalText by remember { mutableStateOf("500000") }
    var mmfMonthlyText by remember { mutableStateOf("25000") }
    var mmfRateText by remember { mutableStateOf("16.0") }
    var mmfYearsText by remember { mutableStateOf("5") }
    var fireExpensesText by remember { mutableStateOf("85000") }

    val paye = remember(grossSalaryText) {
        KenyaFinanceEngine.calculateKenyaPaye(grossSalaryText.toDoubleOrNull() ?: 0.0)
    }
    val (mmfFuture, mmfGain) = remember(mmfPrincipalText, mmfMonthlyText, mmfRateText, mmfYearsText) {
        KenyaFinanceEngine.calculateCompoundYield(
            principalKes = mmfPrincipalText.toDoubleOrNull() ?: 0.0,
            monthlyContributionKes = mmfMonthlyText.toDoubleOrNull() ?: 0.0,
            annualRatePercent = mmfRateText.toDoubleOrNull() ?: 0.0,
            years = mmfYearsText.toIntOrNull() ?: 5
        )
    }
    val fireTarget = remember(fireExpensesText) {
        KenyaFinanceEngine.calculateFireTarget(fireExpensesText.toDoubleOrNull() ?: 0.0)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            CockpitCard {
                SectionTitle("KRA PAYE & Statutory Calculator", subtitle = "NSSF Tier I/II · SHIF 2.75% · Housing Levy 1.5%")
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = grossSalaryText,
                    onValueChange = { grossSalaryText = it },
                    label = { Text("Monthly Gross Salary (KES)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("kra_gross_input")
                )
                Spacer(Modifier.height(10.dp))
                NestedWell {
                    CalcRow("Net Take-Home Pay", formatCurrency(paye.netSalaryKes, "KES"), BullishGreen)
                    CalcRow("KRA PAYE (after KES 2,400 relief)", formatCurrency(paye.payeKes, "KES"), BearishRed)
                    CalcRow("NSSF (Tier I + II)", formatCurrency(paye.nssfKes, "KES"), InfoCyan)
                    CalcRow("SHIF (2.75%)", formatCurrency(paye.shifKes, "KES"), CautionGold)
                    CalcRow("Housing Levy (1.5%)", formatCurrency(paye.housingLevyKes, "KES"), TextSecondary)
                    CalcRow("Effective Deduction Rate", "${formatFixed(paye.effectiveTaxPct, 1)}%", ElectricTeal)
                }
            }
        }

        item {
            CockpitCard {
                SectionTitle("SACCO & MMF Yield + FIRE Target", subtitle = "Net of 15% Kenya withholding tax")
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = mmfPrincipalText,
                        onValueChange = { mmfPrincipalText = it },
                        label = { Text("Principal (KES)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = mmfMonthlyText,
                        onValueChange = { mmfMonthlyText = it },
                        label = { Text("Monthly (KES)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = mmfRateText,
                        onValueChange = { mmfRateText = it },
                        label = { Text("Gross APY %") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = mmfYearsText,
                        onValueChange = { mmfYearsText = it },
                        label = { Text("Years") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(10.dp))
                NestedWell {
                    CalcRow("Projected Balance", formatCurrency(mmfFuture, "KES"), ElectricTeal)
                    CalcRow("Net Interest Earned", formatCurrency(mmfGain, "KES"), BullishGreen)
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = fireExpensesText,
                    onValueChange = { fireExpensesText = it },
                    label = { Text("Monthly Lifestyle Expenses for FIRE (KES)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                NestedWell {
                    CalcRow("Kenya FIRE Nest Egg (4% SWR)", formatCurrency(fireTarget, "KES"), CautionGold)
                }
            }
        }
    }
}

@Composable
private fun CalcRow(label: String, value: String, valueColor: androidx.compose.ui.graphics.Color) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        TabularText(value, color = valueColor, fontSize = 14.sp)
    }
}

@Composable
private fun AddTransactionDialog(
    onDismiss: () -> Unit,
    onSave: (FinanceTransaction) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Groceries") }
    var method by remember { mutableStateOf("M-Pesa") }
    var txType by remember { mutableStateOf(TxType.EXPENSE) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log Transaction") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(TxType.EXPENSE, TxType.INCOME).forEach { t ->
                        FilterChip(
                            selected = txType == t,
                            onClick = { txType = t },
                            label = { Text(t.name) }
                        )
                    }
                }
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Description") }, singleLine = true)
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    label = { Text("Amount (KES)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
                OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Category") }, singleLine = true)
                OutlinedTextField(value = method, onValueChange = { method = it }, label = { Text("Payment Method (M-Pesa/Bank/SACCO)") }, singleLine = true)
            }
        },
        confirmButton = {
            Button(onClick = {
                val amt = amount.toDoubleOrNull() ?: 0.0
                if (title.isNotBlank() && amt > 0.0) {
                    onSave(
                        FinanceTransaction(
                            txType = txType.name,
                            title = title,
                            amount = amt,
                            category = category,
                            paymentMethod = method,
                            bucket = if (txType == TxType.INCOME) BudgetBucket.SAVINGS.name else BudgetBucket.NEEDS.name
                        )
                    )
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun AddWalletOrBillDialog(
    onDismiss: () -> Unit,
    onSave: (WalletOrBill) -> Unit
) {
    var isBill by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var institution by remember { mutableStateOf("") }
    var balance by remember { mutableStateOf("") }
    var dueDay by remember { mutableStateOf("10") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isBill) "Add Recurring Bill" else "Add Wallet") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !isBill, onClick = { isBill = false }, label = { Text("Wallet") })
                    FilterChip(selected = isBill, onClick = { isBill = true }, label = { Text("Recurring Bill") })
                }
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(value = institution, onValueChange = { institution = it }, label = { Text("Institution (Safaricom/KCB/KPLC)") }, singleLine = true)
                OutlinedTextField(
                    value = balance,
                    onValueChange = { balance = it },
                    label = { Text(if (isBill) "Bill Amount (KES)" else "Current Balance (KES)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
                if (isBill) {
                    OutlinedTextField(
                        value = dueDay,
                        onValueChange = { dueDay = it },
                        label = { Text("Due Day (1-31)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val bal = balance.toDoubleOrNull() ?: 0.0
                if (title.isNotBlank()) {
                    onSave(
                        WalletOrBill(
                            itemKind = if (isBill) "BILL" else "WALLET",
                            title = title,
                            institution = institution.ifBlank { "Kenya" },
                            accountType = if (isBill) "Utilities" else "M-Pesa",
                            balance = bal,
                            dueDay = if (isBill) (dueDay.toLongOrNull() ?: 10L).coerceIn(1L, 31L) else 0L
                        )
                    )
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun WalletTransferDialog(
    wallets: List<WalletOrBill>,
    onDismiss: () -> Unit,
    onTransfer: (WalletOrBill, WalletOrBill, Double, Double) -> Unit
) {
    if (wallets.size < 2) {
        onDismiss()
        return
    }
    var fromIdx by remember { mutableIntStateOf(0) }
    var toIdx by remember { mutableIntStateOf(1.coerceAtMost(wallets.lastIndex)) }
    var amountText by remember { mutableStateOf("") }
    var feeText by remember { mutableStateOf("0") }

    val safeFromIdx = fromIdx.coerceIn(0, wallets.lastIndex)
    val safeToIdx = toIdx.coerceIn(0, wallets.lastIndex)
    val fromWallet = wallets.getOrNull(safeFromIdx) ?: return
    val toWallet = wallets.getOrNull(safeToIdx) ?: return

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Inter-Wallet Transfer") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("From: ${fromWallet.title}", color = ElectricTeal)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    wallets.forEachIndexed { i, w ->
                        FilterChip(selected = safeFromIdx == i, onClick = { fromIdx = i }, label = { Text(w.title, fontSize = 11.sp) })
                    }
                }
                Text("To: ${toWallet.title}", color = InfoCyan)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    wallets.forEachIndexed { i, w ->
                        FilterChip(selected = safeToIdx == i, onClick = { toIdx = i }, label = { Text(w.title, fontSize = 11.sp) })
                    }
                }
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("Amount") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
                OutlinedTextField(
                    value = feeText,
                    onValueChange = { feeText = it },
                    label = { Text("Transfer Fee") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val amt = amountText.toDoubleOrNull() ?: 0.0
                val fee = feeText.toDoubleOrNull() ?: 0.0
                if (amt > 0 && safeFromIdx != safeToIdx) {
                    onTransfer(fromWallet, toWallet, amt, fee)
                }
            }) { Text("Transfer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun AddWealthItemDialog(
    onDismiss: () -> Unit,
    onSave: (WealthItem) -> Unit
) {
    var kind by remember { mutableStateOf("GOAL") }
    var title by remember { mutableStateOf("") }
    var current by remember { mutableStateOf("0") }
    var target by remember { mutableStateOf("100000") }
    var rate by remember { mutableStateOf("14.0") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Wealth Bucket") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("GOAL", "BUDGET", "INVESTMENT", "DEBT", "CHAMA").forEach { k ->
                        FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(k, fontSize = 11.sp) })
                    }
                }
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title (e.g. Etica MMF / Land Goal)") }, singleLine = true)
                OutlinedTextField(
                    value = current,
                    onValueChange = { current = it },
                    label = { Text("Current Amount (KES)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
                OutlinedTextField(
                    value = target,
                    onValueChange = { target = it },
                    label = { Text("Target / Limit (KES)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
                OutlinedTextField(
                    value = rate,
                    onValueChange = { rate = it },
                    label = { Text("Yield / Interest %") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                if (title.isNotBlank()) {
                    onSave(
                        WealthItem(
                            itemKind = kind,
                            title = title,
                            category = kind,
                            currentAmount = current.toDoubleOrNull() ?: 0.0,
                            targetAmount = target.toDoubleOrNull() ?: 0.0,
                            ratePercent = rate.toDoubleOrNull() ?: 0.0,
                            scheduleNote = "Active"
                        )
                    )
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
