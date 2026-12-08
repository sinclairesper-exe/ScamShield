# Handoff — where things stand (8 Dec 2026)

`main` is at **`07a9a1f`**: app **v0.5-demo**, plus the MCP server in `mcp/`.

## Needs review

**New-scam cards on the scam radar** — coded by Cursor agent, branch `cursor/new-scam-radar-cards-238d`. Not on `main`.

- **What changed.** A scam that matches none of the six known types shows as a new-scam card again when at least one report is from the last 2 days. The card title is “A new online trick” (and the Hindi and Hinglish lines from version 0.2), with the blue NEW tag. A known type, such as fake KYC, is not marked new. An unknown story older than 2 days, on its own, stays the plain “Online fraud in the news” card.
- **Why.** In 0.2 every unknown story was marked a new method. In 0.4 that flag became “only if the article says it is new”, which is right for the score. In 0.5 a 2-day window was added, but it looked at the oldest unknown story. One older ordinary report hid a fresh new scam, so the card stopped showing. The fix counts each report on its own. It does not turn the score flag back on, so ordinary news does not get extra points or a TV “new trick” signal.
- **Files.** `ScamTrends.kt`, `ScamRadarActivity.kt`, `TrendTipsTest.kt`, `RadarFixtureTest.kt`.
- **Tests.** `./gradlew testDebugUnitTest`, `lintDebug` and `assembleDebug` all passed. No APK was released.
- **Vision.** People in India should see a new kind of scam (for example a fake pension-card app) before they pay, in English, Hindi and Hinglish. Known scams keep the cards they already have.
- **Still open.** ScamShield Dev review, including an emulator check of the radar. The news model is still weak; that was left alone.

## Done (on main)

- **OTP false-alarm fix.** A normal chat that only mentions an OTP stays LOW. A real request such as “OTP bata do” stays HIGH, in English, Hindi and Hinglish. On the hand-written 216-message test set (`app/src/test/resources/scoring_testset.csv`): normal messages shown as a warning went from 22% to under 1%; scams caught at HIGH went from 73% to 99%. That set was written by the team and tuned against, so these are a check, not real-world accuracy.
- **Scam radar, 13 fixes** (v0.4). Real news is tagged, merged and scored. Offline sample stories no longer fire real-looking alerts.
- **Colour badges, NEW tag, and tricks-and-tips cards** (v0.5 / SD-7). New scams keep the blue shade with a “NEW” tag. Level colours stay on the score.
- **MCP server** (`mcp/`): local stdio and Streamable HTTP, token from an environment variable, never committed. Cloud/HTTP mode does not commit or push.

## In progress — claimed by ScamShield Dev

**Scam risk meter fix and all-scam coverage retrain**, on branch **`sd13-bugfix`**. Not on `main` yet.

Until that lands, do **not** edit:

- `ScamDetector.kt`
- the scoring and meter UI
- `app/src/main/assets/scam_model.json`
- `ml/` training

## Free to claim

- **Radar news model is weak.** It rates almost any cyber story around 60%, so keyword rules do most of the filtering. Free to claim. Do not retrain `ml/` or replace `scam_model.json` while `sd13-bugfix` is open; the news model is `trend_model.json`. If a news-model change would also touch message-model training, wait.

## Blocked — waiting on Esper

- **Firebase community reports (feature 16).** Waiting on Esper’s Firebase login. Needed for the exhibition.
- **Cloud MCP on Render.** Waiting on Esper giving the Render GitHub app access to the private repo. No Render service has been created yet.

## Exhibition

Features **16** (live community reports) and **19** (scam radar) must actually work for the exhibition.
