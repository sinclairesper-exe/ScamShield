# ScamShield – Scam Message & Number Checker (Demo Prototype)

A demo Android app that warns you about scams **in messages and from unknown numbers**: it reads incoming
notifications (WhatsApp, SMS, Telegram, Instagram, Gmail…), scores them with an offline AI model plus
red-flag rules, checks SEBI / RERA registrations live, checks incoming caller numbers, and can alert a family member.

Works on **Android 8.0 (API 26) up to Android 16 (API 36)**.

> **No live call listening.** An earlier version tried to listen to phone calls through the microphone
> (speech-to-text). Android does not let normal apps hear call audio, so that feature was **removed**
> (together with its accessibility service and the microphone / phone-state permissions).
> The app still checks the **number** of incoming calls (it never records or blocks calls).

## How it works

```
Notification arrives (WhatsApp / SMS / Telegram …) ──► NotificationScanService
                                                           │
                                  last 5 messages of the chat + sender checks (contacts, number type, community list)
                                                           ▼
                                                      ScamDetector
                        ├─ ScamModel (AI) → % chance of scam (runs on the phone, offline)
                        └─ red-flag rules → explain WHY, and correct the AI where it is known to be wrong
                                            LOW <40% / MEDIUM 40–69% / HIGH ≥70%
                                            MEDIUM → quiet warning, HIGH → alert notification + vibration

Incoming call ──► ScamCallScreeningService (only if you pick ScamShield as "Caller ID & spam app")
                     └─ NumberCheck: number type, your reported list, community list. Calls are never blocked.
```

## How a message gets its score (v0.3: OTP false alarms fixed)

1. The AI model gives a first percentage from the wording.
2. **A real request to hand over an OTP / PIN / CVV / SMS code is always HIGH**
   ("OTP bata do", "OTP batao", "ओटीपी बताइए", "share the code you received"). `OtpRequest` in `ScamDetector.kt`
   works clause by clause and ignores warnings and normal chat: "don't share your OTP", "OTP kisi ko mat batana",
   "if someone asks for your OTP, hang up", "OTP aaya kya?", "got the OTP, logging in", bank OTP SMS.
3. **Strong red flags** (digital arrest, guaranteed returns, fee to withdraw, "pay the fine", install AnyDesk…) raise
   the score when they appear together.
4. **Everyday words** (OTP, pin, password, urgent, parcel, KYC, police, UPI…) are only *weak* flags. On their own
   they can never make a text HIGH; an OTP that is only mentioned stays LOW.
5. **Scam radar** (`TrendAlerts.boost`, `TrendRepo.recordMatch`) only touches a message that already has a strong
   red flag. The radar counts a genuine HIGH once per chat per scam type per day, using the score from *before*
   the radar boost, and one phone counts as at most 3 "users". So an OTP false alarm cannot raise the radar, and the
   radar cannot raise later messages (no feedback loop). A chat can alert again after 12 hours, and a harmless
   message does not inherit the score of an earlier risky one.

Tests: `./gradlew testDebugUnitTest` (JVM, no phone needed). `app/src/test/resources/scoring_testset.csv` is a
216-message scored test set (English / Hindi / Hinglish, normal vs scam incl. investment scams);
`ScamDetectorTest` and `TrendFeedbackTest` must keep passing. The metrics are written to
`app/build/reports/scoring_metrics.txt`.

## The AI model

* **Type:** character-chunk TF-IDF + Logistic Regression text classifier (classic NLP, small and fast).
  Each word is cut into 2–4 letter chunks, so the same model reads **English, Hindi (देवनागरी) and Hinglish**
  and copes with spelling variants (batao / bataao / बताइए) and typing mistakes.
* **Trained in Python** with `ml/train_model.py` on the train split of `ml/data/raw/*.txt`
  (English, Hindi, Hinglish sentences combined into short fake conversations). See `ml/README.md`
  for the full ML pipeline, the frozen test set, metrics, and the transformer comparison notebook.
* **Exported** to `app/src/main/assets/scam_model.json` (about 325 KB). `ScamModel.kt` repeats the
  same maths on the phone, so no internet or server is needed.
* **Test result** on the frozen test set (`ml/results/baseline_report.md`, re-measure with
  `python evaluate.py`): about F1 0.96, false alarms about 1%; scams reach HIGH after ~1.8 sentences.
* **To make it smarter:** add lines to the `.txt` files in `ml/data/raw/`, then run
  `python build_dataset.py`, `python train_model.py`, `python evaluate.py` (needs scikit-learn, pandas, numpy),
  then rebuild the app.
* **Limitation:** the training data is small and hand-written, so treat the accuracy as a demo
  number, not a real-world one. Real call transcripts would make it far more reliable.

## Scam radar (v0.4: checked against real news)

1. **Collect** – every ~2 h (and on "Check the news now") six Google News RSS searches: your city, your state, India, official advisories (I4C / RBI) and one in Hindi. If Google answers "slow down" (HTTP 503) the app waits and retries; if there is no internet it keeps the saved stories.
2. **Tag** – each headline gets a scam kind, city/state (the place named first), money lost (the biggest loss figure; recovered money and ₹50 crore+ statistics are ignored), number of victims, elderly, police impersonation, TV channel, advisory.
3. **Merge** – the same case from many outlets (also Hindi vs English, by the same rupee amount) becomes one incident.
4. **Score 0–99** – the AI news model only sets a base of 10–60; evidence adds points (victims, big average loss, elderly, many cities, phones nearby, TV-worthy). Low < 40 ≤ Medium < 70 ≤ High < 85 ≤ Critical.
5. **Alert** – calm heads-up notifications only from REAL news (max 2 calm ones per 6 hours; Critical is instant). Offline sample stories only fill an empty screen, are labelled "offline sample", and never send alerts or boost message scores (unless you press the Demo button / switch on Demo mode).

Unit tests with saved real RSS files: `app/src/test/resources/rss/`, `RadarFixtureTest`.

## Files

| File | What it does |
|---|---|
| `ScamDetector.kt` | The "brain": red-flag rules with weights + the AI score for a message or typed text. |
| `NotificationScanService.kt` | Reads notifications and checks them (messages). |
| `ScamCallScreeningService.kt`, `NumberCheck.kt` | Caller-number checks (no audio, never blocks calls). |
| `MainActivity.kt` | Main screen: check typed text, message demo, SEBI/RERA box, family alert, reporting. |
| `EdgeToEdge.kt` | Keeps screens clear of the status / navigation bars on Android 15+. |
| `AndroidManifest.xml` | Permissions (notifications, SMS for family alert, contacts, location, internet) and services. |

## Android versions

| | |
|---|---|
| `minSdk` | 26 (Android 8.0) |
| `compileSdk` / `targetSdk` | 36 (Android 16) |
| Build tools | Android Gradle Plugin 8.13, Gradle 8.13, Kotlin 2.1 |

* Android 13+ asks permission to show notifications; older versions don't.
* Android 15+ draws apps edge-to-edge; `EdgeToEdge.kt` adds the padding.
* Android 15+ **hides notifications that contain a one-time password (OTP) code** from apps with notification
  access. Real OTP messages therefore may not be seen by message scanning (scam messages that *ask* for an OTP are still seen).
* Android 16 gives background jobs a runtime quota, so the Scam radar news refresh can run less often on phones
  where ScamShield is rarely opened.

## Run it on your phone

1. Install **Android Studio** (free): https://developer.android.com/studio
2. Unzip this folder, then in Android Studio choose **File → Open** and select the `ScamShield` folder.
   Wait for the "Gradle sync" to finish (first time downloads some files and can take 5–10 min).
   If it offers to upgrade AGP/Gradle, you can accept.
3. On your phone: **Settings → About phone → tap "Build number" 7 times** to turn on Developer options,
   then **Developer options → USB debugging = ON**.
   Or build from a terminal: `./gradlew assembleDebug` (needs JDK 17 and the Android SDK, platform 36).
4. Connect the phone by USB, pick it in the device dropdown at the top, and press the green **▶ Run**.
5. Allow notifications when asked (Android 13+).

## Turn it into an APK file (to install or share)

* **Build → Build App Bundle(s) / APK(s) → Build APK(s)**
* Click **"locate"** in the popup. The file is `app/build/outputs/apk/debug/app-debug.apk`
* Send that file to any Android phone and open it (allow "Install unknown apps").

## Demo script (for your presentation)

1. **Offline demo (always works):** tap one of the three **message demo buttons** (investment plot, VIP stock group,
   normal friend message). The risk meter turns red for the scams and stays green for the friend's message.
2. **Type or paste any text** into the box and tap **Check this text**.
3. **Real demo:** turn on message scanning, then ask a friend to WhatsApp you a scam-style message.

## Honest limitations (good to mention to examiners)

* **Android does not let normal apps hear phone calls** (call audio is blocked for privacy), so ScamShield does **not**
  analyse what is said on a call. It only checks the caller's **number**. Real products (like the scam detection built
  into some phones' dialer apps) run inside the **phone's own system dialer**, where this access is allowed.
* Message scanning only sees what the notification shows (long messages may be cut, muted chats and chats you are
  already viewing don't create notifications, OTP notifications are hidden on Android 15+).
* The model was trained on small hand-written English, Hindi and Hinglish data. Next steps: more real data,
  or a small transformer model (e.g. DistilBERT / MobileBERT converted to TensorFlow Lite).

## Message scanning (WhatsApp, SMS, Telegram, Instagram, Gmail…)

`NotificationScanService.kt` reads the text of incoming notifications and checks it with the same
AI model. It looks at each new message plus the last 5 messages from the same chat. MEDIUM risk shows
a quiet warning; HIGH risk shows a red alert with vibration and a beep. Nothing is stored or uploaded.

**Turn it on:** tap **Turn on message scanning** → find **ScamShield (Demo)** → switch it on → Allow.

* If the switch is greyed out / says **"Restricted setting"** (happens when you install the APK file
  directly on Android 13+): go to **Settings → Apps → ScamShield (Demo) → ⋮ (top right) →
  Allow restricted settings**, then try again.
* **Demo:** ask a friend to WhatsApp you an investment-scam style message, e.g.
  *"Earn 3% daily profit with our crypto plan, returns guaranteed, join our Telegram VIP group"*.
* Limitation: it only sees what the notification shows (long messages may be cut, muted chats and
  chats you are already viewing don't create notifications).

## Investment-scam detection

The model was retrained with investment / Ponzi / fake-plot examples (guaranteed returns, withdrawal
fees, referral income, Telegram tip groups, no-RERA plots) and genuine finance examples (mutual fund
SIPs, bank FDs, RERA-registered site visits). New red-flag rules explain the warning.

## Hindi & Hinglish

* **Messages:** nothing to set. The AI reads English, Hindi and Hinglish text automatically
  (WhatsApp "Bhai 50k lagao, 30 din mein double" is caught just like English).
* **Alerts** are shown in English and Hindi.
* **Red flags** include Hindi and Hinglish phrases (ओटीपी, डिजिटल अरेस्ट, गिरफ्तार, "otp batao", "paisa double"…).
* A LOW result that mentions a red-flag word (e.g. a delivery OTP) is shown as "✅ Looks normal", because the
  AI judges the whole message, not single words.

## Features Google's scam detection doesn't have

### 👪 Family alert (`FamilyAlert.kt`)
* Save a family member's name and number in the **Family alert** section.
* With **Send SMS automatically** on (needs the SMS permission), a HIGH-risk message sends them:
  *"ScamShield alert: my phone detected a likely SCAM WhatsApp message (AI 92%). Signs: … Please call me now."* (English + Hindi).
* The SMS has only the score and warning signs, **never the conversation**. At most one SMS per chat every 15 minutes.
* With automatic SMS off, every HIGH alert gets a **Tell family** button that opens the SMS app with the message ready.
* **Send test SMS** to check it works. (Normal SMS charges apply.)
* Why: scammers keep victims isolated for hours or days; a family member calling breaks that.

### 🔎 SEBI / RERA check – LIVE official registers (`Verifier.kt`, `OfficialLookup.kt`)  *(v8)*
* Finds registration numbers and company names in calls and messages:
  SEBI `INA…` (investment adviser), `INH…` (research analyst), `INZ…` (stock broker), `INP…` (portfolio manager);
  MahaRERA `P` + 11 digits (project) / `A` + 11 digits (agent); other states' "RERA no. …"; company names like "… Capital / Securities / Realty".
* Looks them up **live** in the official registers (needs internet; the demo list is gone):
  * **SEBI Recognised Intermediaries** (sebi.gov.in) – investment advisers, research analysts, stock brokers,
    portfolio managers, mutual funds. Shows the registered name, number, validity and **registered phone**.
    If the caller's number is known and differs from the phone SEBI has on record → "possible impersonation".
  * **MahaRERA** (maharera.maharashtra.gov.in) – registered projects (name, promoter, district) and **revoked** projects
    ("⛔ REVOKED – MahaRERA advises not to book").
* Runs automatically when a number / company is heard in a call or seen in a message (notification "Official check"),
  and in the manual **Check** box. Example buttons: real broker `INZ000031633`, real project `P52100011522`,
  fake adviser `INA999999901`, revoked project `P51800007086`.
* Offline advice still works without internet: "SEBI mentioned but no SEBI number given", "Property deal but no RERA number".
* Wording is neutral: "not found" can also be a typo, so it always says what to confirm on the website.

### 📵 Scam-number check (`NumberCheck.kt`, `ScamCallScreeningService.kt`)  *(v8)*
* Classifies the caller / sender: **1600** (government), **1601** (RBI / SEBI / IRDAI / PFRDA-regulated banks and
  financial firms), **140** (telemarketing only), toll-free, ordinary mobile, **international**, business SMS sender ID.
* Compares the number with what is said: "claims to be a bank / police / government but uses an ordinary mobile number"
  or "…calls from abroad" → raises the scam score and adds the reason.
* **Mark as scam**: your own list of reported numbers – a call or message from one is always HIGH risk.
* **Caller check**: choose ScamShield as *Caller ID & spam app* (Android asks you). Then incoming numbers are checked
  the moment the phone rings (never blocked).
* **Search cybercrime.gov.in**: copies the number and opens the government's suspect search (it needs a captcha, so the
  tool can't search it automatically). **Report number** opens the suspect-reporting page.

### 🌐 Community scam list (`CommunityList.kt`, folder `community/`)  *(v9)*
* **Report to everyone** / **Not a scam** buttons for phone numbers, companies, SEBI and RERA numbers.
* **Live reports (Firebase):** every phone checks callers, message senders, companies and SEBI/RERA numbers against
  them. A warning appears only after **3 different users** report it ("reported by N users"). One vote per phone.
* **Reviewed list (GitHub):** the maintainer confirms reports with `community/review.py` and publishes
  `verified_scams.json`. Every phone downloads it, so reviewed scams are flagged at once (score ≥ 95).
* **Privacy:** numbers and names are shared only as one-way SHA-256 codes. Setup steps are in `community/README.md`.

### 🚨 One-tap report (`Report.kt`)
* **Call 1930** (cyber crime helpline) and **cybercrime.gov.in**: if money was lost.
* **Sanchar Saathi (Chakshu)**: to report the fraud call / SMS / WhatsApp itself.
* **Copy report details**: date and time, medium, sender, AI score, warning signs and what was said, ready to paste into the form.
* Alert notifications have **Call 1930**, **Report** and **Tell family** buttons.

**Demo idea:** save your own second number as the family contact, turn on automatic SMS, tap a
message demo button (or get a friend to WhatsApp you a scam-style message), and show the SMS arriving.


## Scam radar v0.5: colour badges and "Tricks & tips"

- **Level badge** (radar list, safety card, home summary line, alert accent colour): Low = green, Medium = amber, High = orange, Critical = red. The level word is always written on the badge, and the badge text is dark or white so that it passes a 4.5 : 1 contrast check (`TrendLevel` in `ScamTrends.kt`, tested in `TrendTipsTest`).
- **NEW** (blue, the app's usual blue `0xFF1565C0`): shown on a trend when the news calls the trick a new method, or when it fits none of the six known types and at least one report is from the last 2 days (`isNewScam`). An older unknown story on its own is not labelled new.
- **Tricks & tips** box at the bottom of the safety card (`Tips.kt`): "How the trick works" (the scammer's script) and "How to stay safe". The six reviewed scams have written tips in English, Hindi and Hinglish. A new scam gets tips made from its news story (a few themes, else generic) and is labelled "made from the news story".
- **Tip of the day** on the home screen, rotating daily.
