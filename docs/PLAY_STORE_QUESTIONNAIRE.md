# Google Play Store Publishing Guide & Questionnaire — Mindy

This document contains pre-filled answers for every Google Play Console store listing, policy, and App Content questionnaire for **Mindy** (`com.evertrail.mindy`), verified against the current codebase.

> **Before submitting:** Replace all `[TODO: ...]` placeholders with your own developer contact info and hosted URLs. If you later add ads, analytics, billing, cloud sync, or `INTERNET` permission, re-check the **Data Safety**, **Ads**, and **Advertising ID** sections.

---

## 1. App Identity & Technical Summary

| Field | Value |
| :--- | :--- |
| **App Name** | Mindy |
| **Package Name (`applicationId`)** | `com.evertrail.mindy` |
| **App Type** | Game (or App — see Category below) |
| **Default Language** | English (United States) — `en-US` |
| **Minimum SDK (`minSdk`)** | API 26 (Android 8.0 Oreo) |
| **Compile SDK (`compileSdk`)** | API 36 (Android 16) |
| **Target SDK (`targetSdk`)** | API 36 (Android 16) |
| **Initial Version** | `versionCode = 1`, `versionName = "1.0.0"` |
| **Screen Orientation** | Portrait |
| **Permissions Declared** | `android.permission.VIBRATE`, `android.permission.POST_NOTIFICATIONS` |
| **Network / Internet Permission** | None (fully offline) |
| **Accounts / Login** | None (no sign-up or login) |
| **Data Storage** | Local only (Room database + DataStore Preferences) |
| **Ads / In-App Purchases / Analytics** | None |
| **Release Artifact** | Signed Android App Bundle (`.aab`) via `.github/workflows/android-release.yml` |

---

## 2. Main Store Listing

### App Name (max 30 characters)
```text
Mindy: Brain Training Games
```
*(27 characters — or simply `Mindy`)*

### Short Description (max 80 characters)
```text
51 offline brain games for speed, focus, memory, flexibility, and logic.
```
*(72 characters)*

### Full Description (max 4,000 characters)
```text
Mindy is an offline-first cognitive training studio featuring 51 focused mini-games across five core domains: Speed, Focus, Memory, Flexibility, and Logic.

No accounts, no ads, no tracking, and no internet connection required. Every session, score, latency calibration offset, and preference stays privately on your device.

FIVE COGNITIVE DOMAINS
• Speed (6 games) — Signal Sweep, Peripheral Pulse, Velocity Grid, Flash Tap, Rapid Compare, Blink Catch
• Focus (13 games) — Focus Grid, Dual Attention, Inhibit Gate, Color Interference, Tempo Bind, Glitch Sense, Target Drift, Noise Filter, Lead Line, Receipt Detective, Reality Drift, Sound Detective, Spot the Difference
• Memory (11 games) — Memory Matrix, Echo Grid, Number Echo, Pattern Recall, Market Run, Room Recall 3D, Echo Stack, Ghost Path, Perception Gap, Fragment Link, Scene Recall
• Flexibility (10 games) — Rule Switch, Shape Sort, Context Switch, Phase Shift, Cross Wire, Multi Match, Split Self, Mental Sprint, Rapid Lexicon, Rotate & Solve 3D
• Logic (11 games) — Sequence Builder, Bias Mirror, Prior Shift, Big Bet, Path Architect, Logic Chains, Errand Master, Symbol Shift, Logic Thread, Change Right, Pack It 3D

KEY FEATURES
• Adaptive difficulty powered by staircase progression that tunes each game to your performance
• Detailed local progress tracking, domain profiles, and session telemetry
• Device latency calibration for more accurate reaction-time measurements
• Optional local daily reminder notifications
• Crisp haptic feedback and responsive touch controls
• 100% offline — play anywhere with zero cloud sync or data collection

Note: Mindy is designed for entertainment and general cognitive practice. It is not a medical device and does not diagnose, treat, cure, or prevent any medical or cognitive condition.
```

### Category & Tags
- **App or Game:** Game *(or App → Education / Health & Fitness — `Game → Puzzle` or `Game → Educational` is recommended because it contains 51 mini-games and avoids extra medical/health scrutiny).*
- **Category:** Puzzle *(alternative: Educational)*
- **Suggested Tags (pick up to 5):** Brain training, Puzzle, Memory, Logic, Offline

### Store Listing Contact Details
- **Email address:** `[TODO: your-support-email@example.com]` *(Required — publicly visible on Play Store)*
- **Phone number:** `[TODO: optional]`
- **Website:** `[TODO: https://your-website.example.com]` *(Optional)*

### Graphic Assets Checklist
- **App icon:** 512 × 512 px PNG (32-bit, max 1 MB) — see existing asset at `mindy/branding/mindy_store_icon.png` (verify dimensions/size before upload)
- **Feature graphic:** 1024 × 500 px JPEG or 24-bit PNG (no alpha) — `[TODO: create]`
- **Phone screenshots:** 2–8 screenshots (16:9 or 9:16, min 320 px, max 3840 px) — `[TODO: capture Dashboard, Train Library, Gameplay, Progress, Settings]`
- **7-inch / 10-inch tablet screenshots:** Optional (recommended if supporting tablets)
- **Promo video:** Optional YouTube URL

---

## 3. App Content Declarations (All Play Console Questions)

### 3.1 Privacy Policy
- **Privacy Policy URL:** `[TODO: https://your-domain.example.com/mindy-privacy-policy]`
- **Required points to include on your hosted Privacy Policy page:**
  1. App name (`Mindy`, package `com.evertrail.mindy`) and developer contact email.
  2. Statement that Mindy does **not** collect, transmit, store, or share any personal data off the device.
  3. Explanation that all gameplay history, scores, calibration offsets, and preferences are stored locally on the device using Android Room and DataStore Preferences.
  4. Explanation that optional daily reminders use local Android notifications (`POST_NOTIFICATIONS`) and no remote push server.
  5. Note about Android standard device backup (`android:allowBackup="true"` in `AndroidManifest.xml`): Android Auto Backup may back up local app data to the user's own Google account if enabled in device settings.
  6. Statement that no third-party ads, analytics, crash reporting, or tracking SDKs are used.
  7. Explanation that users can delete all local data anytime via in-app settings or by clearing app storage / uninstalling the app.

---

### 3.2 App Access
- **Question:** *Are parts of your app restricted by login credentials, memberships, paywalls, or special access?*
- **Answer:** **All functionality is available without special access.**
- **Reviewer instructions:** Not required (no login, no account, no subscription).

---

### 3.3 Ads
- **Question:** *Does your app contain ads?*
- **Answer:** **No, my app does not contain ads.**

---

### 3.4 Content Rating (IARC Questionnaire)
- **Contact Email:** `[TODO: your-email@example.com]`
- **Category:** **Game** *(choose "All Other App Types" only if you list Mindy as an App instead of a Game)*

| Questionnaire Topic | Answer |
| :--- | :--- |
| **Violence** (depictions of violence, blood, gore, fighting, weapons) | **No** |
| **Fear** (scary elements, horror, distressing content) | **No** |
| **Sexuality** (nudity, suggestive themes, sexual content) | **No** |
| **Simulated Gambling** (betting, casino games, wagers — *note: "Big Bet" is a probability/logic mini-game without real/virtual casino wagering*) | **No** *(double-check "Big Bet" visuals before submission; if it uses card/dice wagering aesthetics without real money, confirm whether IARC asks specifically about simulated gambling)* |
| **Language** (profanity, crude humor, slurs) | **No** |
| **Controlled Substances** (alcohol, tobacco, drugs) | **No** |
| **Crude Humor** | **No** |
| **User Interaction / Online** (users communicate or share content with other users) | **No** |
| **Shares User Location** (physical location shared with others) | **No** |
| **Digital Purchases** (allows buying digital goods or in-game currency) | **No** |
| **Contains Miscellaneous Content** (web browser, unrestricted internet access, etc.) | **No** |

- **Expected Rating:** Everyone (ESRB) / PEGI 3 / USK 0 / IARC 3+.

---

### 3.5 Target Audience and Content
- **Question:** *What are the target age groups of your app?*
  - **Recommended:** **13–15, 16–17, and 18+** (or **18+** only if you want to completely avoid Families Policy obligations).
  - *Note:* Only select age groups under 13 (e.g., 5 and under, 6–8, 9–12) if you explicitly want to comply with Google Play's **Designed for Families** policy and COPPA requirements.
- **Question:** *Could your store listing unintentionally appeal to children?*
  - **Answer:** **No** (assuming clean, minimalist UI screenshots and adult/general-audience copy). If Google disagrees during review, you can either adjust the target audience or complete the Families self-certification.
- **Is your app designed specifically for children?** **No** (unless you choose to opt into Families).

---

### 3.6 Data Safety Questionnaire

Because Mindy has **no `INTERNET` permission**, no accounts, no analytics, no ads, and no cloud sync (verified in `AndroidManifest.xml` and `SettingsScreen.kt`):

| Question | Answer |
| :--- | :--- |
| **Does your app collect or share any of the required user data types?** | **No** |
| **Is all of the user data collected by your app encrypted in transit?** | *Not applicable (no data collected or transmitted off-device)* |
| **Do you provide a way for users to request that their data is deleted?** | *Not applicable (no user account or off-device data)* |

> **Important:** Google Play's Data Safety definition states that data stored strictly locally on the user's device and never sent off-device does **not** count as "collected." Mention Android Auto Backup (`allowBackup="true"`) in your Privacy Policy if you keep it enabled.

---

### 3.7 Government Apps
- **Question:** *Is your app developed by or on behalf of a government?*
- **Answer:** **No**

---

### 3.8 Financial Features
- **Question:** *Does your app provide any financial features (banking, loans, crypto, payments, trading, tax, insurance, etc.)?*
- **Answer:** **My app doesn't provide any financial features**

---

### 3.9 Health Apps Declaration
- **Question:** *Does your app contain any health features?*
- **Answer:** **My app doesn't have any health features**
  - *Important policy tip:* Do **not** make medical, clinical, diagnostic, ADHD, dementia, Alzheimer's, or cognitive-disorder treatment claims in your Play Store listing or app copy. Keep framing focused on **brain training, cognitive practice, puzzles, and entertainment**.

---

### 3.10 News Apps
- **Question:** *Is your app a news app?*
- **Answer:** **No**

---

### 3.11 COVID-19 Contact Tracing and Status Apps
- **Answer:** **My app is not a publicly available COVID-19 contact tracing or status app**

---

### 3.12 Advertising ID Declaration
- **Question:** *Does your app use advertising ID (`com.google.android.gms.permission.AD_ID`)?*
- **Answer:** **No**

---

### 3.13 Foreground Service & Sensitive Permissions Declarations
- **Foreground service permissions:** None declared → **No declaration needed.**
- **All files access / SMS / Call Log / Location / Camera / Microphone / Accessibility:** None declared → **No declaration needed.**
- **Exact alarm (`SCHEDULE_EXACT_ALARM` / `USE_EXACT_ALARM`):** Not declared in `AndroidManifest.xml` → **No declaration needed.**
- **Notifications (`POST_NOTIFICATIONS`):** Standard runtime permission on Android 13+; no separate Play Console form required. Requested only when the user enables daily reminders in Settings.

---

### 3.14 Account Creation / Data Deletion
- **Does your app allow users to create an account?** **No**
- **Data deletion URL required?** **No** (no accounts exist).

---

### 3.15 Export Compliance / Encryption (If Asked)
- Does the app use custom or proprietary encryption? **No** (standard OS/Android platform only; no network calls).

---

## 4. App Pricing, Countries & Release Setup

### Pricing & Distribution
- **Free or Paid:** Free *(cannot be changed from Free to Paid later — confirm before publishing)*
- **Countries / Regions:** Select desired countries (typically All countries/regions).
- **Contains in-app purchases:** No
- **Play App Signing:** **Enroll (required for new apps).** Google stores the app signing key; your GitHub Actions keystore acts as the **upload key**.

### Closed Testing Requirement (Personal Developer Accounts)
If publishing under a **personal** Play Console account created after November 13, 2023:
- You must run a **Closed Testing** track with at least **12 opted-in testers** continuously for **14 days** before applying for Production access.
- Organization accounts are exempt from this requirement.

### Initial Release Notes (`en-US`, max 500 characters)
```text
Initial release of Mindy!
• 51 offline cognitive training games across Speed, Focus, Memory, Flexibility, and Logic
• Adaptive difficulty progression and local performance telemetry
• Device latency calibration for reaction-time accuracy
• Optional daily reminder notifications
• 100% private and offline — no accounts, no ads, no tracking
```

---

## 5. GitHub Actions Release Signing Setup

The manual release workflow (`.github/workflows/android-release.yml`) requires these repository secrets under **GitHub → Settings → Secrets and variables → Actions**:

| Secret Name | Description |
| :--- | :--- |
| `ANDROID_KEYSTORE_BASE64` | Base64-encoded `.jks` / `.keystore` upload keystore |
| `ANDROID_KEYSTORE_PASSWORD` | Password for the keystore |
| `ANDROID_KEY_ALIAS` | Key alias inside the keystore |
| `ANDROID_KEY_PASSWORD` | Password for the key alias |

### Generate a new upload keystore (run locally, never commit `.jks` files)
```bash
keytool -genkeypair -v \
  -keystore mindy-upload.jks \
  -alias mindy-upload \
  -keyalg RSA \
  -keysize 2048 \
  -validity 10000
```

### Base64-encode it on macOS
```bash
base64 -i mindy-upload.jks | pbcopy
```
Paste the clipboard contents into `ANDROID_KEYSTORE_BASE64` and keep a secure offline backup of `mindy-upload.jks` and its passwords.

### Running the workflows
- **Debug CI (`.github/workflows/android-debug.yml`):** Runs automatically on every Pull Request targeting `main`. Builds with Android API 36, runs unit tests, and uploads `mindy-debug-apk`.
- **Release Build (`.github/workflows/android-release.yml`):** Run manually from **GitHub → Actions → Android Release Build → Run workflow**. Optionally provide `version_code`, `version_name`, `build_apk`, and `create_github_release`.
