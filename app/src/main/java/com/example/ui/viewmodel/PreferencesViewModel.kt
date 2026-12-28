package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.ConnectionMode
import com.example.data.model.NativeLanguage
import com.example.data.model.TutorCharacter
import com.example.data.model.TutorPreferences
import com.example.data.model.VoiceAccent
import com.example.data.preferences.TutorPreferencesRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class PreferencesUiState(
    val isLoaded: Boolean = false,
    val preferences: TutorPreferences = TutorPreferences(),
)

class PreferencesViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = TutorPreferencesRepository(application.applicationContext)

    private val _uiState = MutableStateFlow(PreferencesUiState())
    val uiState: StateFlow<PreferencesUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.preferencesFlow.collect { prefs ->
                _uiState.value = PreferencesUiState(
                    isLoaded = true,
                    preferences = prefs,
                )
            }
        }
    }

    fun savePreferences(
        connectionMode: ConnectionMode,
        proxyUrl: String,
        proxyAppToken: String,
        apiKey: String,
        nativeLanguage: NativeLanguage,
        voiceAccent: VoiceAccent,
        tutorCharacter: TutorCharacter,
        onSaved: () -> Unit = {},
    ) {
        viewModelScope.launch {
            repository.savePreferences(
                connectionMode = connectionMode,
                proxyUrl = proxyUrl,
                proxyAppToken = proxyAppToken,
                apiKey = apiKey,
                nativeLanguage = nativeLanguage,
                voiceAccent = voiceAccent,
                tutorCharacter = tutorCharacter,
                markOnboardingDone = true,
            )
            onSaved()
        }
    }

    fun clearApiKey(onCleared: () -> Unit = {}) {
        viewModelScope.launch {
            repository.clearApiKey()
            onCleared()
        }
    }

    fun quickUpdateCharacter(character: TutorCharacter) {
        viewModelScope.launch {
            repository.updateTutorCharacter(character)
        }
    }

    fun quickUpdateAccent(accent: VoiceAccent) {
        viewModelScope.launch {
            repository.updateVoiceAccent(accent)
        }
    }
}
