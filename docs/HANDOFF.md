# Handoff — where things stand (8 Dec 2026)

## Needs review — radar news model (P4)

**Radar news model is weak** — coded by Cursor agent. Branch `cursor/radar-news-model-76f6`. Pull request: https://github.com/sinclairesper-exe/ScamShield/pull/4

- **What changed.** The scam radar's news model used to give almost any cyber story about 60%, so the keyword list did the real filtering and the threat level did not mean much. It is now trained on labelled headlines, in English, Hindi and Hinglish, to tell a scam an ordinary person could still fall for apart from an arrest roundup, a market story, a tech story or an awareness camp. Investment and trading scams, which were 77% of India's reported cyber-fraud losses in 2025 (I4C), get the biggest extra step on the threat score. Credit-card stories use the existing KYC safety card. Level colours, the NEW tag, new-scam cards, Tricks & tips, tip of the day, and the Hindi and Hinglish cards are unchanged. The message model (`scam_model.json`, `ScamDetector`) was not touched.
- **Why.** A radar that shouts at every cyber headline stops being a warning. People should see the tricks they might pay into, with investment scams at the top, before the money moves.
- **Files.** `app/src/main/assets/trend_model.json`, `ml/news/` (its own trainer, not the message-model scripts), `ml/train_trend_model.py` (now just calls that trainer), `TrendScorer` in `ScamTrends.kt`, credit and debit card lines in `TrendCatalog.kt`, `RadarFixtureTest.kt`.
- **Tests.** After merging `origin/main` (the risk-meter work, pull request 2), `./gradlew testDebugUnitTest lintDebug assembleDebug` passed (70 unit tests, 0 failures). No APK was released. The saved Pune feeds still keep a real scam list of the same shape, including the Saharanpur digital-arrest case and the Pune boss-message case, and they still never show Critical from the news alone.
- **Numbers, same held-out headlines (283 lines the measured model had not trained on).** A story counts as a scam when the model is at least 50% sure.

  | | Precision | Recall | Average score, real incident | Average score, other news |
  | --- | --- | --- | --- | --- |
  | Before | 74% | 97% | 67% | 48% |
  | After | 99% | 99% | 96% | 6% |

  Hindi other-news went from 55% to 6%. On the 23 real fixture headlines that landed in that held-out split (8 of them incidents), precision and recall were both 88%, with incidents averaging 80% and other news 18%. One miss each way: an arrest story that also describes a WhatsApp investment scam, and a digital-arrest story that never says money was lost. The model shipped in the app is trained on every labelled line, including those feeds: all 33 fixture incidents score as threats, and all 95 other fixture headlines score under 50%.

  Scam type, on 165 held-out incidents. The phone still names the type with its keyword lists.

  | | Type accuracy |
  | --- | --- |
  | Keyword tagger before | 78% |
  | Keyword tagger after (credit and debit cards use the KYC card) | 84% |
  | Separate type model, measured only, not put in the app | 98% |

- **Vision.** Investment scams are the ones that take most of the money in India. The radar can now rank that kind above a similar small story, in English and Hindi, and it can stay quiet on news that is not a trick someone is about to pay into.
- **Still open.** ScamShield Dev's emulator check of the radar. The real-headline held-out slice is 23 lines, so those 88% figures are a smaller check than the 283-line table.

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
- **Still open.** ScamShield Dev’s emulator check of the radar. The news model is in review on pull request 4.

## Done (on main)

- **OTP false-alarm fix.** A normal chat that only mentions an OTP stays LOW. A real request such as “OTP bata do” stays HIGH, in English, Hindi and Hinglish. On the hand-written 216-message test set (`app/src/test/resources/scoring_testset.csv`): normal messages shown as a warning went from 22% to under 1%; scams caught at HIGH went from 73% to 99%. That set was written by the team and tuned against, so these are a check, not real-world accuracy.
- **Scam radar, 13 fixes** (v0.4). Real news is tagged, merged and scored. Offline sample stories no longer fire real-looking alerts.
- **Colour badges, NEW tag, and tricks-and-tips cards** (v0.5 / SD-7). New scams keep the blue shade with a “NEW” tag. Level colours stay on the score.
- **MCP server** (`mcp/`): local stdio and Streamable HTTP, token from an environment variable, never committed. Cloud/HTTP mode does not commit or push.

## Stopped

The `sd13-bugfix` risk-meter and coverage work is **stopped and will not continue**. It is not a claim. Cursor agents fix all bugs, including the risk meter. There is no restriction on `ScamDetector.kt`, the scoring and meter UI, `scam_model.json`, or `ml/` training.

## Free tasks, in priority order

Nothing is free. P4 (radar news model) is in review on pull request 4. P1 (risk meter) and P3 (coverage) are in review on pull request 2. P2 (new-scam cards) is in review on pull request 1.

## Blocked — waiting on Esper

- **Firebase community reports (feature 16).** Waiting on Esper’s Firebase login. Needed for the exhibition.
- **Cloud MCP on Render.** Waiting on Esper giving the Render GitHub app access to the private repo. No Render service has been created yet.

## How changes land

Each agent works on its own branch and opens a pull request. Do not push to `main`. Never force-push. ScamShield Dev reviews against the vision. Esper approves the merge.

## Exhibition

Features **16** (live community reports) and **19** (scam radar) must actually work for the exhibition.
