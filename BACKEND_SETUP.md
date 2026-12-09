# MIRA AI Backend & Multi-Provider Failover Deployment Guide (Android-Phone Friendly)

This guide explains how to deploy the **MIRA AI Backend** (`functions/index.js`), configure the **Multi-Provider AI Automatic Failover System** (`functions/ai/multiProviderRouter.js`), and manage Firebase rules, Secret Manager keys, and GitHub (`https://github.com/mira-ai2009/Mira--ai`) — even from an **Android phone**.

---

## 1. Current Status & Architecture Overview

Your MIRA AI Android app and Firebase backend are wired to:
- **Firebase Project ID:** `gen-lang-client-0615091721`
- **Firestore Database ID:** `ai-studio-android-miraai-3ece5ae1-6917-4861-88f2-cff9d68dbe4a`
- **Cloud Function Base URL (auto-derived by Android):**
  `https://us-central1-gen-lang-client-0615091721.cloudfunctions.net/miraMediaApi`

What is already active vs. what requires your one-time Cloud Functions deployment:
- **Already configured & deployed:** Firebase Authentication (Google Sign-In), Firebase App Check, Firebase AI Logic (`gemini-2.5-flash` / `gemini-2.5-flash-lite`), and Cloud Firestore security rules (`firestore.rules` including `aiProviderLogs`, `studioMedia`, `socialApprovals`, `studioUsage`, and automation collections).
- **Ready in code, requires your Cloud Functions deploy:** `functions/index.js` (`miraMediaApi`) hosting the Multi-Provider AI Failover router (`POST /v1/ai/chat`, `GET /v1/ai/providers/status`), Media Studio generation, and Social/Automation APIs.

### Security, Quota & Privacy Safeguards
- **Zero API keys in Android APK or GitHub:** Provider credentials (`GEMINI_API_KEY` and optional `OPENAI_API_KEY`, `ANTHROPIC_API_KEY`, `GROQ_API_KEY`, `OPENROUTER_API_KEY`) live strictly in **Firebase Secret Manager / server environment**, never in Kotlin code, `BuildConfig`, or committed `.env` files.
- **No quota-bypass key rotation:** MIRA AI never rotates multiple keys for the same provider to bypass provider quotas or usage terms. On `429` / quota exhaustion, it immediately fails over to the next **independently available provider**.
- **Bounded retries & timeouts:** Transient `502`/`503`/`504` and timeout errors use exponential backoff with jitter (`450ms * 2^attempt`) up to the configured retry limit before failing over cleanly.
- **Full context preservation:** Conversation history, system instructions, and language settings (`English`, `Hindi`, `Bengali`, `Hinglish`) are normalized across all providers when switching mid-conversation.
- **Strict caller verification:** Endpoints verify `X-Firebase-AppCheck` and/or `Authorization: Bearer <Firebase ID Token>`. User usage/audit logs are stored per-UID under `users/{uid}/aiProviderLogs` (read-only for the signed-in owner; client writes blocked in `firestore.rules`).

---

## 2. Multi-Provider Failover Architecture

1. **Tier 1 (Client Direct Primary):** Firebase AI Logic (`gemini-2.5-flash`) with optional secondary model fallback (`gemini-2.5-flash-lite`).
2. **Tier 2 (Cloud Backend Automatic Failover Router):** On rate limit (`429`), quota exhaustion, timeout, or transient failure, Android automatically calls `POST /v1/ai/chat`, which walks your backend provider chain (`MIRA_AI_PROVIDER_ORDER`, default `gemini,openai,anthropic,groq,openrouter`) using whichever independent provider secrets you have configured.
3. **Live Monitoring in MIRA Settings:** Open **Settings -> AI Providers & Failover** in the Android app to toggle backup cloud failover, set retry limits, adjust timeouts, inspect live provider health (`HEALTHY`, `RATE_LIMITED`, `QUOTA_EXHAUSTED`, `DEGRADED`, `UNCONFIGURED`), and view recent error logs.

---

## 3. Firebase Billing Requirements (Read Before Deploying)

1. **Cloud Firestore, Auth, App Check, and Firebase AI Logic** operate within Firebase free-tier limits on Spark/Blaze.
2. **Cloud Functions v2 + Secret Manager + third-party/server-side AI calls** require upgrading the project from **Spark (Free)** to **Blaze (Pay-as-you-go)**:
   - Blaze includes 2M free Cloud Functions invocations/month; each third-party provider bills according to its own independent account quota and pricing.
3. **Protect your budget before deploying:**
   - Open [Google Cloud Billing Budgets](https://console.cloud.google.com/billing/budgets) and create a monthly budget alert (e.g., `$5` or `$10` at **50%, 90%, and 100%**).

---

## 4. Step-by-Step Deployment Using Google Cloud Shell (Android-Phone Friendly)

1. **Push your code to GitHub:**
   - Push to `https://github.com/mira-ai2009/Mira--ai` (ensure `.env` is ignored; `.env.example` only).
2. **Enable Blaze Plan & Secret Manager:**
   - Open [Firebase Console](https://console.firebase.google.com/) -> **`gen-lang-client-0615091721`** -> upgrade **Spark -> Blaze**.
   - Enable the **Secret Manager API** in [Google Cloud Console](https://console.cloud.google.com/security/secret-manager?project=gen-lang-client-0615091721).
3. **Open Google Cloud Shell:**
   - Visit [https://shell.cloud.google.com](https://shell.cloud.google.com) in Chrome (enable **Desktop site** if needed on mobile).
4. **Run setup & test commands:**

   ```bash
   gcloud config set project gen-lang-client-0615091721
   firebase use gen-lang-client-0615091721

   git clone https://github.com/mira-ai2009/Mira--ai.git
   cd Mira--ai

   npm --prefix functions install
   npm --prefix functions test
   ```

5. **Set Primary & Optional Backup Provider Secrets in Secret Manager:**

   ```bash
   # Required primary backend Gemini key
   firebase functions:secrets:set GEMINI_API_KEY

   # Optional independent backup providers (add any you have accounts for):
   firebase functions:secrets:set OPENAI_API_KEY
   firebase functions:secrets:set ANTHROPIC_API_KEY
   firebase functions:secrets:set GROQ_API_KEY
   firebase functions:secrets:set OPENROUTER_API_KEY
   ```

   *(Note: If you enable `OPENAI_API_KEY`, `ANTHROPIC_API_KEY`, `GROQ_API_KEY`, or `OPENROUTER_API_KEY`, also bind those `defineSecret(...)` entries in `functions/index.js` inside `exports.miraMediaApi = onRequest({ ..., secrets: [...] })` or set non-secret defaults / Cloud Run env vars before deploying.)*

6. **Deploy Firestore rules and Cloud Functions:**

   ```bash
   firebase deploy --only firestore:rules,functions
   ```

7. **Verify Live Deployment:**
   - In the **MIRA AI** Android app:
     - Open **Settings -> AI Providers & Failover -> Refresh Status** to verify `/v1/ai/providers/status` and inspect configured providers.
     - Or open **Media Studio -> Check Live** to confirm `https://us-central1-gen-lang-client-0615091721.cloudfunctions.net/miraMediaApi`.

---

## 5. Sideloaded Debug APK & App Check Note

- **AI Studio Preview:** Automatically receives the registered debug App Check token via launch intent (`FIREBASE_APPCHECK_DEBUG_TOKEN`).
- **GitHub Actions / Sideloaded Debug APKs:** `DebugAppCheckProviderFactory` generates a per-device debug secret on first launch (visible in Logcat under `DebugAppCheckProvider` and shown in **More -> Privacy & Security**).
  - Either register that debug token under **Firebase Console -> App Check -> Apps -> MIRA AI -> Manage debug tokens**, **or**
  - Sign in with **Google** inside MIRA AI so requests to Cloud Functions (`/v1/ai/chat`) automatically authenticate with your Firebase Auth ID token even before App Check debug registration.

---

## 6. API Endpoints Reference

| Method & Path | Auth Required | Purpose |
| :--- | :--- | :--- |
| `GET /health` | Public | Returns service health, `projectId`, and enabled capabilities (`multi_provider_ai_failover`, media, social) |
| `GET /v1/ai/providers/status` | App Check and/or Auth Token | Returns real-time provider health (`HEALTHY`, `RATE_LIMITED`, `QUOTA_EXHAUSTED`, `DEGRADED`, `UNCONFIGURED`), request counts, latency, and sanitized recent error logs |
| `POST /v1/ai/chat` | App Check and/or Auth Token | Executes chat across configured primary & backup providers with retries, exponential backoff, timeout control, and full conversation history preservation |
| `GET /v1/usage/summary` | App Check + Google ID Token | Returns user's remaining daily Media Studio quota (`25`/day) |
| `POST /v1/image/generate` | App Check and/or Auth Token | Server-side Gemini image generation / editing |
| `POST /v1/video/jobs` | App Check and/or Auth Token | Queues Veo 2 video generation (`text_to_video`, `image_to_video`, `video_edit`) |
| `GET /v1/video/jobs/:jobId` | App Check and/or Auth Token | Polls Veo rendering progress and returns proxy download URL |
| `GET /v1/video/download/:jobId` | App Check and/or Auth Token | Streams MP4 video without exposing backend secrets |
| `POST /v1/social/approve-publish` | App Check + Google ID Token | Requires `userApproved === true`; writes immutable audit log to `users/{uid}/socialApprovals` |
