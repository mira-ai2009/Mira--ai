# MIRA Media Backend Setup & Deployment Guide (Android-Phone Friendly)

This guide explains how to deploy the **MIRA AI Media Backend** (`functions/index.js`) and keep your Firebase project, Cloud Firestore rules, Secret Manager keys, and GitHub repository (`https://github.com/mira-ai2009/Mira--ai`) secure — even if you only have an **Android phone**.

---

## 1. Current Status & Architecture Overview

Your MIRA AI Android app and Firebase backend are pre-wired to Firebase project:
- **Firebase Project ID:** `gen-lang-client-0615091721`
- **Firestore Database ID:** `ai-studio-android-miraai-3ece5ae1-6917-4861-88f2-cff9d68dbe4a`
- **Cloud Function Endpoint (auto-derived by the app):**
  `https://us-central1-gen-lang-client-0615091721.cloudfunctions.net/miraMediaApi`

What is already active vs. what requires your one-time deployment:
- **Already configured & deployed:** Firebase Authentication (Google Sign-In), Firebase App Check, Firebase AI Logic, and Cloud Firestore security rules (`firestore.rules` with `studioMedia`, `socialApprovals`, and `studioUsage`).
- **Ready in code, NOT yet deployed to Google Cloud:** `functions/index.js` (`miraMediaApi`). Deploying Cloud Functions requires your own Firebase login and billing confirmation (described below).

### Security & Privacy Safeguards
- **Zero API keys in Android or GitHub:** `GEMINI_API_KEY` is read strictly on the server via `defineSecret("GEMINI_API_KEY")` (Firebase Secret Manager). `.gitignore` ignores `.env`, `.env.*`, `functions/.env*`, and `functions/node_modules/`.
- **Strict caller verification:** Every image/video call verifies `X-Firebase-AppCheck` and/or `Authorization: Bearer <Firebase ID Token>`. User-specific routes (`/v1/social/approve-publish`, `/v1/usage/summary`) require a verified Google Sign-In Firebase ID token.
- **Usage limits:** In-memory sliding window (`15` requests per `10` minutes) plus Firestore daily user quota (`25` requests/day under `users/{uid}/studioUsage`).
- **Social media mandatory approval:** Nothing is shared automatically. `/v1/social/approve-publish` and `firestore.rules` reject any publish record unless `userApproved === true`, after which Android opens a `FileProvider` Share Intent.

---

## 2. Firebase Billing Requirements (Read Before Deploying)

1. **Cloud Firestore, Auth, and App Check** work on the **Firebase Spark (Free) Plan** within daily free quotas.
2. **Cloud Functions v2 + Secret Manager + Gemini/Veo Cloud Media Generation** require upgrading the Firebase project from **Spark (Free)** to **Blaze (Pay-as-you-go)**:
   - Firebase never enables Blaze billing automatically.
   - Blaze still includes free monthly Cloud Functions invocations (2M invocations/month), and **Gemini/Veo media calls** are billed per generated image or video second to your linked Cloud Billing account.
3. **Protect your budget before deploying:**
   - Open [Google Cloud Billing Budgets](https://console.cloud.google.com/billing/budgets) in Chrome on your phone.
   - Create a monthly budget (for example, `$5` or `$10`) with email alerts at **50%, 90%, and 100%**.

---

## 3. Step-by-Step Deployment Using ONLY an Android Phone

You do **not** need a laptop or desktop computer. Use **Google Cloud Shell** directly inside Chrome on your Android phone (recommended), or **Termux**.

### Method A: Chrome Browser + Google Cloud Shell (Recommended — No App Install)

1. **Get your project files ready on GitHub:**
   - Export/push your MIRA AI workspace to `https://github.com/mira-ai2009/Mira--ai` (make sure `.env` is NOT committed — `.env.example` only).
2. **Enable Blaze Plan & Secrets API:**
   - Open [Firebase Console](https://console.firebase.google.com/) in Chrome -> select **`gen-lang-client-0615091721`**.
   - Bottom-left: tap **Spark -> Upgrade to Blaze** and link your billing card + budget alert.
   - Open [Google Cloud Secret Manager](https://console.cloud.google.com/security/secret-manager?project=gen-lang-client-0615091721) and enable the Secret Manager API if prompted.
3. **Get a Gemini API Key (Google AI Studio):**
   - Open [Google AI Studio API Keys](https://aistudio.google.com/apikey) in Chrome -> **Create API key** for project `gen-lang-client-0615091721` and copy it.
4. **Open Google Cloud Shell on your phone:**
   - Go to [https://shell.cloud.google.com](https://shell.cloud.google.com) in Chrome (turn on **Desktop site** in Chrome's 3-dot menu if the terminal toolbar looks cramped).
5. **Run these commands one by one in Cloud Shell:**

   ```bash
   # 1. Select your Firebase project
   gcloud config set project gen-lang-client-0615091721
   firebase use gen-lang-client-0615091721

   # 2. Clone your GitHub repo (or upload project ZIP via Cloud Shell menu -> Upload)
   git clone https://github.com/mira-ai2009/Mira--ai.git
   cd Mira--ai

   # 3. Install Cloud Functions dependencies
   npm --prefix functions install

   # 4. Run unit tests for validation & security checks
   npm --prefix functions test

   # 5. Store your Gemini API key securely in Firebase Secret Manager
   # (Paste your Gemini API key when prompted — nothing is printed on screen)
   firebase functions:secrets:set GEMINI_API_KEY

   # 6. Deploy Firestore rules and Cloud Functions
   firebase deploy --only firestore:rules,functions
   ```

6. **Verify Live Deployment:**
   - When `firebase deploy` finishes, it prints the live URL:
     `https://us-central1-gen-lang-client-0615091721.cloudfunctions.net/miraMediaApi`
   - Open **MIRA AI** on your Android phone -> **Media Studio** -> select **MIRA Cloud Functions Backend** (or **Video Studio**) -> tap **Check Live**.
   - You should see: **"Live and verified! Connected to Cloud Functions miraMediaApi."**

---

### Method B: Android Termux Terminal (Alternative)

If you prefer a native terminal app on Android:
1. Install **Termux** from F-Droid (avoid outdated Play Store builds).
2. Run:
   ```bash
   pkg update && pkg upgrade -y
   pkg install -y nodejs-lts git
   npm install -g firebase-tools
   firebase login --no-localhost
   ```
3. Clone your repo, run `npm --prefix functions install`, set `firebase functions:secrets:set GEMINI_API_KEY`, and run `firebase deploy --only firestore:rules,functions`.

---

## 4. API Endpoints Reference

| Method & Path | Auth Required | Purpose |
| :--- | :--- | :--- |
| `GET /health` | Public | Returns service health, `projectId`, and enabled capabilities |
| `GET /v1/usage/summary` | App Check + Google ID Token | Returns user's remaining daily quota (`25`/day) |
| `POST /v1/image/generate` | App Check and/or Auth Token | Server-side Gemini image generation / editing (`gemini-2.5-flash-image`, `gemini-3-pro-image-preview`) |
| `POST /v1/video/jobs` | App Check and/or Auth Token | Queues Veo 2 video generation (`text_to_video`, `image_to_video`, `video_edit`) |
| `GET /v1/video/jobs/:jobId` | App Check and/or Auth Token | Polls Veo rendering progress and returns proxy download URL |
| `GET /v1/video/download/:jobId` | App Check and/or Auth Token | Streams MP4 video without exposing `GEMINI_API_KEY` |
| `POST /v1/social/approve-publish` | App Check + Google ID Token | Requires `userApproved === true`; writes immutable audit log to `users/{uid}/socialApprovals` |

---

## 5. Troubleshooting

- **`HTTP 404` when tapping Check Live:** `miraMediaApi` has not been deployed yet. Run `firebase deploy --only functions`.
- **`Missing Firebase App Check or Firebase Auth credentials` (`HTTP 401`):** Sign in with Google inside MIRA AI Settings or ensure App Check is initialized for your signed APK build.
- **Billing / Quota errors (`HTTP 403` or `429`):** Confirm the Blaze plan is active on `gen-lang-client-0615091721`, the Generative Language API is enabled, and `GEMINI_API_KEY` is valid in Secret Manager (`firebase functions:secrets:access GEMINI_API_KEY`).
- **Storage upload skipped (`LocalFallbackOnly`):** Enable **Firebase Storage** in Firebase Console -> **Storage -> Get started** if you want cloud PNG/MP4 backups synced alongside Firestore history.
