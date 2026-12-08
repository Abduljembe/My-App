package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CandlestickChart
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.ai.NjiaAiRepository
import com.example.data.firebase.NjiaFedhaRepository
import com.example.data.firebase.attemptAutoSignIn
import com.example.data.firebase.authStateFlow
import com.example.data.firebase.configureAppCheck
import com.example.data.market.LiveMarketRepository
import com.example.data.prefs.BiometricVaultHelper
import com.example.data.prefs.CockpitPreferences
import com.example.ui.components.CockpitCard
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.FinanceHubScreen
import com.example.ui.screens.MarketsSignalsScreen
import com.example.ui.screens.ToolsCopilotScreen
import com.example.ui.screens.TradingCockpitScreen
import com.example.ui.theme.BearishRed
import com.example.ui.theme.CockpitCanvas
import com.example.ui.theme.CockpitCard
import com.example.ui.theme.CockpitDeepWell
import com.example.ui.theme.ElectricTeal
import com.example.ui.theme.NjiaFedhaTheme
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.AiCopilotViewModel
import com.example.viewmodel.CockpitViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

const val ROUTE_DASHBOARD = "dashboard"
const val ROUTE_MARKETS = "markets"
const val ROUTE_FINANCE = "finance"
const val ROUTE_TRADING = "trading"
const val ROUTE_TOOLS = "tools"

private data class NavTab(
    val route: String,
    val labelRes: Int,
    val icon: ImageVector
)

private val cockpitTabs = listOf(
    NavTab(ROUTE_DASHBOARD, R.string.nav_dashboard, Icons.Filled.Dashboard),
    NavTab(ROUTE_MARKETS, R.string.nav_markets, Icons.Filled.CandlestickChart),
    NavTab(ROUTE_FINANCE, R.string.nav_finance, Icons.Filled.AccountBalanceWallet),
    NavTab(ROUTE_TRADING, R.string.nav_trading, Icons.Filled.SmartToy),
    NavTab(ROUTE_TOOLS, R.string.nav_tools, Icons.Filled.AutoAwesome)
)

class MainActivity : ComponentActivity() {
    private var incomingSharedText = mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Mandatory Step 1: Configure Firebase App Check with launch intent before UI or ViewModels
        configureAppCheck(this, intent)
        extractSharedMpesaText(intent)

        enableEdgeToEdge()
        setContent {
            NjiaFedhaTheme {
                AppRoot(
                    sharedText = incomingSharedText.value,
                    onConsumeSharedText = { incomingSharedText.value = "" }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractSharedMpesaText(intent)
    }

    private fun extractSharedMpesaText(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val shared = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            if (shared.isNotBlank()) {
                incomingSharedText.value = shared
            }
        }
    }
}

@Composable
private fun AppRoot(
    sharedText: String,
    onConsumeSharedText: () -> Unit
) {
    val auth = Firebase.auth
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        if (auth.currentUser == null) {
            val cm = CredentialManager.create(context)
            attemptAutoSignIn(
                context = context,
                credentialManager = cm,
                onAuthSuccess = {},
                onUnauthenticated = {},
                scope = scope
            )
        }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        val uid = user.uid
        key(uid) {
            AuthenticatedCockpitShell(
                currentUserId = uid,
                sharedText = sharedText,
                onConsumeSharedText = onConsumeSharedText
            )
        }
    }
}

@Composable
private fun AuthenticatedCockpitShell(
    currentUserId: String,
    sharedText: String,
    onConsumeSharedText: () -> Unit
) {
    val cockpitVm: CockpitViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) { "APPLICATION_KEY missing" }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                CockpitViewModel(
                    repo = NjiaFedhaRepository(db),
                    marketRepo = LiveMarketRepository(),
                    prefs = CockpitPreferences(app),
                    currentUserId = currentUserId
                )
            }
        }
    )

    val aiVm: AiCopilotViewModel = viewModel(
        key = "ai_$currentUserId",
        factory = viewModelFactory {
            initializer { AiCopilotViewModel(NjiaAiRepository()) }
        }
    )

    val localPrefs by cockpitVm.localPrefs.collectAsStateWithLifecycle()
    var vaultUnlocked by remember { mutableStateOf(true) }
    var vaultError by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current

    // Enforce Biometric Lock if user toggled it on
    LaunchedEffect(localPrefs.biometricLockEnabled) {
        if (localPrefs.biometricLockEnabled) {
            vaultUnlocked = false
            BiometricVaultHelper.authenticate(
                context = context,
                onSuccess = {
                    vaultUnlocked = true
                    vaultError = null
                },
                onError = { err ->
                    vaultError = err
                }
            )
        } else {
            vaultUnlocked = true
        }
    }

    if (!vaultUnlocked) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CockpitCanvas)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            CockpitCard {
                Icon(Icons.Filled.Lock, contentDescription = null, tint = ElectricTeal, modifier = Modifier.size(36.dp))
                Spacer(Modifier.height(10.dp))
                Text("MY app Vault Locked", color = TextPrimary, fontWeight = FontWeight.Bold)
                Text("Verify your biometrics to open wallets and trading tools.", color = TextSecondary)
                if (!vaultError.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(vaultError!!, color = BearishRed)
                }
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = {
                        BiometricVaultHelper.authenticate(
                            context = context,
                            onSuccess = { vaultUnlocked = true; vaultError = null },
                            onError = { vaultError = it }
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricTeal, contentColor = CockpitDeepWell)
                ) {
                    Text("Unlock Vault", fontWeight = FontWeight.Bold)
                }
            }
        }
        return
    }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_DASHBOARD
    val snackbarHostState = remember { SnackbarHostState() }
    val statusBanner by cockpitVm.statusBanner.collectAsStateWithLifecycle()
    var financeInitialTab by remember { mutableIntStateOf(0) }

    LaunchedEffect(statusBanner) {
        val msg = statusBanner
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            cockpitVm.clearStatusBanner()
        }
    }

    LaunchedEffect(sharedText) {
        if (sharedText.isNotBlank()) {
            cockpitVm.setSharedMpesaText(sharedText)
            financeInitialTab = 0
            navController.navigate(ROUTE_FINANCE) { launchSingleTop = true }
            onConsumeSharedText()
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(CockpitCanvas)) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = CockpitCanvas,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(containerColor = CockpitCard) {
                        cockpitTabs.forEach { tab ->
                            NavigationBarItem(
                                selected = currentRoute == tab.route,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(ROUTE_DASHBOARD) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(tab.icon, contentDescription = stringResource(tab.labelRes)) },
                                label = { Text(stringResource(tab.labelRes), maxLines = 1) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = ElectricTeal,
                                    selectedTextColor = ElectricTeal,
                                    indicatorColor = ElectricTeal.copy(alpha = 0.16f),
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary
                                )
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = CockpitCard,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(vertical = 12.dp)
                        ) {
                            cockpitTabs.forEach { tab ->
                                NavigationRailItem(
                                    selected = currentRoute == tab.route,
                                    onClick = {
                                        navController.navigate(tab.route) {
                                            popUpTo(ROUTE_DASHBOARD) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    icon = { Icon(tab.icon, contentDescription = stringResource(tab.labelRes)) },
                                    label = { Text(stringResource(tab.labelRes)) },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = ElectricTeal,
                                        selectedTextColor = ElectricTeal,
                                        indicatorColor = ElectricTeal.copy(alpha = 0.16f),
                                        unselectedIconColor = TextSecondary,
                                        unselectedTextColor = TextSecondary
                                    )
                                )
                            }
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_DASHBOARD
                    ) {
                        composable(ROUTE_DASHBOARD) {
                            DashboardScreen(
                                viewModel = cockpitVm,
                                onOpenSignalsChart = { pair ->
                                    cockpitVm.selectPairAndTimeframe(pair)
                                    navController.navigate(ROUTE_MARKETS) { launchSingleTop = true }
                                },
                                onNavigateToFinanceMpesa = {
                                    financeInitialTab = 0
                                    navController.navigate(ROUTE_FINANCE) { launchSingleTop = true }
                                }
                            )
                        }
                        composable(ROUTE_MARKETS) {
                            MarketsSignalsScreen(viewModel = cockpitVm)
                        }
                        composable(ROUTE_FINANCE) {
                            FinanceHubScreen(
                                viewModel = cockpitVm,
                                aiViewModel = aiVm,
                                initialSubTab = financeInitialTab
                            )
                        }
                        composable(ROUTE_TRADING) {
                            TradingCockpitScreen(viewModel = cockpitVm)
                        }
                        composable(ROUTE_TOOLS) {
                            ToolsCopilotScreen(
                                viewModel = cockpitVm,
                                aiViewModel = aiVm,
                                onSignedOut = {}
                            )
                        }
                    }
                }
            }
        }
    }
}
