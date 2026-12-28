package com.example.speech

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.data.model.TutorCharacter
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

    private data class PendingUtterance(
        val id: String,
        val text: String,
        val accent: VoiceAccent,
        val character: TutorCharacter,
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var pendingSpeak: PendingUtterance? = null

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
                                if (it.speakingMessageId == utteranceId) it.copy(speakingMessageId = null) else it
                            }
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        mainHandler.post {
                            _state.update {
                                if (it.speakingMessageId == utteranceId) it.copy(speakingMessageId = null) else it
                            }
                        }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        mainHandler.post {
                            _state.update {
                                if (it.speakingMessageId == utteranceId) it.copy(speakingMessageId = null) else it
                            }
                        }
                    }
                })
                tts?.setSpeechRate(0.95f)
            }
            mainHandler.post {
                _state.update { it.copy(isReady = ok) }
                if (ok) {
                    pendingSpeak?.let { req ->
                        pendingSpeak = null
                        speak(req.id, req.text, req.accent, req.character)
                    }
                }
            }
        }
    }

    fun speak(
        messageId: String,
        text: String,
        accent: VoiceAccent,
        character: TutorCharacter = TutorCharacter.FEMALE,
    ) {
        val engine = tts ?: return
        if (text.isBlank()) return

        if (!_state.value.isReady) {
            pendingSpeak = PendingUtterance(messageId, text, accent, character)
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

        // Gently tune pitch & pick a matching gender voice when available on the device
        engine.setPitch(character.voicePitch)
        runCatching {
            val activeLang = engine.voice?.locale?.language ?: "en"
            val candidateVoices = engine.voices.orEmpty().filter {
                it.locale.language.equals(activeLang, ignoreCase = true) && !it.isNetworkConnectionRequired
            }
            val matched = if (character == TutorCharacter.MALE) {
                candidateVoices.firstOrNull {
                    val n = it.name.lowercase()
                    n.contains("male") && !n.contains("female") || n.contains("#male") || n.contains("iom") || n.contains("tpd")
                }
            } else {
                candidateVoices.firstOrNull {
                    val n = it.name.lowercase()
                    n.contains("female") || n.contains("#female") || n.contains("sfg") || n.contains("tpf")
                }
            }
            if (matched != null) {
                engine.voice = matched
            }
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
