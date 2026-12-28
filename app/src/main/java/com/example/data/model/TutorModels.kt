package com.example.data.model

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.R

enum class NativeLanguage(
    val id: String,
    val englishName: String,
    val nativeLabel: String,
) {
    TELUGU("telugu", "Telugu", "తెలుగు"),
    HINDI("hindi", "Hindi", "हिन्दी"),
    TAMIL("tamil", "Tamil", "தமிழ்"),
    KANNADA("kannada", "Kannada", "ಕನ್ನಡ"),
    MALAYALAM("malayalam", "Malayalam", "മലയാളം"),
    SPANISH("spanish", "Spanish", "Español"),
    ARABIC("arabic", "Arabic", "العربية"),
    GERMAN("german", "German", "Deutsch"),
    FRENCH("french", "French", "Français"),
    JAPANESE("japanese", "Japanese", "日本語"),
    ENGLISH("english", "English", "English");

    companion object {
        fun fromId(id: String?): NativeLanguage =
            entries.firstOrNull { it.id == id } ?: TELUGU
    }
}

enum class VoiceAccent(
    val bcp47: String,
    val shortLabel: String,
    @StringRes val labelRes: Int,
) {
    US("en-US", "en-US", R.string.settings_accent_us),
    IN("en-IN", "en-IN", R.string.settings_accent_in);

    companion object {
        fun fromBcp47(tag: String?): VoiceAccent =
            entries.firstOrNull { it.bcp47 == tag } ?: US
    }
}

enum class ConnectionMode(val id: String) {
    PROXY("proxy"),
    BYOK("byok");

    companion object {
        fun fromId(id: String?): ConnectionMode =
            entries.firstOrNull { it.id == id } ?: PROXY
    }
}

enum class TutorCharacter(
    val id: String,
    val displayName: String,
    @StringRes val roleLabelRes: Int,
    @StringRes val styleDescRes: Int,
    val voicePitch: Float,
) {
    FEMALE(
        id = "salya",
        displayName = "Salya",
        roleLabelRes = R.string.tutor_character_female,
        styleDescRes = R.string.tutor_character_female_desc,
        voicePitch = 1.04f,
    ),
    MALE(
        id = "arjun",
        displayName = "Arjun",
        roleLabelRes = R.string.tutor_character_male,
        styleDescRes = R.string.tutor_character_male_desc,
        voicePitch = 0.88f,
    );

    companion object {
        fun fromId(id: String?): TutorCharacter =
            entries.firstOrNull { it.id == id } ?: FEMALE
    }
}

data class TutorPreferences(
    val connectionMode: ConnectionMode = ConnectionMode.PROXY,
    val proxyUrl: String = DEFAULT_PROXY_URL,
    val proxyAppToken: String = "",
    val apiKey: String = "",
    val nativeLanguage: NativeLanguage = NativeLanguage.TELUGU,
    val voiceAccent: VoiceAccent = VoiceAccent.US,
    val tutorCharacter: TutorCharacter = TutorCharacter.FEMALE,
    val onboardingDone: Boolean = false,
) {
    companion object {
        const val DEFAULT_PROXY_URL = "https://salya.mehartech.online"
    }
    val hasValidProxyUrl: Boolean
        get() = proxyUrl.trim().startsWith("https://", ignoreCase = true) && proxyUrl.trim().length > 10

    val hasApiKey: Boolean get() = apiKey.isNotBlank()

    val isConfigured: Boolean
        get() = when (connectionMode) {
            ConnectionMode.PROXY -> hasValidProxyUrl
            ConnectionMode.BYOK -> hasApiKey
        }
}

data class PracticeScenario(
    val id: String,
    @StringRes val titleRes: Int,
    @StringRes val descriptionRes: Int,
    val icon: ImageVector,
    val accentIndex: Int, // 0=teal, 1=amber, 2=slate
    val starterEnglish: String,
    val systemRolePrompt: String,
    val quickReplies: List<String>,
)

object Scenarios {
    val all: List<PracticeScenario> = listOf(
        PracticeScenario(
            id = "free_talk",
            titleRes = R.string.scenario_free_talk_title,
            descriptionRes = R.string.scenario_free_talk_desc,
            icon = Icons.Rounded.AutoAwesome,
            accentIndex = 0,
            starterEnglish = "Hey! Great to chat with you today. What's something fun or interesting that happened to you recently?",
            systemRolePrompt = "You are a warm, encouraging English conversation partner for relaxed Free Talk. Ask curious, easy-to-answer follow-up questions about everyday life, hobbies, movies, or travel.",
            quickReplies = listOf(
                "I watched a good movie yesterday.",
                "I want to talk about my weekend.",
                "Ask me an interesting question.",
            ),
        ),
        PracticeScenario(
            id = "job_interview",
            titleRes = R.string.scenario_job_interview_title,
            descriptionRes = R.string.scenario_job_interview_desc,
            icon = Icons.Rounded.Badge,
            accentIndex = 2,
            starterEnglish = "Welcome, and thanks for joining today's interview! To start us off, could you tell me a little bit about yourself and your background?",
            systemRolePrompt = "You are a supportive yet realistic hiring manager conducting a friendly English job interview. Ask one clear interview question at a time and give constructive phrasing upgrades.",
            quickReplies = listOf(
                "I am a software engineer with two years experience.",
                "My biggest strength is solving problems calmly.",
                "I want to grow in a collaborative team.",
            ),
        ),
        PracticeScenario(
            id = "ordering_food",
            titleRes = R.string.scenario_ordering_food_title,
            descriptionRes = R.string.scenario_ordering_food_desc,
            icon = Icons.Rounded.Restaurant,
            accentIndex = 1,
            starterEnglish = "Hi there, welcome in! Are you ready to order, or would you like a moment to hear today's specials?",
            systemRolePrompt = "You are a friendly barista and restaurant server helping the learner practice ordering food, customizing drinks, asking about ingredients, and requesting the bill.",
            quickReplies = listOf(
                "Can I have one cappuccino please?",
                "What vegetarian dishes do you recommend?",
                "Could I get the bill, please?",
            ),
        ),
        PracticeScenario(
            id = "office_talk",
            titleRes = R.string.scenario_office_talk_title,
            descriptionRes = R.string.scenario_office_talk_desc,
            icon = Icons.Rounded.Coffee,
            accentIndex = 0,
            starterEnglish = "Morning! Grab your coffee. How is your week looking so far—anything exciting on your plate today?",
            systemRolePrompt = "You are a friendly coworker having casual office small talk during a morning coffee break or before a standup meeting. Keep English natural, idiomatic, and approachable.",
            quickReplies = listOf(
                "This week is pretty busy for me.",
                "Did you have a nice weekend?",
                "I am working on a new project update.",
            ),
        ),
        PracticeScenario(
            id = "daily_routine",
            titleRes = R.string.scenario_daily_routine_title,
            descriptionRes = R.string.scenario_daily_routine_desc,
            icon = Icons.Rounded.WbSunny,
            accentIndex = 1,
            starterEnglish = "Let's practice talking about your day! What time do you usually wake up, and what is the first thing you do in the morning?",
            systemRolePrompt = "You are a patient English coach helping the learner narrate their daily routine smoothly using natural present-tense verbs, time expressions, and connectors.",
            quickReplies = listOf(
                "I wake up at seven and make tea.",
                "After work, I like to go for a walk.",
                "Usually I sleep around eleven PM.",
            ),
        ),
    )

    fun byId(id: String?): PracticeScenario =
        all.firstOrNull { it.id == id } ?: all.first()
}

enum class MessageSender {
    USER,
    TUTOR,
}

data class ChatMessage(
    val id: String,
    val sender: MessageSender,
    val text: String,
    val corrected: String = "",
    val tip: String = "",
    val nativeLanguageName: String = "",
    val isStarter: Boolean = false,
    val showPerfectBadge: Boolean = false,
    val timestampMillis: Long = System.currentTimeMillis(),
)

data class GeminiTutorResponse(
    val reply: String,
    val corrected: String,
    val tip: String,
)
