# Handoff — where things stand (8 Dec 2026)

## Needs review — ordinary talk is no longer a phrase list

A model score that is already MEDIUM or HIGH is no longer cut down to 30 just because a phrase was missed. A score falls to LOW only with clear harmless context: a past report, a fraud warning, or a known business. An ask is recognised from the grammar (pay, send, deposit, join, invest, transfer, भेजिए, जमा करें, bhejo, UPI karo), not from one saved sentence. Mistake-refunds and “new number + emergency” use that wider grammar. New investment, task-job, loan-fee, sextortion and crypto lines stay HIGH. Benign look-alikes stay below MEDIUM.

Branch `cursor/ordinary-talk-cap-8ab0`. Pull request: https://github.com/sinclairesper-exe/ScamShield/pull/5. Files: `ScamDetector.kt` and `ScamDetectorTest.kt`. Radar files and `scam_model.json` were not changed. No APK was built.

`testDebugUnitTest` and `lintDebug` passed. On `scoring_testset.csv`: false alarms at MEDIUM or above **0%**, scams at HIGH **100%**.

## Needs review — risk meter and scam coverage (v0.5.1-demo)

The scam-risk meter now shows the score of the message you just checked. The percentage, the fill bar, the colour and the word (HIGH / MEDIUM / LOW, or उच्च / मध्यम / कम in Hindi) all come from that one number. A short line such as “OTP bata do” updates the meter. The last five lines of a chat can still raise the score, and only when this line itself has a strong red flag. A hospital bill, a landlord deposit you already sent, a bank reward-points notice, a scholarship fee the university already cut, and a warning about a gift-card email stay LOW. Fresh IPO, penny-stock, UPI-PIN, sextortion, bitcoin-pool, loan-insurance, wedding-APK and lucky-draw lines reach HIGH.

Branch `cursor/risk-meter-coverage-8ab0`. Pull request: https://github.com/sinclairesper-exe/ScamShield/pull/2

## Needs review — Claude on GitHub

**Ask Claude from an issue** — coded by Cursor agent. Branch `cursor/claude-code-action-e49c`. Pull request: https://github.com/sinclairesper-exe/ScamShield/pull/3

- **What changed.** Writing `@claude` in an issue, issue comment, PR comment, or PR review starts the official Claude Code Action. Claude replies on that thread, works on its own branch, and opens a pull request. A comment from someone who is not the owner, an organization member, or a collaborator does not start a run.
- **Why.** Esper can hand Claude a bug without giving a stranger a way to spend the Claude quota. The fix still waits for ScamShield Dev's review and Esper's merge.
- **Files.** `.github/workflows/claude.yml`, `docs/TEAM.md`. No app code.
- **Tests.** App unit tests were not re-run. This change does not touch the app, and this machine has no Android SDK. The workflow file was checked as YAML.
- **Vision.** A bug in how investment scams are caught (English, Hindi, Hinglish) can be sent to Claude and reviewed before it reaches `main`. Scoring itself is unchanged.
- **Still open.** After Esper merges this, `@claude` uses the workflow on `main`. The repository secret `CLAUDE_CODE_OAUTH_TOKEN` must stay in place, and the Claude GitHub App must be installed on the repo, or Claude cannot comment or open the pull request.

The app on `main` is **v0.5-demo**, plus the MCP server in `mcp/`. That code landed at `07a9a1f`. A later docs-only commit recorded the team split.

## Needs review

**New-scam cards on the scam radar** — coded by Cursor agent. Branch `cursor/new-scam-radar-cards-238d`. Pull request: https://github.com/sinclairesper-exe/ScamShield/pull/1

- **What changed.** A scam that matches none of the six known types shows as a new-scam card again when at least one report is from the last 2 days. The card title is “A new online trick” (and the Hindi and Hinglish lines from version 0.2), with the blue NEW tag. A known type, such as fake KYC, is not marked new. An unknown story older than 2 days, on its own, stays the plain “Online fraud in the news” card.
- **Why.** In 0.2 every unknown story was marked a new method. In 0.4 that flag became “only if the article says it is new”, which is right for the score. In 0.5 a 2-day window was added, but it looked at the oldest unknown story. One older ordinary report hid a fresh new scam, so the card stopped showing. The fix counts each report on its own. It does not turn the score flag back on, so ordinary news does not get extra points or a TV “new trick” signal.
- **Files.** `ScamTrends.kt`, `ScamRadarActivity.kt`, `TrendTipsTest.kt`, `RadarFixtureTest.kt`.
- **Tests.** After merging `origin/main` (`8d7d254`), `./gradlew testDebugUnitTest`, `lintDebug` and `assembleDebug` passed. No APK was released.
- **Vision.** People in India should see a new kind of scam (for example a fake pension-card app) before they pay, in English, Hindi and Hinglish. Known scams keep the cards they already have.
- **Still open.** ScamShield Dev’s emulator check of the radar. The news model (P4) is still weak; that was left alone.

## Done (on main)

- **OTP false-alarm fix.** A normal chat that only mentions an OTP stays LOW. A real request such as “OTP bata do” stays HIGH, in English, Hindi and Hinglish. On the hand-written 216-message test set (`app/src/test/resources/scoring_testset.csv`): normal messages shown as a warning went from 22% to under 1%; scams caught at HIGH went from 73% to 99%. That set was written by the team and tuned against, so these are a check, not real-world accuracy.
- **Scam radar, 13 fixes** (v0.4). Real news is tagged, merged and scored. Offline sample stories no longer fire real-looking alerts.
- **Colour badges, NEW tag, and tricks-and-tips cards** (v0.5 / SD-7). New scams keep the blue shade with a “NEW” tag. Level colours stay on the score.
- **MCP server** (`mcp/`): local stdio and Streamable HTTP, token from an environment variable, never committed. Cloud/HTTP mode does not commit or push.

## Stopped

The `sd13-bugfix` risk-meter and coverage work is **stopped and will not continue**. It is not a claim. Cursor agents fix all bugs, including the risk meter. There is no restriction on `ScamDetector.kt`, the scoring and meter UI, `scam_model.json`, or `ml/` training.

## Free tasks, in priority order

1. **P4 — Weak radar news model.** It rates almost any cyber story around 60%, so keyword rules do most of the filtering. The news model file is `trend_model.json`. P1 (risk meter) and P3 (coverage) are in review on pull request 2. P2 (new-scam cards) is in review on pull request 1.

## Blocked — waiting on Esper

- **Firebase community reports (feature 16).** Waiting on Esper’s Firebase login. Needed for the exhibition.
- **Cloud MCP on Render.** Waiting on Esper giving the Render GitHub app access to the private repo. No Render service has been created yet.

## How changes land

Each agent works on its own branch and opens a pull request. Do not push to `main`. Never force-push. ScamShield Dev reviews against the vision. Esper approves the merge.

## Exhibition

Features **16** (live community reports) and **19** (scam radar) must actually work for the exhibition.
