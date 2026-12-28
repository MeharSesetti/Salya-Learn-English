package com.example.speech

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.data.model.VoiceAccent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

data class TtsState(
    val isReady: Boolean = false,
    val speakingMessageId: String? = null,
)

class TtsController(context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var pendingSpeak: Triple<String, String, VoiceAccent>? = null

    private val _state = MutableStateFlow(TtsState())
    val state: StateFlow<TtsState> = _state.asStateFlow()

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            val ok = status == TextToSpeech.SUCCESS
            if (ok) {
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        mainHandler.post {
                            _state.update { it.copy(speakingMessageId = utteranceId) }
                        }
                    }

                    override fun onDone(utteranceId: String?) {
                        mainHandler.post {
                            _state.update {
                                if (it.speakingMessageId == utteranceId) {
                                    it.copy(speakingMessageId = null)
                                } else {
                                    it
                                }
                            }
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        mainHandler.post {
                            _state.update {
                                if (it.speakingMessageId == utteranceId) {
                                    it.copy(speakingMessageId = null)
                                } else {
                                    it
                                }
                            }
                        }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        mainHandler.post {
                            _state.update {
                                if (it.speakingMessageId == utteranceId) {
                                    it.copy(speakingMessageId = null)
                                } else {
                                    it
                                }
                            }
                        }
                    }
                })
                tts?.setSpeechRate(0.95f)
            }
            mainHandler.post {
                _state.update { it.copy(isReady = ok) }
                if (ok) {
                    pendingSpeak?.let { (id, text, accent) ->
                        pendingSpeak = null
                        speak(id, text, accent)
                    }
                }
            }
        }
    }

    fun speak(messageId: String, text: String, accent: VoiceAccent) {
        val engine = tts ?: return
        if (text.isBlank()) return

        if (!_state.value.isReady) {
            pendingSpeak = Triple(messageId, text, accent)
            return
        }

        val targetLocale = when (accent) {
            VoiceAccent.IN -> Locale.Builder().setLanguage("en").setRegion("IN").build()
            VoiceAccent.US -> Locale.US
        }

        val langResult = engine.setLanguage(targetLocale)
        if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale.US)
        }

        _state.update { it.copy(speakingMessageId = messageId) }
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, messageId)
    }

    fun stop() {
        pendingSpeak = null
        tts?.stop()
        _state.update { it.copy(speakingMessageId = null) }
    }

    fun shutdown() {
        pendingSpeak = null
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
