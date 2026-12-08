package com.example.data.firebase

import android.content.Context
import com.example.R
import com.example.data.model.FinanceTransaction
import com.example.data.model.SignalStatus
import com.example.data.model.TrackedSignal
import com.example.data.model.TradeOrBot
import com.example.data.model.UserProfile
import com.example.data.model.WalletOrBill
import com.example.data.model.WealthItem
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class NjiaFedhaRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun handleStreamError(error: Throwable, op: OperationType, path: String, uid: String): Nothing {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, op, path)
        }
        throw error
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        if (userId.isBlank()) {
            emit(null)
            return@flow
        }
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null else safeUserProfile(snap)
                }
                .catch { handleStreamError(it, OperationType.GET, path, userId) }
        )
    }

    private fun safeUserProfile(snap: DocumentSnapshot): UserProfile? =
        runCatching {
            snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }.getOrElse {
            val d = snap.data ?: return@getOrElse null
            UserProfile(
                id = snap.id,
                uid = d["uid"] as? String ?: snap.id,
                email = d["email"] as? String ?: "",
                displayName = d["displayName"] as? String ?: "MY app Member",
                currency = d["currency"] as? String ?: "KES",
                currentPeriod = d["currentPeriod"] as? String ?: "2026-12",
                workspaceMode = d["workspaceMode"] as? String ?: "ALL",
                experienceMode = d["experienceMode"] as? String ?: "PRO",
                emergencyTargetMonths = (d["emergencyTargetMonths"] as? Number)?.toLong() ?: 6L,
                emergencySavedKes = (d["emergencySavedKes"] as? Number)?.toDouble() ?: 0.0,
                paperBalanceUsd = (d["paperBalanceUsd"] as? Number)?.toDouble() ?: 10000.0,
                propDrawdownLimitPct = (d["propDrawdownLimitPct"] as? Number)?.toDouble() ?: 5.0,
                bridgeEnabled = d["bridgeEnabled"] as? Boolean ?: true,
                bridgePct = (d["bridgePct"] as? Number)?.toDouble() ?: 25.0,
                backendUrl = d["backendUrl"] as? String,
                photoUrl = d["photoUrl"] as? String
            )
        }

    suspend fun ensureUserProfile(): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Unauthenticated"))
        val path = "users/$uid"
        return try {
            val docRef = db.collection("users").document(uid)
            val existing = docRef.get().await()
            if (!existing.exists()) {
                val user = auth.currentUser
                val profile = UserProfile(
                    uid = uid,
                    email = user?.email.orEmpty(),
                    displayName = user?.displayName?.ifBlank { "MY app Member" } ?: "MY app Member",
                    photoUrl = user?.photoUrl?.toString()
                )
                docRef.set(profile.toCreateMap()).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateUserSettings(fields: Map<String, Any>): Result<Unit> {
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
            path = docRef.path
            val payload = fields.toMutableMap().apply {
                put("updatedAt", FieldValue.serverTimestamp())
            }
            docRef.update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeTransactions(userId: String): Flow<List<FinanceTransaction>> = flow {
        if (userId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/transactions"
        emitAll(
            db.collection("users").document(userId).collection("transactions")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        runCatching {
                            doc.toObject(FinanceTransaction::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        }.getOrElse {
                            val d = doc.data ?: return@getOrElse null
                            FinanceTransaction(
                                id = doc.id,
                                userId = d["userId"] as? String ?: userId,
                                txType = d["txType"] as? String ?: "EXPENSE",
                                title = d["title"] as? String ?: "Transaction",
                                amount = (d["amount"] as? Number)?.toDouble() ?: 0.0,
                                fee = (d["fee"] as? Number)?.toDouble() ?: 0.0,
                                currency = d["currency"] as? String ?: "KES",
                                category = d["category"] as? String ?: "General",
                                paymentMethod = d["paymentMethod"] as? String ?: "M-Pesa",
                                period = d["period"] as? String ?: "2026-12",
                                recurring = d["recurring"] as? Boolean ?: false,
                                bucket = d["bucket"] as? String ?: "NEEDS",
                                mpesaRef = d["mpesaRef"] as? String,
                                counterparty = d["counterparty"] as? String,
                                walletId = d["walletId"] as? String,
                                targetWalletId = d["targetWalletId"] as? String,
                                notes = d["notes"] as? String
                            )
                        }
                    }
                }
                .catch { handleStreamError(it, OperationType.LIST, path, userId) }
        )
    }

    suspend fun addTransaction(tx: FinanceTransaction): Result<Unit> {
        var path = "users/unknown/transactions"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("transactions").document()
            path = docRef.path
            docRef.set(tx.toCreateMap(uid)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteTransaction(txId: String): Result<Unit> {
        var path = "users/unknown/transactions/$txId"
        return try {
            val uid = requireUserId()
            require(txId.isNotBlank())
            val docRef = db.collection("users").document(uid).collection("transactions").document(txId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeWallets(userId: String): Flow<List<WalletOrBill>> = flow {
        if (userId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/wallets"
        emitAll(
            db.collection("users").document(userId).collection("wallets")
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        runCatching {
                            doc.toObject(WalletOrBill::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        }.getOrElse {
                            val d = doc.data ?: return@getOrElse null
                            WalletOrBill(
                                id = doc.id,
                                userId = d["userId"] as? String ?: userId,
                                itemKind = d["itemKind"] as? String ?: "WALLET",
                                title = d["title"] as? String ?: "Wallet",
                                institution = d["institution"] as? String ?: "",
                                accountType = d["accountType"] as? String ?: "M-Pesa",
                                balance = (d["balance"] as? Number)?.toDouble() ?: 0.0,
                                currency = d["currency"] as? String ?: "KES",
                                dueDay = (d["dueDay"] as? Number)?.toLong() ?: 0L,
                                paid = d["paid"] as? Boolean ?: false,
                                paybillNumber = d["paybillNumber"] as? String,
                                notes = d["notes"] as? String
                            )
                        }
                    }
                }
                .catch { handleStreamError(it, OperationType.LIST, path, userId) }
        )
    }

    suspend fun addWalletOrBill(item: WalletOrBill): Result<Unit> {
        var path = "users/unknown/wallets"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("wallets").document()
            path = docRef.path
            docRef.set(item.toCreateMap(uid)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateWalletBalance(walletId: String, newBalance: Double): Result<Unit> {
        var path = "users/unknown/wallets/$walletId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("wallets").document(walletId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "balance" to newBalance.coerceIn(-1_000_000_000.0, 1_000_000_000.0),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleBillPaid(billId: String, paid: Boolean): Result<Unit> {
        var path = "users/unknown/wallets/$billId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("wallets").document(billId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "paid" to paid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteWallet(walletId: String): Result<Unit> {
        var path = "users/unknown/wallets/$walletId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("wallets").document(walletId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeWealthItems(userId: String): Flow<List<WealthItem>> = flow {
        if (userId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/wealth"
        emitAll(
            db.collection("users").document(userId).collection("wealth")
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        runCatching {
                            doc.toObject(WealthItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        }.getOrElse {
                            val d = doc.data ?: return@getOrElse null
                            WealthItem(
                                id = doc.id,
                                userId = d["userId"] as? String ?: userId,
                                itemKind = d["itemKind"] as? String ?: "GOAL",
                                title = d["title"] as? String ?: "Wealth Item",
                                category = d["category"] as? String ?: "Savings",
                                currentAmount = (d["currentAmount"] as? Number)?.toDouble() ?: 0.0,
                                targetAmount = (d["targetAmount"] as? Number)?.toDouble() ?: 0.0,
                                ratePercent = (d["ratePercent"] as? Number)?.toDouble() ?: 0.0,
                                period = d["period"] as? String ?: "2026-12",
                                scheduleNote = d["scheduleNote"] as? String ?: "",
                                notes = d["notes"] as? String
                            )
                        }
                    }
                }
                .catch { handleStreamError(it, OperationType.LIST, path, userId) }
        )
    }

    suspend fun addWealthItem(item: WealthItem): Result<Unit> {
        var path = "users/unknown/wealth"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("wealth").document()
            path = docRef.path
            docRef.set(item.toCreateMap(uid)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateWealthAmount(itemId: String, newCurrentAmount: Double): Result<Unit> {
        var path = "users/unknown/wealth/$itemId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("wealth").document(itemId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "currentAmount" to newCurrentAmount.coerceIn(0.0, 1_000_000_000.0),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteWealthItem(itemId: String): Result<Unit> {
        var path = "users/unknown/wealth/$itemId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("wealth").document(itemId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeSignals(userId: String): Flow<List<TrackedSignal>> = flow {
        if (userId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/signals"
        emitAll(
            db.collection("users").document(userId).collection("signals")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        runCatching {
                            doc.toObject(TrackedSignal::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        }.getOrElse {
                            val d = doc.data ?: return@getOrElse null
                            TrackedSignal(
                                id = doc.id,
                                userId = d["userId"] as? String ?: userId,
                                pair = d["pair"] as? String ?: "XAU/USD",
                                timeframe = d["timeframe"] as? String ?: "1H",
                                direction = d["direction"] as? String ?: "BUY",
                                grade = d["grade"] as? String ?: "A",
                                entryPrice = (d["entryPrice"] as? Number)?.toDouble() ?: 0.0,
                                stopLoss = (d["stopLoss"] as? Number)?.toDouble() ?: 0.0,
                                tp1 = (d["tp1"] as? Number)?.toDouble() ?: 0.0,
                                tp2 = (d["tp2"] as? Number)?.toDouble() ?: 0.0,
                                confidence = (d["confidence"] as? Number)?.toLong() ?: 75L,
                                status = d["status"] as? String ?: "ACTIVE",
                                feedSource = d["feedSource"] as? String ?: "LIVE_OHLCV",
                                realizedR = (d["realizedR"] as? Number)?.toDouble() ?: 0.0,
                                session = d["session"] as? String ?: "London-NY Overlap",
                                rationale = d["rationale"] as? String,
                                archetype = d["archetype"] as? String
                            )
                        }
                    }
                }
                .catch { handleStreamError(it, OperationType.LIST, path, userId) }
        )
    }

    suspend fun trackSignal(signal: TrackedSignal): Result<Unit> {
        var path = "users/unknown/signals"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("signals").document()
            path = docRef.path
            docRef.set(signal.toCreateMap(uid)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateSignalOutcome(signalId: String, status: SignalStatus, realizedR: Double): Result<Unit> {
        var path = "users/unknown/signals/$signalId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("signals").document(signalId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "status" to status.name,
                    "realizedR" to realizedR.coerceIn(-10.0, 20.0),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeTrades(userId: String): Flow<List<TradeOrBot>> = flow {
        if (userId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/trades"
        emitAll(
            db.collection("users").document(userId).collection("trades")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        runCatching {
                            doc.toObject(TradeOrBot::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        }.getOrElse {
                            val d = doc.data ?: return@getOrElse null
                            TradeOrBot(
                                id = doc.id,
                                userId = d["userId"] as? String ?: userId,
                                recordKind = d["recordKind"] as? String ?: "TRADE",
                                pair = d["pair"] as? String ?: "XAU/USD",
                                side = d["side"] as? String ?: "BUY",
                                lotSize = (d["lotSize"] as? Number)?.toDouble() ?: 0.1,
                                entryPrice = (d["entryPrice"] as? Number)?.toDouble() ?: 0.0,
                                stopLoss = (d["stopLoss"] as? Number)?.toDouble() ?: 0.0,
                                tp1 = (d["tp1"] as? Number)?.toDouble() ?: 0.0,
                                tp2 = (d["tp2"] as? Number)?.toDouble() ?: 0.0,
                                closePrice = (d["closePrice"] as? Number)?.toDouble() ?: 0.0,
                                status = d["status"] as? String ?: "OPEN",
                                pnlUsd = (d["pnlUsd"] as? Number)?.toDouble() ?: 0.0,
                                pnlKes = (d["pnlKes"] as? Number)?.toDouble() ?: 0.0,
                                routedToWealthKes = (d["routedToWealthKes"] as? Number)?.toDouble() ?: 0.0,
                                accountMode = d["accountMode"] as? String ?: "PAPER",
                                timeframe = d["timeframe"] as? String ?: "1H",
                                riskPercent = (d["riskPercent"] as? Number)?.toDouble() ?: 1.0,
                                maxDrawdownPercent = (d["maxDrawdownPercent"] as? Number)?.toDouble() ?: 5.0,
                                botName = d["botName"] as? String,
                                archetype = d["archetype"] as? String,
                                notes = d["notes"] as? String
                            )
                        }
                    }
                }
                .catch { handleStreamError(it, OperationType.LIST, path, userId) }
        )
    }

    suspend fun addTradeOrBot(record: TradeOrBot): Result<Unit> {
        var path = "users/unknown/trades"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("trades").document()
            path = docRef.path
            docRef.set(record.toCreateMap(uid)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun moveTradeToBreakeven(trade: TradeOrBot): Result<Unit> {
        var path = "users/unknown/trades/${trade.id}"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("trades").document(trade.id)
            path = docRef.path
            docRef.update(
                mapOf(
                    "stopLoss" to trade.entryPrice,
                    "status" to "BREAKEVEN",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun closeTradeWithProfitBridge(
        trade: TradeOrBot,
        closePrice: Double,
        pnlUsd: Double,
        usdToKesRate: Double,
        profile: UserProfile?
    ): Result<Double> {
        var path = "users/unknown/trades/${trade.id}"
        return try {
            val uid = requireUserId()
            val pnlKes = pnlUsd * usdToKesRate
            val bridgeEnabled = profile?.bridgeEnabled ?: true
            val bridgePct = profile?.bridgePct ?: 25.0
            val routedKes = if (bridgeEnabled && pnlKes > 0.0) {
                (pnlKes * (bridgePct / 100.0))
            } else 0.0

            val batch = db.batch()
            val tradeRef = db.collection("users").document(uid).collection("trades").document(trade.id)
            path = tradeRef.path
            batch.update(
                tradeRef,
                mapOf(
                    "status" to "CLOSED",
                    "closePrice" to closePrice,
                    "pnlUsd" to pnlUsd,
                    "pnlKes" to pnlKes,
                    "routedToWealthKes" to routedKes,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            // Update paper equity and emergency reserve atomically when profitable
            if (profile != null) {
                val userRef = db.collection("users").document(uid)
                val newPaperBalance = (profile.paperBalanceUsd + pnlUsd).coerceAtLeast(0.0)
                val newEmergencyKes = (profile.emergencySavedKes + routedKes).coerceAtLeast(0.0)
                batch.update(
                    userRef,
                    mapOf(
                        "paperBalanceUsd" to newPaperBalance,
                        "emergencySavedKes" to newEmergencyKes,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            if (routedKes > 0.0) {
                val txRef = db.collection("users").document(uid).collection("transactions").document()
                val bridgeTx = FinanceTransaction(
                    userId = uid,
                    txType = "INCOME",
                    title = "Profit Bridge: ${trade.pair}",
                    amount = routedKes,
                    fee = 0.0,
                    currency = "KES",
                    category = "Trading Profit Bridge",
                    paymentMethod = "Trading Cockpit",
                    period = profile?.currentPeriod ?: "2026-12",
                    recurring = false,
                    bucket = "SAVINGS",
                    notes = "Auto-routed ${bridgePct.toInt()}% of closed trade PnL"
                )
                batch.set(txRef, bridgeTx.toCreateMap(uid))
            }

            batch.commit().await()
            Result.success(routedKes)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleBotActive(botId: String, active: Boolean): Result<Unit> {
        var path = "users/unknown/trades/$botId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("trades").document(botId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "status" to if (active) "BOT_ACTIVE" else "BOT_PAUSED",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteTradeOrBot(recordId: String): Result<Unit> {
        var path = "users/unknown/trades/$recordId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("trades").document(recordId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun seedStarterKenyaWorkspace(): Result<Unit> {
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            ensureUserProfile()
            val batch = db.batch()
            val userRef = db.collection("users").document(uid)
            path = userRef.path

            val wallets = listOf(
                WalletOrBill(itemKind = "WALLET", title = "M-Pesa Primary", institution = "Safaricom", accountType = "M-Pesa", balance = 48500.0, currency = "KES"),
                WalletOrBill(itemKind = "WALLET", title = "KCB Advantage", institution = "KCB Bank", accountType = "Bank", balance = 185000.0, currency = "KES"),
                WalletOrBill(itemKind = "WALLET", title = "Stima SACCO FOSA", institution = "Stima SACCO", accountType = "SACCO FOSA", balance = 320000.0, currency = "KES"),
                WalletOrBill(itemKind = "BILL", title = "KPLC Postpaid / Tokens", institution = "Kenya Power", accountType = "Utilities", balance = 4500.0, currency = "KES", dueDay = 10L, paybillNumber = "888880"),
                WalletOrBill(itemKind = "BILL", title = "Safaricom Home Fiber", institution = "Safaricom", accountType = "Internet", balance = 4100.0, currency = "KES", dueDay = 15L, paybillNumber = "150501")
            )
            wallets.forEach { w ->
                val ref = userRef.collection("wallets").document()
                batch.set(ref, w.toCreateMap(uid))
            }

            val wealth = listOf(
                WealthItem(itemKind = "BUDGET", title = "Groceries & Household", category = "Food", currentAmount = 14500.0, targetAmount = 25000.0, period = "2026-12"),
                WealthItem(itemKind = "BUDGET", title = "Transport & Fuel", category = "Transport", currentAmount = 8200.0, targetAmount = 15000.0, period = "2026-12"),
                WealthItem(itemKind = "GOAL", title = "Ruiru Plot Deposit", category = "Land", currentAmount = 420000.0, targetAmount = 1200000.0, scheduleNote = "Q4 2027"),
                WealthItem(itemKind = "INVESTMENT", title = "Etica Money Market Fund", category = "MMF", currentAmount = 540000.0, targetAmount = 1000000.0, ratePercent = 16.2, scheduleNote = "Daily Compounding"),
                WealthItem(itemKind = "CHAMA", title = "Kilimani Builders Chama", category = "Table Banking", currentAmount = 180000.0, targetAmount = 360000.0, ratePercent = 12.0, scheduleNote = "1st Saturday Monthly")
            )
            wealth.forEach { item ->
                val ref = userRef.collection("wealth").document()
                batch.set(ref, item.toCreateMap(uid))
            }

            val txs = listOf(
                FinanceTransaction(txType = "INCOME", title = "Monthly Net Salary", amount = 165000.0, fee = 0.0, currency = "KES", category = "Salary", paymentMethod = "Bank", period = "2026-12", recurring = true, bucket = "SAVINGS"),
                FinanceTransaction(txType = "EXPENSE", title = "Naivas Westlands", amount = 6450.0, fee = 0.0, currency = "KES", category = "Groceries", paymentMethod = "M-Pesa", period = "2026-12", recurring = false, bucket = "NEEDS", mpesaRef = "UKL409P12X", counterparty = "NAIVAS SUPERMARKET")
            )
            txs.forEach { tx ->
                val ref = userRef.collection("transactions").document()
                batch.set(ref, tx.toCreateMap(uid))
            }

            val bot = TradeOrBot(
                recordKind = "BOT",
                pair = "XAU/USD",
                side = "BUY",
                lotSize = 0.10,
                status = "BOT_ACTIVE",
                accountMode = "PROP_CHALLENGE",
                timeframe = "15m",
                riskPercent = 0.75,
                maxDrawdownPercent = 4.0,
                botName = "MT5 Gold London Scalper",
                archetype = "Gold Macro",
                notes = "Auto-breakeven at +1.0R, NY red-folder news pause enabled"
            )
            batch.set(userRef.collection("trades").document(), bot.toCreateMap(uid))

            batch.update(
                userRef,
                mapOf(
                    "emergencySavedKes" to 285000.0,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }
}
