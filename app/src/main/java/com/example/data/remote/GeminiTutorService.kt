package com.example.data.remote

import com.example.data.model.ChatMessage
import com.example.data.model.GeminiTutorResponse
import com.example.data.model.MessageSender
import com.example.data.model.NativeLanguage
import com.example.data.model.PracticeScenario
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
        apiKey: String,
        scenario: PracticeScenario,
        nativeLanguage: NativeLanguage,
        history: List<ChatMessage>,
        userTranscript: String,
    ): GeminiResult = withContext(Dispatchers.IO) {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isEmpty()) {
            return@withContext GeminiResult.Error(
                message = "No Gemini API key configured. Open Tutor Setup to add your free key.",
                isAuthError = true,
            )
        }

        val cleanedInput = userTranscript.trim()
        if (cleanedInput.isEmpty()) {
            return@withContext GeminiResult.Error("Please say or type a message first.")
        }

        val systemInstruction = buildSystemInstruction(scenario, nativeLanguage)
        val payload = buildRequestBody(systemInstruction, history, cleanedInput)

        val request = Request.Builder()
            .url(GEMINI_ENDPOINT)
            .addHeader("x-goog-api-key", trimmedKey)
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        try {
            client.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext mapHttpError(response.code, rawBody)
                }
                val parsed = parseGeminiJsonResponse(rawBody)
                if (parsed == null) {
                    GeminiResult.Error("Received an unexpected format from Gemini. Please try again.")
                } else {
                    GeminiResult.Success(parsed)
                }
            }
        } catch (e: IOException) {
            GeminiResult.Error("Network error while reaching Gemini. Check your connection and try again.")
        } catch (e: Exception) {
            GeminiResult.Error("Could not process tutor response: ${e.localizedMessage ?: "unknown error"}")
        }
    }

    private fun buildSystemInstruction(
        scenario: PracticeScenario,
        nativeLanguage: NativeLanguage,
    ): String {
        val tipLanguageGuidance = if (nativeLanguage == NativeLanguage.ENGLISH) {
            "The learner already speaks English and wants to refine their fluency, grammar, and natural phrasing."
        } else {
            "The learner's native language is ${nativeLanguage.englishName} (${nativeLanguage.nativeLabel})."
        }
        val tipFieldInstruction = if (nativeLanguage == NativeLanguage.ENGLISH) {
            """- "tip": Exactly 1 helpful, concise sentence explaining the grammar fix, word choice, or a more natural phrasing tip written strictly in clear, simple English."""
        } else {
            """- "tip": Exactly 1 helpful, concise sentence explaining the grammar fix, word choice, or a natural phrasing tip written strictly in ${nativeLanguage.englishName} (${nativeLanguage.nativeLabel}). Keep it encouraging and easy to read."""
        }

        return """
            ${scenario.systemRolePrompt}
            $tipLanguageGuidance

            Always respond with a single valid JSON object containing exactly these three string fields:
            - "reply": A warm, natural conversational reply in English (1 to 3 concise sentences ideal for spoken Text-to-Speech, ending with a gentle follow-up question when natural). No markdown, no emojis.
            - "corrected": A grammatically corrected and more natural English version of the learner's latest message. If the learner's sentence is already natural and grammatically correct, return an empty string "".
            $tipFieldInstruction
        """.trimIndent()
    }

    private fun buildRequestBody(
        systemInstruction: String,
        history: List<ChatMessage>,
        latestUserInput: String,
    ): JSONObject {
        val contents = JSONArray()

        // Include up to the last 10 turns so conversations stay crisp and context-aware
        val recentHistory = history.takeLast(10)
        for (msg in recentHistory) {
            val role = if (msg.sender == MessageSender.USER) "user" else "model"
            val textContent = if (msg.sender == MessageSender.TUTOR) {
                msg.text
            } else {
                msg.text
            }
            if (textContent.isNotBlank()) {
                contents.put(
                    JSONObject()
                        .put("role", role)
                        .put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", textContent))
                        )
                )
            }
        }

        // Append the latest user turn
        contents.put(
            JSONObject()
                .put("role", "user")
                .put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", latestUserInput))
                )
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
            .put(
                "required",
                JSONArray().put("reply").put("corrected").put("tip")
            )

        val generationConfig = JSONObject()
            .put("temperature", 0.7)
            .put("responseMimeType", "application/json")
            .put("responseSchema", responseSchema)

        return JSONObject()
            .put(
                "system_instruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", systemInstruction))
                )
            )
            .put("contents", contents)
            .put("generationConfig", generationConfig)
    }

    private fun parseGeminiJsonResponse(rawBody: String): GeminiTutorResponse? {
        return try {
            val root = JSONObject(rawBody)
            val candidates = root.optJSONArray("candidates") ?: return null
            if (candidates.length() == 0) return null
            val content = candidates.getJSONObject(0).optJSONObject("content") ?: return null
            val parts = content.optJSONArray("parts") ?: return null
            if (parts.length() == 0) return null
            var text = parts.getJSONObject(0).optString("text", "").trim()
            if (text.isEmpty()) return null

            // Strip accidental markdown code fences if present
            if (text.startsWith("```")) {
                text = text
                    .removePrefix("```json")
                    .removePrefix("```")
                    .removeSuffix("```")
                    .trim()
            }

            val parsed = JSONObject(text)
            val reply = parsed.optString("reply", "").trim()
            val corrected = parsed.optString("corrected", "").trim()
            val tip = parsed.optString("tip", "").trim()
            if (reply.isEmpty()) return null

            GeminiTutorResponse(
                reply = reply,
                corrected = corrected,
                tip = tip,
            )
        } catch (_: Exception) {
            null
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
