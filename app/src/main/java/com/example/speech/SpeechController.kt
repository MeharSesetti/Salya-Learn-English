package com.example.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class SpeechState(
    val isAvailable: Boolean = true,
    val isListening: Boolean = false,
    val partialTranscript: String = "",
    val rmsLevel: Float = 0f,
    val errorMessage: String? = null,
)

class SpeechController(
    context: Context,
    private val onFinalTranscript: (String) -> Unit,
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var lastPartialText: String = ""
    private var deliveredFinalForSession = false

    private val _state = MutableStateFlow(
        SpeechState(isAvailable = SpeechRecognizer.isRecognitionAvailable(appContext))
    )
    val state: StateFlow<SpeechState> = _state.asStateFlow()

    fun startListening(languageTag: String = "en-US") {
        mainHandler.post {
            val available = SpeechRecognizer.isRecognitionAvailable(appContext)
            if (!available) {
                _state.update {
                    it.copy(
                        isAvailable = false,
                        isListening = false,
                        errorMessage = "Speech recognition is unavailable on this device. Try the keyboard button to type.",
                    )
                }
                return@post
            }

            ensureRecognizer()
            lastPartialText = ""
            deliveredFinalForSession = false

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1600L)
            }

            _state.update {
                it.copy(
                    isAvailable = true,
                    isListening = true,
                    partialTranscript = "",
                    rmsLevel = 0f,
                    errorMessage = null,
                )
            }
            try {
                recognizer?.startListening(intent)
            } catch (_: Exception) {
                _state.update {
                    it.copy(
                        isListening = false,
                        errorMessage = "Couldn't start microphone listening. Please try again.",
                    )
                }
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            if (!_state.value.isListening) return@post
            try {
                recognizer?.stopListening()
            } catch (_: Exception) {
                // Fall back gracefully if recognizer was already released
                finalizeWithFallback()
            }
        }
    }

    fun cancel() {
        mainHandler.post {
            deliveredFinalForSession = true
            try {
                recognizer?.cancel()
            } catch (_: Exception) {
            }
            _state.update {
                it.copy(isListening = false, partialTranscript = "", rmsLevel = 0f)
            }
        }
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    fun destroy() {
        mainHandler.post {
            try {
                recognizer?.destroy()
            } catch (_: Exception) {
            }
            recognizer = null
        }
    }

    private fun ensureRecognizer() {
        if (recognizer != null) return
        recognizer = SpeechRecognizer.createSpeechRecognizer(appContext).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _state.update { it.copy(isListening = true, errorMessage = null) }
                }

                override fun onBeginningOfSpeech() = Unit

                override fun onRmsChanged(rmsdB: Float) {
                    val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                    _state.update { it.copy(rmsLevel = normalized) }
                }

                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    _state.update { it.copy(isListening = false, rmsLevel = 0f) }
                }

                override fun onError(error: Int) {
                    val wasCancelled = deliveredFinalForSession
                    if (wasCancelled) return

                    // If user spoke words right before a timeout/no-match, still submit what we heard
                    if (lastPartialText.isNotBlank() &&
                        (error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || error == SpeechRecognizer.ERROR_NO_MATCH)
                    ) {
                        finalizeWithFallback()
                        return
                    }

                    val message = when (error) {
                        SpeechRecognizer.ERROR_AUDIO -> "Audio recording issue. Check your microphone."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required to listen."
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Voice recognition needs a connection or offline speech pack."
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> null // Keep quiet when user simply tapped without speaking
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Microphone is busy. Wait a second and tap again."
                        else -> "Voice input stopped (code $error). Try again or type."
                    }

                    _state.update {
                        it.copy(
                            isListening = false,
                            rmsLevel = 0f,
                            partialTranscript = "",
                            errorMessage = message,
                        )
                    }
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull()?.trim().orEmpty()
                        .ifEmpty { lastPartialText.trim() }
                    deliverResult(best)
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val partial = matches?.firstOrNull()?.trim().orEmpty()
                    if (partial.isNotEmpty()) {
                        lastPartialText = partial
                        _state.update { it.copy(partialTranscript = partial) }
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
        }
    }

    private fun finalizeWithFallback() {
        val text = lastPartialText.trim()
        deliverResult(text)
    }

    private fun deliverResult(text: String) {
        if (deliveredFinalForSession) return
        deliveredFinalForSession = true
        lastPartialText = ""
        _state.update {
            it.copy(isListening = false, partialTranscript = "", rmsLevel = 0f)
        }
        if (text.isNotEmpty()) {
            onFinalTranscript(text)
        }
    }
}
