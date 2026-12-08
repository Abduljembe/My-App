package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties

enum class WorkspaceMode { ALL, FINANCE, TRADING }
enum class ExperienceMode { FOCUSED, PRO }
enum class SupportedCurrency(val symbol: String) {
    KES("KSh"),
    USD("$"),
    EUR("€"),
    GBP("£"),
    TZS("TSh"),
    UGX("USh")
}

enum class TxType { INCOME, EXPENSE, TRANSFER }
enum class BudgetBucket { NEEDS, WANTS, SAVINGS }
enum class WalletItemKind { WALLET, BILL }
enum class WealthItemKind { BUDGET, GOAL, INVESTMENT, DEBT, CHAMA }
enum class SignalDirection { STRONG_BUY, BUY, SELL, STRONG_SELL }
enum class SignalGrade(val label: String) {
    A_PLUS("A+"),
    A("A"),
    B("B"),
    C("C");

    companion object {
        fun fromWire(raw: String): SignalGrade = entries.firstOrNull { it.label == raw || it.name == raw } ?: B
    }
}
enum class SignalStatus { ACTIVE, TP1_HIT, TP2_HIT, STOPPED_OUT, EXPIRED }
enum class FeedSource { TV_LIVE, LIVE_OHLCV, FALLBACK }
enum class TradeRecordKind { TRADE, BOT }
enum class TradeSide { BUY, SELL }
enum class TradeStatus { OPEN, BREAKEVEN, CLOSED, BOT_ACTIVE, BOT_PAUSED }
enum class AccountMode { PAPER, PROP_CHALLENGE }

inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, default: T): T =
    enumValues<T>().firstOrNull { it.name == raw } ?: default

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val uid: String = "",
    val email: String = "",
    val displayName: String = "",
    val currency: String = "KES",
    val currentPeriod: String = "2026-12",
    val workspaceMode: String = "ALL",
    val experienceMode: String = "PRO",
    val emergencyTargetMonths: Long = 6L,
    val emergencySavedKes: Double = 0.0,
    val paperBalanceUsd: Double = 10000.0,
    val propDrawdownLimitPct: Double = 5.0,
    val bridgeEnabled: Boolean = true,
    val bridgePct: Double = 25.0,
    val backendUrl: String? = null,
    val photoUrl: String? = null,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun toCreateMap(): Map<String, Any> {
        val base = mutableMapOf<String, Any?>(
            "uid" to uid,
            "email" to email.take(200),
            "displayName" to displayName.ifBlank { "MY app Trader" }.take(100),
            "currency" to currency,
            "currentPeriod" to currentPeriod,
            "workspaceMode" to workspaceMode,
            "experienceMode" to experienceMode,
            "emergencyTargetMonths" to emergencyTargetMonths.coerceIn(1L, 24L),
            "emergencySavedKes" to emergencySavedKes.coerceAtLeast(0.0),
            "paperBalanceUsd" to paperBalanceUsd.coerceAtLeast(0.0),
            "propDrawdownLimitPct" to propDrawdownLimitPct.coerceIn(0.5, 50.0),
            "bridgeEnabled" to bridgeEnabled,
            "bridgePct" to bridgePct.coerceIn(0.0, 100.0),
            "backendUrl" to backendUrl?.takeIf { it.isNotBlank() }?.take(300),
            "photoUrl" to photoUrl?.takeIf { it.isNotBlank() }?.take(500),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return base.filterValues { it != null } as Map<String, Any>
    }
}

@Keep
@IgnoreExtraProperties
data class FinanceTransaction(
    @DocumentId val id: String = "",
    val userId: String = "",
    val txType: String = "EXPENSE",
    val title: String = "",
    val amount: Double = 0.0,
    val fee: Double = 0.0,
    val currency: String = "KES",
    val category: String = "General",
    val paymentMethod: String = "M-Pesa",
    val period: String = "2026-12",
    val recurring: Boolean = false,
    val bucket: String = "NEEDS",
    val mpesaRef: String? = null,
    val counterparty: String? = null,
    val walletId: String? = null,
    val targetWalletId: String? = null,
    val notes: String? = null,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> {
        val base = mutableMapOf<String, Any?>(
            "userId" to uid,
            "txType" to txType,
            "title" to title.trim().ifBlank { "Transaction" }.take(120),
            "amount" to amount.coerceIn(0.0, 1_000_000_000.0),
            "fee" to fee.coerceIn(0.0, 10_000_000.0),
            "currency" to currency,
            "category" to category.trim().ifBlank { "General" }.take(60),
            "paymentMethod" to paymentMethod.trim().ifBlank { "M-Pesa" }.take(40),
            "period" to period.take(20),
            "recurring" to recurring,
            "bucket" to bucket,
            "mpesaRef" to mpesaRef?.takeIf { it.isNotBlank() }?.take(40),
            "counterparty" to counterparty?.takeIf { it.isNotBlank() }?.take(100),
            "walletId" to walletId?.takeIf { it.isNotBlank() }?.take(128),
            "targetWalletId" to targetWalletId?.takeIf { it.isNotBlank() }?.take(128),
            "notes" to notes?.takeIf { it.isNotBlank() }?.take(500),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return base.filterValues { it != null } as Map<String, Any>
    }
}

@Keep
@IgnoreExtraProperties
data class WalletOrBill(
    @DocumentId val id: String = "",
    val userId: String = "",
    val itemKind: String = "WALLET",
    val title: String = "",
    val institution: String = "",
    val accountType: String = "M-Pesa",
    val balance: Double = 0.0,
    val currency: String = "KES",
    val dueDay: Long = 0L,
    val paid: Boolean = false,
    val paybillNumber: String? = null,
    val notes: String? = null,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> {
        val base = mutableMapOf<String, Any?>(
            "userId" to uid,
            "itemKind" to itemKind,
            "title" to title.trim().ifBlank { "Wallet" }.take(100),
            "institution" to institution.trim().take(80),
            "accountType" to accountType.trim().ifBlank { "M-Pesa" }.take(40),
            "balance" to balance.coerceIn(-1_000_000_000.0, 1_000_000_000.0),
            "currency" to currency,
            "dueDay" to dueDay.coerceIn(0L, 31L),
            "paid" to paid,
            "paybillNumber" to paybillNumber?.takeIf { it.isNotBlank() }?.take(40),
            "notes" to notes?.takeIf { it.isNotBlank() }?.take(500),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return base.filterValues { it != null } as Map<String, Any>
    }
}

@Keep
@IgnoreExtraProperties
data class WealthItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val itemKind: String = "GOAL",
    val title: String = "",
    val category: String = "Savings",
    val currentAmount: Double = 0.0,
    val targetAmount: Double = 0.0,
    val ratePercent: Double = 0.0,
    val period: String = "2026-12",
    val scheduleNote: String = "",
    val notes: String? = null,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> {
        val base = mutableMapOf<String, Any?>(
            "userId" to uid,
            "itemKind" to itemKind,
            "title" to title.trim().ifBlank { "Wealth Item" }.take(100),
            "category" to category.trim().ifBlank { "General" }.take(60),
            "currentAmount" to currentAmount.coerceIn(0.0, 1_000_000_000.0),
            "targetAmount" to targetAmount.coerceIn(0.0, 1_000_000_000.0),
            "ratePercent" to ratePercent.coerceIn(0.0, 500.0),
            "period" to period.take(20),
            "scheduleNote" to scheduleNote.take(100),
            "notes" to notes?.takeIf { it.isNotBlank() }?.take(500),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return base.filterValues { it != null } as Map<String, Any>
    }
}

@Keep
@IgnoreExtraProperties
data class TrackedSignal(
    @DocumentId val id: String = "",
    val userId: String = "",
    val pair: String = "XAU/USD",
    val timeframe: String = "1H",
    val direction: String = "BUY",
    val grade: String = "A",
    val entryPrice: Double = 0.0,
    val stopLoss: Double = 0.0,
    val tp1: Double = 0.0,
    val tp2: Double = 0.0,
    val confidence: Long = 75L,
    val status: String = "ACTIVE",
    val feedSource: String = "LIVE_OHLCV",
    val realizedR: Double = 0.0,
    val session: String = "London-NY Overlap",
    val rationale: String? = null,
    val archetype: String? = null,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    val isTerminal: Boolean
        get() = status == "TP2_HIT" || status == "STOPPED_OUT" || status == "EXPIRED"

    fun toCreateMap(uid: String): Map<String, Any> {
        val base = mutableMapOf<String, Any?>(
            "userId" to uid,
            "pair" to pair.take(24),
            "timeframe" to timeframe.take(10),
            "direction" to direction,
            "grade" to grade,
            "entryPrice" to entryPrice.coerceAtLeast(0.00001),
            "stopLoss" to stopLoss.coerceAtLeast(0.00001),
            "tp1" to tp1.coerceAtLeast(0.00001),
            "tp2" to tp2.coerceAtLeast(0.00001),
            "confidence" to confidence.coerceIn(0L, 100L),
            "status" to status,
            "feedSource" to feedSource,
            "realizedR" to realizedR.coerceIn(-10.0, 20.0),
            "session" to session.ifBlank { "Global" }.take(40),
            "rationale" to rationale?.takeIf { it.isNotBlank() }?.take(500),
            "archetype" to archetype?.takeIf { it.isNotBlank() }?.take(60),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return base.filterValues { it != null } as Map<String, Any>
    }
}

@Keep
@IgnoreExtraProperties
data class TradeOrBot(
    @DocumentId val id: String = "",
    val userId: String = "",
    val recordKind: String = "TRADE",
    val pair: String = "XAU/USD",
    val side: String = "BUY",
    val lotSize: Double = 0.1,
    val entryPrice: Double = 0.0,
    val stopLoss: Double = 0.0,
    val tp1: Double = 0.0,
    val tp2: Double = 0.0,
    val closePrice: Double = 0.0,
    val status: String = "OPEN",
    val pnlUsd: Double = 0.0,
    val pnlKes: Double = 0.0,
    val routedToWealthKes: Double = 0.0,
    val accountMode: String = "PAPER",
    val timeframe: String = "1H",
    val riskPercent: Double = 1.0,
    val maxDrawdownPercent: Double = 5.0,
    val botName: String? = null,
    val archetype: String? = null,
    val notes: String? = null,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> {
        val base = mutableMapOf<String, Any?>(
            "userId" to uid,
            "recordKind" to recordKind,
            "pair" to pair.take(24),
            "side" to side,
            "lotSize" to lotSize.coerceIn(0.0, 1000.0),
            "entryPrice" to entryPrice.coerceAtLeast(0.0),
            "stopLoss" to stopLoss.coerceAtLeast(0.0),
            "tp1" to tp1.coerceAtLeast(0.0),
            "tp2" to tp2.coerceAtLeast(0.0),
            "closePrice" to closePrice.coerceAtLeast(0.0),
            "status" to status,
            "pnlUsd" to pnlUsd,
            "pnlKes" to pnlKes,
            "routedToWealthKes" to routedToWealthKes.coerceAtLeast(0.0),
            "accountMode" to accountMode,
            "timeframe" to timeframe.ifBlank { "1H" }.take(10),
            "riskPercent" to riskPercent.coerceIn(0.0, 25.0),
            "maxDrawdownPercent" to maxDrawdownPercent.coerceIn(0.0, 100.0),
            "botName" to botName?.takeIf { it.isNotBlank() }?.take(80),
            "archetype" to archetype?.takeIf { it.isNotBlank() }?.take(60),
            "notes" to notes?.takeIf { it.isNotBlank() }?.take(500),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return base.filterValues { it != null } as Map<String, Any>
    }
}
