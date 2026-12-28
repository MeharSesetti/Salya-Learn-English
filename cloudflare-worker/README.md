# Free Cloudflare Worker Proxy for Salya-English-tutor

Deploy this tiny Worker to Cloudflare's free tier (100,000 requests/day) so users can speak with **Salya** or **Arjun** immediately—with **zero API key setup** on their phones.

Your Google AI Studio free-tier `GEMINI_API_KEY` stays securely inside **Cloudflare Secrets**, never inside the Android APK or GitHub repository.

## Option 1: Deploy via Cloudflare Dashboard (GitHub Auto-Deploy)

1. Connect your GitHub repository to **Cloudflare Workers & Pages → Create Worker**.
2. Keep the default **Root directory** (`/`) and **Deploy command** (`npx wrangler deploy`)—the root [`wrangler.toml`](../wrangler.toml) points straight to `cloudflare-worker/src/index.js`.
3. After deploying, go to **Worker → Settings → Variables and Secrets** and add a **Secret**:
   - Name: `GEMINI_API_KEY`
   - Value: your free key from [Google AI Studio](https://aistudio.google.com/apikey)
   *(Optional: add a `APP_TOKEN` secret to require `X-App-Token`.)*
4. Click **Deploy** (or push to `main`). Visit `<your-worker-url>/health` — it should return `{"ok":true,"configured":true}`.

## Option 2: Deploy via CLI

```bash
npx wrangler login
npx wrangler secret put GEMINI_API_KEY
npx wrangler deploy
```

## Connect It in the App

1. Open **Salya-English-tutor → Tutor Setup**.
2. Select **Cloudflare Proxy**.
3. Paste your `https://*.workers.dev` URL and tap **Save Preferences**.
