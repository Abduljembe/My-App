package com.example.data.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.model.MpesaAiAuditResult
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "NjiaAiRepo"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class CopilotChatTurn(
    val isUser: Boolean,
    val text: String
)

class NjiaAiRepository {

    private val copilotInstruction = content {
        text(
            "You are Jarvis (Mullah Copilot), the institutional wealth and trading assistant inside MY app. " +
                "You specialize in Kenyan personal finance (M-Pesa cashflow, KRA PAYE, SHIF, NSSF, Housing Levy, SACCOs, MMFs, Chamas, NSE equities) " +
                "and disciplined SMC/Price Action trading risk management (Prop firm drawdown protection, 1:2-1:5 R:R, auto-breakeven at TP1). " +
                "Be concise, practical, quantitative, and never invent unverified live prices."
        )
    }

    private fun createCopilotModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = copilotInstruction,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryCopilotModel by lazy {
        createCopilotModel(PRIMARY_MODEL, ThinkingLevel.LOW)
    }

    private val fallbackCopilotModel by lazy {
        createCopilotModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL)
    }

    private val mpesaAuditSchema = Schema.obj(
        properties = mapOf(
            "needsPct" to Schema.integer(description = "Percentage of spend allocated to Needs (0-100)"),
            "wantsPct" to Schema.integer(description = "Percentage of spend allocated to Wants (0-100)"),
            "savingsPct" to Schema.integer(description = "Percentage allocated to Savings & Investments (0-100)"),
            "feeLeakageKes" to Schema.double(description = "Estimated M-Pesa transaction fee leakage in KES"),
            "healthVerdict" to Schema.string(description = "Concise 1-sentence verdict on spending health"),
            "topRecommendations" to Schema.array(
                items = Schema.string(),
                description = "3 actionable recommendations for Kenyan M-Pesa budgeting & SACCO/MMF optimization"
            )
        )
    )

    private fun createMpesaAuditModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = mpesaAuditSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryMpesaModel by lazy {
        createMpesaAuditModel(PRIMARY_MODEL, ThinkingLevel.LOW)
    }

    private val fallbackMpesaModel by lazy {
        createMpesaAuditModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model transient failure; failing over", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    fun streamCopilotReply(
        history: List<CopilotChatTurn>,
        userPrompt: String,
        contextSnapshot: String
    ): Flow<String> = flow {
        val sdkHistory: List<Content> = history.takeLast(8).map { turn ->
            content(if (turn.isUser) "user" else "model") {
                text(turn.text)
            }
        }
        val contextualMessage = "Live Cockpit Snapshot:\n$contextSnapshot\n\nUser Question:\n$userPrompt"

        val fullText = try {
            withTimeout(PRIMARY_TIMEOUT_MS) {
                val chat = primaryCopilotModel.startChat(history = sdkHistory)
                val acc = StringBuilder()
                chat.sendMessageStream(contextualMessage).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        acc.append(delta)
                        emit(acc.toString())
                    }
                }
                acc.toString()
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary copilot stream timed out; failing over", e)
            withTimeout(FALLBACK_TIMEOUT_MS) {
                val chat = fallbackCopilotModel.startChat(history = sdkHistory)
                val acc = StringBuilder()
                chat.sendMessageStream(contextualMessage).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        acc.append(delta)
                        emit(acc.toString())
                    }
                }
                acc.toString()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary copilot stream transient error; failing over", e)
            withTimeout(FALLBACK_TIMEOUT_MS) {
                val chat = fallbackCopilotModel.startChat(history = sdkHistory)
                val acc = StringBuilder()
                chat.sendMessageStream(contextualMessage).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        acc.append(delta)
                        emit(acc.toString())
                    }
                }
                acc.toString()
            }
        }

        if (fullText.isBlank()) {
            throw IllegalStateException("AI Copilot returned an empty response.")
        }
    }

    suspend fun auditMpesaLedger(ledgerSummary: String): MpesaAiAuditResult {
        val prompt = "Audit the following Kenyan M-Pesa & personal finance ledger. " +
            "Compute realistic Needs/Wants/Savings percentages (summing to 100), fee leakage in KES, a concise verdict, " +
            "and 3 practical Kenya wealth recommendations (such as Paybill/Till consolidation, MMF sweeps, SACCO boosts):\n$ledgerSummary"

        val jsonString = runWithFallback(primaryMpesaModel, fallbackMpesaModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("M-Pesa AI Audit returned an empty JSON payload.")
        }

        val obj = JSONObject(jsonString)
        val recsJson = obj.optJSONArray("topRecommendations")
        val recs = buildList {
            if (recsJson != null) {
                for (i in 0 until recsJson.length()) {
                    val item = recsJson.optString(i)
                    if (item.isNotBlank()) add(item)
                }
            }
        }

        return MpesaAiAuditResult(
            needsPct = obj.optInt("needsPct", 50).coerceIn(0, 100),
            wantsPct = obj.optInt("wantsPct", 30).coerceIn(0, 100),
            savingsPct = obj.optInt("savingsPct", 20).coerceIn(0, 100),
            feeLeakageKes = obj.optDouble("feeLeakageKes", 0.0).coerceAtLeast(0.0),
            healthVerdict = obj.optString("healthVerdict", "Audit complete."),
            topRecommendations = recs
        )
    }

    fun streamChartScreenshotAnalysis(
        bitmap: Bitmap,
        pairHint: String
    ): Flow<String> = flow {
        val scaledBitmap = downscaleBitmap(bitmap, maxDimension = 1280)
        val multimodalPrompt = content {
            image(scaledBitmap)
            text(
                "Analyze this trading chart screenshot (symbol hint: $pairHint). Identify: " +
                    "1) Market Structure (BOS / CHoCH / Trend bias), " +
                    "2) Key Order Blocks, Fair Value Gaps (FVG), and Liquidity Pools, " +
                    "3) Actionable Entry Zone, Stop Loss invalidation, TP1 (auto-breakeven), and TP2 (<= 1:5 R:R), " +
                    "4) Main invalidation risk. Format clearly with bullet points."
            )
        }

        val fullText = try {
            withTimeout(PRIMARY_TIMEOUT_MS) {
                val acc = StringBuilder()
                primaryCopilotModel.generateContentStream(multimodalPrompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        acc.append(delta)
                        emit(acc.toString())
                    }
                }
                acc.toString()
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary chart analysis timed out; failing over", e)
            withTimeout(FALLBACK_TIMEOUT_MS) {
                val acc = StringBuilder()
                fallbackCopilotModel.generateContentStream(multimodalPrompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        acc.append(delta)
                        emit(acc.toString())
                    }
                }
                acc.toString()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary chart analysis transient error; failing over", e)
            withTimeout(FALLBACK_TIMEOUT_MS) {
                val acc = StringBuilder()
                fallbackCopilotModel.generateContentStream(multimodalPrompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        acc.append(delta)
                        emit(acc.toString())
                    }
                }
                acc.toString()
            }
        }

        if (fullText.isBlank()) {
            throw IllegalStateException("Chart Screenshot Analyzer returned an empty response.")
        }
    }

    private fun downscaleBitmap(source: Bitmap, maxDimension: Int): Bitmap {
        val width = source.width
        val height = source.height
        if (width <= maxDimension && height <= maxDimension) return source
        val ratio = minOf(maxDimension.toFloat() / width, maxDimension.toFloat() / height)
        val newWidth = (width * ratio).toInt().coerceAtLeast(1)
        val newHeight = (height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, newWidth, newHeight, true)
    }
}
