# Handoff — where things stand (8 Dec 2026)

`main` is at **`07a9a1f`**: app **v0.5-demo**, plus the MCP server in `mcp/`.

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

- **New-scam detection regression.** In 0.2, a story whose kind was `OTHER` was marked new. In 0.4 that became regex-only (`newMethod` in `ScamTrends.kt`). In 0.5 a 48-hour window was added for unknown kinds (`isNewScam`, around line 136). Someone can claim this fix.
- **Radar news model is weak.** It rates almost any cyber story around 60%, so keyword rules do most of the filtering. Free to claim. Do not retrain `ml/` or replace `scam_model.json` while `sd13-bugfix` is open; the news model is `trend_model.json`. If a news-model change would also touch message-model training, wait.

## Blocked — waiting on Esper

- **Firebase community reports (feature 16).** Waiting on Esper’s Firebase login. Needed for the exhibition.
- **Cloud MCP on Render.** Waiting on Esper giving the Render GitHub app access to the private repo. No Render service has been created yet.

## Exhibition

Features **16** (live community reports) and **19** (scam radar) must actually work for the exhibition.
