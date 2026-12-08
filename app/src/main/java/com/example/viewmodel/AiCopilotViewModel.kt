package com.example.viewmodel

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.CopilotChatTurn
import com.example.data.ai.NjiaAiRepository
import com.example.data.model.MpesaAiAuditResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface AiTaskState<out T> {
    data object Idle : AiTaskState<Nothing>
    data object Loading : AiTaskState<Nothing>
    data class Streaming(val partialText: String) : AiTaskState<Nothing>
    data class Success<T>(val data: T) : AiTaskState<T>
    data class Error(val message: String) : AiTaskState<Nothing>
}

class AiCopilotViewModel(
    private val aiRepo: NjiaAiRepository
) : ViewModel() {

    private val _chatHistory = MutableStateFlow<List<CopilotChatTurn>>(emptyList())
    val chatHistory: StateFlow<List<CopilotChatTurn>> = _chatHistory.asStateFlow()

    private val _copilotState = MutableStateFlow<AiTaskState<String>>(AiTaskState.Idle)
    val copilotState: StateFlow<AiTaskState<String>> = _copilotState.asStateFlow()

    private val _mpesaAuditState = MutableStateFlow<AiTaskState<MpesaAiAuditResult>>(AiTaskState.Idle)
    val mpesaAuditState: StateFlow<AiTaskState<MpesaAiAuditResult>> = _mpesaAuditState.asStateFlow()

    private val _screenshotState = MutableStateFlow<AiTaskState<String>>(AiTaskState.Idle)
    val screenshotState: StateFlow<AiTaskState<String>> = _screenshotState.asStateFlow()

    fun sendCopilotMessage(userPrompt: String, contextSnapshot: String) {
        val trimmed = userPrompt.trim()
        if (trimmed.isEmpty()) return

        val previousHistory = _chatHistory.value
        _chatHistory.value = previousHistory + CopilotChatTurn(isUser = true, text = trimmed)
        _copilotState.value = AiTaskState.Loading

        viewModelScope.launch {
            try {
                var latestText = ""
                aiRepo.streamCopilotReply(previousHistory, trimmed, contextSnapshot).collect { partial ->
                    latestText = partial
                    _copilotState.value = AiTaskState.Streaming(partial)
                }
                if (latestText.isNotBlank()) {
                    _chatHistory.value = _chatHistory.value + CopilotChatTurn(isUser = false, text = latestText)
                    _copilotState.value = AiTaskState.Success(latestText)
                } else {
                    _copilotState.value = AiTaskState.Error("Jarvis returned an empty response.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Copilot timed out", e)
                _copilotState.value = AiTaskState.Error("Request timed out after failover. Please retry.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Copilot failed", e)
                _copilotState.value = AiTaskState.Error(e.localizedMessage ?: "AI Copilot error.")
            }
        }
    }

    fun runMpesaAiAudit(ledgerSummary: String) {
        _mpesaAuditState.value = AiTaskState.Loading
        viewModelScope.launch {
            try {
                val result = aiRepo.auditMpesaLedger(ledgerSummary)
                _mpesaAuditState.value = AiTaskState.Success(result)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "M-Pesa AI audit timed out", e)
                _mpesaAuditState.value = AiTaskState.Error("AI audit timed out. Please retry.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "M-Pesa AI audit failed", e)
                _mpesaAuditState.value = AiTaskState.Error(e.localizedMessage ?: "Failed to audit M-Pesa ledger.")
            }
        }
    }

    fun analyzeChartScreenshot(bitmap: Bitmap, pairHint: String) {
        _screenshotState.value = AiTaskState.Loading
        viewModelScope.launch {
            try {
                var latest = ""
                aiRepo.streamChartScreenshotAnalysis(bitmap, pairHint).collect { partial ->
                    latest = partial
                    _screenshotState.value = AiTaskState.Streaming(partial)
                }
                if (latest.isNotBlank()) {
                    _screenshotState.value = AiTaskState.Success(latest)
                } else {
                    _screenshotState.value = AiTaskState.Error("Chart analysis returned empty output.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Chart screenshot analysis timed out", e)
                _screenshotState.value = AiTaskState.Error("Chart analysis timed out. Please retry.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Chart screenshot analysis failed", e)
                _screenshotState.value = AiTaskState.Error(e.localizedMessage ?: "Failed to analyze chart image.")
            }
        }
    }

    fun reportScreenshotError(message: String) {
        _screenshotState.value = AiTaskState.Error(message)
    }

    fun clearCopilotChat() {
        _chatHistory.value = emptyList()
        _copilotState.value = AiTaskState.Idle
    }

    private companion object {
        const val TAG = "AiCopilotVM"
    }
}
