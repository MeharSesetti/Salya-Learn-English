# Salya-English-tutor

[![License: MIT](https://img.shields.io/badge/License-MIT-0F6B5E.svg)](https://opensource.org/licenses/MIT)
[![Platform](https://img.shields.io/badge/Platform-Android%20(Kotlin%20%2B%20Compose)-3DDC84.svg)](#)
[![Gemini](https://img.shields.io/badge/AI-Gemini%202.5%20Flash%20(BYOK)-4285F4.svg)](https://aistudio.google.com/apikey)

An open-source, zero-server **AI English-speaking tutor** for Android built with **Kotlin & Jetpack Compose**, Material 3, Android's native **Speech-to-Text** & **Text-to-Speech**, and a **Bring Your Own Key (BYOK)** connection to Google's `gemini-2.5-flash` REST API.

Maintained by [MeharSesetti](https://github.com/MeharSesetti).

---

## Key Features

- **Zero Backend Servers (BYOK Privacy)** — No accounts, no cloud database, no telemetry. Your Gemini API key is stored locally on your device using Jetpack DataStore and sent directly to Google Gemini over HTTPS.
- **5 Real-World Speaking Scenarios** — *Free Talk*, *Job Interview*, *Ordering Food*, *Office Small Talk*, and *Daily Routine*.
- **Voice-First Conversation Dock** — Hold-to-speak or tap-to-toggle microphone powered by Android's `SpeechRecognizer` with live partial transcript previews (plus a keyboard typing toggle).
- **Structured Tutor Feedback** — Every response uses Gemini JSON mode (`responseMimeType: "application/json"`) to return:
  - `reply`: Natural spoken English follow-up (auto-read aloud via Android `TextToSpeech` with replay button)
  - `corrected`: Highlighted grammar upgrade when helpful (or a *Natural & accurate* badge when your phrasing is spot on)
  - `tip`: A 1-sentence explanation in your chosen language (**Telugu**, **Hindi**, **Tamil**, **Kannada**, **Malayalam**, **Spanish**, **Arabic**, **German**, **French**, **Japanese**, or **English** for refining current fluency)
- **Accent Switching** — Toggle tutor speech between **US English (`en-US`)** and **Indian English (`en-IN`)**.

---

## Bring Your Own Key (BYOK) Setup

1. Visit **[Google AI Studio](https://aistudio.google.com/apikey)** and sign in.
2. Click **Create API key** and copy your key.
3. Open **Salya-English-tutor → Tutor Setup** on your Android device.
4. Paste your API key (masked by default), select your **Native Language** and preferred **Voice Accent**, and tap **Start Practicing**.

> **Privacy note:** Never hardcode or commit your Gemini API key into source code or public APK releases.

---

## Building Locally

### Prerequisites
- Android Studio (latest stable) with JDK 21
- Android SDK 37 (`minSdk 24`)

### Build from CLI
```bash
git clone https://github.com/MeharSesetti/Salya-English-tutor.git
cd Salya-English-tutor
base64 -d debug.keystore.base64 > debug.keystore
./gradlew :app:assembleDebug
```
The APK is output to `app/build/outputs/apk/debug/app-debug.apk`.

---

## Automated APK Builds (GitHub Actions)

Every push to `main` or `master` automatically runs [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml) to restore the debug keystore, compile the app with JDK 21, and publish `Salya-English-tutor-debug-apk` under the **Actions** tab for direct download and sideloading.

---

## License

Released under the [MIT License](LICENSE).
