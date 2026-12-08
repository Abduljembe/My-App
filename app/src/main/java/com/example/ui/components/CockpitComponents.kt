package com.example.ui.components

import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.FeedSource
import com.example.data.model.OhlcvCandle
import com.example.data.model.SignalDirection
import com.example.data.model.SignalGrade
import com.example.data.model.SmcZone
import com.example.ui.theme.BearishRed
import com.example.ui.theme.BullishGreen
import com.example.ui.theme.CautionGold
import com.example.ui.theme.CockpitBorder
import com.example.ui.theme.CockpitCard
import com.example.ui.theme.CockpitDeepWell
import com.example.ui.theme.CockpitWell
import com.example.ui.theme.ElectricTeal
import com.example.ui.theme.InfoCyan
import com.example.ui.theme.TabularMonoStyle
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.text.NumberFormat
import java.util.Locale

data class SafeTtsController(
    val isReady: Boolean,
    val speak: (String, String) -> Unit
)

@Composable
fun rememberSafeTts(): SafeTtsController {
    val appContext = LocalContext.current.applicationContext
    var ttsReady by remember { mutableStateOf(false) }
    var ttsInstance by remember { mutableStateOf<TextToSpeech?>(null) }

    DisposableEffect(appContext) {
        var disposed = false
        val mainHandler = Handler(Looper.getMainLooper())
        var engine: TextToSpeech? = null
        try {
            engine = TextToSpeech(appContext) { status ->
                if (!disposed && status == TextToSpeech.SUCCESS) {
                    mainHandler.post {
                        if (!disposed) {
                            runCatching { engine?.language = Locale.US }
                            ttsReady = true
                        }
                    }
                }
            }
            ttsInstance = engine
        } catch (_: Throwable) {
            ttsReady = false
            ttsInstance = null
        }

        onDispose {
            disposed = true
            ttsReady = false
            val toClose = engine ?: ttsInstance
            ttsInstance = null
            runCatching { toClose?.stop() }
            runCatching { toClose?.shutdown() }
        }
    }

    return remember(ttsReady, ttsInstance) {
        SafeTtsController(
            isReady = ttsReady,
            speak = { text, utteranceId ->
                if (ttsReady && text.isNotBlank()) {
                    runCatching {
                        ttsInstance?.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
                    }
                }
            }
        )
    }
}

fun formatFixed(value: Double, decimals: Int = 2): String {
    if (!value.isFinite()) return "--"
    val safeDecimals = decimals.coerceIn(0, 8)
    return String.format(Locale.US, "%.${safeDecimals}f", value)
}

fun formatCurrency(amount: Double, currencyCode: String = "KES", decimals: Int = 0): String {
    val safeAmount = if (amount.isFinite()) amount else 0.0
    val safeDecimals = decimals.coerceIn(0, 8)
    val formatter = NumberFormat.getNumberInstance(Locale.US).apply {
        minimumFractionDigits = safeDecimals
        maximumFractionDigits = safeDecimals
    }
    val prefix = when (currencyCode) {
        "KES" -> "KES "
        "USD" -> "$"
        "EUR" -> "€"
        "GBP" -> "£"
        "TZS" -> "TZS "
        "UGX" -> "UGX "
        else -> "$currencyCode "
    }
    val sign = if (safeAmount < 0) "-" else ""
    return "$sign$prefix${formatter.format(kotlin.math.abs(safeAmount))}"
}

fun convertFromKes(amountKes: Double, targetCurrency: String, fxRatesFromUsd: Map<String, Double>): Double {
    if (!amountKes.isFinite()) return 0.0
    if (targetCurrency == "KES") return amountKes
    val kesPerUsd = (fxRatesFromUsd["KES"] ?: 129.45).takeIf { it.isFinite() && it > 0.0 } ?: 129.45
    val usd = amountKes / kesPerUsd
    val targetPerUsd = (fxRatesFromUsd[targetCurrency] ?: 1.0).takeIf { it.isFinite() && it > 0.0 } ?: 1.0
    val converted = usd * targetPerUsd
    return if (converted.isFinite()) converted else 0.0
}

@Composable
fun CockpitCard(
    modifier: Modifier = Modifier,
    borderColor: Color = CockpitBorder,
    backgroundColor: Color = CockpitCard,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = backgroundColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            content = content
        )
    }
}

@Composable
fun NestedWell(
    modifier: Modifier = Modifier,
    backgroundColor: Color = CockpitWell,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(backgroundColor)
            .border(1.dp, CockpitBorder.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
            .padding(12.dp),
        content = content
    )
}

@Composable
fun TabularText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = TextPrimary,
    fontSize: TextUnit = 15.sp,
    fontWeight: FontWeight = FontWeight.SemiBold,
    maxLines: Int = 1
) {
    Text(
        text = text,
        modifier = modifier,
        color = color,
        fontSize = fontSize,
        fontWeight = fontWeight,
        style = TabularMonoStyle,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
fun StatusPill(
    label: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            color = color,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            style = TabularMonoStyle
        )
    }
}

@Composable
fun GradeBadge(grade: SignalGrade, modifier: Modifier = Modifier) {
    val (color, label) = when (grade) {
        SignalGrade.A_PLUS -> ElectricTeal to "GRADE A+"
        SignalGrade.A -> BullishGreen to "GRADE A"
        SignalGrade.B -> InfoCyan to "GRADE B"
        SignalGrade.C -> CautionGold to "C · EARLY BIAS"
    }
    StatusPill(label = label, color = color, modifier = modifier)
}

@Composable
fun FeedSourcePill(feedSource: FeedSource, modifier: Modifier = Modifier) {
    val (color, label) = when (feedSource) {
        FeedSource.TV_LIVE -> BullishGreen to "TV LIVE"
        FeedSource.LIVE_OHLCV -> InfoCyan to "LIVE OHLCV"
        FeedSource.FALLBACK -> CautionGold to "FALLBACK"
    }
    StatusPill(label = label, color = color, modifier = modifier)
}

@Composable
fun DirectionPill(direction: SignalDirection, modifier: Modifier = Modifier) {
    val (color, label) = when (direction) {
        SignalDirection.STRONG_BUY -> BullishGreen to "STRONG BUY"
        SignalDirection.BUY -> ElectricTeal to "BUY"
        SignalDirection.SELL -> BearishRed to "SELL"
        SignalDirection.STRONG_SELL -> BearishRed to "STRONG SELL"
    }
    StatusPill(label = label, color = color, modifier = modifier)
}

@Composable
fun SectionTitle(
    title: String,
    subtitle: String? = null,
    trailing: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

@Composable
fun CandlestickSmcChart(
    candles: List<OhlcvCandle>,
    smcZones: List<SmcZone>,
    entryPrice: Double,
    stopLoss: Double,
    tp1: Double,
    tp2: Double,
    decimals: Int,
    modifier: Modifier = Modifier
) {
    val safeDecimals = decimals.coerceIn(0, 8)
    val visible = remember(candles) {
        candles
            .filter {
                it.open.isFinite() && it.high.isFinite() &&
                    it.low.isFinite() && it.close.isFinite() &&
                    it.high >= it.low
            }
            .takeLast(44)
    }

    if (visible.isEmpty()) {
        NestedWell(modifier = modifier.height(210.dp)) {
            Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                Text("Awaiting live OHLCV candles…", color = TextSecondary)
            }
        }
        return
    }

    var inspectedIndex by remember(visible) { mutableStateOf<Int?>(null) }
    val activeCandle = inspectedIndex?.let { visible.getOrNull(it) } ?: visible.last()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CockpitDeepWell)
            .border(1.dp, CockpitBorder, RoundedCornerShape(14.dp))
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TabularText(
                text = "O ${formatFixed(activeCandle.open, safeDecimals)}  H ${formatFixed(activeCandle.high, safeDecimals)}",
                fontSize = 11.sp,
                color = TextSecondary
            )
            TabularText(
                text = "L ${formatFixed(activeCandle.low, safeDecimals)}  C ${formatFixed(activeCandle.close, safeDecimals)}",
                fontSize = 11.sp,
                color = if (activeCandle.close >= activeCandle.open) BullishGreen else BearishRed
            )
        }
        Spacer(Modifier.height(8.dp))

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
                .pointerInput(visible) {
                    detectTapGestures { offset ->
                        if (size.width <= 0 || visible.isEmpty()) return@detectTapGestures
                        val step = size.width.toFloat() / visible.size.coerceAtLeast(1)
                        val idx = (offset.x / step).toInt().coerceIn(0, visible.lastIndex)
                        inspectedIndex = idx
                    }
                }
        ) {
            if (size.width <= 1f || size.height <= 1f) return@Canvas

            val finiteLevels = listOf(stopLoss, tp1, tp2, entryPrice).filter { it.isFinite() && it > 0.0 }
            val allLows = visible.map { it.low } + finiteLevels
            val allHighs = visible.map { it.high } + finiteLevels
            val rawMin = allLows.minOrNull() ?: 0.0
            val rawMax = allHighs.maxOrNull() ?: (rawMin + 1.0)
            val minP = rawMin * 0.9994
            val maxP = rawMax * 1.0006
            val span = (maxP - minP).takeIf { it.isFinite() && it > 1e-9 } ?: 1.0

            fun yFor(price: Double): Float {
                if (!price.isFinite()) return size.height * 0.5f
                val norm = ((price - minP) / span).toFloat()
                if (!norm.isFinite()) return size.height * 0.5f
                return size.height * (1f - norm.coerceIn(0f, 1f))
            }

            // Subtle institutional price grid
            for (g in 1..3) {
                val y = size.height * (g / 4f)
                drawLine(
                    color = CockpitBorder.copy(alpha = 0.45f),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1f
                )
            }

            // Order Block & FVG zones
            smcZones.forEach { zone ->
                if (!zone.topPrice.isFinite() || !zone.bottomPrice.isFinite()) return@forEach
                val topY = yFor(zone.topPrice)
                val botY = yFor(zone.bottomPrice)
                val rectTop = minOf(topY, botY)
                val rectHeight = kotlin.math.abs(botY - topY).coerceIn(6f, size.height)
                val zoneColor = if (zone.bullish) BullishGreen else BearishRed
                drawRect(
                    color = zoneColor.copy(alpha = if (zone.kind == "FVG") 0.14f else 0.10f),
                    topLeft = Offset(size.width * 0.25f, rectTop),
                    size = Size(size.width * 0.75f, rectHeight)
                )
            }

            // Entry / SL / TP1 / TP2 dashed lines
            val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
            if (entryPrice.isFinite()) {
                drawLine(InfoCyan, Offset(0f, yFor(entryPrice)), Offset(size.width, yFor(entryPrice)), 2f, pathEffect = dash)
            }
            if (stopLoss.isFinite()) {
                drawLine(BearishRed, Offset(0f, yFor(stopLoss)), Offset(size.width, yFor(stopLoss)), 2f, pathEffect = dash)
            }
            if (tp1.isFinite()) {
                drawLine(BullishGreen, Offset(0f, yFor(tp1)), Offset(size.width, yFor(tp1)), 2f, pathEffect = dash)
            }
            if (tp2.isFinite()) {
                drawLine(ElectricTeal, Offset(0f, yFor(tp2)), Offset(size.width, yFor(tp2)), 2f, pathEffect = dash)
            }

            // Candlesticks
            val stepX = size.width / visible.size.coerceAtLeast(1)
            val bodyWidth = (stepX * 0.58f).coerceIn(3f, 14f)
            visible.forEachIndexed { idx, c ->
                val cx = idx * stepX + stepX / 2f
                val isUp = c.close >= c.open
                val color = if (isUp) BullishGreen else BearishRed
                val yHigh = yFor(c.high)
                val yLow = yFor(c.low)
                val yOpen = yFor(c.open)
                val yClose = yFor(c.close)

                drawLine(color = color, start = Offset(cx, yHigh), end = Offset(cx, yLow), strokeWidth = 2f)
                val bodyTop = minOf(yOpen, yClose)
                val bodyH = kotlin.math.abs(yClose - yOpen).coerceAtLeast(2.5f)
                drawRect(
                    color = color,
                    topLeft = Offset(cx - bodyWidth / 2f, bodyTop),
                    size = Size(bodyWidth, bodyH)
                )

                if (inspectedIndex == idx) {
                    drawLine(
                        color = TextMuted.copy(alpha = 0.6f),
                        start = Offset(cx, 0f),
                        end = Offset(cx, size.height),
                        strokeWidth = 1.5f
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TabularText("SL ${formatFixed(stopLoss, safeDecimals)}", fontSize = 10.sp, color = BearishRed)
            TabularText("ENTRY ${formatFixed(entryPrice, safeDecimals)}", fontSize = 10.sp, color = InfoCyan)
            TabularText("TP1 ${formatFixed(tp1, safeDecimals)}", fontSize = 10.sp, color = BullishGreen)
            TabularText("TP2 ${formatFixed(tp2, safeDecimals)}", fontSize = 10.sp, color = ElectricTeal)
        }
    }
}
