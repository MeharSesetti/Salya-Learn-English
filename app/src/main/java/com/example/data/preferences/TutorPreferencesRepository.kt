package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.ConnectionMode
import com.example.data.model.NativeLanguage
import com.example.data.model.TutorCharacter
import com.example.data.model.TutorPreferences
import com.example.data.model.VoiceAccent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.tutorDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "linguavoice_prefs"
)

class TutorPreferencesRepository(private val context: Context) {

    private object Keys {
        val CONNECTION_MODE = stringPreferencesKey("connection_mode")
        val PROXY_URL = stringPreferencesKey("proxy_url")
        val PROXY_APP_TOKEN = stringPreferencesKey("proxy_app_token")
        val API_KEY = stringPreferencesKey("gemini_api_key")
        val NATIVE_LANGUAGE = stringPreferencesKey("native_language")
        val VOICE_ACCENT = stringPreferencesKey("voice_accent")
        val TUTOR_CHARACTER = stringPreferencesKey("tutor_character")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
    }

    val preferencesFlow: Flow<TutorPreferences> = context.tutorDataStore.data.map { prefs ->
        val savedKey = prefs[Keys.API_KEY].orEmpty().trim()
        val storedProxy = prefs[Keys.PROXY_URL]?.trim()
        val savedProxy = if (storedProxy.isNullOrEmpty()) TutorPreferences.DEFAULT_PROXY_URL else storedProxy
        val storedMode = prefs[Keys.CONNECTION_MODE]
        // Keep existing BYOK users smoothly on BYOK if they saved a key before proxy mode existed
        val resolvedMode = when {
            storedMode != null -> ConnectionMode.fromId(storedMode)
            savedKey.isNotEmpty() && storedProxy.isNullOrEmpty() -> ConnectionMode.BYOK
            else -> ConnectionMode.PROXY
        }

        TutorPreferences(
            connectionMode = resolvedMode,
            proxyUrl = savedProxy,
            proxyAppToken = prefs[Keys.PROXY_APP_TOKEN].orEmpty().trim(),
            apiKey = savedKey,
            nativeLanguage = NativeLanguage.fromId(prefs[Keys.NATIVE_LANGUAGE]),
            voiceAccent = VoiceAccent.fromBcp47(prefs[Keys.VOICE_ACCENT]),
            tutorCharacter = TutorCharacter.fromId(prefs[Keys.TUTOR_CHARACTER]),
            onboardingDone = prefs[Keys.ONBOARDING_DONE] ?: false,
        )
    }

    suspend fun savePreferences(
        connectionMode: ConnectionMode,
        proxyUrl: String,
        proxyAppToken: String,
        apiKey: String,
        nativeLanguage: NativeLanguage,
        voiceAccent: VoiceAccent,
        tutorCharacter: TutorCharacter,
        markOnboardingDone: Boolean = true,
    ) {
        context.tutorDataStore.edit { prefs ->
            prefs[Keys.CONNECTION_MODE] = connectionMode.id
            prefs[Keys.PROXY_URL] = proxyUrl.trim().trimEnd('/')
            prefs[Keys.PROXY_APP_TOKEN] = proxyAppToken.trim()
            prefs[Keys.API_KEY] = apiKey.trim()
            prefs[Keys.NATIVE_LANGUAGE] = nativeLanguage.id
            prefs[Keys.VOICE_ACCENT] = voiceAccent.bcp47
            prefs[Keys.TUTOR_CHARACTER] = tutorCharacter.id
            if (markOnboardingDone) {
                prefs[Keys.ONBOARDING_DONE] = true
            }
        }
    }

    suspend fun updateTutorCharacter(character: TutorCharacter) {
        context.tutorDataStore.edit { prefs ->
            prefs[Keys.TUTOR_CHARACTER] = character.id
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
