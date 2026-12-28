package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.NativeLanguage
import com.example.data.model.TutorPreferences
import com.example.data.model.VoiceAccent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.tutorDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "linguavoice_prefs"
)

class TutorPreferencesRepository(private val context: Context) {

    private object Keys {
        val API_KEY = stringPreferencesKey("gemini_api_key")
        val NATIVE_LANGUAGE = stringPreferencesKey("native_language")
        val VOICE_ACCENT = stringPreferencesKey("voice_accent")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
    }

    val preferencesFlow: Flow<TutorPreferences> = context.tutorDataStore.data.map { prefs ->
        TutorPreferences(
            apiKey = prefs[Keys.API_KEY].orEmpty().trim(),
            nativeLanguage = NativeLanguage.fromId(prefs[Keys.NATIVE_LANGUAGE]),
            voiceAccent = VoiceAccent.fromBcp47(prefs[Keys.VOICE_ACCENT]),
            onboardingDone = prefs[Keys.ONBOARDING_DONE] ?: false,
        )
    }

    suspend fun savePreferences(
        apiKey: String,
        nativeLanguage: NativeLanguage,
        voiceAccent: VoiceAccent,
        markOnboardingDone: Boolean = true,
    ) {
        context.tutorDataStore.edit { prefs ->
            prefs[Keys.API_KEY] = apiKey.trim()
            prefs[Keys.NATIVE_LANGUAGE] = nativeLanguage.id
            prefs[Keys.VOICE_ACCENT] = voiceAccent.bcp47
            if (markOnboardingDone) {
                prefs[Keys.ONBOARDING_DONE] = true
            }
        }
    }

    suspend fun updateNativeLanguage(language: NativeLanguage) {
        context.tutorDataStore.edit { prefs ->
            prefs[Keys.NATIVE_LANGUAGE] = language.id
        }
    }

    suspend fun updateVoiceAccent(accent: VoiceAccent) {
        context.tutorDataStore.edit { prefs ->
            prefs[Keys.VOICE_ACCENT] = accent.bcp47
        }
    }

    suspend fun clearApiKey() {
        context.tutorDataStore.edit { prefs ->
            prefs.remove(Keys.API_KEY)
        }
    }
}
