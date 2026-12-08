package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.NjiaFedhaRepository
import com.example.data.market.LiveMarketRepository
import com.example.data.market.MarketSnapshot
import com.example.data.market.SignalEngine
import com.example.data.model.AccountMode
import com.example.data.model.CurrencyStrength
import com.example.data.model.ExperienceMode
import com.example.data.model.FeedSource
import com.example.data.model.FinanceTransaction
import com.example.data.model.MacroNewsEvent
import com.example.data.model.OhlcvCandle
import com.example.data.model.ServerAuditSummary
import com.example.data.model.SignalDirection
import com.example.data.model.SignalSetup
import com.example.data.model.SignalStatus
import com.example.data.model.TrackedSignal
import com.example.data.model.TradeOrBot
import com.example.data.model.UserProfile
import com.example.data.model.WalletOrBill
import com.example.data.model.WealthItem
import com.example.data.model.WorkspaceMode
import com.example.data.prefs.CockpitPreferences
import com.example.data.prefs.LocalCockpitPrefs
import com.example.domain.kenya.KenyaFinanceEngine
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface DataUiState<out T> {
    data object Loading : DataUiState<Nothing>
    data class Success<T>(val data: T) : DataUiState<T>
    data class Error(val message: String) : DataUiState<Nothing>
}

data class CockpitDashboardMetrics(
    val monthlyIncome: Double = 0.0,
    val monthlyExpenses: Double = 0.0,
    val savingsRatePct: Double = 0.0,
    val totalWallets: Double = 0.0,
    val totalInvestments: Double = 0.0,
    val totalDebts: Double = 0.0,
    val netWorth: Double = 0.0,
    val emergencySaved: Double = 0.0,
    val emergencyRunwayMonths: Double = 0.0,
    val dailySafeToSpend: Double = 0.0,
    val healthScore: Int = 52,
    val openPositionsCount: Int = 0,
    val floatingPnlUsd: Double = 0.0,
    val dailyDrawdownUsedPct: Double = 0.0
)

class CockpitViewModel(
    private val repo: NjiaFedhaRepository,
    private val marketRepo: LiveMarketRepository,
    private val prefs: CockpitPreferences,
    val currentUserId: String
) : ViewModel() {

    private val _selectedPair = MutableStateFlow("XAU/USD")
    val selectedPair: StateFlow<String> = _selectedPair.asStateFlow()

    private val _selectedTimeframe = MutableStateFlow("1H")
    val selectedTimeframe: StateFlow<String> = _selectedTimeframe.asStateFlow()

    private val _candles = MutableStateFlow<List<OhlcvCandle>>(emptyList())
    val candles: StateFlow<List<OhlcvCandle>> = _candles.asStateFlow()

    private val _candleFeedSource = MutableStateFlow(FeedSource.LIVE_OHLCV)
    val candleFeedSource: StateFlow<FeedSource> = _candleFeedSource.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _sharedMpesaText = MutableStateFlow("")
    val sharedMpesaText: StateFlow<String> = _sharedMpesaText.asStateFlow()

    val localPrefs: StateFlow<LocalCockpitPrefs> = prefs.prefsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), LocalCockpitPrefs())

    private fun <T> Flow<T>.toSafeUiState(tag: String, fallbackMsg: String): StateFlow<DataUiState<T>> =
        this.map<T, DataUiState<T>> { DataUiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "$tag error", rootError)
                emit(DataUiState.Error(rootError.message ?: fallbackMsg))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), DataUiState.Loading)

    val profileState: StateFlow<DataUiState<UserProfile?>> =
        repo.observeUserProfile(currentUserId)
            .toSafeUiState("profile", "Failed to load user profile")

    val transactionsState: StateFlow<DataUiState<List<FinanceTransaction>>> =
        repo.observeTransactions(currentUserId)
            .toSafeUiState("transactions", "Failed to load transactions")

    val walletsState: StateFlow<DataUiState<List<WalletOrBill>>> =
        repo.observeWallets(currentUserId)
            .toSafeUiState("wallets", "Failed to load wallets")

    val wealthState: StateFlow<DataUiState<List<WealthItem>>> =
        repo.observeWealthItems(currentUserId)
            .toSafeUiState("wealth", "Failed to load wealth items")

    val signalsState: StateFlow<DataUiState<List<TrackedSignal>>> =
        repo.observeSignals(currentUserId)
            .toSafeUiState("signals", "Failed to load tracked signals")

    val tradesState: StateFlow<DataUiState<List<TradeOrBot>>> =
        repo.observeTrades(currentUserId)
            .toSafeUiState("trades", "Failed to load trades")

    private val _candlesByKey = MutableStateFlow<Map<String, Pair<List<OhlcvCandle>, FeedSource>>>(emptyMap())

    private val vmExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e(TAG, "Unhandled CockpitViewModel coroutine exception", throwable)
    }

    private var candleJob: Job? = null

    @OptIn(ExperimentalCoroutinesApi::class)
    val marketSnapshot: StateFlow<MarketSnapshot?> =
        localPrefs.flatMapLatest { local ->
            val backend = local.customBackendUrl
            marketRepo.observeLiveMarket(backend)
        }
            .catch { err ->
                if (err is CancellationException) throw err
                Log.w(TAG, "Market stream error", err)
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    private val _macroCalendar = MutableStateFlow<List<MacroNewsEvent>>(emptyList())
    val macroCalendar: StateFlow<List<MacroNewsEvent>> = _macroCalendar.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val serverAuditSummary: StateFlow<ServerAuditSummary> = combine(
        signalsState,
        localPrefs
    ) { sigState, prefsVal ->
        val signals = (sigState as? DataUiState.Success)?.data.orEmpty()
        prefsVal.customBackendUrl to signals
    }.flatMapLatest { (backendUrl, signals) ->
        kotlinx.coroutines.flow.flow {
            emit(marketRepo.fetchServerAuditSummary(backendUrl, signals))
        }
    }
        .catch { err ->
            if (err is CancellationException) throw err
            Log.w(TAG, "Server audit stream error", err)
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000L),
            ServerAuditSummary(0, 0.0, 0.0, 0.0, 0.0, "Loading scorecard…")
        )

    val supportedPairs: List<String> = marketRepo.supportedPairs

    val topSetups: StateFlow<List<SignalSetup>> = combine(
        marketSnapshot,
        _selectedTimeframe,
        _macroCalendar,
        _candlesByKey
    ) { snapshot, tf, news, candleCache ->
        if (snapshot == null) return@combine emptyList()
        val quickPairs = listOf("XAU/USD", "EUR/USD", "GBP/USD", "USD/JPY", "USD/KES", "NAS100", "BTC/USD")
        quickPairs.mapNotNull { pair ->
            val q = snapshot.quotes[pair] ?: return@mapNotNull null
            val cached = candleCache["$pair|$tf"]
            val pairCandles = cached?.first.orEmpty()
            val cSource = cached?.second ?: q.feedSource
            SignalEngine.analyzePair(q, pairCandles, tf, cSource, news)
        }.sortedByDescending { it.confidence }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val activeSignalSetup: StateFlow<SignalSetup?> = combine(
        marketSnapshot,
        _selectedPair,
        _selectedTimeframe,
        _candles,
        _candleFeedSource,
        _macroCalendar
    ) { arr ->
        val snapshot = arr[0] as? MarketSnapshot
        val pair = arr[1] as String
        val tf = arr[2] as String
        @Suppress("UNCHECKED_CAST")
        val candleList = arr[3] as List<OhlcvCandle>
        val cSource = arr[4] as FeedSource
        @Suppress("UNCHECKED_CAST")
        val news = arr[5] as List<MacroNewsEvent>

        val quote = snapshot?.quotes?.get(pair) ?: return@combine null
        SignalEngine.analyzePair(quote, candleList, tf, cSource, news)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val currencyStrengths: StateFlow<List<CurrencyStrength>> = marketSnapshot
        .map { snap ->
            if (snap == null) emptyList() else SignalEngine.computeCurrencyStrength(snap.quotes)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val dashboardMetrics: StateFlow<CockpitDashboardMetrics> = combine(
        profileState,
        transactionsState,
        walletsState,
        wealthState,
        tradesState,
        marketSnapshot
    ) { arr ->
        @Suppress("UNCHECKED_CAST")
        val profile = (arr[0] as? DataUiState.Success<UserProfile?>)?.data
        @Suppress("UNCHECKED_CAST")
        val txs = (arr[1] as? DataUiState.Success<List<FinanceTransaction>>)?.data.orEmpty()
        @Suppress("UNCHECKED_CAST")
        val wallets = (arr[2] as? DataUiState.Success<List<WalletOrBill>>)?.data.orEmpty()
        @Suppress("UNCHECKED_CAST")
        val wealth = (arr[3] as? DataUiState.Success<List<WealthItem>>)?.data.orEmpty()
        @Suppress("UNCHECKED_CAST")
        val trades = (arr[4] as? DataUiState.Success<List<TradeOrBot>>)?.data.orEmpty()
        val snap = arr[5] as? MarketSnapshot

        val period = profile?.currentPeriod ?: "2026-12"
        val periodTxs = txs.filter { it.period == period }
        val income = periodTxs.filter { it.txType == "INCOME" }.sumOf { it.amount }
        val expenses = periodTxs.filter { it.txType == "EXPENSE" }.sumOf { it.amount + it.fee }
        val savingsRate = if (income > 0.0) (((income - expenses) / income) * 100.0).coerceIn(-100.0, 100.0) else 0.0

        val totalWallets = wallets.filter { it.itemKind == "WALLET" }.sumOf { it.balance }
        val unpaidBills = wallets.filter { it.itemKind == "BILL" && !it.paid }.sumOf { it.balance }
        val investments = wealth.filter { it.itemKind == "INVESTMENT" || it.itemKind == "GOAL" || it.itemKind == "CHAMA" }
            .sumOf { it.currentAmount }
        val debts = wealth.filter { it.itemKind == "DEBT" }.sumOf { it.currentAmount }
        val emergencySaved = profile?.emergencySavedKes ?: 0.0
        val netWorth = totalWallets + investments + emergencySaved - debts
        val burn = maxOf(expenses, 25_000.0)
        val runway = emergencySaved / burn
        val safeToSpend = KenyaFinanceEngine.computeDailySafeToSpend(income, expenses, unpaidBills)
        val health = KenyaFinanceEngine.computeFinancialHealthScore(income, expenses, emergencySaved, investments, debts)

        val openTrades = trades.filter { it.recordKind == "TRADE" && (it.status == "OPEN" || it.status == "BREAKEVEN") }
        val floatingPnlUsd = openTrades.sumOf { tr ->
            val live = snap?.quotes?.get(tr.pair)?.last ?: tr.entryPrice
            val diff = if (tr.side == "BUY") live - tr.entryPrice else tr.entryPrice - live
            val mult = when {
                tr.pair.contains("JPY") -> 700.0
                tr.pair.contains("XAU") -> 100.0
                tr.pair.contains("BTC") || tr.pair.contains("NAS") || tr.pair.contains("US30") -> 1.0
                else -> 100_000.0
            }
            diff * tr.lotSize * mult
        }
        val paperBal = profile?.paperBalanceUsd ?: 10_000.0
        val drawdownUsed = if (floatingPnlUsd < 0 && paperBal > 0) {
            (kotlin.math.abs(floatingPnlUsd) / paperBal) * 100.0
        } else 0.0

        CockpitDashboardMetrics(
            monthlyIncome = income,
            monthlyExpenses = expenses,
            savingsRatePct = savingsRate,
            totalWallets = totalWallets,
            totalInvestments = investments,
            totalDebts = debts,
            netWorth = netWorth,
            emergencySaved = emergencySaved,
            emergencyRunwayMonths = runway,
            dailySafeToSpend = safeToSpend,
            healthScore = health,
            openPositionsCount = openTrades.size,
            floatingPnlUsd = floatingPnlUsd,
            dailyDrawdownUsedPct = drawdownUsed
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), CockpitDashboardMetrics())

    init {
        viewModelScope.launch(vmExceptionHandler) {
            repo.ensureUserProfile()
        }
        viewModelScope.launch(vmExceptionHandler) {
            localPrefs.collect { prefsVal ->
                _macroCalendar.value = runCatching {
                    marketRepo.fetchMacroCalendar(prefsVal.customBackendUrl)
                }.getOrDefault(emptyList())
            }
        }
        refreshCandles()
    }

    fun selectPairAndTimeframe(pair: String, timeframe: String = _selectedTimeframe.value) {
        _selectedPair.value = pair
        _selectedTimeframe.value = timeframe
        refreshCandles()
    }

    fun refreshCandles() {
        candleJob?.cancel()
        candleJob = viewModelScope.launch(vmExceptionHandler) {
            val pair = _selectedPair.value
            val tf = _selectedTimeframe.value
            val backend = localPrefs.value.customBackendUrl
            val (list, source) = marketRepo.fetchCandles(pair, tf, backend)
            _candlesByKey.value = _candlesByKey.value + ("$pair|$tf" to (list to source))
            if (_selectedPair.value == pair && _selectedTimeframe.value == tf) {
                _candles.value = list
                _candleFeedSource.value = source
            }
        }
    }

    fun setSharedMpesaText(text: String) {
        _sharedMpesaText.value = text
    }

    fun clearStatusBanner() {
        _statusBanner.value = null
    }

    fun setWorkspaceMode(mode: WorkspaceMode) {
        viewModelScope.launch {
            repo.updateUserSettings(mapOf("workspaceMode" to mode.name))
        }
    }

    fun setExperienceMode(mode: ExperienceMode) {
        viewModelScope.launch {
            repo.updateUserSettings(mapOf("experienceMode" to mode.name))
        }
    }

    fun setDisplayCurrency(code: String) {
        viewModelScope.launch {
            repo.updateUserSettings(mapOf("currency" to code))
        }
    }

    fun updateProfitBridge(enabled: Boolean, pct: Double) {
        viewModelScope.launch {
            val res = repo.updateUserSettings(
                mapOf(
                    "bridgeEnabled" to enabled,
                    "bridgePct" to pct.coerceIn(0.0, 100.0)
                )
            )
            if (res.isFailure) _statusBanner.value = res.exceptionOrNull()?.message
        }
    }

    fun setBiometricLock(enabled: Boolean) {
        viewModelScope.launch { prefs.setBiometricLockEnabled(enabled) }
    }

    fun saveCustomBackendUrl(url: String) {
        viewModelScope.launch {
            prefs.setCustomBackendUrl(url)
            repo.updateUserSettings(mapOf("backendUrl" to url.trim()))
            _statusBanner.value = if (url.isBlank()) "Cleared custom server URL" else "Saved Express backend endpoint"
        }
    }

    fun seedStarterWorkspace() {
        viewModelScope.launch {
            val res = repo.seedStarterKenyaWorkspace()
            _statusBanner.value = if (res.isSuccess) {
                "Kenya starter wallets, MMF, Chama & Gold Bot loaded"
            } else {
                res.exceptionOrNull()?.message ?: "Failed to load starter workspace"
            }
        }
    }

    fun addTransaction(tx: FinanceTransaction) {
        viewModelScope.launch {
            val res = repo.addTransaction(tx)
            _statusBanner.value = if (res.isSuccess) {
                "Logged ${tx.title}"
            } else {
                res.exceptionOrNull()?.message ?: "Failed to save transaction"
            }
        }
    }

    fun deleteTransaction(txId: String) {
        viewModelScope.launch {
            repo.deleteTransaction(txId)
        }
    }

    fun addWalletOrBill(item: WalletOrBill) {
        viewModelScope.launch {
            val res = repo.addWalletOrBill(item)
            if (res.isFailure) _statusBanner.value = res.exceptionOrNull()?.message
        }
    }

    fun transferBetweenWallets(fromWallet: WalletOrBill, toWallet: WalletOrBill, amount: Double, fee: Double) {
        viewModelScope.launch {
            val period = (profileState.value as? DataUiState.Success)?.data?.currentPeriod ?: "2026-12"
            repo.updateWalletBalance(fromWallet.id, fromWallet.balance - amount - fee)
            repo.updateWalletBalance(toWallet.id, toWallet.balance + amount)
            repo.addTransaction(
                FinanceTransaction(
                    txType = "TRANSFER",
                    title = "${fromWallet.title} -> ${toWallet.title}",
                    amount = amount,
                    fee = fee,
                    currency = fromWallet.currency,
                    category = "Wallet Transfer",
                    paymentMethod = fromWallet.accountType,
                    period = period,
                    recurring = false,
                    bucket = "SAVINGS",
                    walletId = fromWallet.id,
                    targetWalletId = toWallet.id
                )
            )
            _statusBanner.value = "Transferred ${fromWallet.currency} ${amount.toInt()} to ${toWallet.title}"
        }
    }

    fun reconcileWallet(walletId: String, newBalance: Double) {
        viewModelScope.launch {
            repo.updateWalletBalance(walletId, newBalance)
            _statusBanner.value = "Wallet balance reconciled"
        }
    }

    fun toggleBillPaid(bill: WalletOrBill) {
        viewModelScope.launch {
            repo.toggleBillPaid(bill.id, !bill.paid)
        }
    }

    fun deleteWalletOrBill(id: String) {
        viewModelScope.launch { repo.deleteWallet(id) }
    }

    fun addWealthItem(item: WealthItem) {
        viewModelScope.launch {
            val res = repo.addWealthItem(item)
            if (res.isFailure) _statusBanner.value = res.exceptionOrNull()?.message
        }
    }

    fun incrementWealthItem(item: WealthItem, deltaAmount: Double) {
        viewModelScope.launch {
            repo.updateWealthAmount(item.id, (item.currentAmount + deltaAmount).coerceAtLeast(0.0))
        }
    }

    fun deleteWealthItem(id: String) {
        viewModelScope.launch { repo.deleteWealthItem(id) }
    }

    fun updateEmergencyFund(newSavedKes: Double) {
        viewModelScope.launch {
            repo.updateUserSettings(mapOf("emergencySavedKes" to newSavedKes.coerceAtLeast(0.0)))
        }
    }

    fun logSignalToScorecard(setup: SignalSetup) {
        viewModelScope.launch {
            val tracked = TrackedSignal(
                pair = setup.pair,
                timeframe = setup.timeframe,
                direction = setup.direction.name,
                grade = setup.grade.label,
                entryPrice = setup.entryPrice,
                stopLoss = setup.stopLoss,
                tp1 = setup.tp1,
                tp2 = setup.tp2,
                confidence = setup.confidence.toLong(),
                status = SignalStatus.ACTIVE.name,
                feedSource = setup.feedSource.name,
                realizedR = 0.0,
                session = setup.session,
                rationale = setup.rationale,
                archetype = setup.archetype
            )
            val res = repo.trackSignal(tracked)
            _statusBanner.value = if (res.isSuccess) {
                "Logged ${setup.pair} ${setup.grade.label} setup to Scorecard"
            } else {
                res.exceptionOrNull()?.message ?: "Could not log signal"
            }
        }
    }

    fun resolveSignalOutcome(signal: TrackedSignal, newStatus: SignalStatus) {
        if (signal.isTerminal) return
        viewModelScope.launch {
            val rValue = when (newStatus) {
                SignalStatus.TP1_HIT -> 1.5
                SignalStatus.TP2_HIT -> 3.0
                SignalStatus.STOPPED_OUT -> -1.0
                SignalStatus.EXPIRED -> 0.0
                SignalStatus.ACTIVE -> 0.0
            }
            val res = repo.updateSignalOutcome(signal.id, newStatus, rValue)
            if (res.isFailure) _statusBanner.value = res.exceptionOrNull()?.message
        }
    }

    fun openPaperTradeFromSetup(setup: SignalSetup, lotSize: Double, accountMode: AccountMode) {
        viewModelScope.launch {
            val side = if (setup.direction == SignalDirection.BUY || setup.direction == SignalDirection.STRONG_BUY) "BUY" else "SELL"
            val trade = TradeOrBot(
                recordKind = "TRADE",
                pair = setup.pair,
                side = side,
                lotSize = lotSize,
                entryPrice = setup.entryPrice,
                stopLoss = setup.stopLoss,
                tp1 = setup.tp1,
                tp2 = setup.tp2,
                status = "OPEN",
                accountMode = accountMode.name,
                timeframe = setup.timeframe,
                riskPercent = 1.0,
                maxDrawdownPercent = 5.0,
                archetype = setup.archetype,
                notes = "Opened from ${setup.grade.label} Signal Radar"
            )
            val res = repo.addTradeOrBot(trade)
            _statusBanner.value = if (res.isSuccess) {
                "Opened ${side} ${lotSize} lots on ${setup.pair} (${accountMode.name})"
            } else {
                res.exceptionOrNull()?.message ?: "Failed to open trade"
            }
        }
    }

    fun moveTradeToBreakeven(trade: TradeOrBot) {
        viewModelScope.launch {
            repo.moveTradeToBreakeven(trade)
            _statusBanner.value = "${trade.pair} SL moved to Entry (Breakeven)"
        }
    }

    fun closePaperTrade(trade: TradeOrBot) {
        viewModelScope.launch {
            val snap = marketSnapshot.value
            val livePrice = snap?.quotes?.get(trade.pair)?.last ?: trade.tp1
            val diff = if (trade.side == "BUY") livePrice - trade.entryPrice else trade.entryPrice - livePrice
            val mult = when {
                trade.pair.contains("JPY") -> 700.0
                trade.pair.contains("XAU") -> 100.0
                trade.pair.contains("BTC") || trade.pair.contains("NAS") || trade.pair.contains("US30") -> 1.0
                else -> 100_000.0
            }
            val pnlUsd = diff * trade.lotSize * mult
            val usdKes = snap?.fxRatesFromUsd?.get("KES") ?: 129.45
            val profile = (profileState.value as? DataUiState.Success)?.data
            val res = repo.closeTradeWithProfitBridge(trade, livePrice, pnlUsd, usdKes, profile)
            if (res.isSuccess) {
                val routed = res.getOrDefault(0.0)
                _statusBanner.value = if (routed > 0.0) {
                    "Closed ${trade.pair}: KES ${routed.toInt()} routed via Profit Bridge!"
                } else {
                    "Closed ${trade.pair} (${if (pnlUsd >= 0) "+" else ""}${"%.2f".format(pnlUsd)} USD)"
                }
            } else {
                _statusBanner.value = res.exceptionOrNull()?.message
            }
        }
    }

    fun addCustomBot(name: String, pair: String, archetype: String, timeframe: String, riskPct: Double) {
        viewModelScope.launch {
            val bot = TradeOrBot(
                recordKind = "BOT",
                pair = pair,
                side = "BUY",
                lotSize = 0.10,
                status = "BOT_ACTIVE",
                accountMode = "PROP_CHALLENGE",
                timeframe = timeframe,
                riskPercent = riskPct,
                maxDrawdownPercent = 4.5,
                botName = name,
                archetype = archetype
            )
            repo.addTradeOrBot(bot)
            _statusBanner.value = "Deployed $name on $pair"
        }
    }

    fun toggleBot(bot: TradeOrBot) {
        viewModelScope.launch {
            val willActivate = bot.status != "BOT_ACTIVE"
            repo.toggleBotActive(bot.id, willActivate)
        }
    }

    fun deleteTradeOrBot(id: String) {
        viewModelScope.launch { repo.deleteTradeOrBot(id) }
    }

    private companion object {
        const val TAG = "CockpitVM"
    }
}
