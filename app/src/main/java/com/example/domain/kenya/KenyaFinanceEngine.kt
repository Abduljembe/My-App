package com.example.domain.kenya

import com.example.data.model.BudgetBucket
import com.example.data.model.FinanceTransaction
import com.example.data.model.KenyaPayeBreakdown
import com.example.data.model.MpesaParsedReceipt
import com.example.data.model.TxType
import kotlin.math.pow

object KenyaFinanceEngine {

    private val REF_REGEX = Regex("^([A-Z0-9]{8,12})\\s+Confirmed", RegexOption.IGNORE_CASE)
    private val AMOUNT_REGEX = Regex("Ksh\\s*([\\d,]+(?:\\.\\d{1,2})?)", RegexOption.IGNORE_CASE)
    private val FEE_REGEX = Regex("Transaction cost,?\\s*Ksh\\s*([\\d,]+(?:\\.\\d{1,2})?)", RegexOption.IGNORE_CASE)
    private val BALANCE_REGEX = Regex("New M-PESA balance is\\s*Ksh\\s*([\\d,]+(?:\\.\\d{1,2})?)", RegexOption.IGNORE_CASE)
    private val PAID_TO_REGEX = Regex("(?:paid to|sent to)\\s+(.+?)(?:\\s+on\\s+|\\s+for account|\\.)", RegexOption.IGNORE_CASE)
    private val RECEIVED_FROM_REGEX = Regex("received\\s+Ksh[\\d,.]+\\s+from\\s+(.+?)(?:\\s+on\\s+|\\.)", RegexOption.IGNORE_CASE)
    private val WITHDRAW_REGEX = Regex("Withdraw\\s+Ksh[\\d,.]+\\s+from\\s+(.+?)(?:\\s+on\\s+|\\s+New M-PESA)", RegexOption.IGNORE_CASE)

    fun parseMpesaSms(rawSms: String): MpesaParsedReceipt? {
        val text = rawSms.trim()
        if (text.length < 15) return null

        val refMatch = REF_REGEX.find(text)
        val refCode = refMatch?.groupValues?.getOrNull(1)?.uppercase() ?: "MPESA${(text.hashCode() and 0xFFFF)}"

        val allAmounts = AMOUNT_REGEX.findAll(text).mapNotNull {
            it.groupValues[1].replace(",", "").toDoubleOrNull()
        }.toList()
        val mainAmount = allAmounts.firstOrNull() ?: return null

        val fee = FEE_REGEX.find(text)?.groupValues?.getOrNull(1)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
        val balance = BALANCE_REGEX.find(text)?.groupValues?.getOrNull(1)?.replace(",", "")?.toDoubleOrNull()

        val lower = text.lowercase()
        val txType = when {
            "you have received" in lower || "received ksh" in lower -> TxType.INCOME
            else -> TxType.EXPENSE
        }

        val counterparty = when {
            txType == TxType.INCOME -> RECEIVED_FROM_REGEX.find(text)?.groupValues?.getOrNull(1)?.trim() ?: "M-Pesa Sender"
            "withdraw" in lower -> WITHDRAW_REGEX.find(text)?.groupValues?.getOrNull(1)?.trim() ?: "M-Pesa Agent"
            else -> PAID_TO_REGEX.find(text)?.groupValues?.getOrNull(1)?.trim() ?: "M-Pesa Merchant"
        }.take(90)

        val (category, bucket) = classifyCounterparty(counterparty, lower, txType)

        return MpesaParsedReceipt(
            refCode = refCode,
            txType = txType,
            amountKes = mainAmount,
            feeKes = fee,
            counterparty = counterparty,
            newBalanceKes = balance,
            category = category,
            bucket = bucket,
            rawSms = text
        )
    }

    private fun classifyCounterparty(
        counterparty: String,
        lowerSms: String,
        txType: TxType
    ): Pair<String, BudgetBucket> {
        if (txType == TxType.INCOME) {
            return "M-Pesa Income" to BudgetBucket.SAVINGS
        }
        val cp = counterparty.lowercase()
        return when {
            "kplc" in cp || "kenya power" in cp || "water" in cp || "nairobi water" in cp || "rent" in cp ->
                "Utilities & Housing" to BudgetBucket.NEEDS
            "naivas" in cp || "carrefour" in cp || "quickmart" in cp || "cleanshelf" in cp || "supermarket" in cp ->
                "Groceries" to BudgetBucket.NEEDS
            "safaricom" in cp || "airtime" in lowerSms || "bundles" in lowerSms || "zuku" in cp || "faiba" in cp ->
                "Airtime & Internet" to BudgetBucket.NEEDS
            "shell" in cp || "total" in cp || "rubis" in cp || "uber" in cp || "bolt" in cp || "matatu" in cp ->
                "Transport & Fuel" to BudgetBucket.NEEDS
            "sacco" in cp || "mmf" in cp || "etica" in cp || "cic" in cp || "britam" in cp || "sanlam" in cp || "chama" in cp ->
                "Savings & Investments" to BudgetBucket.SAVINGS
            "withdraw" in lowerSms ->
                "Cash Withdrawal" to BudgetBucket.WANTS
            "java" in cp || "kfc" in cp || "artcaffe" in cp || "netflix" in cp || "dstv" in cp ->
                "Dining & Lifestyle" to BudgetBucket.WANTS
            else -> "General M-Pesa" to BudgetBucket.WANTS
        }
    }

    /**
     * Kenya KRA PAYE 2025/2026 statutory calculation:
     * - NSSF Tier I & II (6% up to Tier II cap of KES 72,000 -> max KES 4,320/month)
     * - SHIF (2.75% of gross salary, min KES 300)
     * - Affordable Housing Levy (1.5% of gross salary)
     * - Progressive PAYE bands after NSSF, SHIF, and Housing Levy allowable deductions
     * - Personal Relief KES 2,400/month
     */
    fun calculateKenyaPaye(grossSalaryKes: Double): KenyaPayeBreakdown {
        val gross = grossSalaryKes.coerceAtLeast(0.0)
        if (gross == 0.0) {
            return KenyaPayeBreakdown(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0)
        }

        val nssfPensionable = minOf(gross, 72_000.0)
        val nssf = (nssfPensionable * 0.06).coerceAtMost(4_320.0)
        val shif = maxOf(300.0, gross * 0.0275)
        val housingLevy = gross * 0.015

        // Under Finance Act amendments, NSSF, SHIF, and Housing Levy are deductible from taxable pay
        val taxable = (gross - nssf - shif - housingLevy).coerceAtLeast(0.0)

        var remaining = taxable
        var tax = 0.0

        val b1 = minOf(remaining, 24_000.0)
        tax += b1 * 0.10
        remaining -= b1

        if (remaining > 0) {
            val b2 = minOf(remaining, 8_333.0)
            tax += b2 * 0.25
            remaining -= b2
        }
        if (remaining > 0) {
            val b3 = minOf(remaining, 467_667.0)
            tax += b3 * 0.30
            remaining -= b3
        }
        if (remaining > 0) {
            val b4 = minOf(remaining, 300_000.0)
            tax += b4 * 0.325
            remaining -= b4
        }
        if (remaining > 0) {
            tax += remaining * 0.35
        }

        val relief = 2_400.0
        val netPaye = (tax - relief).coerceAtLeast(0.0)
        val netSalary = (gross - nssf - shif - housingLevy - netPaye).coerceAtLeast(0.0)
        val effectivePct = ((gross - netSalary) / gross) * 100.0

        return KenyaPayeBreakdown(
            grossSalaryKes = gross,
            nssfKes = nssf,
            shifKes = shif,
            housingLevyKes = housingLevy,
            taxablePayKes = taxable,
            grossTaxKes = tax,
            personalReliefKes = relief,
            payeKes = netPaye,
            netSalaryKes = netSalary,
            effectiveTaxPct = effectivePct
        )
    }

    fun calculateCompoundYield(
        principalKes: Double,
        monthlyContributionKes: Double,
        annualRatePercent: Double,
        years: Int,
        withholdingTaxPct: Double = 15.0
    ): Pair<Double, Double> {
        val netAnnualRate = (annualRatePercent / 100.0) * (1.0 - withholdingTaxPct / 100.0)
        val monthlyRate = netAnnualRate / 12.0
        val months = (years.coerceIn(1, 50)) * 12
        var balance = principalKes.coerceAtLeast(0.0)
        val totalContributed = balance + (monthlyContributionKes.coerceAtLeast(0.0) * months)
        if (monthlyRate == 0.0) {
            return totalContributed to 0.0
        }
        balance = principalKes * (1.0 + monthlyRate).pow(months) +
            monthlyContributionKes * (((1.0 + monthlyRate).pow(months) - 1.0) / monthlyRate)
        val netGain = (balance - totalContributed).coerceAtLeast(0.0)
        return balance to netGain
    }

    fun calculateFireTarget(monthlyExpensesKes: Double, safeWithdrawalRatePct: Double = 4.0): Double {
        val annual = monthlyExpensesKes.coerceAtLeast(0.0) * 12.0
        val swr = (safeWithdrawalRatePct / 100.0).coerceAtLeast(0.01)
        return annual / swr
    }

    fun computeDailySafeToSpend(
        monthlyIncomeKes: Double,
        monthlyExpensesKes: Double,
        monthlyBillsRemainingKes: Double,
        savingsTargetPct: Double = 20.0,
        daysRemainingInMonth: Int = 15
    ): Double {
        val disposable = monthlyIncomeKes - (monthlyIncomeKes * (savingsTargetPct / 100.0)) -
            monthlyExpensesKes - monthlyBillsRemainingKes
        return (disposable / daysRemainingInMonth.coerceAtLeast(1)).coerceAtLeast(0.0)
    }

    fun computeFinancialHealthScore(
        monthlyIncomeKes: Double,
        monthlyExpensesKes: Double,
        emergencySavedKes: Double,
        investmentsKes: Double,
        debtsKes: Double
    ): Int {
        if (monthlyIncomeKes <= 0.0 && emergencySavedKes <= 0.0 && investmentsKes <= 0.0) return 52
        var score = 35
        val savingsRate = if (monthlyIncomeKes > 0.0) {
            ((monthlyIncomeKes - monthlyExpensesKes) / monthlyIncomeKes).coerceIn(-0.5, 0.8)
        } else 0.0
        score += (savingsRate * 40.0).toInt().coerceIn(0, 25)

        val monthlyBurn = maxOf(monthlyExpensesKes, 25_000.0)
        val runwayMonths = emergencySavedKes / monthlyBurn
        score += (runwayMonths * 4.0).toInt().coerceIn(0, 20)

        val assetDebtRatio = if (debtsKes <= 0.0) 1.0 else (investmentsKes + emergencySavedKes) / (debtsKes + 1.0)
        score += (assetDebtRatio * 10.0).toInt().coerceIn(0, 20)

        return score.coerceIn(10, 100)
    }

    fun summarizeTransactionsForAi(
        transactions: List<FinanceTransaction>,
        totalWalletsKes: Double,
        emergencyKes: Double
    ): String {
        val income = transactions.filter { it.txType == "INCOME" }.sumOf { it.amount }
        val expenses = transactions.filter { it.txType == "EXPENSE" }.sumOf { it.amount }
        val fees = transactions.sumOf { it.fee }
        val topExpenses = transactions.filter { it.txType == "EXPENSE" }
            .take(12)
            .joinToString("\n") {
                "- ${it.title} (${it.category}, ${it.paymentMethod}): KES ${it.amount.toInt()}, Fee KES ${it.fee.toInt()}, Bucket=${it.bucket}"
            }
        return """
            Total Wallets: KES ${totalWalletsKes.toInt()}
            Emergency Fund: KES ${emergencyKes.toInt()}
            Period Income: KES ${income.toInt()}
            Period Expenses: KES ${expenses.toInt()}
            Transaction Fees Logged: KES ${fees.toInt()}
            Recent Expense Entries:
            $topExpenses
        """.trimIndent()
    }
}
