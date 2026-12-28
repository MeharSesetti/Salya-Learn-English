# Free Cloudflare Worker Proxy for Salya-English-tutor

Deploy this tiny Worker to Cloudflare's free tier (100,000 requests/day) so users can speak with **Salya** or **Arjun** immediately—with **zero API key setup** on their phones.

Your Google AI Studio free-tier `GEMINI_API_KEY` stays securely inside **Cloudflare Secrets**, never inside the Android APK or GitHub repository.

## Deploy in 4 Commands

1. Get a free Gemini key from [Google AI Studio](https://aistudio.google.com/apikey).
2. Log in to Cloudflare (free account):
   ```bash
   cd cloudflare-worker
   npx wrangler login
   ```
3. Store your Gemini API key securely as a Worker secret:
   ```bash
   npx wrangler secret put GEMINI_API_KEY
   ```
   *(Optional: run `npx wrangler secret put APP_TOKEN` if you want to restrict access with a shared token.)*
4. Deploy:
   ```bash
   npx wrangler deploy
   ```

Cloudflare prints your live HTTPS URL (for example: `https://salya-english-tutor-proxy.yourname.workers.dev`).

## Connect It in the App

1. Open **Salya-English-tutor → Tutor Setup**.
2. Select **Cloudflare Proxy (No Key)** as the Connection Mode.
3. Paste your `https://*.workers.dev` URL and tap **Save Preferences**.
4. You can also verify your Worker anytime in a browser by visiting `<your-worker-url>/health`.
