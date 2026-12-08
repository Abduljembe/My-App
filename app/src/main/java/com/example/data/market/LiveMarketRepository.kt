package com.example.data.market

import android.util.Log
import com.example.data.model.FeedSource
import com.example.data.model.MacroNewsEvent
import com.example.data.model.MarketQuote
import com.example.data.model.OhlcvCandle
import com.example.data.model.ServerAuditSummary
import com.example.data.model.TrackedSignal
import com.example.data.model.TvScannerMetrics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs

private const val TAG = "LiveMarketRepo"
private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

data class MarketSnapshot(
    val quotes: Map<String, MarketQuote>,
    val fxRatesFromUsd: Map<String, Double>,
    val fxLive: Boolean,
    val tvScannerLive: Boolean,
    val primaryFeedLabel: String,
    val lastUpdatedMs: Long
)

class LiveMarketRepository {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    val supportedPairs = listOf(
        "XAU/USD",
        "EUR/USD",
        "GBP/USD",
        "USD/JPY",
        "GBP/JPY",
        "EUR/JPY",
        "AUD/USD",
        "USD/CAD",
        "USD/CHF",
        "USD/KES",
        "NAS100",
        "US30",
        "BTC/USD"
    )

    private val baselinePrices = mapOf(
        "XAU/USD" to Pair(2648.40, 2),
        "EUR/USD" to Pair(1.0548, 4),
        "GBP/USD" to Pair(1.2735, 4),
        "USD/JPY" to Pair(150.42, 2),
        "GBP/JPY" to Pair(191.55, 2),
        "EUR/JPY" to Pair(158.65, 2),
        "AUD/USD" to Pair(0.6425, 4),
        "USD/CAD" to Pair(1.4120, 4),
        "USD/CHF" to Pair(0.8812, 4),
        "USD/KES" to Pair(129.45, 2),
        "NAS100" to Pair(21340.5, 1),
        "US30" to Pair(44680.0, 1),
        "BTC/USD" to Pair(99250.0, 1)
    )

    private val archetypes = mapOf(
        "XAU/USD" to "Gold Macro",
        "EUR/USD" to "G10 Core FX",
        "GBP/USD" to "G10 Core FX",
        "USD/JPY" to "JPY Carry",
        "GBP/JPY" to "JPY Carry",
        "EUR/JPY" to "JPY Carry",
        "AUD/USD" to "Commodity FX",
        "USD/CAD" to "Commodity FX",
        "USD/CHF" to "Safe-Haven FX",
        "USD/KES" to "Kenya Macro FX",
        "NAS100" to "US Index",
        "US30" to "US Index",
        "BTC/USD" to "Crypto Momentum"
    )

    private val tvForexTickers = mapOf(
        "FX:EURUSD" to "EUR/USD",
        "FX:GBPUSD" to "GBP/USD",
        "FX:USDJPY" to "USD/JPY",
        "FX:GBPJPY" to "GBP/JPY",
        "FX:EURJPY" to "EUR/JPY",
        "FX:AUDUSD" to "AUD/USD",
        "FX:USDCAD" to "USD/CAD",
        "FX:USDCHF" to "USD/CHF",
        "FX_IDC:USDKES" to "USD/KES"
    )

    private val tvCfdTickers = mapOf(
        "OANDA:XAUUSD" to "XAU/USD",
        "TVC:GOLD" to "XAU/USD",
        "PEPPERSTONE:NAS100" to "NAS100",
        "CAPITALCOM:US100" to "NAS100",
        "TVC:NDX" to "NAS100",
        "PEPPERSTONE:US30" to "US30",
        "CAPITALCOM:US30" to "US30",
        "TVC:DJI" to "US30"
    )

    private val tvCryptoTickers = mapOf(
        "BINANCE:BTCUSDT" to "BTC/USD"
    )

    private val yahooSymbols = mapOf(
        "XAU/USD" to "GC=F",
        "EUR/USD" to "EURUSD=X",
        "GBP/USD" to "GBPUSD=X",
        "USD/JPY" to "USDJPY=X",
        "GBP/JPY" to "GBPJPY=X",
        "EUR/JPY" to "EURJPY=X",
        "AUD/USD" to "AUDUSD=X",
        "USD/CAD" to "USDCAD=X",
        "USD/CHF" to "USDCHF=X",
        "USD/KES" to "KES=X",
        "NAS100" to "NQ=F",
        "US30" to "YM=F",
        "BTC/USD" to "BTC-USD"
    )

    fun observeLiveMarket(customBackendUrl: String = ""): Flow<MarketSnapshot> = flow {
        while (true) {
            emit(fetchMarketSnapshot(customBackendUrl))
            delay(10_000L)
        }
    }

    suspend fun fetchMarketSnapshot(customBackendUrl: String = ""): MarketSnapshot =
        withContext(Dispatchers.IO) {
            coroutineScope {
                val now = System.currentTimeMillis()
                val fxDeferred = async { fetchLiveFxRates() }
                val backendDeferred = async {
                    if (customBackendUrl.isNotBlank()) fetchFromCustomBackend(customBackendUrl) else emptyMap()
                }
                val tvForexDeferred = async { fetchTradingViewScan("forex", tvForexTickers, now) }
                val tvCfdDeferred = async { fetchTradingViewScan("cfd", tvCfdTickers, now) }
                val tvCryptoDeferred = async { fetchTradingViewScan("crypto", tvCryptoTickers, now) }
                val binanceDeferred = async { fetchBinance24hTickers() }

                val (fxRates, fxLive) = fxDeferred.await()
                val backendQuotes = backendDeferred.await()
                val tvQuotes = buildMap {
                    putAll(tvCfdDeferred.await())
                    putAll(tvForexDeferred.await())
                    putAll(tvCryptoDeferred.await())
                }
                val binanceTickers = binanceDeferred.await()

                val quoteMap = linkedMapOf<String, MarketQuote>()
                supportedPairs.forEach { pair ->
                    val (fallbackPrice, decimals) = baselinePrices[pair] ?: Pair(1.0, 4)
                    val archetype = archetypes[pair] ?: "Global Macro"

                    val backendQuote = backendQuotes[pair]
                    val tvQuote = tvQuotes[pair]
                    if (backendQuote != null) {
                        quoteMap[pair] = backendQuote.copy(
                            tvMetrics = tvQuote?.tvMetrics,
                            tvMetrics1h = tvQuote?.tvMetrics1h
                        )
                    } else if (tvQuote != null) {
                        quoteMap[pair] = tvQuote
                    } else {
                        val binanceTick = when (pair) {
                            "BTC/USD" -> binanceTickers["BTCUSDT"]
                            "XAU/USD" -> binanceTickers["PAXGUSDT"]
                            "EUR/USD" -> binanceTickers["EURUSDT"]
                            else -> null
                        }
                        val erPrice = when (pair) {
                            "EUR/USD" -> fxRates["EUR"]?.let { 1.0 / it }
                            "GBP/USD" -> fxRates["GBP"]?.let { 1.0 / it }
                            "USD/JPY" -> fxRates["JPY"]
                            "GBP/JPY" -> if (fxRates["JPY"] != null && fxRates["GBP"] != null) fxRates["JPY"]!! / fxRates["GBP"]!! else null
                            "EUR/JPY" -> if (fxRates["JPY"] != null && fxRates["EUR"] != null) fxRates["JPY"]!! / fxRates["EUR"]!! else null
                            "AUD/USD" -> fxRates["AUD"]?.let { 1.0 / it }
                            "USD/CAD" -> fxRates["CAD"]
                            "USD/CHF" -> fxRates["CHF"]
                            "USD/KES" -> fxRates["KES"]
                            else -> null
                        }

                        val livePrice = binanceTick?.first ?: if (fxLive) erPrice else null
                        val liveChangePct = binanceTick?.second ?: 0.0
                        val isLive = livePrice != null && livePrice.isFinite() && livePrice > 0.0
                        val price = if (isLive) livePrice else fallbackPrice
                        val spread = spreadFor(price, decimals)
                        val sourceName = when {
                            binanceTick != null -> "Binance Spot 24h"
                            isLive -> "OpenER FX"
                            else -> "Offline Baseline"
                        }

                        quoteMap[pair] = MarketQuote(
                            pair = pair,
                            bid = price - spread / 2.0,
                            ask = price + spread / 2.0,
                            last = price,
                            changePct = liveChangePct,
                            decimals = decimals,
                            feedSource = if (isLive) FeedSource.LIVE_OHLCV else FeedSource.FALLBACK,
                            archetype = archetype,
                            updatedEpochMs = now,
                            sourceLabel = sourceName
                        )
                    }
                }

                val tvLiveCount = quoteMap.values.count { it.feedSource == FeedSource.TV_LIVE }
                val feedLabel = when {
                    backendQuotes.isNotEmpty() -> "Express + TradingView"
                    tvLiveCount > 0 -> "TradingView Scanner ($tvLiveCount/${supportedPairs.size})"
                    fxLive -> "Binance + OpenER FX"
                    else -> "Offline Fallback"
                }

                MarketSnapshot(
                    quotes = quoteMap,
                    fxRatesFromUsd = fxRates,
                    fxLive = fxLive || tvLiveCount > 0,
                    tvScannerLive = tvLiveCount > 0 || backendQuotes.isNotEmpty(),
                    primaryFeedLabel = feedLabel,
                    lastUpdatedMs = now
                )
            }
        }

    suspend fun fetchCandles(
        pair: String,
        timeframe: String,
        customBackendUrl: String = ""
    ): Pair<List<OhlcvCandle>, FeedSource> = withContext(Dispatchers.IO) {
        if (customBackendUrl.isNotBlank()) {
            val remote = fetchRemoteHistory(customBackendUrl, pair, timeframe)
            if (remote.isNotEmpty()) return@withContext remote to FeedSource.TV_LIVE
        }

        val binanceSymbol = when (pair) {
            "BTC/USD" -> "BTCUSDT"
            "XAU/USD" -> "PAXGUSDT"
            else -> null
        }
        if (binanceSymbol != null) {
            val interval = when (timeframe) {
                "15m" -> "15m"
                "1H" -> "1h"
                "4H" -> "4h"
                "1D" -> "1d"
                else -> "1h"
            }
            val klines = fetchBinanceKlines(binanceSymbol, interval)
            if (klines.isNotEmpty()) {
                return@withContext klines to FeedSource.LIVE_OHLCV
            }
        }

        val yahooSym = yahooSymbols[pair]
        if (yahooSym != null) {
            val yahooCandles = fetchYahooCandles(yahooSym, timeframe)
            if (yahooCandles.isNotEmpty()) {
                return@withContext yahooCandles to FeedSource.LIVE_OHLCV
            }
        }

        emptyList<OhlcvCandle>() to FeedSource.FALLBACK
    }

    suspend fun fetchMacroCalendar(customBackendUrl: String = ""): List<MacroNewsEvent> =
        withContext(Dispatchers.IO) {
            if (customBackendUrl.isNotBlank()) {
                val backendEvents = fetchRemoteMacroCalendar(customBackendUrl)
                if (backendEvents.isNotEmpty()) return@withContext backendEvents
            }
            fetchForexFactoryCalendar()
        }

    suspend fun fetchServerAuditSummary(
        customBackendUrl: String,
        localSignals: List<TrackedSignal>
    ): ServerAuditSummary = withContext(Dispatchers.IO) {
        if (customBackendUrl.isNotBlank()) {
            val remote = fetchRemoteLeaderboard(customBackendUrl)
            if (remote != null) return@withContext remote
        }
        computeLocalAuditSummary(localSignals, hasBackendConfigured = customBackendUrl.isNotBlank())
    }

    fun computeLocalAuditSummary(
        signals: List<TrackedSignal>,
        hasBackendConfigured: Boolean = false
    ): ServerAuditSummary {
        val resolved = signals.filter {
            it.status == "TP1_HIT" || it.status == "TP2_HIT" || it.status == "STOPPED_OUT"
        }
        if (resolved.isEmpty()) {
            val activeCount = signals.count { it.status == "ACTIVE" }
            val statusMsg = if (hasBackendConfigured) {
                "Express endpoint unreachable · $activeCount active local setups"
            } else {
                "Local Firestore Scorecard ($activeCount active · resolve trades to grade)"
            }
            return ServerAuditSummary(0, 0.0, 0.0, 0.0, 0.0, statusMsg, isRemoteBackend = false)
        }
        val wins = resolved.count { it.status == "TP1_HIT" || it.status == "TP2_HIT" }
        val tp2s = resolved.count { it.status == "TP2_HIT" }
        val winRate = (wins.toDouble() / resolved.size) * 100.0
        val tp2Rate = (tp2s.toDouble() / resolved.size) * 100.0
        val grossWinR = resolved.filter { it.realizedR > 0 }.sumOf { it.realizedR }
        val grossLossR = abs(resolved.filter { it.realizedR < 0 }.sumOf { it.realizedR })
        val pf = if (grossLossR > 0.0) grossWinR / grossLossR else grossWinR.coerceAtLeast(1.0)
        val totalR = resolved.sumOf { it.realizedR }
        return ServerAuditSummary(
            totalGraded = resolved.size,
            winRatePct = (kotlin.math.round(winRate * 10.0) / 10.0),
            tp2RatePct = (kotlin.math.round(tp2Rate * 10.0) / 10.0),
            profitFactor = (kotlin.math.round(pf * 100.0) / 100.0),
            totalR = (kotlin.math.round(totalR * 10.0) / 10.0),
            daemonStatus = "Live Local Scorecard (${resolved.size} graded in Firestore)",
            isRemoteBackend = false
        )
    }

    private fun fetchTradingViewScan(
        market: String,
        tickerMap: Map<String, String>,
        nowMs: Long
    ): Map<String, MarketQuote> {
        val results = mutableMapOf<String, MarketQuote>()
        return try {
            val columns = JSONArray(
                listOf(
                    "close", "change",
                    "Recommend.All", "RSI", "MACD.macd", "MACD.signal", "ADX", "ATR", "EMA20", "EMA50", "EMA200", "BB.upper", "BB.lower",
                    "Recommend.All|60", "RSI|60", "MACD.macd|60", "MACD.signal|60", "ADX|60", "ATR|60", "EMA20|60", "EMA50|60", "EMA200|60", "BB.upper|60", "BB.lower|60"
                )
            )
            val payload = JSONObject().apply {
                put("symbols", JSONObject().apply {
                    put("tickers", JSONArray(tickerMap.keys.toList()))
                    put("query", JSONObject().apply { put("types", JSONArray()) })
                })
                put("columns", columns)
            }
            val req = Request.Builder()
                .url("https://scanner.tradingview.com/$market/scan")
                .header("User-Agent", "Mozilla/5.0")
                .header("Origin", "https://www.tradingview.com")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    Log.w(TAG, "TradingView $market scan HTTP ${resp.code}")
                    return results
                }
                val root = JSONObject(resp.body?.string().orEmpty())
                val dataArr = root.optJSONArray("data") ?: return results
                for (i in 0 until dataArr.length()) {
                    val row = dataArr.optJSONObject(i) ?: continue
                    val symbol = row.optString("s")
                    val pair = tickerMap[symbol] ?: continue
                    if (results.containsKey(pair)) continue
                    val d = row.optJSONArray("d") ?: continue
                    val close = d.optFinite(0) ?: continue
                    if (close <= 0.0) continue

                    val changePct = d.optFinite(1) ?: 0.0
                    val dailyMetrics = TvScannerMetrics(
                        recommendAll = d.optFinite(2) ?: 0.0,
                        rsi14 = d.optFinite(3),
                        macdHist = d.optFinite(4)?.let { m -> d.optFinite(5)?.let { sig -> m - sig } },
                        adx14 = d.optFinite(6),
                        atr14 = d.optFinite(7),
                        ema20 = d.optFinite(8),
                        ema50 = d.optFinite(9),
                        ema200 = d.optFinite(10),
                        bbUpper = d.optFinite(11),
                        bbLower = d.optFinite(12)
                    )
                    val h1Metrics = TvScannerMetrics(
                        recommendAll = d.optFinite(13) ?: dailyMetrics.recommendAll,
                        rsi14 = d.optFinite(14) ?: dailyMetrics.rsi14,
                        macdHist = d.optFinite(15)?.let { m -> d.optFinite(16)?.let { sig -> m - sig } }
                            ?: dailyMetrics.macdHist,
                        adx14 = d.optFinite(17) ?: dailyMetrics.adx14,
                        atr14 = d.optFinite(18) ?: dailyMetrics.atr14,
                        ema20 = d.optFinite(19) ?: dailyMetrics.ema20,
                        ema50 = d.optFinite(20) ?: dailyMetrics.ema50,
                        ema200 = d.optFinite(21) ?: dailyMetrics.ema200,
                        bbUpper = d.optFinite(22) ?: dailyMetrics.bbUpper,
                        bbLower = d.optFinite(23) ?: dailyMetrics.bbLower
                    )

                    val decimals = baselinePrices[pair]?.second ?: 4
                    val spread = spreadFor(close, decimals)
                    results[pair] = MarketQuote(
                        pair = pair,
                        bid = close - spread / 2.0,
                        ask = close + spread / 2.0,
                        last = close,
                        changePct = changePct,
                        decimals = decimals,
                        feedSource = FeedSource.TV_LIVE,
                        archetype = archetypes[pair] ?: "Global Macro",
                        updatedEpochMs = nowMs,
                        sourceLabel = "TradingView ($symbol)",
                        tvMetrics = dailyMetrics,
                        tvMetrics1h = h1Metrics
                    )
                }
                results
            }
        } catch (e: Exception) {
            Log.w(TAG, "TradingView $market scan unavailable: ${e.message}")
            results
        }
    }

    private fun fetchYahooCandles(symbol: String, timeframe: String): List<OhlcvCandle> {
        val (interval, range) = when (timeframe) {
            "15m" -> "15m" to "5d"
            "1H" -> "60m" to "1mo"
            "4H" -> "60m" to "1mo"
            else -> "1d" to "6mo"
        }
        return try {
            val encodedSym = URLEncoder.encode(symbol, "UTF-8")
            val req = Request.Builder()
                .url("https://query1.finance.yahoo.com/v8/finance/chart/$encodedSym?interval=$interval&range=$range")
                .header("User-Agent", "Mozilla/5.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val root = JSONObject(resp.body?.string().orEmpty())
                val result = root.optJSONObject("chart")?.optJSONArray("result")?.optJSONObject(0)
                    ?: return emptyList()
                val timestamps = result.optJSONArray("timestamp") ?: return emptyList()
                val quote = result.optJSONObject("indicators")?.optJSONArray("quote")?.optJSONObject(0)
                    ?: return emptyList()
                val opens = quote.optJSONArray("open") ?: return emptyList()
                val highs = quote.optJSONArray("high") ?: return emptyList()
                val lows = quote.optJSONArray("low") ?: return emptyList()
                val closes = quote.optJSONArray("close") ?: return emptyList()
                val volumes = quote.optJSONArray("volume")

                val rawCandles = buildList {
                    for (i in 0 until timestamps.length()) {
                        val o = opens.optFinite(i) ?: continue
                        val h = highs.optFinite(i) ?: continue
                        val l = lows.optFinite(i) ?: continue
                        val c = closes.optFinite(i) ?: continue
                        if (o <= 0 || h <= 0 || l <= 0 || c <= 0) continue
                        val v = volumes?.optFinite(i) ?: 0.0
                        val ts = timestamps.optLong(i, 0L)
                        if (ts > 0L) add(OhlcvCandle(ts * 1000L, o, h, l, c, v))
                    }
                }
                if (timeframe == "4H" && rawCandles.size >= 8) {
                    rawCandles.chunked(4).map { group ->
                        OhlcvCandle(
                            timestampMs = group.first().timestampMs,
                            open = group.first().open,
                            high = group.maxOf { it.high },
                            low = group.minOf { it.low },
                            close = group.last().close,
                            volume = group.sumOf { it.volume }
                        )
                    }.takeLast(72)
                } else {
                    rawCandles.takeLast(72)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Yahoo OHLCV unavailable for $symbol: ${e.message}")
            emptyList()
        }
    }

    private fun fetchLiveFxRates(): Pair<Map<String, Double>, Boolean> {
        val defaultRates = mapOf(
            "USD" to 1.0,
            "KES" to 129.45,
            "EUR" to 0.9480,
            "GBP" to 0.7852,
            "TZS" to 2645.0,
            "UGX" to 3685.0,
            "JPY" to 150.42,
            "AUD" to 1.556,
            "CAD" to 1.412,
            "CHF" to 0.8812
        )
        return try {
            val req = Request.Builder().url("https://open.er-api.com/v6/latest/USD").build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return defaultRates to false
                val ratesObj = JSONObject(resp.body?.string().orEmpty()).optJSONObject("rates")
                    ?: return defaultRates to false
                val map = defaultRates.toMutableMap()
                listOf("KES", "EUR", "GBP", "TZS", "UGX", "JPY", "AUD", "CAD", "CHF").forEach { code ->
                    val v = ratesObj.optDouble(code, -1.0)
                    if (v > 0.0) map[code] = v
                }
                map to true
            }
        } catch (e: Exception) {
            Log.w(TAG, "Live FX fetch fallback: ${e.message}")
            defaultRates to false
        }
    }

    private fun fetchBinance24hTickers(): Map<String, Pair<Double, Double>> {
        val symbols = listOf("BTCUSDT", "PAXGUSDT", "EURUSDT")
        val results = mutableMapOf<String, Pair<Double, Double>>()
        return try {
            val encoded = "[\"${symbols.joinToString("\",\"")}\"]"
            val req = Request.Builder()
                .url("https://api.binance.com/api/v3/ticker/24hr?symbols=$encoded")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return results
                val arr = JSONArray(resp.body?.string().orEmpty())
                for (i in 0 until arr.length()) {
                    val item = arr.getJSONObject(i)
                    val sym = item.optString("symbol")
                    val price = item.optString("lastPrice").toDoubleOrNull()
                    val pct = item.optString("priceChangePercent").toDoubleOrNull() ?: 0.0
                    if (sym.isNotBlank() && price != null && price > 0.0) {
                        results[sym] = price to pct
                    }
                }
                results
            }
        } catch (e: Exception) {
            Log.w(TAG, "Binance 24h ticker unavailable: ${e.message}")
            results
        }
    }

    private fun fetchBinanceKlines(symbol: String, interval: String): List<OhlcvCandle> {
        return try {
            val req = Request.Builder()
                .url("https://api.binance.com/api/v3/klines?symbol=$symbol&interval=$interval&limit=72")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val arr = JSONArray(resp.body?.string().orEmpty())
                buildList {
                    for (i in 0 until arr.length()) {
                        val row = arr.optJSONArray(i) ?: continue
                        val ts = row.optLong(0, 0L)
                        val o = row.optString(1).toDoubleOrNull() ?: continue
                        val h = row.optString(2).toDoubleOrNull() ?: continue
                        val l = row.optString(3).toDoubleOrNull() ?: continue
                        val c = row.optString(4).toDoubleOrNull() ?: continue
                        val v = row.optString(5).toDoubleOrNull() ?: 0.0
                        if (o.isFinite() && h.isFinite() && l.isFinite() && c.isFinite() && o > 0 && h > 0 && l > 0 && c > 0) {
                            add(OhlcvCandle(ts, o, h, l, c, if (v.isFinite()) v else 0.0))
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Binance klines unavailable for $symbol: ${e.message}")
            emptyList()
        }
    }

    private fun fetchForexFactoryCalendar(): List<MacroNewsEvent> {
        return try {
            val req = Request.Builder()
                .url("https://nfs.faireconomy.media/ff_calendar_thisweek.json")
                .header("User-Agent", "Mozilla/5.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val arr = JSONArray(resp.body?.string().orEmpty())
                val now = System.currentTimeMillis()
                val fmtOffset = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US)
                val fmtUtc = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val impactRaw = obj.optString("impact").uppercase(Locale.US)
                        if (impactRaw != "HIGH" && impactRaw != "MEDIUM") continue
                        val dateStr = obj.optString("date")
                        val eventMs = runCatching { fmtOffset.parse(dateStr)?.time }.getOrNull()
                            ?: runCatching { fmtUtc.parse(dateStr)?.time }.getOrNull()
                            ?: continue
                        val minsUntil = ((eventMs - now) / 60_000L).toInt()
                        if (minsUntil < -15) continue
                        add(
                            MacroNewsEvent(
                                id = "ff_$i",
                                title = obj.optString("title"),
                                currency = obj.optString("country").uppercase(Locale.US),
                                impact = impactRaw,
                                minutesUntil = minsUntil,
                                forecast = obj.optString("forecast").ifBlank { "--" },
                                previous = obj.optString("previous").ifBlank { "--" }
                            )
                        )
                    }
                }.sortedBy { it.minutesUntil }.take(12)
            }
        } catch (e: Exception) {
            Log.w(TAG, "ForexFactory calendar unavailable: ${e.message}")
            emptyList()
        }
    }

    private fun fetchRemoteMacroCalendar(baseUrl: String): List<MacroNewsEvent> {
        val normalized = baseUrl.trimEnd('/')
        if (!normalized.startsWith("http")) return emptyList()
        return try {
            val req = Request.Builder().url("$normalized/api/forexfactory/calendar").build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val arr = JSONArray(resp.body?.string().orEmpty())
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        add(
                            MacroNewsEvent(
                                id = o.optString("id", "be_$i"),
                                title = o.optString("title"),
                                currency = o.optString("currency", "USD"),
                                impact = o.optString("impact", "MEDIUM").uppercase(Locale.US),
                                minutesUntil = o.optInt("minutesUntil", 60),
                                forecast = o.optString("forecast", "--"),
                                previous = o.optString("previous", "--")
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun fetchRemoteLeaderboard(baseUrl: String): ServerAuditSummary? {
        val normalized = baseUrl.trimEnd('/')
        if (!normalized.startsWith("http")) return null
        return try {
            val req = Request.Builder().url("$normalized/api/signals/leaderboard").build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val o = JSONObject(resp.body?.string().orEmpty())
                ServerAuditSummary(
                    totalGraded = o.optInt("totalGraded", 0),
                    winRatePct = o.optDouble("winRatePct", 0.0),
                    tp2RatePct = o.optDouble("tp2RatePct", 0.0),
                    profitFactor = o.optDouble("profitFactor", 0.0),
                    totalR = o.optDouble("totalR", 0.0),
                    daemonStatus = o.optString("daemonStatus", "24/7 Server Auditor Live"),
                    isRemoteBackend = true
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchFromCustomBackend(baseUrl: String): Map<String, MarketQuote> {
        val normalized = baseUrl.trimEnd('/')
        if (!normalized.startsWith("http")) return emptyMap()
        return try {
            val req = Request.Builder().url("$normalized/api/tradingview/prices").build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyMap()
                val json = JSONObject(resp.body?.string().orEmpty())
                val map = mutableMapOf<String, MarketQuote>()
                val keys = json.keys()
                val now = System.currentTimeMillis()
                while (keys.hasNext()) {
                    val pair = keys.next()
                    val obj = json.optJSONObject(pair) ?: continue
                    val price = obj.optDouble("price", -1.0)
                    if (price > 0.0) {
                        val dec = baselinePrices[pair]?.second ?: 4
                        map[pair] = MarketQuote(
                            pair = pair,
                            bid = obj.optDouble("bid", price),
                            ask = obj.optDouble("ask", price),
                            last = price,
                            changePct = obj.optDouble("changePct", 0.0),
                            decimals = dec,
                            feedSource = FeedSource.TV_LIVE,
                            archetype = archetypes[pair] ?: "Global Macro",
                            updatedEpochMs = now,
                            sourceLabel = "Express TV Bridge"
                        )
                    }
                }
                map
            }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun fetchRemoteHistory(baseUrl: String, pair: String, timeframe: String): List<OhlcvCandle> {
        val normalized = baseUrl.trimEnd('/')
        if (!normalized.startsWith("http")) return emptyList()
        return try {
            val req = Request.Builder()
                .url("$normalized/api/stocks/history?ticker=${pair.replace("/", "")}&timeframe=$timeframe")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val arr = JSONArray(resp.body?.string().orEmpty())
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        add(
                            OhlcvCandle(
                                timestampMs = o.optLong("time", System.currentTimeMillis()),
                                open = o.optDouble("open"),
                                high = o.optDouble("high"),
                                low = o.optDouble("low"),
                                close = o.optDouble("close"),
                                volume = o.optDouble("volume", 1000.0)
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun spreadFor(price: Double, decimals: Int): Double = when (decimals) {
        1 -> price * 0.00025
        2 -> price * 0.0002
        else -> 0.00018
    }

    private fun JSONArray.optFinite(index: Int): Double? {
        if (isNull(index)) return null
        val v = optDouble(index, Double.NaN)
        return if (v.isNaN() || v.isInfinite()) null else v
    }
}
