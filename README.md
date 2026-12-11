# SIGNALORA AI

**Smart Signals. Smarter Trading.**

SIGNALORA AI is a native Android application built with Kotlin and Jetpack Compose for automated Indian market signal analysis across NSE and BSE equities and index derivatives (`NIFTY`, `BANK NIFTY`, `FINNIFTY`, `MIDCPNIFTY`, and `SENSEX`).

> **Signals-Only & Free Access Mode:** SIGNALORA AI is completely free with no subscriptions, paid tiers, or VIP unlocks. Automatic broker order execution, customer fund handling, and broker credentials are strictly prohibited.

---

## Core Architecture & Features

- **Platform & UI:** Kotlin, Jetpack Compose, Material Design 3 (Royal Indigo `#4936B8` & Electric Blue `#287BFF`, adaptive bottom navigation bar / navigation rail, light and dark themes).
- **Application ID:** `com.aistudio.signalora.xkqmpz` (`namespace = "com.example"`, `minSdk = 24`, `targetSdk = 36`).
- **Timezone:** Asia/Kolkata (`IST`, `UTC+05:30`).
- **Authentication & Security:** Google Sign-In via Jetpack Credential Manager (`GetSignInWithGoogleOption`), Firebase Authentication, Firebase App Check (Play Integrity / reCAPTCHA / Debug in debug builds), and Firestore security rules (`firestore.rules`).
- **Automatic Signal Engine:**
  - Scans eligible NSE/BSE equity universes and index options (`CE`/`PE`).
  - Enforces **One Best Validated Opportunity** at a time, configurable risk limits, and automatic **`NO TRADE`** / pause protection when market data or validation gates fail.
  - Calculates Entry, Stop-Loss, and Targets and tracks all historical outcomes transparently (including losses).
- **AI Integration:** Powered by Firebase AI Logic (`Firebase.ai`) with App Check attestation (no client-side `GEMINI_API_KEY` required).
- **Legal Compliance Gate:** Actionable public signal distribution remains gated until Indian securities-law compliance and licensed market data provider requirements are verified in Super Admin settings.

---

## Project Structure

```text
.
├── .github/workflows/android-build.yml   # GitHub Actions CI/CD workflow
├── .gitignore                            # Excludes build outputs, keystores, .env, google-services.json
├── .env.example                          # Optional environment template (no secrets)
├── app/
│   ├── build.gradle.kts                  # App module Gradle config & signingConfigs
│   ├── proguard-rules.pro
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml       # Least-privilege permissions (INTERNET, ACCESS_NETWORK_STATE)
│       │   ├── java/com/example/         # Compose UI, ViewModel, Signal Engines, Firebase/Market data
│       │   └── res/                      # Drawables, adaptive launcher icons, strings, themes, Firebase config
│       └── test/                         # JUnit & Robolectric Compose unit tests
├── build.gradle.kts                      # Root Gradle build script
├── firestore.rules                       # Cloud Firestore zero-trust security rules
├── firestore.test.js                     # Firestore rules emulator tests
├── gradle/
│   ├── libs.versions.toml                # Centralized version catalog
│   └── wrapper/                          # Gradle Wrapper (9.3.1)
├── gradlew                               # Gradle Wrapper executable
└── settings.gradle.kts                   # Project settings (Signalora AI)
```

---

## GitHub Integration (`SIGNALORA-AI`)

This repository is pre-configured so secrets, keystores, `.env`, and `app/google-services.json` are excluded by `.gitignore` while all Android source files and the Gradle wrapper are included.

### Pushing to `SIGNALORA-AI`

1. In AI Studio, use **Settings -> Push to GitHub** (or export the project ZIP and push from your local machine):
   ```bash
   git init
   git branch -M main
   git remote add origin https://github.com/<your-username>/SIGNALORA-AI.git
   git add .
   git status   # Verify google-services.json, .env, debug.keystore, and *.jks are NOT staged
   git commit -m "Configure SIGNALORA AI Android app and GitHub Actions CI"
   git push -u origin main
   ```

---

## GitHub Actions CI/CD (`.github/workflows/android-build.yml`)

Workflow name: **`SIGNALORA AI Android Build`**

### Triggers
- `push` to `main`
- `pull_request` to `main`
- `workflow_dispatch` (manual trigger from the Actions tab)

### Pipeline Stages
1. **Environment Setup:** JDK 17 (Temurin), Gradle caching (`gradle/actions/setup-gradle@v4`), and Android SDK (`android-actions/setup-android@v4` with `platform-tools`, `platforms;android-36.1`, and `build-tools;36.0.0`).
2. **CI Preparation:** Decodes `GOOGLE_SERVICES_JSON_BASE64` into `app/google-services.json` if configured (falling back cleanly to Gradle passthrough mode if unset), and generates an ephemeral `debug.keystore` matching `debugConfig` since `debug.keystore` is excluded from Git.
3. **Build Debug APK:** Runs `./gradlew assembleDebug`.
4. **Upload Artifact:** Uploads `app/build/outputs/apk/debug/*.apk` as **`SIGNALORA-AI-Debug-APK`**.

---

## GitHub Actions Secrets (Optional for Debug CI)

Configure in **GitHub Repository -> Settings -> Secrets and variables -> Actions**:

| Secret Name | Purpose | Description |
| --- | --- | --- |
| `GOOGLE_SERVICES_JSON_BASE64` | Firebase config in CI | Base64-encoded contents of `app/google-services.json` |

### Encoding `google-services.json` to Base64

**Linux:**
```bash
base64 -w 0 app/google-services.json
```

**macOS:**
```bash
base64 -i app/google-services.json | tr -d '\n'
```

---

## Local Build & Testing

```bash
chmod +x gradlew
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

> **Note:** Ensure your local `app/google-services.json` and `debug.keystore` exist (never commit them to Git).
