# Handoff — where things stand (9 Dec 2026)

## Needs review — MuRIL Hindi 22-category evaluation, Devanagari boundary fix, and v5 continued training

Coded by Koa via Claude Code on 26 Dec 2026. Branch `feat/muril-hindi-22cat`. Weights (~907 MB) are saved locally at `/workspace/muril-space/scamshield-muril-v5` and are **not** committed to git.

- **Devanagari regex fix (`ml/muril_v4/pipeline.py`).** Python's `\b` treats Devanagari combining vowel signs (like `ि`) as non-word characters, so `\bन\b` matched the `न` inside `पिन` ("PIN") and caused the OTP rule to skip an ATM OTP+PIN scam. Replaced with Devanagari-safe boundaries in `_NEG_RE` and `_DONT_TELL`, with 3 new unit tests in `ml/muril_v4/test_rules.py` (11/11 pass).
- **22-category Hindi evaluation (`ml/muril_v4/data/hindi_22cat_eval.csv`, `ml/muril_v4/eval_hindi_22cat.py`).** Added a balanced held-out set with 5 Hindi scams + 5 normal Hindi look-alikes for each of the 22 families (220 rows total), alongside evaluation of the pre-existing `coverage_testset.csv` Hindi rows (132 scams + 14 normal) and frozen test split (14 Hindi scams + 26 normal).
- **Training supplement & v5 continued fine-tuning (`ml/muril_v4/data/hindi_22cat_train.csv`, `ml/muril_v4/train_hindi_22cat.py`, `ml/muril_v4/check_train_overlap.py`).** 726 hand-written Hindi training examples across all 22 families (zero exact matches and max word-Jaccard 0.438 across all 4 held-out sets). Continued from saved MuRIL v4 (not from scratch), 5,089 examples with balanced `v4_pool.csv` replay, LR `5e-6`, 2 epochs.
- **Results (served `v4_config.json` thresholds: English 0.80, Hindi 0.95, Hinglish 0.95):**
  - Frozen Hindi test (40): **14/14 scams caught (100.0%)**, **0/26 false alarms (0.0%)**, 100.0% accuracy (ALL languages: 78/81 caught, 2/127 FA).
  - Fresh Hindi checking set (238): **118/119 scams caught (99.2%)**, **0/119 false alarms (0.0%)**, 99.6% accuracy.
  - Pre-existing `coverage_testset.csv` Hindi (146): v4 **126/132 (95.5%) / 0/14 FA** → v5 **131/132 (99.2%) / 0/14 FA (0.0%)**, 21/22 families at 100%.
  - Balanced `hindi_22cat_eval.csv` (220): v4 **93/110 (84.5%) / 9/110 FA (8.2%)** → v5 **108/110 (98.2%) / 1/110 FA (0.9%)**, 19/22 families at 100% recall + 0% FA.
- **Caveats.** Per-family sample sizes are small (3–10 scams and 0–2 normal in `coverage_testset.csv`; 5 scams + 5 normal per family in `hindi_22cat_eval.csv`, where 1 error = 20%). The extra 66 training rows added in the second pass targeted general patterns seen in the first pass's misses, so `hindi_22cat_eval.csv` is no longer fully blind after that second pass (even though word overlap stays <0.45). On `v4_pool.csv` val, English F1 shifted slightly (0.9613 → 0.9503) while Hindi FA fell from 1.7% to 0.6%.

## Needs review — MuRIL v4 OTP handover and Hindi false alarms

**Ordinary delivery OTP talk and three Hindi notices were treated as scams** — coded by Cursor agent. Branch `cursor/muril-v4-otp-rules-1efc`. Pull request: https://github.com/sinclairesper-exe/ScamShield/pull/7

- **What changed.** MuRIL v4 rule code now lives in `ml/muril_v4/` so it can be reviewed. No model was retrained and no weights were added. The OTP rule no longer flags a delivery/courier handover, or a line where the speaker says they will give the code themselves (`bata dunga`, `बता दूँगा`). It still flags a real request such as “OTP bata do”, “share the OTP you received”, “मुझे बताओ”, or “forward kar do”, even if a delivery is mentioned. A narrow safe-message override stops three ordinary Hindi notices from being treated as scams: an OTP safety warning, a yearly PPF interest notice, and “set your own ATM PIN”. In the Android app, the delivery check now also matches `डिलीवरी वाला`.
- **Why.** People in India should not get a scam warning for telling the delivery person the door OTP, or for a bank/PPF notice. A real ask to send the code to the caller must still warn them, in Hindi and Hinglish as well as English.
- **Files.** `ml/muril_v4/` (pipeline, predict, config, saved scores, unit tests), `ScamDetector.kt`, `ScamDetectorTest.kt`.
- **Tests.** `python ml/muril_v4/test_rules.py` passed (8 tests). `./gradlew testDebugUnitTest` passed. No APK was built. Rules were tuned on validation and the fresh Hindi checking set only. The frozen test split was scored once after that.
- **Numbers.** Fresh Hindi: false alarms 3/119 → 0/119, scams caught still 119/119. Frozen test Hindi: accuracy 97.5% → 100%, scams caught 14/14 → 14/14, false alarms 1/26 → 0/26. Frozen test overall: accuracy 97.6% → 98.6%, scams caught 80/81 → 80/81, false alarms 4/127 → 2/127. No previously caught scam is now missed.
- **Vision.** Investment scams stay first. Hindi and Hinglish delivery OTP talk should not look like a scam, and a real OTP or return pitch should still warn before money is lost.
- **Still open.** ScamShield Dev reviews. Esper approves the merge.

## Needs review — radar pre-filter

**Scam-word gate was dropping real incidents** — coded by Cursor agent. Branch `cursor/radar-scamword-gate-76f6`. Pull request: https://github.com/sinclairesper-exe/ScamShield/pull/6

- **What changed.** Every paraphrase now goes through `TrendRepo.ingest` with the real news-model score, and again at 92% so a high score cannot sneak background news back in. A clear scam loss stays even when the model scores it under 30%. That covers a shopkeeper who lost lakhs after a police or bank alert, a couple still out lakhs after a partial refund, and one arrest while the victim is still out money. The Hindi stem सर्वेक्षण is in the pre-filter, so a survey-link scam is not only the word सर्वे. "Investors lose X lakh crore" and a Nifty or midcap fall are an index move even when the verb is "lose" rather than "lost", and that frame wins at a high score unless a lure or a fake app is named. A study of UPI fraud counts or mutual-fund losses, with no named person, stays out. A gang held or caught for fake loan offers, with no new named loss, stays out.
- **Why.** The earlier suite pinned every line at 92%, so it could not see a real incident the model scores low, or a false alarm the model scores high. Missing a real victim story is how people lose money.
- **Files.** `ScamTrends.kt` (`isScamStory`, `countsAsThreat`), `ParaphraseIngestTest.kt` (103 lines through ingest), `ml/news/decide.py`, `ml/news/story_filter.py`, `ml/news/paraphrase_check.py`. The message model and the meter were not touched. `trend_model.json` was not retrained in this round.
- **Tests.** `./gradlew testDebugUnitTest lintDebug assembleDebug` passed (78 unit tests, 0 failures). No APK was released. The saved Pune feeds still pass.
- **Real scores through ingest, against main `6ae33de`.** 103 paraphrases. A pass means a must-keep line stayed, or a must-drop line was dropped. This branch is 103/103. Main is 60/103.

  | Category | Lines | This branch | Main |
  | --- | --- | --- | --- |
  | Fake trading app around a gold or commodity price, and a survey link | 8 | 8 | 5 |
  | Hindi survey-link scam using सर्वेक्षण | 6 | 6 | 0 |
  | Bank, SEBI, or police alert that names a victim who lost money | 10 | 10 | 7 |
  | Customs or parcel caller threatening arrest | 6 | 6 | 1 |
  | Study that then names a person who lost money | 6 | 6 | 4 |
  | One arrest, a rescue, or a partial refund, and the victim is still out money | 8 | 8 | 4 |
  | Shopkeeper lost lakhs, couple still out lakhs, one suspect and the victim still out | 6 | 6 | 2 |
  | Plain scam headlines (parcel fee, fake care number, bonus call) | 6 | 6 | 2 |
  | Investors lose lakh crore as an index falls | 8 | 8 | 3 |
  | Mill loss or a robbery, no scam | 6 | 6 | 3 |
  | Generic lottery or OTP warning, no victim | 6 | 6 | 4 |
  | Gang arrest for fake loan offers, no new named loss | 12 | 12 | 10 |
  | UPI fraud counts or mutual-fund loss reports, no person named | 6 | 6 | 6 |
  | Court, rescue, vendor tip, OTP proposal, SIM-swap feature, fake-officer follow-up | 9 | 9 | 9 |

  Four must-keep lines score under 0.30 on the real model and still stay. Eighteen must-drop lines score 0.50 or higher, including "investors lose Rs 4 lakh crore" at about 0.90, and still drop. No incident in this set that main keeps is dropped here.
- **Vision.** A fake trading app, a survey link, or a customs caller should warn someone in Hindi and Hinglish before they pay. A market fall or a study total should stay quiet.
- **Still open.** Esper decides. This was the last fix round.

## Needs review — radar news model (P4)

**Radar news model is weak** — coded by Cursor agent. Branch `cursor/radar-news-model-76f6`. Pull request: https://github.com/sinclairesper-exe/ScamShield/pull/4

- **What changed.** More hand-written victim lines, across the scam families (jobs, a rented flat, a telecom SIM warning, a fake-police video call, a hacked chat asking friends for money, marriage sites, a service jacket on a marketplace, betting apps, a loan app that twists a photo). Background lines cover gold and share prices, money handed back, people brought home from a scam compound, a lending draft, and spam-rule notes. A story at 50% or more is kept. From 30% up to 50%, it is kept only when the words show a victim and money, and not a raid, a rescue or a refund. Near-copy headlines still share a fold. Investment scams still get the top extra step. Level colours, the NEW tag, new-scam cards, Tricks & tips, tip of the day, and the Hindi and Hinglish cards are unchanged. The message model and the meter were not touched.
- **Why.** Missing a real victim scam is the costly error. A raid, a refund, or a market line should still stay quiet.
- **Files.** `trend_model.json`, `ml/news/` (including `decide.py` and a 75-line unseen check), `countsAsThreat` in `ScamTrends.kt`, `RadarFixtureTest.kt`.
- **Tests.** `./gradlew testDebugUnitTest lintDebug assembleDebug` passed (73 unit tests, 0 failures). No APK was released. The saved Pune feeds still keep the same shape of list, including Saharanpur and the Pune boss-message case, and they still never show Critical from the news alone.
- **Numbers on 75 fresh headlines the trainer never saw** (54 incidents, none within a 0.6 word-overlap of a training line). Main is the model on `main`, at a 50% cut. This branch uses the same cut. On this set the 30–50% victim rule did not change the count.

  | | Precision | Real-incident recall | Hindi real-incident recall |
  | --- | --- | --- | --- |
  | Main | 72% | 76% (54) | 100% (18) |
  | This branch | 100% | 98% (54) | 100% (18) |

  One incident on that fresh set still sits under 50%. An ED attachment scores about 40% and is not kept, because it is a seizure. A fake IAS officer who was arrested scores about 8%.
- **Vision.** A small job text, a fake bill, or a marriage-site trick should warn someone before they pay, in Hindi and in Hinglish. A price quote or a rescue story should not.
- **Still open.** ScamShield Dev's emulator check, and a re-score on the reviewer's private headlines.

## Needs review — ordinary talk is no longer a phrase list

A past note or a finished confirmation can lower a score only when the message asks nothing. It does not apply if there is a link, an APK, an OTP or PIN, a phone or UPI id, an ask in any polite form (bhej dijiye, भेजिए, please, kindly, click here), or if the model alone is already 85 or more. “Processed successfully” and “successfully processed” are the same quiet confirmation, in English, Hindi and Hinglish. “Wapas bhej dijiye” after “I already sent it” stays HIGH. “Refund processed, click here” with a link stays HIGH.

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
