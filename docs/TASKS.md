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
| P4 | Radar news model is weak | `app/src/main/assets/trend_model.json`; news-model training | About 60% for any cyber story. The message model was not retrained for the meter work. |

## Blocked

| Feature | Waiting on | Notes |
| --- | --- | --- |
| Live community reports (feature 16) | Esper’s Firebase login | Must work for the exhibition. |
| Cloud MCP on Render | Esper giving the Render GitHub app access to the private repo | No service created yet. |

## Needs review

| Feature | Coded by | Pull request | Notes |
| --- | --- | --- | --- |
| Ordinary-talk cap and fresh scam phrases | Cursor agent | https://github.com/sinclairesper-exe/ScamShield/pull/5 | Branch `cursor/ordinary-talk-cap-8ab0`. Cap only when there is no ask and no strong flag. Gift-card payment matches again. Mistake-refund, new-number emergency, India Post fee, demat OTP and UPI request reach HIGH. Warnings and someone else's loss stay below HIGH. |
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
