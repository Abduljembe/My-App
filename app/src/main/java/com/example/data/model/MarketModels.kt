package com.example.data.model

data class OhlcvCandle(
    val timestampMs: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double
)

data class SmcZone(
    val label: String,
    val topPrice: Double,
    val bottomPrice: Double,
    val bullish: Boolean,
    val kind: String // "ORDER_BLOCK" or "FVG"
)

data class TvScannerMetrics(
    val recommendAll: Double,
    val rsi14: Double?,
    val macdHist: Double?,
    val adx14: Double?,
    val atr14: Double?,
    val ema20: Double?,
    val ema50: Double?,
    val ema200: Double?,
    val bbUpper: Double?,
    val bbLower: Double?
)

data class MarketQuote(
    val pair: String,
    val bid: Double,
    val ask: Double,
    val last: Double,
    val changePct: Double,
    val decimals: Int,
    val feedSource: FeedSource,
    val archetype: String,
    val updatedEpochMs: Long,
    val sourceLabel: String = "",
    val tvMetrics: TvScannerMetrics? = null,
    val tvMetrics1h: TvScannerMetrics? = null
)

data class TechnicalIndicators(
    val rsi14: Double,
    val macdHistogram: Double,
    val adx14: Double,
    val ema20: Double,
    val ema50: Double,
    val ema200: Double,
    val atr14: Double,
    val bollingerUpper: Double,
    val bollingerLower: Double,
    val pivotPoint: Double
)

data class SignalSetup(
    val pair: String,
    val timeframe: String,
    val direction: SignalDirection,
    val grade: SignalGrade,
    val entryPrice: Double,
    val stopLoss: Double,
    val tp1: Double,
    val tp2: Double,
    val rrRatio: Double,
    val confidence: Int,
    val winRateEstimate: Int,
    val feedSource: FeedSource,
    val archetype: String,
    val session: String,
    val mtfAlignment: Map<String, SignalDirection>,
    val indicators: TechnicalIndicators,
    val smcZones: List<SmcZone>,
    val newsHazardNote: String?,
    val autoBreakevenRule: String,
    val rationale: String
)

data class CurrencyStrength(
    val code: String,
    val score: Double // 0.0 to 100.0
)

data class MacroNewsEvent(
    val id: String,
    val title: String,
    val currency: String,
    val impact: String, // "HIGH", "MEDIUM"
    val minutesUntil: Int,
    val forecast: String,
    val previous: String
)

data class ServerAuditSummary(
    val totalGraded: Int,
    val winRatePct: Double,
    val tp2RatePct: Double,
    val profitFactor: Double,
    val totalR: Double,
    val daemonStatus: String,
    val isRemoteBackend: Boolean = false
)

data class MpesaParsedReceipt(
    val refCode: String,
    val txType: TxType,
    val amountKes: Double,
    val feeKes: Double,
    val counterparty: String,
    val newBalanceKes: Double?,
    val category: String,
    val bucket: BudgetBucket,
    val rawSms: String
)

data class KenyaPayeBreakdown(
    val grossSalaryKes: Double,
    val nssfKes: Double,
    val shifKes: Double,
    val housingLevyKes: Double,
    val taxablePayKes: Double,
    val grossTaxKes: Double,
    val personalReliefKes: Double,
    val payeKes: Double,
    val netSalaryKes: Double,
    val effectiveTaxPct: Double
)

data class MpesaAiAuditResult(
    val needsPct: Int,
    val wantsPct: Int,
    val savingsPct: Int,
    val feeLeakageKes: Double,
    val healthVerdict: String,
    val topRecommendations: List<String>
)
