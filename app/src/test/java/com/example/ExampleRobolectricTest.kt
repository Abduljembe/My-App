package com.example

import android.content.Context
import androidx.activity.compose.setContent
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.NjiaAiRepository
import com.example.data.firebase.NjiaFedhaRepository
import com.example.data.market.LiveMarketRepository
import com.example.data.market.SignalEngine
import com.example.data.model.FeedSource
import com.example.data.model.MarketQuote
import com.example.data.model.OhlcvCandle
import com.example.data.model.SignalGrade
import com.example.data.model.SmcZone
import com.example.data.model.TvScannerMetrics
import com.example.data.prefs.CockpitPreferences
import com.example.domain.kenya.KenyaFinanceEngine
import com.example.ui.components.CandlestickSmcChart
import com.example.ui.components.formatCurrency
import com.example.ui.components.formatFixed
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.FinanceHubScreen
import com.example.ui.screens.MarketsSignalsScreen
import com.example.ui.screens.ToolsCopilotScreen
import com.example.ui.screens.TradingCockpitScreen
import com.example.ui.theme.NjiaFedhaTheme
import com.example.viewmodel.AiCopilotViewModel
import com.example.viewmodel.CockpitViewModel
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ExampleRobolectricTest {

  @get:Rule
  val composeRule = createAndroidComposeRule<MainActivity>()

  @Test
  fun `app name matches MY app`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("MY app", appName)
  }

  @Test
  fun `main activity launches and composes without crashing`() {
    composeRule.waitForIdle()
    assertNotNull(composeRule.activity)
    assertTrue(!composeRule.activity.isFinishing)
  }

  @Test
  fun `auth screen renders cleanly when opened directly`() {
    composeRule.activity.runOnUiThread {
      composeRule.activity.setContent {
        NjiaFedhaTheme {
          AuthScreen(onAuthSuccess = {})
        }
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("google_sign_in_button").assertExists()
  }

  @Test
  fun `live market repository fetches or falls back cleanly`() = runBlocking {
    val repo = LiveMarketRepository()
    val snap = repo.fetchMarketSnapshot()
    assertEquals(13, snap.quotes.size)
    val (_, _) = repo.fetchCandles("XAU/USD", "1H")
    val calendar = repo.fetchMacroCalendar()
    assertNotNull(calendar)
  }

  @Test
  fun `formatting and signal engine handle non-finite and fallback edges safely`() {
    assertEquals("--", formatFixed(Double.NaN, 2))
    assertEquals("--", formatFixed(Double.POSITIVE_INFINITY, -3))
    assertEquals("KES 0", formatCurrency(Double.NaN, "KES", -1))

    val quote = MarketQuote(
      pair = "XAU/USD",
      bid = 2648.0,
      ask = 2648.5,
      last = 2648.25,
      changePct = 0.45,
      decimals = 2,
      feedSource = FeedSource.FALLBACK,
      archetype = "Gold Macro",
      updatedEpochMs = System.currentTimeMillis(),
      sourceLabel = "Fallback",
      tvMetrics1h = null
    )
    val fallbackSignal = SignalEngine.analyzePair(quote, emptyList(), "1H", FeedSource.FALLBACK, emptyList())
    assertEquals(SignalGrade.C, fallbackSignal.grade)
    assertTrue(fallbackSignal.entryPrice.isFinite())
    assertTrue(fallbackSignal.stopLoss.isFinite())
    assertTrue(fallbackSignal.tp1.isFinite())

    val parsed = KenyaFinanceEngine.parseMpesaSms(
      "UKL891XZ2P Confirmed. Ksh3,500.00 paid to KPLC PREPAID on 7/12/26 at 4:15 PM. New M-PESA balance is Ksh44,977.00. Transaction cost, Ksh23.00."
    )
    assertNotNull(parsed)
    assertEquals("UKL891XZ2P", parsed?.refCode)
    assertEquals(3500.0, parsed?.amountKes ?: 0.0, 0.01)
    assertFalse(KenyaFinanceEngine.calculateKenyaPaye(180_000.0).netSalaryKes <= 0.0)
  }

  @Test
  fun `chart handles NaN infinity single candle and empty state without crashing`() {
    val badAndSingle = listOf(
      OhlcvCandle(1000L, Double.NaN, 100.0, 99.0, 99.5, 10.0),
      OhlcvCandle(2000L, 100.0, 101.0, 99.5, 100.5, 15.0)
    )
    val badZones = listOf(
      SmcZone("Bad zone", Double.NaN, Double.POSITIVE_INFINITY, true, "FVG")
    )

    composeRule.activity.runOnUiThread {
      composeRule.activity.setContent {
        NjiaFedhaTheme {
          CandlestickSmcChart(
            candles = badAndSingle,
            smcZones = badZones,
            entryPrice = Double.NaN,
            stopLoss = 99.0,
            tp1 = Double.POSITIVE_INFINITY,
            tp2 = 102.0,
            decimals = -2
          )
        }
      }
    }
    composeRule.waitForIdle()

    composeRule.activity.runOnUiThread {
      composeRule.activity.setContent {
        NjiaFedhaTheme {
          CandlestickSmcChart(
            candles = emptyList(),
            smcZones = emptyList(),
            entryPrice = 100.0,
            stopLoss = 99.0,
            tp1 = 101.0,
            tp2 = 102.0,
            decimals = 2
          )
        }
      }
    }
    composeRule.waitForIdle()
  }

  @Test
  fun `viewModel and all screens and tabs compose cleanly with chart data`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    if (FirebaseApp.getApps(context).isEmpty()) {
      FirebaseApp.initializeApp(context)
    }
    val dbId = context.getString(R.string.firestore_database_id)
    val db = FirebaseFirestore.getInstance(dbId)
    val vm = CockpitViewModel(
      repo = NjiaFedhaRepository(db),
      marketRepo = LiveMarketRepository(),
      prefs = CockpitPreferences(context),
      currentUserId = "test-user-123"
    )
    val aiVm = AiCopilotViewModel(NjiaAiRepository())

    val sampleCandles = (0 until 40).map { i ->
      OhlcvCandle(i * 3600_000L, 2630.0 + i * 0.4, 2635.0 + i * 0.4, 2628.0 + i * 0.4, 2633.0 + i * 0.4, 1500.0)
    }
    val sampleQuote = MarketQuote(
      pair = "XAU/USD",
      bid = 2648.0,
      ask = 2648.5,
      last = 2648.25,
      changePct = 0.45,
      decimals = 2,
      feedSource = FeedSource.TV_LIVE,
      archetype = "Gold Macro",
      updatedEpochMs = System.currentTimeMillis(),
      sourceLabel = "TradingView (OANDA:XAUUSD)",
      tvMetrics1h = TvScannerMetrics(0.65, 61.0, 1.2, 28.0, 12.0, 2640.0, 2630.0, 2600.0, 2660.0, 2620.0)
    )
    val sampleSetup = SignalEngine.analyzePair(sampleQuote, sampleCandles, "1H", FeedSource.TV_LIVE, emptyList())

    composeRule.activity.runOnUiThread {
      composeRule.activity.setContent {
        NjiaFedhaTheme {
          CandlestickSmcChart(
            candles = sampleCandles,
            smcZones = sampleSetup.smcZones,
            entryPrice = sampleSetup.entryPrice,
            stopLoss = sampleSetup.stopLoss,
            tp1 = sampleSetup.tp1,
            tp2 = sampleSetup.tp2,
            decimals = 2
          )
        }
      }
    }
    composeRule.waitForIdle()

    composeRule.activity.runOnUiThread {
      composeRule.activity.setContent {
        NjiaFedhaTheme {
          DashboardScreen(viewModel = vm, onOpenSignalsChart = {}, onNavigateToFinanceMpesa = {})
        }
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("workspace_trading").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("workspace_all").performClick()
    composeRule.waitForIdle()

    composeRule.activity.runOnUiThread {
      composeRule.activity.setContent {
        NjiaFedhaTheme {
          MarketsSignalsScreen(viewModel = vm)
        }
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("tab_signal_scorecard").performClick()
    composeRule.waitForIdle()

    composeRule.activity.runOnUiThread {
      composeRule.activity.setContent {
        NjiaFedhaTheme {
          FinanceHubScreen(viewModel = vm, aiViewModel = aiVm)
        }
      }
    }
    composeRule.waitForIdle()
    for (idx in 1..3) {
      composeRule.onNodeWithTag("finance_subtab_$idx").performClick()
      composeRule.waitForIdle()
    }

    composeRule.activity.runOnUiThread {
      composeRule.activity.setContent {
        NjiaFedhaTheme {
          TradingCockpitScreen(viewModel = vm)
        }
      }
    }
    composeRule.waitForIdle()
    for (idx in 1..2) {
      composeRule.onNodeWithTag("trading_subtab_$idx").performClick()
      composeRule.waitForIdle()
    }

    composeRule.activity.runOnUiThread {
      composeRule.activity.setContent {
        NjiaFedhaTheme {
          ToolsCopilotScreen(viewModel = vm, aiViewModel = aiVm, onSignedOut = {})
        }
      }
    }
    composeRule.waitForIdle()
    for (idx in 1..2) {
      composeRule.onNodeWithTag("tools_subtab_$idx").performClick()
      composeRule.waitForIdle()
    }
  }
}
