# Free Cloudflare Workers AI App & Proxy (Zero API Key Needed)

This Worker runs **Salya-English-tutor** directly on Cloudflare's free tier using the built-in **Cloudflare Workers AI** (`[ai] binding = "AI"`)—**no `GEMINI_API_KEY`, no credit card, no secrets required!**

- **`GET /`** → Opens the full interactive web tutor (**Salya** & **Arjun**, gestures, mic, voice, 5 scenarios, 11 languages)
- **`GET /health`** → Returns `{ "ok": true, "configured": true, "provider": "cloudflare-workers-ai" }`
- **`POST /v1/tutor`** → Powers both the web app and the Android APK

## Optional Upgrade: Gemini 2.5 Flash

If you ever want Gemini quality (strongest tips for Indic & East Asian scripts), just add a **Secret** named `GEMINI_API_KEY` under **Worker → Settings → Variables and Secrets**. The Worker automatically switches to Gemini 2.5 Flash when that secret exists, and falls back to free Cloudflare Workers AI when it doesn't!
