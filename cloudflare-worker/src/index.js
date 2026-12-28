/**
 * Salya-English-tutor Cloudflare Worker
 *
 * ZERO API KEY REQUIRED:
 *   Uses Cloudflare Workers AI (`env.AI` binding) automatically on the free tier!
 *   Optionally, set `GEMINI_API_KEY` as a Worker Secret to upgrade to Gemini 2.5 Flash.
 *
 * Serves:
 *   - GET  /          -> Full interactive web voice-tutor app (Salya & Arjun)
 *   - GET  /health    -> JSON readiness status & active AI provider
 *   - POST /v1/tutor  -> Free AI tutor endpoint for web + Android app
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

function parseTutorObjectFromText(raw) {
  if (raw && typeof raw === "object" && typeof raw.reply === "string") {
    return {
      reply: raw.reply.trim(),
      corrected: typeof raw.corrected === "string" ? raw.corrected.trim() : "",
      tip: typeof raw.tip === "string" ? raw.tip.trim() : "",
    };
  }
  if (typeof raw !== "string" || !raw.trim()) return null;

  let cleaned = raw.trim();
  if (cleaned.startsWith("```")) {
    cleaned = cleaned
      .replace(/^```json\s*/i, "")
      .replace(/^```\s*/, "")
      .replace(/```$/, "")
      .trim();
  }

  try {
    const direct = JSON.parse(cleaned);
    if (direct && typeof direct.reply === "string" && direct.reply.trim()) {
      return {
        reply: direct.reply.trim(),
        corrected: typeof direct.corrected === "string" ? direct.corrected.trim() : "",
        tip: typeof direct.tip === "string" ? direct.tip.trim() : "",
      };
    }
  } catch {
    const start = cleaned.indexOf("{");
    const end = cleaned.lastIndexOf("}");
    if (start !== -1 && end > start) {
      try {
        const sliced = JSON.parse(cleaned.slice(start, end + 1));
        if (sliced && typeof sliced.reply === "string" && sliced.reply.trim()) {
          return {
            reply: sliced.reply.trim(),
            corrected: typeof sliced.corrected === "string" ? sliced.corrected.trim() : "",
            tip: typeof sliced.tip === "string" ? sliced.tip.trim() : "",
          };
        }
      } catch {
        // Fall through to plain-text safe wrap below
      }
    }
  }

  return {
    reply: cleaned.slice(0, 600),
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

  const jsonPrompt = {
    messages,
    temperature: 0.6,
    max_tokens: 320,
  };

  let lastErr = null;
  for (const model of [WORKERS_AI_PRIMARY, WORKERS_AI_FALLBACK]) {
    try {
      const output = await env.AI.run(model, jsonPrompt);
      const parsed = parseTutorObjectFromText(output?.response ?? output);
      if (parsed && parsed.reply) {
        return { ok: true, data: parsed, provider: model };
      }
    } catch (err) {
      lastErr = err;
    }
  }
  return {
    ok: false,
    error: `Cloudflare Workers AI request failed${lastErr?.message ? ": " + lastErr.message : "."}`,
  };
}

function renderWebApp(configured, providerLabel) {
  const setupBanner = configured
    ? `<div style="background:#DCF5E8;color:#196E47;border-radius:999px;padding:6px 14px;font-size:12.5px;font-weight:700;align-self:center;">✓ Live · ${providerLabel} (No API key needed)</div>`
    : `<div class="warn" id="setupWarn">
        <strong>AI binding missing:</strong> Push the updated <code>wrangler.toml</code> (with <code>[ai] binding = "AI"</code>) to enable free Cloudflare Workers AI with zero API keys—or add an optional <code>GEMINI_API_KEY</code> secret.
      </div>`;

  return `<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1" />
  <title>Salya-English-tutor</title>
  <style>
    :root {
      --bg: #FBF8F3; --card: #FFFFFF; --ink: #1F1B18; --muted: #5F5852;
      --line: #E5DDD0; --teal: #0F6B5E; --teal-soft: #D2F0E8;
      --amber: #C85F1E; --amber-soft: #FCE6D4; --amber-ink: #5C2806;
      --slate: #3B5B92; --slate-soft: #E4ECFA; --slate-ink: #172C52;
      --green: #196E47; --green-soft: #DCF5E8;
      --navy: #233754;
    }
    * { box-sizing: border-box; }
    body { margin: 0; font-family: system-ui, -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif; background: var(--bg); color: var(--ink); min-height: 100vh; display: flex; flex-direction: column; }
    header { position: sticky; top: 0; z-index: 10; background: rgba(251,248,243,.94); backdrop-filter: blur(8px); border-bottom: 1px solid var(--line); }
    .topbar { max-width: 760px; margin: 0 auto; padding: 12px 16px; display: flex; align-items: center; justify-content: space-between; gap: 10px; }
    .brand { display: flex; align-items: center; gap: 10px; font-weight: 800; font-size: 17px; color: var(--ink); }
    .logo { width: 32px; height: 32px; border-radius: 10px; background: var(--teal); color: #fff; display: grid; place-items: center; font-size: 14px; font-weight: 800; }
    .controls { display: flex; gap: 8px; flex-wrap: wrap; align-items: center; }
    select, .pill { font: inherit; font-size: 13px; border: 1px solid var(--line); background: var(--card); color: var(--ink); border-radius: 999px; padding: 7px 12px; cursor: pointer; }
    .pill.active { background: var(--teal-soft); border-color: rgba(15,107,94,.28); color: #063B33; font-weight: 700; }
    main { max-width: 760px; width: 100%; margin: 0 auto; padding: 14px 16px 132px; flex: 1; display: flex; flex-direction: column; gap: 14px; }
    .warn { background: var(--amber-soft); border: 1px solid rgba(200,95,30,.28); color: var(--amber-ink); border-radius: 16px; padding: 12px 14px; font-size: 13.5px; line-height: 1.5; }
    .warn a { color: #8A3A0A; font-weight: 700; }
    .warn code { background: rgba(255,255,255,.7); padding: 1px 5px; border-radius: 5px; }
    .scenarios { display: flex; gap: 8px; overflow-x: auto; padding-bottom: 4px; }
    .chip { white-space: nowrap; border: 1px solid var(--line); background: var(--card); color: var(--ink); border-radius: 999px; padding: 8px 14px; font-size: 13px; font-weight: 600; cursor: pointer; }
    .chip.selected { background: var(--teal); border-color: var(--teal); color: #fff; }
    .stage { background: var(--card); border: 1px solid var(--line); border-radius: 28px; padding: 14px 18px 18px; display: flex; flex-direction: column; align-items: center; position: relative; }
    .stage-badge { display: inline-flex; align-items: center; gap: 7px; border: 1px solid var(--line); background: var(--bg); border-radius: 999px; padding: 5px 12px; font-size: 12.5px; font-weight: 700; }
    .dot { width: 8px; height: 8px; border-radius: 50%; background: var(--teal); }
    .dot.listen { background: var(--amber); animation: pulse 1s infinite; }
    .dot.speak { background: var(--teal); animation: pulse .65s infinite; }
    .dot.think { background: var(--slate); animation: pulse .9s infinite; }
    .dot.good { background: var(--green); }
    .dot.coach { background: var(--amber); }
    @keyframes pulse { 0%,100% { transform: scale(1); opacity: 1; } 50% { transform: scale(1.45); opacity: .6; } }
    .swap { position: absolute; top: 12px; right: 12px; border: 1px solid var(--line); background: var(--bg); color: var(--ink); border-radius: 999px; padding: 6px 11px; font-size: 12px; font-weight: 700; cursor: pointer; }
    svg.avatar { width: 220px; height: 210px; overflow: visible; }
    .avatar .breath { transform-origin: 120px 180px; animation: breath 3.2s ease-in-out infinite; }
    @keyframes breath { 0%,100% { transform: translateY(0); } 50% { transform: translateY(-2.5px); } }
    .avatar.wave #arm-wave { transform-origin: 162px 158px; animation: wave .55s ease-in-out infinite alternate; }
    @keyframes wave { from { transform: rotate(-10deg); } to { transform: rotate(18deg); } }
    .avatar.speak #mouth-talk { animation: talk .28s ease-in-out infinite alternate; transform-origin: 120px 118px; }
    @keyframes talk { from { transform: scaleY(.35); } to { transform: scaleY(1.25); } }
    .avatar.speak #arm-speak-l { transform-origin: 76px 156px; animation: gLeft .9s ease-in-out infinite alternate; }
    .avatar.speak #arm-speak-r { transform-origin: 164px 156px; animation: gRight .95s ease-in-out infinite alternate; }
    @keyframes gLeft { from { transform: rotate(-8deg) translateY(0); } to { transform: rotate(10deg) translateY(-6px); } }
    @keyframes gRight { from { transform: rotate(10deg) translateY(-5px); } to { transform: rotate(-10deg) translateY(2px); } }
    .avatar.celebrate #arm-speak-l, .avatar.celebrate #arm-speak-r { animation: cheer .45s ease-in-out infinite alternate; transform-origin: 120px 156px; }
    @keyframes cheer { from { transform: translateY(0); } to { transform: translateY(-8px); } }
    .avatar.listen .aura { stroke: var(--amber); animation: ring 1s ease-in-out infinite; }
    .avatar.speak .aura { stroke: var(--teal); animation: ring .75s ease-in-out infinite; }
    @keyframes ring { 0%,100% { opacity: .28; transform: scale(1); } 50% { opacity: .6; transform: scale(1.04); } }
    .aura { transform-origin: 120px 110px; }
    .caption { width: 100%; background: var(--card); border: 1px solid var(--line); border-radius: 20px; padding: 14px 16px; display: flex; align-items: center; gap: 10px; font-size: 16px; line-height: 1.48; }
    .caption span { flex: 1; }
    .icon-btn { width: 40px; height: 40px; border-radius: 50%; border: none; background: var(--teal-soft); color: var(--teal); font-size: 17px; cursor: pointer; flex-shrink: 0; display: grid; place-items: center; }
    .icon-btn.playing { background: var(--teal); color: #fff; }
    .user-echo { text-align: center; font-size: 13.5px; color: var(--muted); min-height: 18px; }
    .feedback { display: flex; flex-direction: column; gap: 8px; }
    .fb-card { border-radius: 16px; padding: 11px 14px; font-size: 13.5px; line-height: 1.45; }
    .fb-correct { background: var(--amber-soft); color: var(--amber-ink); border: 1px solid rgba(200,95,30,.24); }
    .fb-tip { background: var(--slate-soft); color: var(--slate-ink); border: 1px solid rgba(59,91,146,.2); }
    .fb-perfect { background: var(--green-soft); color: var(--green); font-weight: 700; display: inline-flex; align-self: center; padding: 6px 14px; border-radius: 999px; font-size: 13px; }
    .fb-label { font-size: 10.5px; font-weight: 800; letter-spacing: .06em; text-transform: uppercase; margin-bottom: 3px; opacity: .88; }
    .quick-row { display: flex; gap: 8px; flex-wrap: wrap; justify-content: center; }
    .quick { font: inherit; font-size: 13px; border: 1px solid var(--line); background: var(--card); color: var(--ink); border-radius: 999px; padding: 7px 13px; cursor: pointer; }
    .transcript { display: none; flex-direction: column; gap: 10px; }
    .transcript.open { display: flex; }
    .bubble { max-width: 85%; padding: 11px 14px; border-radius: 18px; font-size: 14.5px; line-height: 1.45; }
    .bubble.user { align-self: flex-end; background: var(--teal); color: #fff; border-bottom-right-radius: 5px; }
    .bubble.tutor { align-self: flex-start; background: var(--card); border: 1px solid var(--line); border-bottom-left-radius: 5px; }
    .err { background: #FCE7E6; color: #601410; border-radius: 14px; padding: 10px 14px; font-size: 13.5px; display: none; }
    .dock { position: fixed; left: 0; right: 0; bottom: 0; background: var(--card); border-top: 1px solid var(--line); box-shadow: 0 -6px 24px rgba(31,27,24,.06); padding: 10px 16px 14px; }
    .dock-inner { max-width: 760px; margin: 0 auto; display: flex; align-items: center; gap: 10px; }
    .dock input { flex: 1; font: inherit; font-size: 15px; border: 1px solid var(--line); border-radius: 999px; padding: 11px 16px; outline: none; background: var(--bg); color: var(--ink); }
    .dock input:focus { border-color: var(--teal); }
    .mic-btn { width: 52px; height: 52px; border-radius: 50%; border: none; background: var(--teal); color: #fff; font-size: 21px; cursor: pointer; flex-shrink: 0; box-shadow: 0 6px 16px rgba(15,107,94,.28); }
    .mic-btn.listening { background: var(--amber); animation: pulse 1s infinite; }
    .send-btn { border: none; background: var(--teal); color: #fff; border-radius: 999px; padding: 11px 16px; font-weight: 700; font-size: 14px; cursor: pointer; }
    .send-btn:disabled, .mic-btn:disabled { opacity: .5; cursor: not-allowed; }
    .status-line { max-width: 760px; margin: 6px auto 0; font-size: 12px; color: var(--muted); text-align: center; }
  </style>
</head>
<body>
  <header>
    <div class="topbar">
      <div class="brand"><div class="logo">SE</div>Salya-English-tutor</div>
      <div class="controls">
        <select id="langSelect" aria-label="Native language">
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
          <option value="english">English (Fluency)</option>
        </select>
        <button class="pill" id="accentBtn" title="Switch voice accent">en-US</button>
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
        <button class="swap" id="swapBtn">Switch to Arjun</button>
        <div class="stage-badge"><span class="dot" id="stateDot"></span><span id="stateText">Salya · Waving hello</span></div>
        <svg class="avatar wave" id="avatarSvg" viewBox="0 0 240 220" aria-label="Virtual AI Tutor"></svg>
      </section>

      <div class="caption">
        <span id="captionText"></span>
        <button class="icon-btn" id="replayBtn" aria-label="Replay voice">🔊</button>
      </div>

      <div class="user-echo" id="userEcho"></div>
      <div class="feedback" id="feedbackBox"></div>
      <div class="quick-row" id="quickRow"></div>
    </div>

    <div class="transcript" id="transcriptWrap"></div>
    <div class="err" id="errBox"></div>
  </main>

  <div class="dock">
    <div class="dock-inner">
      <button class="mic-btn" id="micBtn" aria-label="Speak">🎤</button>
      <input id="textInput" type="text" placeholder="Tap mic to speak, or type in English…" autocomplete="off" />
      <button class="send-btn" id="sendBtn">Send</button>
    </div>
    <div class="status-line" id="statusLine">Tap the mic to speak in English — replies are read aloud automatically.</div>
  </div>

<script>
(() => {
  const SCENARIOS = [
    { id: "free_talk", title: "Free Talk", starter: "Hey! Great to chat with you today. What is something fun or interesting that happened to you recently?", quick: ["I watched a good movie yesterday.", "I want to talk about my weekend.", "Ask me an interesting question."] },
    { id: "job_interview", title: "Job Interview", starter: "Welcome, and thanks for joining today's interview! To start us off, could you tell me a little bit about yourself?", quick: ["I am a software engineer with two years experience.", "My biggest strength is solving problems calmly."] },
    { id: "ordering_food", title: "Ordering Food", starter: "Hi there, welcome in! Are you ready to order, or would you like to hear today's specials?", quick: ["Can I have one cappuccino please?", "What vegetarian dishes do you recommend?"] },
    { id: "office_talk", title: "Office Small Talk", starter: "Morning! Grab your coffee. How is your week looking so far?", quick: ["This week is pretty busy for me.", "Did you have a nice weekend?"] },
    { id: "daily_routine", title: "Daily Routine", starter: "Let's practice talking about your day! What time do you usually wake up in the morning?", quick: ["I wake up at seven and make tea.", "After work I like to go for a walk."] },
  ];

  const LANG_NAMES = { telugu: "Telugu", hindi: "Hindi", tamil: "Tamil", kannada: "Kannada", malayalam: "Malayalam", spanish: "Spanish", arabic: "Arabic", german: "German", french: "French", japanese: "Japanese", english: "English" };

  let scenario = SCENARIOS[0];
  let tutor = "Salya"; // "Salya" | "Arjun"
  let accent = "en-US";
  let stageView = true;
  let history = []; // { role, text, corrected?, tip?, perfect? }
  let gesture = "wave";
  let busy = false;
  let listening = false;
  let speaking = false;
  let recognizer = null;

  const $ = (id) => document.getElementById(id);

  function renderAvatar() {
    const isMale = tutor === "Arjun";
    const jacket = isMale ? "#233754" : "#0F6B5E";
    const shade = isMale ? "#18283F" : "#0A4F45";
    const skin = isMale ? "#E9BA96" : "#F3C6A5";
    const skinSh = isMale ? "#D29E79" : "#E0AC86";
    const hair = isMale ? "#201C1B" : "#2B211E";

    const backHair = isMale ? "" : \`<ellipse cx="120" cy="96" rx="46" ry="50" fill="\${hair}"/>\`;
    const torsoInner = isMale
      ? \`<path d="M102 146 L138 146 L120 198 Z" fill="#FBF8F3"/>
         <path d="M115 154 L125 154 L127 194 L120 201 L113 194 Z" fill="#0F6B5E"/>
         <path d="M102 146 L89 164 L120 201 Z" fill="\${shade}"/>
         <path d="M138 146 L151 164 L120 201 Z" fill="\${shade}"/>
         <line x1="146" y1="184" x2="160" y2="184" stroke="#F4A261" stroke-width="3.5" stroke-linecap="round"/>\`
      : \`<path d="M103 146 Q120 176 137 146 L145 151 Q120 189 95 151 Z" fill="\${shade}"/>
         <path d="M103 146 Q120 172 137 146 Z" fill="#FBF8F3"/>\`;
    const face = isMale
      ? \`<rect x="85" y="61" width="70" height="74" rx="30" fill="\${skin}"/>\`
      : \`<ellipse cx="120" cy="98" rx="36" ry="39" fill="\${skin}"/>\`;
    const topHair = isMale
      ? \`<path d="M84 90 C81 58 106 47 139 51 C156 54 159 72 156 90 L150 83 C141 66 112 64 90 79 Z" fill="\${hair}"/>\`
      : \`<path d="M82 92 C78 52 128 45 156 72 C161 84 158 93 153 89 C140 69 108 66 87 86 Z" fill="\${hair}"/>
         <rect x="141" y="68" width="12" height="5" rx="2.5" transform="rotate(-18 147 70)" fill="#F4A261"/>\`;
    const glasses = isMale
      ? \`<rect x="94" y="86" width="23" height="17" rx="5" fill="none" stroke="#2E2A28" stroke-width="2.6"/>
         <rect x="123" y="86" width="23" height="17" rx="5" fill="none" stroke="#2E2A28" stroke-width="2.6"/>
         <line x1="117" y1="94" x2="123" y2="94" stroke="#2E2A28" stroke-width="2.6"/>\`
      : "";

    let mouth = \`<path d="M108 115 Q120 125 132 115" fill="none" stroke="#9C4A42" stroke-width="3.2" stroke-linecap="round"/>\`;
    if (gesture === "speak") {
      mouth = \`<ellipse id="mouth-talk" cx="120" cy="117" rx="10" ry="7" fill="#7D2E2E"/>\`;
    } else if (gesture === "celebrate" || gesture === "wave") {
      mouth = \`<path d="M106 114 Q120 130 134 114 Z" fill="#7D2E2E"/><line x1="110" y1="115" x2="130" y2="115" stroke="#fff" stroke-width="3" stroke-linecap="round"/>\`;
    } else if (gesture === "think") {
      mouth = \`<line x1="113" y1="118" x2="128" y2="116" stroke="#9C4A42" stroke-width="3" stroke-linecap="round"/>\`;
    }

    const eyes = gesture === "celebrate"
      ? \`<path d="M100 96 Q106 88 112 96" fill="none" stroke="#231B18" stroke-width="3.5" stroke-linecap="round"/>
         <path d="M128 96 Q134 88 140 96" fill="none" stroke="#231B18" stroke-width="3.5" stroke-linecap="round"/>\`
      : \`<circle cx="106" cy="\${gesture === "think" ? 91 : 94}" r="4.6" fill="#231B18"/>
         <circle cx="134" cy="\${gesture === "think" ? 91 : 94}" r="4.6" fill="#231B18"/>
         <circle cx="107.6" cy="\${gesture === "think" ? 89.4 : 92.4}" r="1.5" fill="#fff"/>
         <circle cx="135.6" cy="\${gesture === "think" ? 89.4 : 92.4}" r="1.5" fill="#fff"/>\`;

    let arms = "";
    if (gesture === "wave") {
      arms = \`<g id="arm-wave"><path d="M164 156 Q188 144 184 98" fill="none" stroke="\${jacket}" stroke-width="17" stroke-linecap="round"/>
        <circle cx="184" cy="92" r="10" fill="\${skin}"/></g>\`;
    } else if (gesture === "listen") {
      arms = \`<path d="M164 156 Q186 146 164 110" fill="none" stroke="\${jacket}" stroke-width="17" stroke-linecap="round"/>
        <circle cx="163" cy="106" r="10" fill="\${skin}"/>\`;
    } else if (gesture === "think") {
      arms = \`<path d="M164 162 Q164 150 132 135" fill="none" stroke="\${jacket}" stroke-width="17" stroke-linecap="round"/>
        <ellipse cx="130" cy="133" rx="10" ry="7" fill="\${skin}"/>
        <circle cx="168" cy="64" r="4" fill="#3B5B92" opacity=".5"/>
        <circle cx="181" cy="52" r="6" fill="#3B5B92" opacity=".75"/>\`;
    } else if (gesture === "speak") {
      arms = \`<g id="arm-speak-l"><path d="M74 158 Q56 174 58 142" fill="none" stroke="\${jacket}" stroke-width="16" stroke-linecap="round"/><circle cx="58" cy="138" r="9.5" fill="\${skin}"/></g>
              <g id="arm-speak-r"><path d="M166 158 Q184 174 182 142" fill="none" stroke="\${jacket}" stroke-width="16" stroke-linecap="round"/><circle cx="182" cy="138" r="9.5" fill="\${skin}"/></g>\`;
    } else if (gesture === "celebrate") {
      arms = \`<g id="arm-speak-l"><path d="M74 156 Q52 132 60 88" fill="none" stroke="\${jacket}" stroke-width="16" stroke-linecap="round"/><circle cx="60" cy="84" r="9.5" fill="\${skin}"/></g>
              <g id="arm-speak-r"><path d="M166 156 Q188 132 180 88" fill="none" stroke="\${jacket}" stroke-width="16" stroke-linecap="round"/><circle cx="180" cy="84" r="9.5" fill="\${skin}"/></g>
              <text x="36" y="72" font-size="18">✨</text><text x="188" y="68" font-size="18">✨</text>\`;
    } else if (gesture === "coach") {
      arms = \`<path d="M166 158 Q188 146 182 114" fill="none" stroke="\${jacket}" stroke-width="16" stroke-linecap="round"/>
        <circle cx="182" cy="109" r="9" fill="\${skin}"/>
        <line x1="182" y1="103" x2="182" y2="88" stroke="\${skin}" stroke-width="5.5" stroke-linecap="round"/>
        <circle cx="182" cy="83" r="6" fill="#F4A261" opacity=".45"/>\`;
    }

    const svg = $("avatarSvg");
    svg.setAttribute("class", "avatar " + gesture);
    svg.innerHTML = \`
      <circle class="aura" cx="120" cy="106" r="88" fill="none" stroke="\${jacket}" stroke-opacity=".2" stroke-width="3"/>
      <circle cx="120" cy="108" r="82" fill="\${jacket}" fill-opacity=".09"/>
      <g class="breath">
        \${backHair}
        <path d="M62 216 C62 168 78 148 104 146 L136 146 C162 148 178 168 178 216 Z" fill="\${jacket}"/>
        \${torsoInner}
        <rect x="108" y="128" width="24" height="24" rx="10" fill="\${skinSh}"/>
        <circle cx="84" cy="99" r="9" fill="\${skinSh}"/>
        <circle cx="156" cy="99" r="9" fill="\${skinSh}"/>
        \${face}
        <ellipse cx="94" cy="107" rx="7" ry="4" fill="#EA8E7A" opacity="\${isMale ? .16 : .28}"/>
        <ellipse cx="146" cy="107" rx="7" ry="4" fill="#EA8E7A" opacity="\${isMale ? .16 : .28}"/>
        \${topHair}
        <circle cx="84" cy="104" r="4" fill="#1F1B18"/>
        <path d="M85 106 Q90 119 104 120" fill="none" stroke="#2D2723" stroke-width="2.2" stroke-linecap="round"/>
        <circle cx="105" cy="120" r="2.6" fill="\${gesture === "speak" ? "#5ED4BF" : "#F4A261"}"/>
        \${eyes}
        \${glasses}
        \${mouth}
        \${arms}
      </g>\`;

    const labels = {
      idle: "Ready when you are", wave: "Waving hello", listen: "Listening closely…",
      think: "Thinking carefully…", speak: "Speaking…", celebrate: "Great phrasing!", coach: "Quick coaching tip",
    };
    const dotCls = { idle: "", wave: "", listen: "listen", think: "think", speak: "speak", celebrate: "good", coach: "coach" };
    $("stateText").textContent = tutor + " · " + (labels[gesture] || "Ready");
    $("stateDot").className = "dot " + (dotCls[gesture] || "");
    $("swapBtn").textContent = tutor === "Salya" ? "Switch to Arjun" : "Switch to Salya";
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
      const lbl = document.createElement("div");
      lbl.className = "fb-label";
      lbl.textContent = "Better phrasing";
      const txt = document.createElement("div");
      txt.textContent = latestTutor.corrected;
      card.append(lbl, txt);
      box.appendChild(card);
    } else if (latestTutor.perfect) {
      const p = document.createElement("div");
      p.className = "fb-perfect";
      p.textContent = "✓ Natural & accurate";
      box.appendChild(p);
    }
    if (latestTutor.tip) {
      const card = document.createElement("div");
      card.className = "fb-card fb-tip";
      const lbl = document.createElement("div");
      lbl.className = "fb-label";
      lbl.textContent = "Tip in " + (LANG_NAMES[$("langSelect").value] || "Native");
      const txt = document.createElement("div");
      txt.textContent = latestTutor.tip;
      card.append(lbl, txt);
      box.appendChild(card);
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
        const c = document.createElement("div");
        c.className = "fb-card fb-correct";
        c.style.maxWidth = "85%";
        c.textContent = "Better: " + m.corrected;
        wrap.appendChild(c);
      }
      if (m.tip) {
        const t = document.createElement("div");
        t.className = "fb-card fb-tip";
        t.style.maxWidth = "85%";
        t.textContent = m.tip;
        wrap.appendChild(t);
      }
    });
  }

  function renderQuick() {
    const qr = $("quickRow");
    qr.textContent = "";
    if (history.length !== 1) return;
    scenario.quick.forEach((q) => {
      const b = document.createElement("button");
      b.className = "quick";
      b.textContent = q;
      b.onclick = () => sendMessage(q);
      qr.appendChild(b);
    });
  }

  function speakText(text) {
    if (!("speechSynthesis" in window) || !text) return;
    window.speechSynthesis.cancel();
    const u = new SpeechSynthesisUtterance(text);
    u.lang = accent;
    u.rate = 0.96;
    u.pitch = tutor === "Arjun" ? 0.88 : 1.05;
    u.onstart = () => {
      speaking = true;
      $("replayBtn").classList.add("playing");
      $("replayBtn").textContent = "■";
      if (!listening && !busy) { gesture = "speak"; renderAvatar(); }
    };
    u.onend = u.onerror = () => {
      speaking = false;
      $("replayBtn").classList.remove("playing");
      $("replayBtn").textContent = "🔊";
      const last = [...history].reverse().find((m) => m.role === "model");
      gesture = last?.perfect ? "celebrate" : last?.corrected ? "coach" : "idle";
      renderAvatar();
    };
    window.speechSynthesis.speak(u);
  }

  function showError(msg) {
    const el = $("errBox");
    if (!msg) { el.style.display = "none"; el.textContent = ""; return; }
    el.style.display = "block";
    el.textContent = msg;
  }

  function resetChat() {
    window.speechSynthesis?.cancel();
    history = [{ role: "model", text: scenario.starter }];
    gesture = "wave";
    showError("");
    $("captionText").textContent = scenario.starter;
    $("userEcho").textContent = "";
    renderScenarios();
    renderFeedback(null);
    renderTranscript();
    renderQuick();
    renderAvatar();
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
    renderTranscript();
    renderQuick();

    busy = true;
    gesture = "think";
    $("sendBtn").disabled = true;
    $("captionText").textContent = tutor + " is replying…";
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
        showError(data.error || "Could not reach Gemini (" + res.status + ").");
        gesture = "idle";
        $("captionText").textContent = prior[prior.length - 1]?.text || scenario.starter;
        renderAvatar();
      } else {
        const cleanCorr = (data.corrected || "").trim();
        const isPerfect = !cleanCorr && text.split(/\\s+/).length >= 2;
        const msg = { role: "model", text: data.reply, corrected: cleanCorr, tip: data.tip || "", perfect: isPerfect };
        history.push(msg);
        $("captionText").textContent = msg.text;
        renderFeedback(msg);
        renderTranscript();
        speakText(msg.text);
      }
    } catch {
      showError("Network error while contacting /v1/tutor.");
      gesture = "idle";
      renderAvatar();
    } finally {
      busy = false;
      $("sendBtn").disabled = false;
    }
  }

  function toggleMic() {
    const SR = window.SpeechRecognition || window.webkitSpeechRecognition;
    if (!SR) {
      $("statusLine").textContent = "Voice input isn't supported in this browser — please type your reply.";
      return;
    }
    if (listening) {
      recognizer?.stop();
      return;
    }
    window.speechSynthesis?.cancel();
    recognizer = new SR();
    recognizer.lang = accent;
    recognizer.interimResults = true;
    let finalText = "";
    recognizer.onstart = () => {
      listening = true;
      gesture = "listen";
      $("micBtn").classList.add("listening");
      $("statusLine").textContent = "Listening… speak in English and tap mic again to send.";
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
      listening = false;
      $("micBtn").classList.remove("listening");
      $("statusLine").textContent = e.error === "not-allowed" ? "Microphone blocked — allow mic permission or type below." : "Tap the mic to try again or type below.";
      gesture = "idle";
      renderAvatar();
    };
    recognizer.onend = () => {
      listening = false;
      $("micBtn").classList.remove("listening");
      $("statusLine").textContent = "Tap the mic to speak in English — replies are read aloud automatically.";
      const spoken = finalText.trim();
      if (spoken) sendMessage(spoken);
      else { gesture = "idle"; renderAvatar(); }
    };
    recognizer.start();
  }

  $("swapBtn").onclick = () => {
    tutor = tutor === "Salya" ? "Arjun" : "Salya";
    renderAvatar();
  };
  $("accentBtn").onclick = () => {
    accent = accent === "en-US" ? "en-IN" : "en-US";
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
    if (speaking) { window.speechSynthesis?.cancel(); return; }
    const last = [...history].reverse().find((m) => m.role === "model");
    if (last) speakText(last.text);
  };
  $("micBtn").onclick = toggleMic;
  $("sendBtn").onclick = () => sendMessage($("textInput").value);
  $("textInput").addEventListener("keydown", (e) => {
    if (e.key === "Enter") sendMessage($("textInput").value);
  });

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
      typeof body.nativeLanguageId === "string" ? body.nativeLanguageId : "telugu";
    const tutorName = typeof body.tutorName === "string" ? body.tutorName : "Salya";

    const systemPrompt = buildSystemInstruction(scenarioId, nativeLanguageId, tutorName);
    const historyTurns = sanitizeHistory(body.history, maxTurns, maxChars);

    // Use Gemini 2.5 Flash if optional secret is set; otherwise run FREE on Cloudflare Workers AI!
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
      system_instruction: {
        parts: [{ text: systemPrompt }],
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
