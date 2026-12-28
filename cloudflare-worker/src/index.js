/**
 * Salya-English-tutor Cloudflare Worker Proxy
 *
 * Keeps your free-tier Google AI Studio GEMINI_API_KEY strictly on Cloudflare's
 * edge servers so Android app users can practice with zero API key setup.
 *
 * Secrets (set via `npx wrangler secret put`):
 *   - GEMINI_API_KEY (required)
 *   - APP_TOKEN      (optional shared client token checked via X-App-Token)
 */

const GEMINI_ENDPOINT =
  "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent";

const ALLOWED_LANGUAGES = new Map([
  ["telugu", { name: "Telugu", label: "తెలుగు" }],
  ["hindi", { name: "Hindi", label: "हिन्दी" }],
  ["tamil", { name: "Tamil", label: "தமிழ்" }],
  ["kannada", { name: "Kannada", label: "ಕನ್ನಡ" }],
  ["malayalam", { name: "Malayalam", label: "മലയാളം" }],
  ["spanish", { name: "Spanish", label: "Español" }],
  ["arabic", { name: "Arabic", label: "العربية" }],
  ["german", { name: "German", label: "Deutsch" }],
  ["french", { name: "French", label: "Français" }],
  ["japanese", { name: "Japanese", label: "日本語" }],
  ["english", { name: "English", label: "English" }],
]);

const SCENARIO_PROMPTS = {
  free_talk:
    "You are a warm, encouraging English conversation partner for relaxed Free Talk. Ask curious, easy-to-answer follow-up questions about everyday life, hobbies, movies, or travel.",
  job_interview:
    "You are a supportive yet realistic hiring manager conducting a friendly English job interview. Ask one clear interview question at a time and give constructive phrasing upgrades.",
  ordering_food:
    "You are a friendly barista and restaurant server helping the learner practice ordering food, customizing drinks, asking about ingredients, and requesting the bill.",
  office_talk:
    "You are a friendly coworker having casual office small talk during a morning coffee break or before a standup meeting. Keep English natural, idiomatic, and approachable.",
  daily_routine:
    "You are a patient English coach helping the learner narrate their daily routine smoothly using natural present-tense verbs, time expressions, and connectors.",
};

function corsHeaders(env) {
  return {
    "Access-Control-Allow-Origin": env.ALLOWED_ORIGIN || "*",
    "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
    "Access-Control-Allow-Headers": "Content-Type, X-App-Token",
    "Content-Type": "application/json; charset=utf-8",
  };
}

function jsonResponse(body, status, env) {
  return new Response(JSON.stringify(body), {
    status,
    headers: corsHeaders(env),
  });
}

function buildSystemInstruction(scenarioId, languageId, tutorName) {
  const rolePrompt = SCENARIO_PROMPTS[scenarioId] || SCENARIO_PROMPTS.free_talk;
  const lang = ALLOWED_LANGUAGES.get(languageId) || ALLOWED_LANGUAGES.get("telugu");
  const safeName = tutorName === "Arjun" ? "Arjun" : "Salya";

  const tipGuidance =
    languageId === "english"
      ? "The learner already speaks English and wants to refine their fluency, grammar, and natural phrasing."
      : `The learner's native language is ${lang.name} (${lang.label}).`;

  const tipRule =
    languageId === "english"
      ? '- "tip": Exactly 1 helpful, concise sentence explaining the grammar fix, word choice, or a more natural phrasing tip written strictly in clear, simple English.'
      : `- "tip": Exactly 1 helpful, concise sentence explaining the grammar fix, word choice, or a natural phrasing tip written strictly in ${lang.name} (${lang.label}). Keep it encouraging and easy to read.`;

  return [
    `Your name is ${safeName}.`,
    rolePrompt,
    tipGuidance,
    "Always respond with a single valid JSON object containing exactly these three string fields:",
    '- "reply": A warm, natural conversational reply in English (1 to 3 concise sentences ideal for spoken Text-to-Speech, ending with a gentle follow-up question when natural). No markdown, no emojis.',
    '- "corrected": A grammatically corrected and more natural English version of the learner\'s latest message. If the learner\'s sentence is already natural and grammatically correct, return an empty string "".',
    tipRule,
  ].join("\n");
}

function sanitizeHistory(rawHistory, maxTurns, maxChars) {
  if (!Array.isArray(rawHistory)) return [];
  return rawHistory
    .slice(-maxTurns)
    .filter(
      (item) =>
        item &&
        (item.role === "user" || item.role === "model") &&
        typeof item.text === "string" &&
        item.text.trim().length > 0
    )
    .map((item) => ({
      role: item.role,
      parts: [{ text: item.text.trim().slice(0, maxChars) }],
    }));
}

function extractTutorJson(geminiPayload) {
  const candidates = geminiPayload?.candidates;
  if (!Array.isArray(candidates) || candidates.length === 0) return null;
  const rawText = candidates[0]?.content?.parts?.[0]?.text;
  if (typeof rawText !== "string" || !rawText.trim()) return null;

  let cleaned = rawText.trim();
  if (cleaned.startsWith("```")) {
    cleaned = cleaned
      .replace(/^```json\s*/i, "")
      .replace(/^```\s*/, "")
      .replace(/```$/, "")
      .trim();
  }

  const parsed = JSON.parse(cleaned);
  if (typeof parsed.reply !== "string" || !parsed.reply.trim()) return null;
  return {
    reply: parsed.reply.trim(),
    corrected: typeof parsed.corrected === "string" ? parsed.corrected.trim() : "",
    tip: typeof parsed.tip === "string" ? parsed.tip.trim() : "",
  };
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);

    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: corsHeaders(env) });
    }

    if (request.method === "GET" && url.pathname === "/health") {
      return jsonResponse(
        {
          ok: true,
          service: "salya-english-tutor-proxy",
          configured: Boolean(env.GEMINI_API_KEY),
        },
        200,
        env
      );
    }

    if (request.method !== "POST" || url.pathname !== "/v1/tutor") {
      return jsonResponse({ error: "Not found" }, 404, env);
    }

    if (!env.GEMINI_API_KEY) {
      return jsonResponse(
        { error: "Worker GEMINI_API_KEY secret is not configured yet." },
        503,
        env
      );
    }

    // Optional shared token gate if you set APP_TOKEN secret on Cloudflare
    if (env.APP_TOKEN) {
      const incomingToken = request.headers.get("X-App-Token") || "";
      if (incomingToken !== env.APP_TOKEN) {
        return jsonResponse({ error: "Unauthorized client token" }, 401, env);
      }
    }

    let body;
    try {
      const text = await request.text();
      if (text.length > 24000) {
        return jsonResponse({ error: "Request body too large" }, 413, env);
      }
      body = JSON.parse(text);
    } catch {
      return jsonResponse({ error: "Invalid JSON body" }, 400, env);
    }

    const maxTurns = Math.min(Math.max(Number(env.MAX_HISTORY_TURNS) || 10, 1), 16);
    const maxChars = Math.min(Math.max(Number(env.MAX_USER_CHARS) || 1000, 100), 2000);

    const userInput = typeof body.userInput === "string" ? body.userInput.trim() : "";
    if (!userInput) {
      return jsonResponse({ error: "userInput is required" }, 400, env);
    }

    const scenarioId = typeof body.scenarioId === "string" ? body.scenarioId : "free_talk";
    const nativeLanguageId =
      typeof body.nativeLanguageId === "string" ? body.nativeLanguageId : "telugu";
    const tutorName = typeof body.tutorName === "string" ? body.tutorName : "Salya";

    const contents = sanitizeHistory(body.history, maxTurns, maxChars);
    contents.push({
      role: "user",
      parts: [{ text: userInput.slice(0, maxChars) }],
    });

    const geminiRequestBody = {
      system_instruction: {
        parts: [{ text: buildSystemInstruction(scenarioId, nativeLanguageId, tutorName) }],
      },
      contents,
      generationConfig: {
        temperature: 0.7,
        responseMimeType: "application/json",
        responseSchema: {
          type: "OBJECT",
          properties: {
            reply: { type: "STRING" },
            corrected: { type: "STRING" },
            tip: { type: "STRING" },
          },
          required: ["reply", "corrected", "tip"],
        },
      },
    };

    try {
      const upstream = await fetch(GEMINI_ENDPOINT, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "x-goog-api-key": env.GEMINI_API_KEY,
        },
        body: JSON.stringify(geminiRequestBody),
      });

      if (!upstream.ok) {
        const status = upstream.status === 429 ? 429 : 502;
        const message =
          upstream.status === 429
            ? "Free-tier rate limit reached on the proxy. Please wait a moment and try again."
            : `Upstream Gemini API error (${upstream.status}).`;
        return jsonResponse({ error: message }, status, env);
      }

      const payload = await upstream.json();
      const parsed = extractTutorJson(payload);
      if (!parsed) {
        return jsonResponse(
          { error: "Unexpected response format from Gemini." },
          502,
          env
        );
      }

      return jsonResponse(parsed, 200, env);
    } catch {
      return jsonResponse(
        { error: "Failed to reach Gemini from the Cloudflare Worker." },
        502,
        env
      );
    }
  },
};
