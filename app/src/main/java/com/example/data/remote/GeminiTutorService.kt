package com.example.data.remote

import com.example.data.model.ChatMessage
import com.example.data.model.ConnectionMode
import com.example.data.model.GeminiTutorResponse
import com.example.data.model.MessageSender
import com.example.data.model.NativeLanguage
import com.example.data.model.PracticeScenario
import com.example.data.model.TutorCharacter
import com.example.data.model.TutorPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

sealed class GeminiResult {
    data class Success(val data: GeminiTutorResponse) : GeminiResult()
    data class Error(val message: String, val isAuthError: Boolean = false) : GeminiResult()
}

class GeminiTutorService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun sendTurn(
        preferences: TutorPreferences,
        scenario: PracticeScenario,
        history: List<ChatMessage>,
        userTranscript: String,
    ): GeminiResult = withContext(Dispatchers.IO) {
        val cleanedInput = userTranscript.trim()
        if (cleanedInput.isEmpty()) {
            return@withContext GeminiResult.Error("Please say or type a message first.")
        }

        when (preferences.connectionMode) {
            ConnectionMode.PROXY -> sendViaCloudflareProxy(
                proxyUrl = preferences.proxyUrl,
                appToken = preferences.proxyAppToken,
                scenario = scenario,
                nativeLanguage = preferences.nativeLanguage,
                character = preferences.tutorCharacter,
                history = history,
                userInput = cleanedInput,
            )

            ConnectionMode.BYOK -> sendDirectlyToGemini(
                apiKey = preferences.apiKey,
                scenario = scenario,
                nativeLanguage = preferences.nativeLanguage,
                character = preferences.tutorCharacter,
                history = history,
                userInput = cleanedInput,
            )
        }
    }

    private fun sendViaCloudflareProxy(
        proxyUrl: String,
        appToken: String,
        scenario: PracticeScenario,
        nativeLanguage: NativeLanguage,
        character: TutorCharacter,
        history: List<ChatMessage>,
        userInput: String,
    ): GeminiResult {
        val baseUrl = proxyUrl.trim().trimEnd('/')
        if (baseUrl.isEmpty()) {
            return GeminiResult.Error(
                message = "No Cloudflare Worker URL configured. Open Tutor Setup to paste your worker URL or switch to BYOK.",
                isAuthError = true,
            )
        }
        if (!baseUrl.startsWith("https://", ignoreCase = true)) {
            return GeminiResult.Error(
                message = "Proxy URL must start with https:// for secure voice requests.",
                isAuthError = true,
            )
        }

        val historyArray = JSONArray()
        for (msg in history.takeLast(10)) {
            if (msg.text.isNotBlank()) {
                historyArray.put(
                    JSONObject()
                        .put("role", if (msg.sender == MessageSender.USER) "user" else "model")
                        .put("text", msg.text)
                )
            }
        }

        val payload = JSONObject()
            .put("scenarioId", scenario.id)
            .put("nativeLanguageId", nativeLanguage.id)
            .put("tutorName", character.displayName)
            .put("userInput", userInput)
            .put("history", historyArray)

        val requestBuilder = Request.Builder()
            .url("$baseUrl/v1/tutor")
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))

        if (appToken.isNotBlank()) {
            requestBuilder.addHeader("X-App-Token", appToken.trim())
        }

        return try {
            client.newCall(requestBuilder.build()).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return mapProxyError(response.code, rawBody)
                }
                val parsed = parseDirectTutorJson(rawBody)
                parsed?.let { GeminiResult.Success(it) }
                    ?: GeminiResult.Error("Received an unexpected format from the proxy. Please try again.")
            }
        } catch (_: IOException) {
            GeminiResult.Error("Couldn't connect to your Cloudflare Worker proxy. Check the URL and internet connection.")
        } catch (e: Exception) {
            GeminiResult.Error("Proxy request failed: ${e.localizedMessage ?: "unknown error"}")
        }
    }

    private fun sendDirectlyToGemini(
        apiKey: String,
        scenario: PracticeScenario,
        nativeLanguage: NativeLanguage,
        character: TutorCharacter,
        history: List<ChatMessage>,
        userInput: String,
    ): GeminiResult {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isEmpty()) {
            return GeminiResult.Error(
                message = "No Gemini API key configured. Open Tutor Setup to add your free key.",
                isAuthError = true,
            )
        }

        val systemInstruction = buildSystemInstruction(scenario, nativeLanguage, character)
        val payload = buildDirectGeminiRequestBody(systemInstruction, history, userInput)

        val request = Request.Builder()
            .url(GEMINI_ENDPOINT)
            .addHeader("x-goog-api-key", trimmedKey)
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return mapHttpError(response.code, rawBody)
                }
                val parsed = parseGeminiEnvelope(rawBody)
                parsed?.let { GeminiResult.Success(it) }
                    ?: GeminiResult.Error("Received an unexpected format from Gemini. Please try again.")
            }
        } catch (_: IOException) {
            GeminiResult.Error("Network error while reaching Gemini. Check your connection and try again.")
        } catch (e: Exception) {
            GeminiResult.Error("Could not process tutor response: ${e.localizedMessage ?: "unknown error"}")
        }
    }

    private fun buildSystemInstruction(
        scenario: PracticeScenario,
        nativeLanguage: NativeLanguage,
        character: TutorCharacter,
    ): String {
        val personaStyle = if (character == TutorCharacter.MALE) {
            "Your voice is calm, confident, warm, and encouraging—like an executive mentor who is easy to talk to."
        } else {
            "Your voice is bright, empathetic, warm, and upbeat—like a friendly personal coach who makes speaking effortless."
        }
        val tipLanguage = if (nativeLanguage == NativeLanguage.ENGLISH) {
            "clear, friendly plain English"
        } else {
            "${nativeLanguage.englishName} (${nativeLanguage.nativeLabel})"
        }

        return """
            Your name is ${character.displayName}. $personaStyle
            ${scenario.systemRolePrompt}

            HOW TO SOUND HUMAN (CRITICAL):
            - Speak in 1 or 2 short, natural spoken sentences (max 30 words) so it feels like a real back-and-forth video call.
            - React genuinely FIRST to what they actually said (curiosity, empathy, humor, agreement), then flow into one effortless follow-up question.
            - NEVER say robotic teacher lines like "That's a great start", "Great job, now tell me", "As an AI", or "Let's practice".
            - Vary your sentence openings every single turn.
            - No markdown, no emojis, no bullet lists, no quotes around the whole reply.

            OUTPUT FORMAT (STRICT JSON ONLY):
            Return EXACTLY one valid JSON object with these 3 string keys and nothing outside the braces:
            {"reply":"your natural spoken response","corrected":"improved version of user sentence, or empty string if already natural","tip":"one short encouraging grammar or phrasing tip in $tipLanguage, or empty string if not needed"}
        """.trimIndent()
    }

    private fun buildDirectGeminiRequestBody(
        systemInstruction: String,
        history: List<ChatMessage>,
        latestUserInput: String,
    ): JSONObject {
        val contents = JSONArray()
        for (msg in history.takeLast(10)) {
            if (msg.text.isNotBlank()) {
                contents.put(
                    JSONObject()
                        .put("role", if (msg.sender == MessageSender.USER) "user" else "model")
                        .put("parts", JSONArray().put(JSONObject().put("text", msg.text)))
                )
            }
        }
        contents.put(
            JSONObject()
                .put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", latestUserInput)))
        )

        val responseSchema = JSONObject()
            .put("type", "OBJECT")
            .put(
                "properties",
                JSONObject()
                    .put("reply", JSONObject().put("type", "STRING"))
                    .put("corrected", JSONObject().put("type", "STRING"))
                    .put("tip", JSONObject().put("type", "STRING"))
            )
            .put("required", JSONArray().put("reply").put("corrected").put("tip"))

        return JSONObject()
            .put(
                "system_instruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))
            )
            .put("contents", contents)
            .put(
                "generationConfig",
                JSONObject()
                    .put("temperature", 0.7)
                    .put("responseMimeType", "application/json")
                    .put("responseSchema", responseSchema)
            )
    }

    private fun cleanSpokenText(text: String): String {
        var s = text.replace(Regex("```json|```", RegexOption.IGNORE_CASE), "")
        val replyMatches = Regex("""["']?reply["']?\s*:\s*""", RegexOption.IGNORE_CASE).findAll(s).toList()
        if (replyMatches.isNotEmpty()) {
            val last = replyMatches.last()
            s = s.substring(last.range.last + 1)
        }
        return s
            .replace(Regex("""["']?corrected["']?\s*:[\s\S]*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""["']?tip["']?\s*:[\s\S]*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("[{}]"), "")
            .trim { it.isWhitespace() || it == '"' || it == '\'' || it == ',' || it == ':' }
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun cleanFieldText(text: String): String =
        text.replace(Regex("```json|```", RegexOption.IGNORE_CASE), "")
            .replace(Regex("[{}]"), "")
            .trim { it.isWhitespace() || it == '"' || it == '\'' || it == ',' || it == ':' }
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun tryParseJsonObject(candidate: String): GeminiTutorResponse? {
        return try {
            val parsed = JSONObject(candidate)
            val reply = cleanSpokenText(parsed.optString("reply", ""))
            if (reply.isEmpty()) return null
            GeminiTutorResponse(
                reply = reply,
                corrected = cleanFieldText(parsed.optString("corrected", "")),
                tip = cleanFieldText(parsed.optString("tip", "")),
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun parseDirectTutorJson(rawJson: String): GeminiTutorResponse? {
        val cleaned = rawJson
            .trim()
            .replace(Regex("^```(?:json)?\\s*", RegexOption.IGNORE_CASE), "")
            .replace(Regex("```\\s*$"), "")
            .trim()
        if (cleaned.isEmpty()) return null

        // 1. Direct valid JSON
        tryParseJsonObject(cleaned)?.let { return it }

        // 2. JSON embedded inside outer braces
        val firstBrace = cleaned.indexOf('{')
        val lastBrace = cleaned.lastIndexOf('}')
        if (firstBrace != -1 && lastBrace > firstBrace) {
            tryParseJsonObject(cleaned.substring(firstBrace, lastBrace + 1))?.let { return it }
        }

        // 3. Malformed pseudo-JSON (e.g. text "reply": ... "corrected": ... "tip": ...)
        val keySplitRegex = Regex(
            """["']?reply["']?\s*:\s*([\s\S]*?)(?:,\s*|\s+)["']?corrected["']?\s*:\s*([\s\S]*?)(?:,\s*|\s+)["']?tip["']?\s*:\s*([\s\S]*)$""",
            RegexOption.IGNORE_CASE,
        )
        keySplitRegex.find(cleaned)?.let { match ->
            val reply = cleanSpokenText(match.groupValues[1])
            if (reply.isNotEmpty()) {
                return GeminiTutorResponse(
                    reply = reply,
                    corrected = cleanFieldText(match.groupValues[2]),
                    tip = cleanFieldText(match.groupValues[3]),
                )
            }
        }

        // 4. Plain fallback with all stray JSON keys stripped
        val replyOnly = cleanSpokenText(cleaned)
        return replyOnly.takeIf { it.isNotEmpty() }?.let {
            GeminiTutorResponse(reply = it.take(400), corrected = "", tip = "")
        }
    }

    private fun parseGeminiEnvelope(rawBody: String): GeminiTutorResponse? {
        return try {
            val root = JSONObject(rawBody)
            val candidates = root.optJSONArray("candidates") ?: return null
            if (candidates.length() == 0) return null
            val content = candidates.getJSONObject(0).optJSONObject("content") ?: return null
            val parts = content.optJSONArray("parts") ?: return null
            if (parts.length() == 0) return null
            val text = parts.getJSONObject(0).optString("text", "")
            parseDirectTutorJson(text)
        } catch (_: Exception) {
            null
        }
    }

    private fun mapProxyError(code: Int, rawBody: String): GeminiResult.Error {
        val detail = try {
            JSONObject(rawBody).optString("error").orEmpty()
        } catch (_: Exception) {
            ""
        }
        return when (code) {
            401, 403 -> GeminiResult.Error(
                detail.ifBlank { "Proxy rejected this request ($code). Check your optional App Token in Tutor Setup." },
                isAuthError = true,
            )
            429 -> GeminiResult.Error(
                detail.ifBlank { "Free-tier rate limit reached on the proxy. Please wait a moment and try again." }
            )
            503 -> GeminiResult.Error(
                detail.ifBlank { "Cloudflare Worker AI binding or API secret is not configured yet." },
                isAuthError = true,
            )
            else -> GeminiResult.Error(detail.ifBlank { "Proxy error ($code). Please try again." })
        }
    }

    private fun mapHttpError(code: Int, rawBody: String): GeminiResult.Error {
        val apiDetail = try {
            JSONObject(rawBody).optJSONObject("error")?.optString("message").orEmpty()
        } catch (_: Exception) {
            ""
        }

        return when (code) {
            400 -> if (apiDetail.contains("API key", ignoreCase = true)) {
                GeminiResult.Error("Your Gemini API key looks invalid. Please check it in Tutor Setup.", isAuthError = true)
            } else {
                GeminiResult.Error("Request error ($code): ${apiDetail.ifBlank { "Please try again." }}")
            }
            401, 403 -> GeminiResult.Error(
                "Gemini rejected this API key ($code). Double-check your key in Tutor Setup.",
                isAuthError = true,
            )
            404 -> GeminiResult.Error("Model endpoint not found ($code). Please update or retry.")
            429 -> GeminiResult.Error("Rate limit reached on your API key. Wait a moment and try again.")
            in 500..599 -> GeminiResult.Error("Gemini service is temporarily busy ($code). Try again shortly.")
            else -> GeminiResult.Error("API error ($code). ${apiDetail.ifBlank { "Please try again." }}")
        }
    }

    companion object {
        private const val GEMINI_ENDPOINT =
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent"
    }
}
