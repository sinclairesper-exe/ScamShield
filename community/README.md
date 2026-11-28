# ScamShield community scam list

When one person spots a scam number or company, every ScamShield user gets warned.

```
 Phone A taps "Report to everyone"  ─┐
 Phone B taps "Report to everyone"  ─┼─►  LIVE reports (Firebase)  ──►  every phone sees
 Phone C taps "Report to everyone"  ─┘    "reported by 3 users"         this when checking
                                              │
                         you check them with review.py
                                              ▼
                             REVIEWED list (verified_scams.json on GitHub)
                             └─► downloaded by every phone ("🚫 On the reviewed scam list")
```

## Safety rules (built in)
* **One vote per phone.** Each install gets an anonymous Firebase ID, and the security rules only let a phone write its own vote.
* **No warning until 3 different users report it**, and only if scam reports are more than twice the "Not a scam" votes.
* **Careful wording:** it says "reported by N users", never "this is a scam". Only the reviewed list says "scam".
* **"Not a scam" button**, so genuine businesses can be defended.
* **Privacy:** numbers and names are public only as one-way codes (SHA-256), e.g. `n_ed85576a…`. A phone can ask "was THIS number reported?", but nobody can download a list of numbers. The plain values sit in a private `values` node that only you (the project owner) can read in the Firebase console.
* Reporting always needs a tap and a confirmation. ScamShield never reports anything automatically.
* For money lost, people should still call **1930** and report on **cybercrime.gov.in / Sanchar Saathi (Chakshu)**. Those are the official lists that get numbers blocked.

## Part 1: Live reports with Firebase (free, about 10 minutes)
1. Go to https://console.firebase.google.com and sign in with your Google account. Click **Create a project** and name it `scamshield-demo`. You can turn Google Analytics off.
2. In the left menu, open **Build → Authentication → Get started → Sign-in method**. Turn on **Anonymous** and save.
3. Open **Build → Realtime Database → Create database**. Pick the location **Singapore (asia-southeast1)** and choose **Start in locked mode**.
4. In the database, open the **Rules** tab. Replace everything with the contents of `firebase_rules.json` and click **Publish**.
5. Copy the database URL shown at the top, for example `https://scamshield-demo-default-rtdb.asia-southeast1.firebasedatabase.app`.
6. Open **Project settings** (the gear icon) **→ General** and copy the **Web API key** (`AIza…`). If there is no key yet, click **Add app → Web (</>)** once and the key appears.
7. In Android Studio, open `CommunityList.kt`, paste both values into `FIREBASE_DB_URL` and `FIREBASE_API_KEY`, and press Run.

The Web API key is meant to be inside apps. It only identifies the project. The real protection is the rules from step 4.

## Part 2: Reviewed list on GitHub (free)
1. Create a **public** repository named `scamshield-list` on github.com and upload `verified_scams.json`.
2. Open the file, click **Raw**, and copy the link. It looks like `https://raw.githubusercontent.com/<you>/scamshield-list/main/verified_scams.json`.
3. Paste the link into `VERIFIED_LIST_URL` in `CommunityList.kt` and run the app again.
   Phones download the list when the app opens (at most every 6 hours) or when you tap **Update reviewed scam list**.

The app also ships with a copy of `verified_scams.json` (in `app/src/main/assets`), so it works offline. The 4 entries in it are **DEMO** values for testing:
`+91 90000 00001`, `+855 12 345 678`, `INA999999901`, `Zentrix Wealth Advisors`.

## Reviewing reports (maintainer)
```
python review.py review export.json     # Firebase console → Realtime Database → ⋮ → Export JSON
python review.py add number "+91 98xxxxxxxx" "Fake courier / digital arrest caller" "Seen in Mumbai police alert"
python review.py add company "XYZ Capital" "Fake trading app company" "SEBI warning, Nov 2026"
python review.py id sebi INA999999901   # shows the code for anything
```
Then upload the new `verified_scams.json` to GitHub. Before approving anything, check it on the cybercrime.gov.in suspect search, on SEBI/RERA, or in the news.
