# ScamShield – Scam Call Detector (Demo Prototype)

A demo Android app that runs in the background, notices when a call starts, turns
the speech it hears into text, and warns you if the call sounds like a digital scam
(digital arrest, fake police/customs, OTP requests, "safe account" transfers, AnyDesk, and so on).

## How it works

```
Call starts ──► CallGuardService (background, foreground notification)
                   │
                   ├─ TelephonyCallback  → knows RINGING / IN CALL / ENDED
                   ├─ SpeechRecognizer   → speech → text (en-IN)
                   └─ ScamDetector
                        ├─ ScamModel (AI) → % chance of scam (runs on the phone, offline)
                        └─ red-flag rules → explains WHY (which scam tricks were heard)
                                            LOW <40% / MEDIUM 40–69% / HIGH ≥70%
                                            HIGH → alert notification + vibration
```

## The AI model

* **Type:** character-chunk TF-IDF + Logistic Regression text classifier (classic NLP, small and fast).
  Each word is cut into 2–4 letter chunks, so the same model reads **English, Hindi (देवनागरी) and Hinglish**
  and copes with spelling variants (batao / bataao / बताइए) and speech-to-text mistakes.
* **Trained in Python** with `ml/train_model.py` on the train split of `ml/data/raw/*.txt`
  (English, Hindi, Hinglish sentences combined into fake call transcripts). See `ml/README.md`
  for the full ML pipeline, the frozen test set, metrics, and the transformer comparison notebook.
* **Exported** to `app/src/main/assets/scam_model.json` (about 325 KB). `ScamModel.kt` repeats the
  same maths on the phone, so no internet or server is needed.
* **Test result** on the frozen test set (`ml/results/baseline_report.md`): F1 0.956, AUC 0.990,
  false alarms 2.2%; F1 English 0.98, Hindi 0.96, Hinglish 0.92; scams reach HIGH after ~1.6 sentences
  (re-measured with `python evaluate.py` on the current model).
* **To make it smarter:** add lines to the `.txt` files in `ml/data/raw/`, then run
  `python build_dataset.py`, `python train_model.py`, `python evaluate.py` (needs scikit-learn, pandas, numpy),
  then rebuild the app.
* **Limitation:** the training data is small and hand-written, so treat the accuracy as a demo
  number, not a real-world one. Real call transcripts would make it far more reliable.

## Files

| File | What it does |
|---|---|
| `ScamDetector.kt` | The "brain": 10 red-flag rules with weights. Add rules or swap in an ML model here. |
| `CallGuardService.kt` | Background service: watches calls, runs speech-to-text in a loop, raises alerts. |
| `MainActivity.kt` | Screen with buttons, risk meter, red flags and live transcript. |
| `AndroidManifest.xml` | Permissions (mic, phone state, notifications) and the service. |

## Run it on your phone

1. Install **Android Studio** (free): https://developer.android.com/studio
2. Unzip this folder, then in Android Studio choose **File → Open** and select the `ScamShield` folder.
   Wait for the "Gradle sync" to finish (first time downloads some files and can take 5–10 min).
   If it offers to upgrade AGP/Gradle, you can accept.
3. On your phone: **Settings → About phone → tap "Build number" 7 times** to turn on Developer options,
   then **Developer options → USB debugging = ON**.
4. Connect the phone by USB, pick it in the device dropdown at the top, and press the green **▶ Run**.
5. Allow microphone, phone and notification permissions when asked.

## Turn it into an APK file (to install or share)

* **Build → Build App Bundle(s) / APK(s) → Build APK(s)**
* Click **"locate"** in the popup. The file is `app/build/outputs/apk/debug/app-debug.apk`
* Send that file to any Android phone and open it (allow "Install unknown apps").

## Demo script (for your presentation)

1. **Offline demo (always works):** pick a scenario from the **Demo call scenarios** dropdown and tap
   **▶ Play selected scenario**. There are 8 scam types (digital arrest, guaranteed returns, withdrawal fee,
   recruiting friends, urgency, private group / unofficial app, fake proof, too-cheap plot) and 3 normal
   calls. The risk meter climbs to red for scams and stays green for normal calls.
2. **Live demo:** tap **Listen now (live demo)**, then play a scam-call recording from a
   laptop or a friend's phone near the mic. Watch the transcript and risk update live, and the
   alert notification pop up.
3. **Background demo:** tap **Start protection**, press Home, then take a real call **on speaker**.
   The app starts listening when the call connects.

## Honest limitations (good to mention to examiners)

* **Android does not let normal apps record call audio** (blocked since Android 9/10 for privacy).
  This demo listens through the **microphone**, so the call must be on **speaker**. On some phones
  the mic is also muted for other apps during a call. If that happens, use demo 1 or 2.
* Real products (like the scam detection built into some phones' dialer apps) run inside the
  **phone's own system dialer**, where this access is allowed.
* Speech-to-text uses Google's recogniser and usually needs internet. Pick **English** or **हिन्दी – Hindi / Hinglish**
  in the "Call language" dropdown. For offline Hindi, download the Hindi voice pack in
  Settings → Google → Voice / Speech (menu names vary by phone).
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
* **Calls:** choose **हिन्दी – Hindi / Hinglish** in the *Call language* dropdown so speech-to-text expects Hindi.
* **Demo scenarios:** 4 new ones: Hindi digital arrest, Hindi money-double scheme, Hinglish WhatsApp
  trading group, Hinglish cheap plot. Plus normal Hindi and Hinglish calls for comparison.
* **Alerts** are shown in English and Hindi.
* **Red flags** include Hindi and Hinglish phrases (ओटीपी, डिजिटल अरेस्ट, गिरफ्तार, "otp batao", "paisa double"…).
* A LOW result that mentions a red-flag word (e.g. a delivery OTP) is shown as "✅ Looks normal", because the
  AI judges the whole conversation, not single words.

## Features Google's scam detection doesn't have

### 👪 Family alert (`FamilyAlert.kt`)
* Save a family member's name and number in the **Family alert** section.
* With **Send SMS automatically** on (needs the SMS permission), a HIGH-risk call or message sends them:
  *"ScamShield alert: my phone detected a likely SCAM phone call (AI 92%). Signs: … Please call me now."* (English + Hindi).
* The SMS has only the score and warning signs, **never the conversation**. At most one SMS per call/chat every 15 minutes.
* With automatic SMS off, every HIGH alert gets a **Tell family** button that opens the SMS app with the message ready.
* **Send test SMS** to check it works. (Normal SMS charges apply.)
* Why: digital-arrest scammers keep victims isolated on a call for hours or days; a family member calling breaks that.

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
  the moment the phone rings (never blocked) and used during the live call check.
* **Search cybercrime.gov.in**: copies the number and opens the government's suspect search (it needs a captcha, so the
  tool can't search it automatically). **Report number** opens the suspect-reporting page.
* Demo scenarios show a pretend caller number marked "(demo)".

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

**Demo idea:** save your own second number as the family contact, turn on automatic SMS, play the
"Digital arrest" scenario with *Listen now* (or get a friend to WhatsApp you a scam-style message), and show the SMS arriving.
