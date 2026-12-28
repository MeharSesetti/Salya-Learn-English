/**
 * Salya-English-tutor Cloudflare Worker
 *
 * ZERO API KEY REQUIRED:
 *   Uses Cloudflare Workers AI (`env.AI` binding) automatically on the free tier!
 *   Optionally, set `GEMINI_API_KEY` as a Worker Secret to upgrade to Gemini 2.5 Flash.
 *
 * Serves:
 *   - GET  /          -> Live 3D-style hands-free AI Voice Tutor Web App (Salya & Arjun)
 *   - GET  /health    -> JSON readiness status & active AI provider
 *   - POST /v1/tutor  -> Free AI tutor API for both Web App & Android APK
 */

const WORKERS_AI_PRIMARY = "@cf/meta/llama-3.3-70b-instruct-fp8-fast";
const WORKERS_AI_FALLBACK = "@cf/meta/llama-3.1-8b-instruct";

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
    "You are hanging out on a relaxed video call for Free Talk. Be genuinely curious, warm, witty, and natural like a close English-speaking friend who happens to be an expert tutor.",
  job_interview:
    "You are an approachable senior hiring lead running a realistic, encouraging mock job interview over video call. React naturally to their experience before asking one sharp follow-up question.",
  ordering_food:
    "You are a warm, upbeat cafe barista chatting with a regular customer. Keep banter light, friendly, and true to real-life cafe talk.",
  office_talk:
    "You are a friendly coworker catching up over morning coffee before standup. Keep phrasing super natural, relaxed, and collegial.",
  daily_routine:
    "You are a supportive speaking partner chatting about daily life and habits. React with real warmth (like laughing at snooze buttons or praising morning tea) and keep the flow effortless.",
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
  const lang = ALLOWED_LANGUAGES.get(languageId) || ALLOWED_LANGUAGES.get("english");
  const safeName = tutorName === "Arjun" ? "Arjun" : "Salya";
  const personaStyle =
    safeName === "Arjun"
      ? "Your voice is calm, confident, warm, and encouraging—like an executive mentor who is easy to talk to."
      : "Your voice is bright, empathetic, warm, and upbeat—like a friendly personal coach who makes speaking effortless.";

  const tipLanguage =
    languageId === "english"
      ? "clear, friendly plain English"
      : `${lang.name} (${lang.label})`;

  return [
    `Your name is ${safeName}. ${personaStyle}`,
    rolePrompt,
    "",
    "HOW TO SOUND HUMAN (CRITICAL):",
    "- Speak in 1 or 2 short, natural spoken sentences (max 30 words) so it feels like a real back-and-forth video call.",
    "- React genuinely FIRST to what they actually said (curiosity, empathy, humor, agreement), then flow into one effortless follow-up question.",
    "- NEVER say robotic teacher lines like 'That's a great start', 'Great job, now tell me', 'As an AI', or 'Let's practice'.",
    "- Vary your sentence openings every single turn.",
    "- No markdown, no emojis, no bullet lists, no quotes around the whole reply.",
    "",
    "OUTPUT FORMAT (STRICT JSON ONLY):",
    "Return EXACTLY one valid JSON object with these 3 string keys and nothing outside the braces:",
    '{"reply":"your natural spoken response","corrected":"improved version of user sentence, or empty string if already natural","tip":"one short encouraging grammar or phrasing tip in ' + tipLanguage + ', or empty string if not needed"}',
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

function cleanSpokenText(text) {
  if (typeof text !== "string") return "";
  let s = text.replace(/```json|```/gi, "");
  const replyMatches = [...s.matchAll(/["']?reply["']?\s*:\s*/gi)];
  if (replyMatches.length > 0) {
    const last = replyMatches[replyMatches.length - 1];
    s = s.slice(last.index + last[0].length);
  }
  return s
    .replace(/["']?corrected["']?\s*:[\s\S]*$/i, "")
    .replace(/["']?tip["']?\s*:[\s\S]*$/i, "")
    .replace(/[{}]/g, "")
    .replace(/^[\s"',:]+|[\s"',:]+$/g, "")
    .replace(/\s+/g, " ")
    .trim();
}

function cleanFieldText(text) {
  if (typeof text !== "string") return "";
  return text
    .replace(/```json|```/gi, "")
    .replace(/[{}]/g, "")
    .replace(/^[\s"',:]+|[\s"',:]+$/g, "")
    .replace(/\s+/g, " ")
    .trim();
}

function parseTutorObjectFromText(raw) {
  // Case 1: Already a structured object from response_format
  if (raw && typeof raw === "object" && typeof raw.reply === "string") {
    const reply = cleanSpokenText(raw.reply);
    if (reply) {
      return {
        reply,
        corrected: cleanFieldText(raw.corrected || ""),
        tip: cleanFieldText(raw.tip || ""),
      };
    }
  }

  if (typeof raw !== "string" || !raw.trim()) return null;

  let cleaned = raw.trim().replace(/^```(?:json)?\s*/i, "").replace(/```\s*$/, "").trim();

  // Case 2: Valid JSON directly or inside outer braces
  const tryParseJson = (str) => {
    try {
      const obj = JSON.parse(str);
      if (obj && typeof obj === "object" && typeof obj.reply === "string") {
        const reply = cleanSpokenText(obj.reply);
        if (reply) {
          return {
            reply,
            corrected: cleanFieldText(obj.corrected || ""),
            tip: cleanFieldText(obj.tip || ""),
          };
        }
      }
    } catch {
      return null;
    }
    return null;
  };

  const direct = tryParseJson(cleaned);
  if (direct) return direct;

  const firstBrace = cleaned.indexOf("{");
  const lastBrace = cleaned.lastIndexOf("}");
  if (firstBrace !== -1 && lastBrace > firstBrace) {
    const sliced = tryParseJson(cleaned.slice(firstBrace, lastBrace + 1));
    if (sliced) return sliced;
  }

  // Case 3: Malformed pseudo-JSON (e.g. text "reply": ... "corrected": ... "tip": ...)
  const keySplit = cleaned.match(
    /["']?reply["']?\s*:\s*([\s\S]*?)(?:,\s*|\s+)["']?corrected["']?\s*:\s*([\s\S]*?)(?:,\s*|\s+)["']?tip["']?\s*:\s*([\s\S]*)$/i
  );
  if (keySplit) {
    return {
      reply: cleanSpokenText(keySplit[1]),
      corrected: cleanFieldText(keySplit[2]),
      tip: cleanFieldText(keySplit[3]),
    };
  }

  // Case 4: Strip any stray JSON labels before falling back to spoken text
  const replyOnly = cleanSpokenText(cleaned);
  if (!replyOnly) return null;
  return {
    reply: replyOnly.slice(0, 400),
    corrected: "",
    tip: "",
  };
}

async function callWorkersAi(env, systemPrompt, historyTurns, userInput) {
  const messages = [{ role: "system", content: systemPrompt }];
  for (const turn of historyTurns) {
    messages.push({
      role: turn.role === "model" ? "assistant" : "user",
      content: turn.parts[0].text,
    });
  }
  messages.push({ role: "user", content: userInput });

  const schemaFormat = {
    type: "json_schema",
    json_schema: {
      name: "tutor_reply",
      strict: true,
      schema: {
        type: "object",
        properties: {
          reply: { type: "string" },
          corrected: { type: "string" },
          tip: { type: "string" },
        },
        required: ["reply", "corrected", "tip"],
        additionalProperties: false,
      },
    },
  };

  let lastErr = null;
  for (const model of [WORKERS_AI_PRIMARY, WORKERS_AI_FALLBACK]) {
    for (const response_format of [schemaFormat, { type: "json_object" }, undefined]) {
      try {
        const req = { messages, temperature: 0.72, max_tokens: 280 };
        if (response_format) req.response_format = response_format;
        const output = await env.AI.run(model, req);
        const parsed = parseTutorObjectFromText(output?.response ?? output);
        if (parsed && parsed.reply) {
          return { ok: true, data: parsed, provider: model };
        }
      } catch (err) {
        lastErr = err;
      }
    }
  }
  return {
    ok: false,
    error: `Cloudflare Workers AI request failed${lastErr?.message ? ": " + lastErr.message : "."}`,
  };
}

function renderWebApp(configured, providerLabel) {
  const statusPill = configured
    ? `<span class="live-pill">● Live · ${providerLabel}</span>`
    : `<span class="live-pill warn-pill">Setup needed</span>`;

  const setupBanner = configured
    ? ""
    : `<div class="warn">
        Push <code>wrangler.toml</code> with <code>[ai] binding = "AI"</code> to activate free Cloudflare Workers AI with zero API keys.
      </div>`;

  return `<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1" />
  <title>Salya-English-tutor · Live 3D AI Tutor</title>
  <style>
    :root {
      --bg: #0D1418; --bg2: #121E24; --glass: rgba(255,255,255,0.06);
      --glass-line: rgba(255,255,255,0.12); --ink: #F4F7F6; --muted: #A6B4B8;
      --teal: #2CC8AF; --teal-deep: #0F6B5E; --amber: #F59E56;
      --slate: #7FA7F5; --green: #4ADE80;
    }
    * { box-sizing: border-box; }
    body {
      margin: 0; font-family: system-ui, -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif;
      color: var(--ink); min-height: 100vh; display: flex; flex-direction: column;
      background:
        radial-gradient(60% 45% at 50% 18%, rgba(44,200,175,.18), transparent 70%),
        radial-gradient(45% 40% at 80% 80%, rgba(59,91,146,.16), transparent 70%),
        linear-gradient(180deg, var(--bg), #090E11);
    }
    header { position: sticky; top: 0; z-index: 10; backdrop-filter: blur(14px); background: rgba(13,20,24,.72); border-bottom: 1px solid var(--glass-line); }
    .topbar { max-width: 820px; margin: 0 auto; padding: 11px 16px; display: flex; align-items: center; justify-content: space-between; gap: 10px; flex-wrap: wrap; }
    .brand { display: flex; align-items: center; gap: 9px; font-weight: 800; font-size: 16px; letter-spacing: -.01em; }
    .brand-dot { width: 30px; height: 30px; border-radius: 10px; background: linear-gradient(135deg, #2CC8AF, #0F6B5E); color: #052620; display: grid; place-items: center; font-weight: 900; font-size: 12.5px; box-shadow: 0 6px 18px rgba(44,200,175,.32); }
    .live-pill { font-size: 11px; font-weight: 700; color: var(--green); background: rgba(74,222,128,.12); border: 1px solid rgba(74,222,128,.28); padding: 4px 10px; border-radius: 999px; }
    .warn-pill { color: var(--amber); background: rgba(245,158,86,.14); border-color: rgba(245,158,86,.32); }
    .controls { display: flex; gap: 7px; align-items: center; flex-wrap: wrap; }
    select, .pill { font: inherit; font-size: 12.5px; font-weight: 600; border: 1px solid var(--glass-line); background: rgba(255,255,255,.07); color: var(--ink); border-radius: 999px; padding: 7px 11px; cursor: pointer; }
    select option { background: #142026; color: #F4F7F6; }
    .pill.on { background: rgba(44,200,175,.2); border-color: rgba(44,200,175,.5); color: #9CF3E4; }
    main { max-width: 820px; width: 100%; margin: 0 auto; padding: 14px 16px 146px; flex: 1; display: flex; flex-direction: column; gap: 12px; }
    .warn { background: rgba(245,158,86,.14); border: 1px solid rgba(245,158,86,.32); color: #FFD9B3; border-radius: 14px; padding: 11px 14px; font-size: 13px; }
    .scenarios { display: flex; gap: 7px; overflow-x: auto; padding-bottom: 2px; scrollbar-width: none; }
    .chip { white-space: nowrap; border: 1px solid var(--glass-line); background: var(--glass); color: var(--muted); border-radius: 999px; padding: 7px 13px; font-size: 12.5px; font-weight: 600; cursor: pointer; transition: .18s; }
    .chip.selected { background: linear-gradient(135deg, #2CC8AF, #0F6B5E); border-color: transparent; color: #052620; font-weight: 800; box-shadow: 0 6px 16px rgba(44,200,175,.25); }
    .stage {
      position: relative; border-radius: 32px; overflow: hidden; padding: 16px 18px 20px;
      background:
        radial-gradient(65% 58% at 50% 42%, rgba(44,200,175,.20), transparent 72%),
        linear-gradient(180deg, rgba(255,255,255,.07), rgba(255,255,255,.02));
      border: 1px solid var(--glass-line);
      box-shadow: 0 24px 60px rgba(0,0,0,.42), inset 0 1px 0 rgba(255,255,255,.15);
      display: flex; flex-direction: column; align-items: center;
    }
    .stage-top { width: 100%; display: flex; justify-content: space-between; align-items: center; gap: 8px; z-index: 2; }
    .badge { display: inline-flex; align-items: center; gap: 7px; background: rgba(10,16,20,.65); backdrop-filter: blur(8px); border: 1px solid var(--glass-line); border-radius: 999px; padding: 6px 13px; font-size: 12.5px; font-weight: 700; }
    .sdot { width: 8px; height: 8px; border-radius: 50%; background: var(--teal); box-shadow: 0 0 10px var(--teal); }
    .sdot.listen { background: var(--amber); box-shadow: 0 0 12px var(--amber); animation: pulse .85s infinite; }
    .sdot.speak { background: var(--teal); box-shadow: 0 0 14px var(--teal); animation: pulse .55s infinite; }
    .sdot.think { background: var(--slate); box-shadow: 0 0 12px var(--slate); animation: pulse .9s infinite; }
    .sdot.celebrate { background: var(--green); box-shadow: 0 0 12px var(--green); }
    .sdot.coach { background: var(--amber); }
    @keyframes pulse { 0%,100% { transform: scale(1); } 50% { transform: scale(1.45); opacity: .65; } }
    .avatar-box { position: relative; width: 270px; height: 256px; display: grid; place-items: center; perspective: 700px; }
    .holo-floor { position: absolute; bottom: 8px; width: 190px; height: 34px; border-radius: 50%; background: radial-gradient(ellipse, rgba(44,200,175,.36), transparent 72%); filter: blur(6px); }
    svg.avatar3d { width: 256px; height: 248px; overflow: visible; filter: drop-shadow(0 18px 26px rgba(0,0,0,.45)); transition: transform .35s ease; }
    .avatar3d .body-float { transform-origin: 120px 185px; animation: float3d 3.4s ease-in-out infinite; }
    @keyframes float3d { 0%,100% { transform: translateY(0px); } 50% { transform: translateY(-4px); } }
    .avatar3d.wave #arm-r { transform-origin: 162px 156px; animation: wave3d .55s ease-in-out infinite alternate; }
    @keyframes wave3d { from { transform: rotate(-10deg); } to { transform: rotate(22deg); } }
    .avatar3d.speak #mouth-inner { transform-origin: 120px 118px; animation: talk3d .24s ease-in-out infinite alternate; }
    @keyframes talk3d { from { transform: scaleY(.32); } to { transform: scaleY(1.22); } }
    .avatar3d.speak #head-grp { transform-origin: 120px 132px; animation: nod3d 1.4s ease-in-out infinite alternate; }
    @keyframes nod3d { from { transform: rotate(-2.5deg) translateY(0); } to { transform: rotate(2.5deg) translateY(2px); } }
    .avatar3d.speak #arm-l { transform-origin: 76px 158px; animation: talkL .95s ease-in-out infinite alternate; }
    .avatar3d.speak #arm-r { transform-origin: 164px 158px; animation: talkR .88s ease-in-out infinite alternate; }
    @keyframes talkL { from { transform: rotate(-8deg) translateY(2px); } to { transform: rotate(12deg) translateY(-7px); } }
    @keyframes talkR { from { transform: rotate(12deg) translateY(-6px); } to { transform: rotate(-8deg) translateY(2px); } }
    .avatar3d.listen #head-grp { transform-origin: 120px 132px; transform: rotate(-5.5deg) translateY(2px); transition: transform .35s ease; }
    .avatar3d.think #head-grp { transform-origin: 120px 132px; transform: rotate(6.5deg); transition: transform .35s ease; }
    .avatar3d.celebrate #arm-l, .avatar3d.celebrate #arm-r { transform-origin: 120px 158px; animation: cheer3d .45s ease-in-out infinite alternate; }
    @keyframes cheer3d { from { transform: translateY(0); } to { transform: translateY(-9px); } }
    .ring-outer { transform-origin: 120px 108px; animation: spinRing 9s linear infinite; }
    @keyframes spinRing { from { transform: rotate(0deg); } to { transform: rotate(360deg); } }
    .avatar3d.listen .ring-pulse { stroke: var(--amber); animation: rpulse 1s ease-in-out infinite; }
    .avatar3d.speak .ring-pulse { stroke: var(--teal); animation: rpulse .65s ease-in-out infinite; }
    .ring-pulse { transform-origin: 120px 108px; }
    @keyframes rpulse { 0%,100% { transform: scale(1); opacity: .28; } 50% { transform: scale(1.07); opacity: .72; } }
    .wave-bars { display: flex; gap: 4px; align-items: center; height: 22px; margin-top: 2px; }
    .wbar { width: 4px; height: 6px; border-radius: 99px; background: var(--teal); opacity: .35; transition: .18s; }
    .wave-bars.active .wbar { opacity: 1; animation: barBounce .55s ease-in-out infinite alternate; }
    .wave-bars.listen .wbar { background: var(--amber); opacity: 1; animation: barBounce .42s ease-in-out infinite alternate; }
    .wbar:nth-child(2) { animation-delay: .08s; } .wbar:nth-child(3) { animation-delay: .16s; }
    .wbar:nth-child(4) { animation-delay: .24s; } .wbar:nth-child(5) { animation-delay: .32s; }
    @keyframes barBounce { from { height: 6px; } to { height: 22px; } }
    .caption { width: 100%; margin-top: 10px; background: rgba(10,16,20,.65); border: 1px solid var(--glass-line); border-radius: 20px; padding: 13px 15px; display: flex; align-items: center; gap: 10px; font-size: 16px; line-height: 1.48; }
    .caption span { flex: 1; }
    .icon-btn { width: 38px; height: 38px; border-radius: 50%; border: none; background: rgba(44,200,175,.18); color: #8EF0DF; font-size: 16px; cursor: pointer; flex-shrink: 0; display: grid; place-items: center; }
    .icon-btn.playing { background: var(--teal); color: #052620; }
    .user-echo { text-align: center; font-size: 13.5px; color: var(--muted); min-height: 18px; }
    .feedback { display: flex; flex-direction: column; gap: 8px; }
    .fb-card { border-radius: 16px; padding: 11px 14px; font-size: 13.5px; line-height: 1.46; }
    .fb-correct { background: rgba(245,158,86,.14); color: #FFE1C2; border: 1px solid rgba(245,158,86,.32); }
    .fb-tip { background: rgba(127,167,245,.13); color: #DCE8FF; border: 1px solid rgba(127,167,245,.28); }
    .fb-perfect { background: rgba(74,222,128,.14); color: #86EFAC; font-weight: 700; display: inline-flex; align-self: center; padding: 6px 14px; border-radius: 999px; font-size: 12.5px; border: 1px solid rgba(74,222,128,.28); }
    .fb-label { font-size: 10px; font-weight: 800; letter-spacing: .07em; text-transform: uppercase; margin-bottom: 3px; opacity: .85; }
    .quick-row { display: flex; gap: 8px; flex-wrap: wrap; justify-content: center; }
    .quick { font: inherit; font-size: 12.5px; border: 1px solid var(--glass-line); background: var(--glass); color: var(--ink); border-radius: 999px; padding: 7px 13px; cursor: pointer; }
    .transcript { display: none; flex-direction: column; gap: 10px; }
    .transcript.open { display: flex; }
    .bubble { max-width: 84%; padding: 11px 14px; border-radius: 18px; font-size: 14.5px; line-height: 1.46; }
    .bubble.user { align-self: flex-end; background: linear-gradient(135deg, #2CC8AF, #0F6B5E); color: #052620; font-weight: 600; border-bottom-right-radius: 5px; }
    .bubble.tutor { align-self: flex-start; background: var(--glass); border: 1px solid var(--glass-line); border-bottom-left-radius: 5px; }
    .err { background: rgba(239,68,68,.18); border: 1px solid rgba(239,68,68,.35); color: #FECACA; border-radius: 14px; padding: 10px 14px; font-size: 13.5px; display: none; }
    .dock { position: fixed; left: 0; right: 0; bottom: 0; background: rgba(11,18,22,.9); backdrop-filter: blur(16px); border-top: 1px solid var(--glass-line); padding: 12px 16px 14px; }
    .dock-inner { max-width: 820px; margin: 0 auto; display: flex; align-items: center; gap: 10px; }
    .dock input { flex: 1; font: inherit; font-size: 14.5px; border: 1px solid var(--glass-line); border-radius: 999px; padding: 12px 16px; outline: none; background: rgba(255,255,255,.06); color: var(--ink); }
    .dock input:focus { border-color: var(--teal); }
    .call-btn {
      width: 56px; height: 56px; border-radius: 50%; border: none; cursor: pointer; flex-shrink: 0;
      background: linear-gradient(135deg, #2CC8AF, #0F6B5E); color: #052620; font-size: 22px;
      box-shadow: 0 10px 26px rgba(44,200,175,.35); transition: .2s;
    }
    .call-btn.listening { background: linear-gradient(135deg, #F8B16F, #D96B27); color: #fff; box-shadow: 0 10px 28px rgba(217,107,39,.48); animation: pulse 1s infinite; }
    .send-btn { border: none; background: rgba(44,200,175,.2); color: #9CF3E4; border: 1px solid rgba(44,200,175,.38); border-radius: 999px; padding: 11px 16px; font-weight: 700; font-size: 13.5px; cursor: pointer; }
    .send-btn:disabled, .call-btn:disabled { opacity: .45; cursor: not-allowed; }
    .status-line { max-width: 820px; margin: 6px auto 0; font-size: 12px; color: var(--muted); text-align: center; }
  </style>
</head>
<body>
  <header>
    <div class="topbar">
      <div class="brand">
        <div class="brand-dot">SE</div>
        <span>Salya-English-tutor</span>
        ${statusPill}
      </div>
      <div class="controls">
        <select id="langSelect" aria-label="Tip language">
          <option value="english">English (Fluency)</option>
          <option value="telugu">Telugu (తెలుగు)</option>
          <option value="hindi">Hindi (हिन्दी)</option>
          <option value="tamil">Tamil (தமிழ்)</option>
          <option value="kannada">Kannada (ಕನ್ನಡ)</option>
          <option value="malayalam">Malayalam (മലയാളം)</option>
          <option value="spanish">Spanish (Español)</option>
          <option value="arabic">Arabic (العربية)</option>
          <option value="german">German (Deutsch)</option>
          <option value="french">French (Français)</option>
          <option value="japanese">Japanese (日本語)</option>
        </select>
        <button class="pill on" id="autoCallBtn" title="Auto-listen after tutor finishes speaking">Live Flow: ON</button>
        <button class="pill" id="accentBtn">en-US</button>
        <button class="pill" id="viewBtn">Chat</button>
        <button class="pill" id="resetBtn" title="Restart">↺</button>
      </div>
    </div>
  </header>

  <main>
    ${setupBanner}
    <div class="scenarios" id="scenarios"></div>

    <div id="stageWrap" style="display:flex;flex-direction:column;gap:12px;">
      <section class="stage">
        <div class="stage-top">
          <div class="badge"><span class="sdot" id="stateDot"></span><span id="stateText">Salya · Ready</span></div>
          <button class="pill" id="swapBtn">Switch to Arjun</button>
        </div>

        <div class="avatar-box">
          <div class="holo-floor" id="holoFloor"></div>
          <svg class="avatar3d wave" id="avatarSvg" viewBox="0 0 240 230" aria-label="3D Virtual AI Tutor"></svg>
        </div>

        <div class="wave-bars" id="waveBars">
          <div class="wbar"></div><div class="wbar"></div><div class="wbar"></div><div class="wbar"></div><div class="wbar"></div>
        </div>

        <div class="caption">
          <span id="captionText"></span>
          <button class="icon-btn" id="replayBtn" aria-label="Replay voice">🔊</button>
        </div>
      </section>

      <div class="user-echo" id="userEcho"></div>
      <div class="feedback" id="feedbackBox"></div>
      <div class="quick-row" id="quickRow"></div>
    </div>

    <div class="transcript" id="transcriptWrap"></div>
    <div class="err" id="errBox"></div>
  </main>

  <div class="dock">
    <div class="dock-inner">
      <button class="call-btn" id="micBtn" aria-label="Talk to tutor">🎤</button>
      <input id="textInput" type="text" placeholder="Just speak naturally — or type a message…" autocomplete="off" />
      <button class="send-btn" id="sendBtn">Send</button>
    </div>
    <div class="status-line" id="statusLine">Live Flow ON: Tap mic once to start a natural hands-free conversation.</div>
  </div>

<script>
(() => {
  const SCENARIOS = [
    { id: "free_talk", title: "Free Talk", starter: "Hey! So good to talk with you. How's your day going so far?", quick: ["My day is going really well!", "I just finished work.", "Tell me something fun."] },
    { id: "job_interview", title: "Job Interview", starter: "Hi, welcome in! Relax and make yourself comfortable—what kind of work excites you the most right now?", quick: ["I enjoy solving real-world problems with code.", "I love working with collaborative teams."] },
    { id: "ordering_food", title: "Ordering Food", starter: "Hey, welcome to the cafe! What are you craving today—coffee, tea, or something to eat?", quick: ["Can I get a hot cappuccino, please?", "What's your favorite snack here?"] },
    { id: "office_talk", title: "Office Small Talk", starter: "Morning! Coffee first, right? Are you feeling ready for today's meetings?", quick: ["Definitely coffee first!", "Today looks pretty busy for me."] },
    { id: "daily_routine", title: "Daily Routine", starter: "I love talking about daily habits! Are you an early bird or more of a night owl?", quick: ["I wake up at seven and make tea.", "I am definitely a night owl."] },
  ];
  const LANG_NAMES = { telugu: "Telugu", hindi: "Hindi", tamil: "Tamil", kannada: "Kannada", malayalam: "Malayalam", spanish: "Spanish", arabic: "Arabic", german: "German", french: "French", japanese: "Japanese", english: "English" };

  let scenario = SCENARIOS[0];
  let tutor = localStorage.getItem("salya_tutor") || "Salya";
  let accent = localStorage.getItem("salya_accent") || "en-US";
  let savedLang = localStorage.getItem("salya_lang") || "english";
  let liveFlow = true;
  let sessionActive = false;
  let stageView = true;
  let history = [];
  let gesture = "wave";
  let busy = false;
  let listening = false;
  let speaking = false;
  let recognizer = null;

  const $ = (id) => document.getElementById(id);
  $("langSelect").value = LANG_NAMES[savedLang] ? savedLang : "english";
  $("accentBtn").textContent = accent;

  function renderAvatar() {
    const isMale = tutor === "Arjun";
    const glow = gesture === "listen" ? "#F59E56" : gesture === "think" ? "#7FA7F5" : gesture === "celebrate" ? "#4ADE80" : isMale ? "#5C8EF5" : "#2CC8AF";

    const skinGrad = isMale
      ? '<radialGradient id="skinG" cx="38%" cy="32%" r="72%"><stop offset="0%" stop-color="#F6CEAC"/><stop offset="60%" stop-color="#DFA982"/><stop offset="100%" stop-color="#B97D56"/></radialGradient>'
      : '<radialGradient id="skinG" cx="38%" cy="30%" r="72%"><stop offset="0%" stop-color="#FFE0C6"/><stop offset="58%" stop-color="#F0BA95"/><stop offset="100%" stop-color="#C88D68"/></radialGradient>';

    const jacketGrad = isMale
      ? '<linearGradient id="suitG" x1="0%" y1="0%" x2="100%" y2="100%"><stop offset="0%" stop-color="#35527A"/><stop offset="50%" stop-color="#1E314D"/><stop offset="100%" stop-color="#0E1826"/></linearGradient>'
      : '<linearGradient id="suitG" x1="0%" y1="0%" x2="100%" y2="100%"><stop offset="0%" stop-color="#22A08D"/><stop offset="52%" stop-color="#0F6B5E"/><stop offset="100%" stop-color="#063B34"/></linearGradient>';

    const hairGrad = '<radialGradient id="hairG" cx="35%" cy="22%" r="78%"><stop offset="0%" stop-color="#51423C"/><stop offset="52%" stop-color="#261D1A"/><stop offset="100%" stop-color="#100C0B"/></radialGradient>';
    const rimGrad = '<linearGradient id="rimG" x1="0%" y1="0%" x2="0%" y2="100%"><stop offset="0%" stop-color="' + glow + '" stop-opacity=".85"/><stop offset="100%" stop-color="' + glow + '" stop-opacity="0"/></linearGradient>';

    const backHair = isMale ? "" : '<ellipse cx="120" cy="96" rx="48" ry="52" fill="url(#hairG)"/>';
    const torsoInner = isMale
      ? '<path d="M101 146 L139 146 L120 202 Z" fill="#F4F7F6"/><path d="M115 154 L125 154 L128 197 L120 204 L112 197 Z" fill="#18917F"/><path d="M101 146 L86 167 L120 204 Z" fill="#132033"/><path d="M139 146 L154 167 L120 204 Z" fill="#132033"/><line x1="147" y1="184" x2="163" y2="184" stroke="#F4A261" stroke-width="3.2" stroke-linecap="round"/>'
      : '<path d="M102 146 Q120 179 138 146 L147 152 Q120 192 93 152 Z" fill="#08443C"/><path d="M102 146 Q120 174 138 146 Z" fill="#FBF8F3"/>';

    const faceShape = isMale
      ? '<rect x="83" y="59" width="74" height="78" rx="33" fill="url(#skinG)" stroke="url(#rimG)" stroke-width="1.8"/>'
      : '<ellipse cx="120" cy="98" rx="37" ry="41" fill="url(#skinG)" stroke="url(#rimG)" stroke-width="1.8"/>';

    const topHair = isMale
      ? '<path d="M82 90 C78 52 106 42 141 48 C158 51 162 72 158 91 L151 82 C142 63 111 60 88 78 Z" fill="url(#hairG)"/><path d="M96 58 Q120 49 144 58" fill="none" stroke="rgba(255,255,255,.22)" stroke-width="4" stroke-linecap="round"/>'
      : '<path d="M80 92 C76 48 128 40 158 70 C164 84 160 95 154 90 C140 66 106 62 86 85 Z" fill="url(#hairG)"/><path d="M96 58 Q122 48 146 66" fill="none" stroke="rgba(255,255,255,.22)" stroke-width="4" stroke-linecap="round"/><rect x="142" y="68" width="14" height="5.5" rx="2.7" transform="rotate(-18 149 70)" fill="#F4A261"/>';

    const glasses = isMale
      ? '<rect x="92" y="84" width="25" height="19" rx="6" fill="rgba(255,255,255,.06)" stroke="#1C2530" stroke-width="2.6"/><rect x="123" y="84" width="25" height="19" rx="6" fill="rgba(255,255,255,.06)" stroke="#1C2530" stroke-width="2.6"/><line x1="117" y1="93" x2="123" y2="93" stroke="#1C2530" stroke-width="2.6"/><line x1="96" y1="88" x2="104" y2="88" stroke="rgba(255,255,255,.4)" stroke-width="1.6" stroke-linecap="round"/>'
      : "";

    const eyeY = gesture === "think" ? 90 : 94;
    const eyes = gesture === "celebrate"
      ? '<path d="M98 96 Q106 86 114 96" fill="none" stroke="#1E1715" stroke-width="3.6" stroke-linecap="round"/><path d="M126 96 Q134 86 142 96" fill="none" stroke="#1E1715" stroke-width="3.6" stroke-linecap="round"/>'
      : '<ellipse cx="105" cy="' + eyeY + '" rx="6.5" ry="7.2" fill="#FFFFFF"/><ellipse cx="135" cy="' + eyeY + '" rx="6.5" ry="7.2" fill="#FFFFFF"/><circle cx="105" cy="' + eyeY + '" r="4.5" fill="#2A1E1A"/><circle cx="135" cy="' + eyeY + '" r="4.5" fill="#2A1E1A"/><circle cx="105" cy="' + eyeY + '" r="2.2" fill="#0D0908"/><circle cx="135" cy="' + eyeY + '" r="2.2" fill="#0D0908"/><circle cx="106.8" cy="' + (eyeY - 2) + '" r="1.7" fill="#FFF"/><circle cx="136.8" cy="' + (eyeY - 2) + '" r="1.7" fill="#FFF"/>';

    const browLift = gesture === "listen" || gesture === "celebrate" ? -3 : gesture === "speak" ? -1.5 : 0;
    const brows = '<path d="M96 ' + (81 + browLift) + ' Q105 ' + (77 + browLift) + ' 113 ' + (81 + browLift) + '" fill="none" stroke="#241B18" stroke-width="' + (isMale ? 3.2 : 2.5) + '" stroke-linecap="round"/><path d="M127 ' + (81 + browLift - (gesture === "think" ? 3 : 0)) + ' Q135 ' + (77 + browLift - (gesture === "think" ? 3 : 0)) + ' 144 ' + (81 + browLift - (gesture === "think" ? 2 : 0)) + '" fill="none" stroke="#241B18" stroke-width="' + (isMale ? 3.2 : 2.5) + '" stroke-linecap="round"/>';

    let mouth = '<path d="M107 116 Q120 127 133 116" fill="none" stroke="#9B453F" stroke-width="3.2" stroke-linecap="round"/>';
    if (gesture === "speak") {
      mouth = '<g id="mouth-inner"><ellipse cx="120" cy="118" rx="11" ry="7.5" fill="#6D2325"/><rect x="112" y="112.5" width="16" height="4" rx="2" fill="#FFFFFF"/><ellipse cx="120" cy="121.5" rx="6.5" ry="3.4" fill="#D96B6B"/></g>';
    } else if (gesture === "celebrate" || gesture === "wave") {
      mouth = '<path d="M105 115 Q120 132 135 115 Z" fill="#6D2325"/><path d="M109 116 L131 116" stroke="#FFFFFF" stroke-width="3.2" stroke-linecap="round"/>';
    } else if (gesture === "think") {
      mouth = '<path d="M112 119 Q121 117 129 115" fill="none" stroke="#9B453F" stroke-width="3" stroke-linecap="round"/>';
    }

    let arms = "";
    if (gesture === "wave") {
      arms = '<g id="arm-r"><path d="M164 156 Q190 144 186 98" fill="none" stroke="url(#suitG)" stroke-width="18" stroke-linecap="round"/><circle cx="186" cy="91" r="10.5" fill="url(#skinG)"/></g>';
    } else if (gesture === "listen") {
      arms = '<path d="M164 156 Q188 146 165 109" fill="none" stroke="url(#suitG)" stroke-width="18" stroke-linecap="round"/><circle cx="164" cy="105" r="10.5" fill="url(#skinG)"/>';
    } else if (gesture === "think") {
      arms = '<path d="M165 162 Q165 148 132 136" fill="none" stroke="url(#suitG)" stroke-width="18" stroke-linecap="round"/><ellipse cx="131" cy="134" rx="10.5" ry="7.5" fill="url(#skinG)"/><circle cx="172" cy="64" r="4.5" fill="#7FA7F5" opacity=".55"/><circle cx="186" cy="50" r="6.8" fill="#7FA7F5" opacity=".82"/>';
    } else if (gesture === "speak") {
      arms = '<g id="arm-l"><path d="M74 158 Q54 174 56 142" fill="none" stroke="url(#suitG)" stroke-width="17" stroke-linecap="round"/><circle cx="56" cy="137" r="10" fill="url(#skinG)"/></g><g id="arm-r"><path d="M166 158 Q186 174 184 142" fill="none" stroke="url(#suitG)" stroke-width="17" stroke-linecap="round"/><circle cx="184" cy="137" r="10" fill="url(#skinG)"/></g>';
    } else if (gesture === "celebrate") {
      arms = '<g id="arm-l"><path d="M74 156 Q50 130 58 86" fill="none" stroke="url(#suitG)" stroke-width="17" stroke-linecap="round"/><circle cx="58" cy="82" r="10" fill="url(#skinG)"/></g><g id="arm-r"><path d="M166 156 Q190 130 182 86" fill="none" stroke="url(#suitG)" stroke-width="17" stroke-linecap="round"/><circle cx="182" cy="82" r="10" fill="url(#skinG)"/></g><circle cx="42" cy="64" r="5" fill="#4ADE80"/><circle cx="198" cy="62" r="5" fill="#F4A261"/><circle cx="190" cy="116" r="3.5" fill="#2CC8AF"/>';
    } else if (gesture === "coach") {
      arms = '<path d="M166 158 Q188 146 183 114" fill="none" stroke="url(#suitG)" stroke-width="17" stroke-linecap="round"/><circle cx="183" cy="109" r="9.5" fill="url(#skinG)"/><line x1="183" y1="102" x2="183" y2="85" stroke="#F0BA95" stroke-width="5.5" stroke-linecap="round"/><circle cx="183" cy="80" r="7" fill="#F4A261" opacity=".48"/>';
    }

    const svg = $("avatarSvg");
    svg.setAttribute("class", "avatar3d " + gesture);
    svg.innerHTML =
      '<defs>' + skinGrad + jacketGrad + hairGrad + rimGrad + '</defs>' +
      '<circle class="ring-outer" cx="120" cy="108" r="98" fill="none" stroke="' + glow + '" stroke-opacity=".22" stroke-width="1.5" stroke-dasharray="14 10"/>' +
      '<circle class="ring-pulse" cx="120" cy="108" r="88" fill="none" stroke="' + glow + '" stroke-opacity=".35" stroke-width="2.6"/>' +
      '<circle cx="120" cy="108" r="78" fill="' + glow + '" fill-opacity=".09"/>' +
      '<g class="body-float">' +
        backHair +
        '<path d="M58 218 C58 168 77 147 104 146 L136 146 C163 147 182 168 182 218 Z" fill="url(#suitG)" stroke="rgba(255,255,255,.14)" stroke-width="1.4"/>' +
        torsoInner +
        '<rect x="108" y="128" width="24" height="24" rx="10" fill="#B97D56"/>' +
        '<g id="head-grp">' +
          '<circle cx="82" cy="99" r="9.5" fill="#C88D68"/>' +
          '<circle cx="158" cy="99" r="9.5" fill="#C88D68"/>' +
          faceShape +
          '<ellipse cx="95" cy="108" rx="8" ry="4.5" fill="#EA8E7A" opacity="' + (isMale ? ".16" : ".30") + '"/>' +
          '<ellipse cx="145" cy="108" rx="8" ry="4.5" fill="#EA8E7A" opacity="' + (isMale ? ".16" : ".30") + '"/>' +
          '<path d="M116 104 Q120 110 124 104" fill="none" stroke="rgba(140,80,50,.38)" stroke-width="2" stroke-linecap="round"/>' +
          '<ellipse cx="105" cy="70" rx="14" ry="5.5" fill="rgba(255,255,255,.18)"/>' +
          topHair +
          '<circle cx="82" cy="104" r="4.2" fill="#101417" stroke="' + glow + '" stroke-width="1.2"/>' +
          '<path d="M84 107 Q92 121 105 121" fill="none" stroke="#1E252A" stroke-width="2.2" stroke-linecap="round"/>' +
          '<circle cx="106" cy="121" r="2.8" fill="' + glow + '"/>' +
          brows + eyes + glasses + mouth +
        '</g>' +
        arms +
      '</g>';

    const labels = {
      idle: "Ready to talk", wave: "Waving hello", listen: "Listening to you…",
      think: "Thinking…", speak: "Speaking…", celebrate: "Sounds super natural!", coach: "Quick phrasing tip",
    };
    $("stateText").textContent = tutor + " · " + (labels[gesture] || "Ready");
    $("stateDot").className = "sdot " + (gesture === "idle" || gesture === "wave" ? "" : gesture);
    $("swapBtn").textContent = tutor === "Salya" ? "Switch to Arjun" : "Switch to Salya";
    $("holoFloor").style.background = "radial-gradient(ellipse, " + glow + "55, transparent 72%)";
    $("waveBars").className = "wave-bars" + (gesture === "speak" ? " active" : gesture === "listen" ? " listen" : "");
  }

  function renderScenarios() {
    const wrap = $("scenarios");
    wrap.textContent = "";
    SCENARIOS.forEach((sc) => {
      const b = document.createElement("button");
      b.className = "chip" + (sc.id === scenario.id ? " selected" : "");
      b.textContent = sc.title;
      b.onclick = () => { scenario = sc; resetChat(); };
      wrap.appendChild(b);
    });
  }

  function renderFeedback(latestTutor) {
    const box = $("feedbackBox");
    box.textContent = "";
    if (!latestTutor) return;
    if (latestTutor.corrected) {
      const card = document.createElement("div");
      card.className = "fb-card fb-correct";
      const lbl = document.createElement("div"); lbl.className = "fb-label"; lbl.textContent = "More natural way to say it";
      const txt = document.createElement("div"); txt.textContent = latestTutor.corrected;
      card.append(lbl, txt); box.appendChild(card);
    } else if (latestTutor.perfect) {
      const p = document.createElement("div");
      p.className = "fb-perfect"; p.textContent = "✓ Sounded super natural!";
      box.appendChild(p);
    }
    if (latestTutor.tip) {
      const card = document.createElement("div");
      card.className = "fb-card fb-tip";
      const lbl = document.createElement("div"); lbl.className = "fb-label"; lbl.textContent = "Tip in " + (LANG_NAMES[$("langSelect").value] || "English");
      const txt = document.createElement("div"); txt.textContent = latestTutor.tip;
      card.append(lbl, txt); box.appendChild(card);
    }
  }

  function renderTranscript() {
    const wrap = $("transcriptWrap");
    wrap.textContent = "";
    history.forEach((m) => {
      const b = document.createElement("div");
      b.className = "bubble " + (m.role === "user" ? "user" : "tutor");
      b.textContent = m.text;
      wrap.appendChild(b);
      if (m.corrected) {
        const c = document.createElement("div"); c.className = "fb-card fb-correct"; c.style.maxWidth = "84%"; c.textContent = "Better: " + m.corrected; wrap.appendChild(c);
      }
      if (m.tip) {
        const t = document.createElement("div"); t.className = "fb-card fb-tip"; t.style.maxWidth = "84%"; t.textContent = m.tip; wrap.appendChild(t);
      }
    });
  }

  function renderQuick() {
    const qr = $("quickRow");
    qr.textContent = "";
    if (history.length !== 1) return;
    scenario.quick.forEach((q) => {
      const b = document.createElement("button");
      b.className = "quick"; b.textContent = q;
      b.onclick = () => sendMessage(q);
      qr.appendChild(b);
    });
  }

  function pickNaturalVoice() {
    const voices = window.speechSynthesis?.getVoices?.() || [];
    const wantMale = tutor === "Arjun";
    const matchLang = voices.filter((v) => v.lang.toLowerCase().startsWith(accent.toLowerCase().slice(0, 2)));
    const pool = matchLang.filter((v) => v.lang.toLowerCase() === accent.toLowerCase()).concat(matchLang);
    const ranked = pool.sort((a, b) => {
      const score = (v) => {
        const n = v.name.toLowerCase();
        let s = 0;
        if (n.includes("natural") || n.includes("neural") || n.includes("google")) s += 5;
        if (wantMale && /(male|daniel|rishi|aaron|alex|david|guy|prabhat|madhur)/i.test(n) && !/female/i.test(n)) s += 4;
        if (!wantMale && /(female|samantha|karen|neerja|aria|ava|jenny|zira|swara)/i.test(n)) s += 4;
        return s;
      };
      return score(b) - score(a);
    });
    return ranked[0] || null;
  }

  function sanitizeForSpeech(text) {
    let s = (text || "").replace(/\\x60\\x60\\x60json|\\x60\\x60\\x60/gi, "");
    const replyMatches = [...s.matchAll(/["']?reply["']?\\s*:\\s*/gi)];
    if (replyMatches.length > 0) {
      const last = replyMatches[replyMatches.length - 1];
      s = s.slice(last.index + last[0].length);
    }
    return s
      .replace(/["']?corrected["']?\\s*:[\\s\\S]*$/i, "")
      .replace(/["']?tip["']?\\s*:[\\s\\S]*$/i, "")
      .replace(/[{}]/g, "")
      .trim();
  }

  function speakText(rawText) {
    const text = sanitizeForSpeech(rawText);
    if (!("speechSynthesis" in window) || !text) return;
    window.speechSynthesis.cancel();
    const u = new SpeechSynthesisUtterance(text);
    const bestVoice = pickNaturalVoice();
    if (bestVoice) u.voice = bestVoice;
    u.lang = accent;
    u.rate = 0.98;
    u.pitch = tutor === "Arjun" ? 0.9 : 1.06;
    u.onstart = () => {
      speaking = true;
      $("replayBtn").classList.add("playing"); $("replayBtn").textContent = "■";
      if (!listening && !busy) { gesture = "speak"; renderAvatar(); }
    };
    u.onend = u.onerror = () => {
      speaking = false;
      $("replayBtn").classList.remove("playing"); $("replayBtn").textContent = "🔊";
      const last = [...history].reverse().find((m) => m.role === "model");
      gesture = last?.perfect ? "celebrate" : last?.corrected ? "coach" : "idle";
      renderAvatar();
      // Hands-free free-flow loop: gently reopen mic when tutor finishes speaking!
      if (liveFlow && sessionActive && !listening && !busy) {
        setTimeout(() => {
          if (liveFlow && sessionActive && !listening && !busy && !speaking) startListening();
        }, 420);
      }
    };
    window.speechSynthesis.speak(u);
  }

  function showError(msg) {
    const el = $("errBox");
    if (!msg) { el.style.display = "none"; el.textContent = ""; return; }
    el.style.display = "block"; el.textContent = msg;
  }

  function resetChat() {
    sessionActive = false;
    recognizer?.abort?.();
    window.speechSynthesis?.cancel();
    history = [{ role: "model", text: scenario.starter }];
    gesture = "wave";
    showError("");
    $("captionText").textContent = scenario.starter;
    $("userEcho").textContent = "";
    renderScenarios(); renderFeedback(null); renderTranscript(); renderQuick(); renderAvatar();
    setTimeout(() => { if (!listening && !busy && !speaking && history.length === 1) { gesture = "idle"; renderAvatar(); } }, 2400);
  }

  async function sendMessage(raw) {
    const text = (raw || "").trim();
    if (!text || busy) return;
    window.speechSynthesis?.cancel();
    showError("");
    $("textInput").value = "";
    $("userEcho").textContent = "“" + text + "”";
    const prior = history.slice(-10).map((m) => ({ role: m.role, text: m.text }));
    history.push({ role: "user", text });
    renderTranscript(); renderQuick();

    busy = true; gesture = "think"; $("sendBtn").disabled = true;
    $("captionText").textContent = tutor + " is thinking…";
    renderAvatar();

    try {
      const res = await fetch("/v1/tutor", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          scenarioId: scenario.id,
          nativeLanguageId: $("langSelect").value,
          tutorName: tutor,
          userInput: text,
          history: prior,
        }),
      });
      const data = await res.json();
      if (!res.ok) {
        showError(data.error || "Could not reach tutor (" + res.status + ").");
        gesture = "idle"; $("captionText").textContent = scenario.starter; renderAvatar();
      } else {
        const replyText = sanitizeForSpeech(data.reply || "");
        const cleanCorr = (data.corrected || "").trim();
        const isPerfect = !cleanCorr && text.split(/\\s+/).length >= 2;
        const msg = { role: "model", text: replyText, corrected: cleanCorr, tip: (data.tip || "").trim(), perfect: isPerfect };
        history.push(msg);
        $("captionText").textContent = msg.text;
        renderFeedback(msg); renderTranscript();
        speakText(msg.text);
      }
    } catch {
      showError("Network error while contacting the tutor.");
      gesture = "idle"; renderAvatar();
    } finally {
      busy = false; $("sendBtn").disabled = false;
    }
  }

  function startListening() {
    const SR = window.SpeechRecognition || window.webkitSpeechRecognition;
    if (!SR) {
      $("statusLine").textContent = "Voice input isn't supported in this browser — type your reply below.";
      return;
    }
    window.speechSynthesis?.cancel();
    recognizer = new SR();
    recognizer.lang = accent;
    recognizer.interimResults = true;
    let finalText = "";
    recognizer.onstart = () => {
      listening = true; gesture = "listen";
      $("micBtn").classList.add("listening");
      $("statusLine").textContent = "Listening… pause when finished to auto-send.";
      renderAvatar();
    };
    recognizer.onresult = (e) => {
      let interim = "";
      for (let i = e.resultIndex; i < e.results.length; i++) {
        if (e.results[i].isFinal) finalText += e.results[i][0].transcript;
        else interim += e.results[i][0].transcript;
      }
      $("userEcho").textContent = "“" + (finalText + interim).trim() + "”";
    };
    recognizer.onerror = (e) => {
      listening = false; $("micBtn").classList.remove("listening");
      if (e.error === "not-allowed") {
        sessionActive = false;
        $("statusLine").textContent = "Microphone blocked — allow mic permission or type below.";
      } else {
        $("statusLine").textContent = "Tap mic to continue speaking.";
      }
      gesture = "idle"; renderAvatar();
    };
    recognizer.onend = () => {
      listening = false; $("micBtn").classList.remove("listening");
      const spoken = finalText.trim();
      if (spoken) {
        $("statusLine").textContent = liveFlow ? "Live Flow active — tutor will listen again after replying." : "Tap mic to speak again.";
        sendMessage(spoken);
      } else {
        gesture = "idle"; renderAvatar();
      }
    };
    recognizer.start();
  }

  function toggleMic() {
    if (listening) {
      sessionActive = false;
      recognizer?.stop();
      $("statusLine").textContent = "Mic paused — tap to resume live conversation.";
      return;
    }
    sessionActive = liveFlow;
    startListening();
  }

  $("langSelect").onchange = () => localStorage.setItem("salya_lang", $("langSelect").value);
  $("swapBtn").onclick = () => {
    tutor = tutor === "Salya" ? "Arjun" : "Salya";
    localStorage.setItem("salya_tutor", tutor);
    renderAvatar();
  };
  $("autoCallBtn").onclick = () => {
    liveFlow = !liveFlow;
    $("autoCallBtn").textContent = "Live Flow: " + (liveFlow ? "ON" : "OFF");
    $("autoCallBtn").classList.toggle("on", liveFlow);
    $("statusLine").textContent = liveFlow
      ? "Live Flow ON: Tap mic once to start a natural hands-free conversation."
      : "Live Flow OFF: Tap mic for each turn.";
  };
  $("accentBtn").onclick = () => {
    accent = accent === "en-US" ? "en-IN" : "en-US";
    localStorage.setItem("salya_accent", accent);
    $("accentBtn").textContent = accent;
  };
  $("viewBtn").onclick = () => {
    stageView = !stageView;
    $("stageWrap").style.display = stageView ? "flex" : "none";
    $("transcriptWrap").classList.toggle("open", !stageView);
    $("viewBtn").textContent = stageView ? "Chat" : "Tutor";
  };
  $("resetBtn").onclick = resetChat;
  $("replayBtn").onclick = () => {
    if (speaking) { sessionActive = false; window.speechSynthesis?.cancel(); return; }
    const last = [...history].reverse().find((m) => m.role === "model");
    if (last) speakText(last.text);
  };
  $("micBtn").onclick = toggleMic;
  $("sendBtn").onclick = () => sendMessage($("textInput").value);
  $("textInput").addEventListener("keydown", (e) => {
    if (e.key === "Enter") sendMessage($("textInput").value);
  });

  if (window.speechSynthesis) window.speechSynthesis.onvoiceschanged = () => {};
  resetChat();
})();
</script>
</body>
</html>`;
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);

    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: corsHeaders(env) });
    }

    const hasGemini = Boolean(env.GEMINI_API_KEY);
    const hasWorkersAi = Boolean(env.AI && typeof env.AI.run === "function");
    const configured = hasGemini || hasWorkersAi;
    const provider = hasGemini ? "gemini-2.5-flash" : hasWorkersAi ? "cloudflare-workers-ai" : "none";
    const providerLabel = hasGemini ? "Gemini 2.5 Flash" : "Cloudflare Workers AI";

    if (request.method === "GET" && (url.pathname === "/" || url.pathname === "")) {
      const accept = request.headers.get("Accept") || "";
      if (accept.includes("application/json") && !accept.includes("text/html")) {
        return jsonResponse(
          {
            ok: true,
            service: "salya-english-tutor-proxy",
            configured,
            provider,
            endpoints: { health: "/health", tutor: "POST /v1/tutor" },
          },
          200,
          env
        );
      }
      return new Response(renderWebApp(configured, providerLabel), {
        status: 200,
        headers: {
          "Content-Type": "text/html; charset=utf-8",
          "Cache-Control": "no-store",
        },
      });
    }

    if (request.method === "GET" && url.pathname === "/health") {
      return jsonResponse(
        {
          ok: true,
          service: "salya-english-tutor-proxy",
          configured,
          provider,
        },
        200,
        env
      );
    }

    if (request.method !== "POST" || url.pathname !== "/v1/tutor") {
      return jsonResponse({ error: "Not found" }, 404, env);
    }

    if (!configured) {
      return jsonResponse(
        { error: "Neither Cloudflare Workers AI ([ai] binding) nor GEMINI_API_KEY is configured yet." },
        503,
        env
      );
    }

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
      typeof body.nativeLanguageId === "string" ? body.nativeLanguageId : "english";
    const tutorName = typeof body.tutorName === "string" ? body.tutorName : "Salya";

    const systemPrompt = buildSystemInstruction(scenarioId, nativeLanguageId, tutorName);
    const historyTurns = sanitizeHistory(body.history, maxTurns, maxChars);

    if (!hasGemini && hasWorkersAi) {
      const aiResult = await callWorkersAi(
        env,
        systemPrompt,
        historyTurns,
        userInput.slice(0, maxChars)
      );
      if (!aiResult.ok) {
        return jsonResponse({ error: aiResult.error }, 502, env);
      }
      return jsonResponse(aiResult.data, 200, env);
    }

    const contents = [
      ...historyTurns,
      {
        role: "user",
        parts: [{ text: userInput.slice(0, maxChars) }],
      },
    ];

    const geminiRequestBody = {
      system_instruction: { parts: [{ text: systemPrompt }] },
      contents,
      generationConfig: {
        temperature: 0.72,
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
      const rawText = payload?.candidates?.[0]?.content?.parts?.[0]?.text || "";
      const parsed = parseTutorObjectFromText(rawText);
      if (!parsed) {
        return jsonResponse({ error: "Unexpected response format from Gemini." }, 502, env);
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
