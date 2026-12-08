# Handoff — where things stand (8 Dec 2026)

## Needs review — risk meter and scam coverage (v0.5.1-demo)

The scam-risk meter now shows the score of the message you just checked. The percentage, the fill bar, the colour and the word (HIGH / MEDIUM / LOW, or उच्च / मध्यम / कम in Hindi) all come from that one number. A later, safer message can show a lower number. A short line such as “OTP bata do” updates the meter instead of leaving the previous warning on screen.

Branch `cursor/risk-meter-coverage-8ab0`. Files: `RiskMeter.kt`, `MainActivity.kt`, `activity_main.xml`, `NotificationScanService.kt`, `ScamDetector.kt`, `NumberCheck.kt`, `UnknownSender.kt`, `app/build.gradle.kts`, `coverage_testset.csv`, tests. `ScamTrends.kt` was not edited.

Tests: `testDebugUnitTest` (62 tests), `lintDebug` and `assembleDebug` passed. On `scoring_testset.csv` with the shipped model: false alarms at MEDIUM or above **0%** (guard ≤ 0.7%), scams at HIGH **100%** (guard ≥ 98.8%). The coverage set (22 families, English / Hindi / Hinglish) catches every labelled scam at least at MEDIUM; investment and crypto are all HIGH. Benign look-alikes stay LOW.

This fits the vision: investment and crypto scams are caught first, in Hindi and Hinglish, before money is sent.

Still open: the new-scam tag and the weak news model in the radar (notes in the pull request). Do not fix those in this branch. The on-device model file was not retrained; phrase rules were enough and kept the guards.

The app on `main` is **v0.5-demo**, plus the MCP server in `mcp/`. That code landed at `07a9a1f`. A later docs-only commit recorded the team split.

## Done (on main)

- **OTP false-alarm fix.** A normal chat that only mentions an OTP stays LOW. A real request such as “OTP bata do” stays HIGH, in English, Hindi and Hinglish. On the hand-written 216-message test set (`app/src/test/resources/scoring_testset.csv`): normal messages shown as a warning went from 22% to under 1%; scams caught at HIGH went from 73% to 99%. That set was written by the team and tuned against, so these are a check, not real-world accuracy.
- **Scam radar, 13 fixes** (v0.4). Real news is tagged, merged and scored. Offline sample stories no longer fire real-looking alerts.
- **Colour badges, NEW tag, and tricks-and-tips cards** (v0.5 / SD-7). New scams keep the blue shade with a “NEW” tag. Level colours stay on the score.
- **MCP server** (`mcp/`): local stdio and Streamable HTTP, token from an environment variable, never committed. Cloud/HTTP mode does not commit or push.

## Stopped

The `sd13-bugfix` risk-meter and coverage work is **stopped and will not continue**. It is not a claim. Cursor agents fix all bugs, including the risk meter. There is no restriction on `ScamDetector.kt`, the scoring and meter UI, `scam_model.json`, or `ml/` training.

## Free tasks, in priority order

1. **P1 — Risk meter fix.** The meter display must match the computed score: consistent fill, colour and label, no stale or ratcheting values, and correct Hindi labels.
2. **P2 — New-scam regression** in `ScamTrends.kt`. In 0.2, a story whose kind was `OTHER` was marked new. In 0.4 that became regex-only (`newMethod`). In 0.5 a 48-hour window was added for unknown kinds (`isNewScam`).
3. **P3 — Risk-meter coverage** for about 30 scam types. Investment scams first, plus student/exam scams (paper leaks, fake admission seats, marks changes, fake scholarships), in English, Hindi and Hinglish, with benign look-alikes. Guards on `scoring_testset.csv`: false-alarm rate at MEDIUM or above **≤ 0.7%**, and recall at HIGH **≥ 98.8%**.
4. **P4 — Weak radar news model.** It rates almost any cyber story around 60%, so keyword rules do most of the filtering. The news model file is `trend_model.json`.

## Blocked — waiting on Esper

- **Firebase community reports (feature 16).** Waiting on Esper’s Firebase login. Needed for the exhibition.
- **Cloud MCP on Render.** Waiting on Esper giving the Render GitHub app access to the private repo. No Render service has been created yet.

## How changes land

Each agent works on its own branch and opens a pull request. Do not push to `main`. Never force-push. ScamShield Dev reviews against the vision. Esper approves the merge.

## Exhibition

Features **16** (live community reports) and **19** (scam radar) must actually work for the exhibition.
