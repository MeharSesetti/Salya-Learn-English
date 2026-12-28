package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.model.ChatMessage
import com.example.data.model.MessageSender
import com.example.data.model.PracticeScenario
import com.example.data.model.Scenarios
import com.example.data.model.TutorPreferences
import com.example.data.remote.GeminiResult
import com.example.data.remote.GeminiTutorService
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

sealed class ChatEffect {
    data class SpeakReply(val messageId: String, val text: String) : ChatEffect()
}

data class ChatUiState(
    val scenario: PracticeScenario,
    val messages: List<ChatMessage>,
    val isThinking: Boolean = false,
    val errorMessage: String? = null,
    val isAuthError: Boolean = false,
    val failedTranscript: String? = null,
    val isTypingMode: Boolean = false,
    val isStageView: Boolean = true,
    val draftText: String = "",
)

class ChatViewModel(scenarioId: String) : ViewModel() {

    private val geminiService = GeminiTutorService()
    private val scenario: PracticeScenario = Scenarios.byId(scenarioId)

    private val _uiState = MutableStateFlow(
        ChatUiState(
            scenario = scenario,
            messages = listOf(createStarterMessage(scenario)),
        )
    )
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<ChatEffect>(extraBufferCapacity = 4)
    val effects: SharedFlow<ChatEffect> = _effects.asSharedFlow()

    fun setTypingMode(enabled: Boolean) {
        _uiState.update { it.copy(isTypingMode = enabled) }
    }

    fun setStageView(enabled: Boolean) {
        _uiState.update { it.copy(isStageView = enabled) }
    }

    fun updateDraftText(text: String) {
        _uiState.update { it.copy(draftText = text) }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null, isAuthError = false, failedTranscript = null) }
    }

    fun sendUserMessage(rawTranscript: String, prefs: TutorPreferences) {
        val transcript = rawTranscript.trim()
        if (transcript.isEmpty() || _uiState.value.isThinking) return

        val historyBeforeSend = _uiState.value.messages
        val userMsg = ChatMessage(
            id = "u_${UUID.randomUUID()}",
            sender = MessageSender.USER,
            text = transcript,
        )

        _uiState.update {
            it.copy(
                messages = it.messages + userMsg,
                draftText = "",
                isThinking = true,
                errorMessage = null,
                isAuthError = false,
                failedTranscript = null,
            )
        }

        requestGeminiReply(
            history = historyBeforeSend,
            transcript = transcript,
            prefs = prefs,
        )
    }

    fun retryFailedTurn(prefs: TutorPreferences) {
        val transcript = _uiState.value.failedTranscript ?: return
        if (_uiState.value.isThinking) return

        // Exclude the latest user message that failed so it isn't duplicated in history
        val messages = _uiState.value.messages
        val historyBeforeFailed = if (messages.lastOrNull()?.sender == MessageSender.USER &&
            messages.lastOrNull()?.text == transcript
        ) {
            messages.dropLast(1)
        } else {
            messages
        }

        _uiState.update {
            it.copy(
                isThinking = true,
                errorMessage = null,
                isAuthError = false,
            )
        }

        requestGeminiReply(
            history = historyBeforeFailed,
            transcript = transcript,
            prefs = prefs,
        )
    }

    fun restartConversation() {
        val starter = createStarterMessage(scenario)
        _uiState.update {
            ChatUiState(
                scenario = scenario,
                messages = listOf(starter),
                isTypingMode = it.isTypingMode,
                isStageView = it.isStageView,
            )
        }
        _effects.tryEmit(ChatEffect.SpeakReply(starter.id, starter.text))
    }

    private fun requestGeminiReply(
        history: List<ChatMessage>,
        transcript: String,
        prefs: TutorPreferences,
    ) {
        viewModelScope.launch {
            when (val result = geminiService.sendTurn(
                preferences = prefs,
                scenario = scenario,
                history = history,
                userTranscript = transcript,
            )) {
                is GeminiResult.Success -> {
                    val replyData = result.data
                    val cleanedCorrection = normalizeForComparison(replyData.corrected)
                        .takeIf { it.isNotEmpty() && !it.equals(normalizeForComparison(transcript), ignoreCase = true) }
                        ?.let { replyData.corrected.trim() }
                        .orEmpty()

                    val tutorMsg = ChatMessage(
                        id = "t_${UUID.randomUUID()}",
                        sender = MessageSender.TUTOR,
                        text = replyData.reply,
                        corrected = cleanedCorrection,
                        tip = replyData.tip,
                        nativeLanguageName = prefs.nativeLanguage.englishName,
                        showPerfectBadge = cleanedCorrection.isEmpty() && transcript.split(" ").size >= 2,
                    )

                    _uiState.update {
                        it.copy(
                            messages = it.messages + tutorMsg,
                            isThinking = false,
                            errorMessage = null,
                            isAuthError = false,
                            failedTranscript = null,
                        )
                    }
                    _effects.tryEmit(ChatEffect.SpeakReply(tutorMsg.id, tutorMsg.text))
                }

                is GeminiResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isThinking = false,
                            errorMessage = result.message,
                            isAuthError = result.isAuthError,
                            failedTranscript = transcript,
                        )
                    }
                }
            }
        }
    }

    private fun normalizeForComparison(input: String): String =
        input.trim()
            .replace(Regex("[.!?,;:\"'“”‘’]"), "")
            .replace(Regex("\\s+"), " ")
            .lowercase()

    companion object {
        private fun createStarterMessage(scenario: PracticeScenario): ChatMessage =
            ChatMessage(
                id = "starter_${scenario.id}_${UUID.randomUUID()}",
                sender = MessageSender.TUTOR,
                text = scenario.starterEnglish,
                isStarter = true,
            )

        fun factory(scenarioId: String): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return ChatViewModel(scenarioId) as T
                }
            }
    }
}
