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
|  |  |  |  |

## Blocked

| Feature | Waiting on | Notes |
| --- | --- | --- |
| Live community reports (feature 16) | Esper’s Firebase login | Must work for the exhibition. |
| Cloud MCP on Render | Esper giving the Render GitHub app access to the private repo | No service created yet. |

## Needs review

| Feature | Coded by | Pull request | Notes |
| --- | --- | --- | --- |
| MuRIL Hindi 22-category eval, Devanagari boundary fix & v5 training | Koa (Claude Code) | Pending PR | Branch `feat/muril-hindi-22cat`. Frozen Hindi 14/14 (0/26 FA), Fresh Hindi 118/119 (0/119 FA), coverage Hindi 131/132 (99.2%, 0/14 FA), balanced 22-family Hindi 108/110 (98.2%, 1/110 FA = 0.9%). Weights local only. |
| MuRIL v4 OTP handover + Hindi false-alarm rules | Cursor agent | https://github.com/sinclairesper-exe/ScamShield/pull/7 | Branch `cursor/muril-v4-otp-rules-1efc`. Delivery/first-person OTP handover is not a scam. Three Hindi notices are cleared. Frozen test Hindi FA 1/26 → 0/26. No scam previously caught is missed. |
| Ordinary-talk cap and fresh scam phrases | Cursor agent | https://github.com/sinclairesper-exe/ScamShield/pull/5 | Branch `cursor/ordinary-talk-cap-8ab0`. The quiet cap gives way to a link, an ask in any polite form, or a model score of 85 or more. Confirmations match in any word order. |
| Radar pre-filter was dropping real incidents | Cursor agent | https://github.com/sinclairesper-exe/ScamShield/pull/6 | Branch `cursor/radar-scamword-gate-76f6`. 103 paraphrases go through ingest at the real model score. This branch 103/103, main `6ae33de` 60/103. A low score still keeps a named scam loss. An index fall and a gang arrest still drop. Esper decides. |
| P4 Radar news model is weak | Cursor agent | https://github.com/sinclairesper-exe/ScamShield/pull/4 | Merged at `6ae33de`. |
| P1 Risk meter fix + P3 coverage for 22 scam families | Cursor agent | https://github.com/sinclairesper-exe/ScamShield/pull/2 | Branch `cursor/risk-meter-coverage-8ab0`. Meter percentage, fill, colour and label follow one score. v0.5.1-demo. Guards on `scoring_testset.csv` hold. |
| Claude Code GitHub Action (`@claude`) | Cursor agent | https://github.com/sinclairesper-exe/ScamShield/pull/3 | Branch `cursor/claude-code-action-e49c`. Workflow only. No app code. |
| New-scam detection regression | Cursor agent | https://github.com/sinclairesper-exe/ScamShield/pull/1 | Branch `cursor/new-scam-radar-cards-238d`. A fresh unknown scam shows as new again. A known type does not. Old ordinary news on its own does not. |

## Done

| Feature | Owner | Ended | Handoff |
| --- | --- | --- | --- |
| P1 risk meter + P3 coverage | Cursor agent | PR 2, `43f76d8` | Meter follows one score. 22 scam families. Guards held. |
| OTP false-alarm fix | ScamShield Dev | v0.3 | Normal OTP mentions stay LOW; real OTP requests stay HIGH. |
| Scam radar fixes (13) | ScamShield Dev | v0.4 | Real-news tagging, scoring, offline samples. |
| Colour badges, NEW tag, tips | ScamShield Dev | v0.5 | Blue shade kept for new scams. |
| MCP server | ScamShield Dev | `07a9a1f` | `mcp/`, stdio + Streamable HTTP. |
