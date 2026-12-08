# ScamShield task board

Claim a feature here before you edit (owner, branch, files).
Do not edit files listed under someone else's in-progress feature.
Times are in Asia/Calcutta.

Each agent works on its own branch and opens a pull request. Do not push to `main`. Never force-push.
After a coding change, leave a note in [HANDOFF.md](HANDOFF.md) and mark the row **needs review**.
ScamShield Dev reviews against the vision. Esper approves the merge.

The `sd13-bugfix` work is stopped. It does not reserve any files.

## Claimed (in progress)

| Feature | Owner | Branch | Files | Notes |
| --- | --- | --- | --- | --- |
|  |  |  |  |  |

## Free to claim (priority order)

| Priority | Feature | Files | Notes |
| --- | --- | --- | --- |
| P1 | Risk meter fix | Scoring and meter UI; `ScamDetector.kt` if the displayed level comes from there | Meter display matches the computed score: consistent fill, colour and label; no stale or ratcheting values; correct Hindi labels. |
| P3 | Risk-meter coverage, about 30 scam types | `ScamDetector.kt`; `ml/` message training; `app/src/main/assets/scam_model.json`; test set | Investment scams first, plus student/exam scams (paper leaks, fake admission seats, marks changes, fake scholarships). English, Hindi and Hinglish, with benign look-alikes. Guards on `scoring_testset.csv`: false-alarm rate at MEDIUM or above ≤ 0.7%; recall at HIGH ≥ 98.8%. Message-model files only — not the news model. |

## Blocked

| Feature | Waiting on | Notes |
| --- | --- | --- |
| Live community reports (feature 16) | Esper’s Firebase login | Must work for the exhibition. |
| Cloud MCP on Render | Esper giving the Render GitHub app access to the private repo | No service created yet. |

## Needs review

| Feature | Coded by | Pull request | Notes |
| --- | --- | --- | --- |
| P4 Radar news model is weak | Cursor agent | (opened from `cursor/radar-news-model-76f6`) | News model separates a real incident from arrest, market and awareness stories, in English and Hindi. Investment scams get the top threat step. Message model not touched. |
| Claude Code GitHub Action (`@claude`) | Cursor agent | https://github.com/sinclairesper-exe/ScamShield/pull/3 | Branch `cursor/claude-code-action-e49c`. Workflow only. No app code. |
| New-scam detection regression | Cursor agent | https://github.com/sinclairesper-exe/ScamShield/pull/1 | Branch `cursor/new-scam-radar-cards-238d`. A fresh unknown scam shows as new again. A known type does not. Old ordinary news on its own does not. |

## Done

| Feature | Owner | Ended | Handoff |
| --- | --- | --- | --- |
| OTP false-alarm fix | ScamShield Dev | v0.3 | Normal OTP mentions stay LOW; real OTP requests stay HIGH. |
| Scam radar fixes (13) | ScamShield Dev | v0.4 | Real-news tagging, scoring, offline samples. |
| Colour badges, NEW tag, tips | ScamShield Dev | v0.5 | Blue shade kept for new scams. |
| MCP server | ScamShield Dev | `07a9a1f` | `mcp/`, stdio + Streamable HTTP. |
