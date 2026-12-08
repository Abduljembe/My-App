package com.example.data.market

import com.example.data.model.CurrencyStrength
import com.example.data.model.FeedSource
import com.example.data.model.MacroNewsEvent
import com.example.data.model.MarketQuote
import com.example.data.model.OhlcvCandle
import com.example.data.model.SignalDirection
import com.example.data.model.SignalGrade
import com.example.data.model.SignalSetup
import com.example.data.model.SmcZone
import com.example.data.model.TechnicalIndicators
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.sqrt

object SignalEngine {

    fun analyzePair(
        quote: MarketQuote,
        candles: List<OhlcvCandle>,
        timeframe: String,
        candleSource: FeedSource,
        upcomingNews: List<MacroNewsEvent>
    ): SignalSetup {
        val tv = if (timeframe == "1D") quote.tvMetrics ?: quote.tvMetrics1h else quote.tvMetrics1h ?: quote.tvMetrics
        val closes = candles.map { it.close }

        val rsi = if (closes.size > 14) computeRsi(closes, 14) else (tv?.rsi14 ?: 50.0)
        val ema20 = if (closes.size >= 20) computeEma(closes, 20) else (tv?.ema20 ?: quote.last)
        val ema50 = if (closes.size >= 50) computeEma(closes, 50) else (tv?.ema50 ?: quote.last)
        val ema200 = if (closes.size >= 50) computeEma(closes, minOf(200, closes.size)) else (tv?.ema200 ?: quote.last)
        val macdHist = if (closes.size >= 26) computeEma(closes, 12) - computeEma(closes, 26) else (tv?.macdHist ?: 0.0)
        val atr = if (candles.size >= 14) computeAtr(candles, 14) else (tv?.atr14 ?: quote.last * 0.004)
        val adx = if (candles.size >= 16) computeAdxProxy(candles, 14) else (tv?.adx14 ?: 22.0)
        val (bbUpper, bbLower) = if (closes.size >= 20) {
            computeBollinger(closes, 20)
        } else {
            (tv?.bbUpper ?: (quote.last + atr * 2.0)) to (tv?.bbLower ?: (quote.last - atr * 2.0))
        }
        val lastCandle = candles.lastOrNull()
        val pivot = if (lastCandle != null) (lastCandle.high + lastCandle.low + lastCandle.close) / 3.0 else quote.last

        val indicators = TechnicalIndicators(
            rsi14 = rsi,
            macdHistogram = macdHist,
            adx14 = adx,
            ema20 = ema20,
            ema50 = ema50,
            ema200 = ema200,
            atr14 = atr,
            bollingerUpper = bbUpper,
            bollingerLower = bbLower,
            pivotPoint = pivot
        )

        var bullScore = 0
        var bearScore = 0

        if (quote.last > ema20) bullScore += 20 else bearScore += 20
        if (ema20 > ema50) bullScore += 20 else bearScore += 20
        if (macdHist > 0.0) bullScore += 15 else bearScore += 15
        if (rsi in 52.0..72.0) bullScore += 15
        else if (rsi in 28.0..48.0) bearScore += 15
        else if (rsi < 28.0) bullScore += 12
        else if (rsi > 74.0) bearScore += 12
        if (adx >= 22.0) {
            if (bullScore >= bearScore) bullScore += 15 else bearScore += 15
        }
        // Blend live TradingView Scanner Recommend.All rating (-1.0 to +1.0)
        if (tv != null) {
            val tvBiasPts = (abs(tv.recommendAll) * 30.0).toInt().coerceIn(0, 30)
            if (tv.recommendAll >= 0.0) bullScore += tvBiasPts else bearScore += tvBiasPts
        }

        val isBullish = bullScore >= bearScore
        val scoreDiff = abs(bullScore - bearScore)
        val direction = when {
            tv != null && tv.recommendAll >= 0.5 && isBullish -> SignalDirection.STRONG_BUY
            tv != null && tv.recommendAll <= -0.5 && !isBullish -> SignalDirection.STRONG_SELL
            isBullish && scoreDiff >= 45 -> SignalDirection.STRONG_BUY
            isBullish -> SignalDirection.BUY
            !isBullish && scoreDiff >= 45 -> SignalDirection.STRONG_SELL
            else -> SignalDirection.SELL
        }

        val effectiveSource = when {
            quote.feedSource == FeedSource.FALLBACK -> FeedSource.FALLBACK
            candles.isNotEmpty() && candleSource != FeedSource.FALLBACK -> {
                if (quote.feedSource == FeedSource.TV_LIVE) FeedSource.TV_LIVE else candleSource
            }
            quote.feedSource == FeedSource.TV_LIVE && tv != null -> FeedSource.TV_LIVE
            else -> FeedSource.FALLBACK
        }

        val newsHazard = upcomingNews.firstOrNull { ev ->
            ev.impact == "HIGH" && ev.minutesUntil in -10..60 &&
                (quote.pair.contains(ev.currency) || ev.currency == "USD")
        }?.let { "${it.currency} ${it.title} in ${it.minutesUntil}m" }

        // Live-Only Guardrail: FALLBACK feeds never produce Grade A+/A confirmed setups
        val rawConfidence = (52 + scoreDiff / 2 + if (adx > 25) 8 else 0).coerceIn(50, 95)
        val grade = when {
            effectiveSource == FeedSource.FALLBACK -> SignalGrade.C
            newsHazard != null -> SignalGrade.C
            rawConfidence >= 84 && adx >= 24.0 -> SignalGrade.A_PLUS
            rawConfidence >= 74 -> SignalGrade.A
            rawConfidence >= 64 -> SignalGrade.B
            else -> SignalGrade.C
        }

        val winRateEstimate = when (grade) {
            SignalGrade.A_PLUS -> 74
            SignalGrade.A -> 67
            SignalGrade.B -> 59
            SignalGrade.C -> 52
        }

        val entry = if (quote.last.isFinite() && quote.last > 0.0) quote.last else 1.0
        val safeAtr = if (atr.isFinite() && atr > 0.0) atr else entry * 0.004
        val slDistance = maxOf(safeAtr * 1.45, entry * 0.0012)
        val stopLoss = if (isBullish) entry - slDistance else entry + slDistance
        val tp1 = if (isBullish) entry + slDistance * 1.6 else entry - slDistance * 1.6
        val rrRatio = minOf(5.0, if (grade == SignalGrade.A_PLUS) 3.2 else 2.5)
        val tp2 = if (isBullish) entry + slDistance * rrRatio else entry - slDistance * rrRatio

        val smcZones = detectSmcZones(candles)
        val mtfAlignment = mapOf(
            "15m" to direction,
            "1H" to if ((quote.tvMetrics1h?.recommendAll ?: 0.0) >= 0.0 && ema20 >= ema50) SignalDirection.BUY else SignalDirection.SELL,
            "4H" to if (quote.last >= ema200) SignalDirection.BUY else SignalDirection.SELL,
            "1D" to if ((quote.tvMetrics?.recommendAll ?: quote.changePct) >= 0.0) SignalDirection.BUY else SignalDirection.SELL
        )

        val session = currentTradingSession()
        val rationale = buildString {
            append(if (quote.sourceLabel.isNotBlank()) quote.sourceLabel else quote.archetype)
            append(" · ")
            append(if (isBullish) "Bullish EMA20/50 structure" else "Bearish EMA20/50 structure")
            append(" · RSI ${rsi.toInt()} · ADX ${adx.toInt()}")
            if (tv != null) {
                append(" · TV Rating ${"%.2f".format(tv.recommendAll)}")
            }
            if (effectiveSource == FeedSource.FALLBACK) {
                append(" · Early Bias (Fallback Quote)")
            }
        }

        return SignalSetup(
            pair = quote.pair,
            timeframe = timeframe,
            direction = direction,
            grade = grade,
            entryPrice = entry,
            stopLoss = stopLoss,
            tp1 = tp1,
            tp2 = tp2,
            rrRatio = rrRatio,
            confidence = rawConfidence,
            winRateEstimate = winRateEstimate,
            feedSource = effectiveSource,
            archetype = quote.archetype,
            session = session,
            mtfAlignment = mtfAlignment,
            indicators = indicators,
            smcZones = smcZones,
            newsHazardNote = newsHazard,
            autoBreakevenRule = "Move SL to Entry once TP1 (${formatPrice(tp1, quote.decimals)}) hits (+1.6R locked)",
            rationale = rationale
        )
    }

    fun calculateLotSize(
        accountBalanceUsd: Double,
        riskPercent: Double,
        entryPrice: Double,
        stopLoss: Double,
        pair: String
    ): Double {
        val riskUsd = accountBalanceUsd.coerceAtLeast(10.0) * (riskPercent.coerceIn(0.1, 10.0) / 100.0)
        val stopDist = abs(entryPrice - stopLoss).coerceAtLeast(1e-6)
        val valuePerPointPerLot = when {
            pair.contains("JPY") -> 700.0
            pair.contains("XAU") -> 100.0
            pair.contains("BTC") -> 1.0
            pair.contains("NAS") || pair.contains("US30") -> 1.0
            else -> 100_000.0
        }
        val rawLots = riskUsd / (stopDist * valuePerPointPerLot)
        return (kotlin.math.round(rawLots * 100.0) / 100.0).coerceIn(0.01, 25.0)
    }

    fun computeCurrencyStrength(quotes: Map<String, MarketQuote>): List<CurrencyStrength> {
        val scores = mutableMapOf(
            "USD" to 55.0,
            "EUR" to 50.0,
            "GBP" to 52.0,
            "JPY" to 44.0,
            "AUD" to 49.0,
            "CAD" to 50.0,
            "CHF" to 51.0,
            "KES" to 56.0
        )
        quotes.forEach { (pair, q) ->
            val delta = q.changePct * 12.0
            val parts = pair.split("/")
            if (parts.size == 2) {
                val base = parts[0]
                val term = parts[1]
                scores[base] = ((scores[base] ?: 50.0) + delta).coerceIn(10.0, 95.0)
                scores[term] = ((scores[term] ?: 50.0) - delta).coerceIn(10.0, 95.0)
            }
        }
        return scores.entries
            .map { CurrencyStrength(it.key, it.value) }
            .sortedByDescending { it.score }
    }

    fun currentTradingSession(): String {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        return when (hour) {
            in 12..16 -> "London-NY Overlap"
            in 7..11 -> "London Killzone"
            in 17..21 -> "New York PM"
            else -> "Asian Session"
        }
    }

    private fun detectSmcZones(candles: List<OhlcvCandle>): List<SmcZone> {
        if (candles.size < 10) return emptyList()
        val zones = mutableListOf<SmcZone>()

        // Detect latest bullish/bearish Fair Value Gap (3-candle imbalance)
        for (i in (candles.size - 2) downTo 2) {
            val c1 = candles[i - 2]
            val c3 = candles[i]
            if (c3.low > c1.high) {
                zones.add(
                    SmcZone(
                        label = "Bullish FVG",
                        topPrice = c3.low,
                        bottomPrice = c1.high,
                        bullish = true,
                        kind = "FVG"
                    )
                )
                break
            } else if (c3.high < c1.low) {
                zones.add(
                    SmcZone(
                        label = "Bearish FVG",
                        topPrice = c1.low,
                        bottomPrice = c3.high,
                        bullish = false,
                        kind = "FVG"
                    )
                )
                break
            }
        }

        // Detect swing Order Block from recent displacement
        val recent = candles.takeLast(24)
        val lowestCandle = recent.minByOrNull { it.low }
        val highestCandle = recent.maxByOrNull { it.high }
        if (lowestCandle != null) {
            zones.add(
                SmcZone(
                    label = "Demand OB",
                    topPrice = maxOf(lowestCandle.open, lowestCandle.close),
                    bottomPrice = lowestCandle.low,
                    bullish = true,
                    kind = "ORDER_BLOCK"
                )
            )
        }
        if (highestCandle != null) {
            zones.add(
                SmcZone(
                    label = "Supply OB",
                    topPrice = highestCandle.high,
                    bottomPrice = minOf(highestCandle.open, highestCandle.close),
                    bullish = false,
                    kind = "ORDER_BLOCK"
                )
            )
        }
        return zones
    }

    private fun computeEma(values: List<Double>, period: Int): Double {
        if (values.isEmpty()) return 0.0
        val k = 2.0 / (period + 1)
        var ema = values.first()
        for (i in 1 until values.size) {
            ema = values[i] * k + ema * (1.0 - k)
        }
        return ema
    }

    private fun computeRsi(closes: List<Double>, period: Int): Double {
        if (closes.size <= period) return 50.0
        var gain = 0.0
        var loss = 0.0
        for (i in (closes.size - period) until closes.size) {
            val diff = closes[i] - closes[i - 1]
            if (diff > 0) gain += diff else loss -= diff
        }
        if (loss == 0.0) return 85.0
        val rs = (gain / period) / (loss / period)
        return (100.0 - (100.0 / (1.0 + rs))).coerceIn(5.0, 95.0)
    }

    private fun computeAtr(candles: List<OhlcvCandle>, period: Int): Double {
        if (candles.size < 2) return candles.firstOrNull()?.let { it.high - it.low } ?: 0.0
        val slice = candles.takeLast(period + 1)
        var sum = 0.0
        for (i in 1 until slice.size) {
            val c = slice[i]
            val prev = slice[i - 1]
            val tr = maxOf(c.high - c.low, abs(c.high - prev.close), abs(c.low - prev.close))
            sum += tr
        }
        return sum / (slice.size - 1)
    }

    private fun computeAdxProxy(candles: List<OhlcvCandle>, period: Int): Double {
        if (candles.size < period + 2) return 22.0
        val slice = candles.takeLast(period + 1)
        var plusDm = 0.0
        var minusDm = 0.0
        var trSum = 0.0
        for (i in 1 until slice.size) {
            val curr = slice[i]
            val prev = slice[i - 1]
            val up = curr.high - prev.high
            val down = prev.low - curr.low
            if (up > down && up > 0) plusDm += up
            if (down > up && down > 0) minusDm += down
            trSum += maxOf(curr.high - curr.low, abs(curr.high - prev.close), abs(curr.low - prev.close))
        }
        if (trSum == 0.0) return 20.0
        val pdi = (plusDm / trSum) * 100.0
        val mdi = (minusDm / trSum) * 100.0
        val denom = (pdi + mdi).coerceAtLeast(1.0)
        return ((abs(pdi - mdi) / denom) * 65.0 + 12.0).coerceIn(10.0, 60.0)
    }

    private fun computeBollinger(closes: List<Double>, period: Int): Pair<Double, Double> {
        val slice = closes.takeLast(period).filter { it.isFinite() }
        if (slice.isEmpty()) return 0.0 to 0.0
        val mean = slice.average()
        val variance = slice.map { (it - mean) * (it - mean) }.average().coerceAtLeast(0.0)
        val std = sqrt(variance)
        return (mean + 2.0 * std) to (mean - 2.0 * std)
    }

    fun formatPrice(price: Double, decimals: Int): String {
        val safeDec = decimals.coerceIn(0, 8)
        val safeVal = if (price.isFinite()) price else 0.0
        return "%.${safeDec}f".format(java.util.Locale.US, safeVal)
    }
}
