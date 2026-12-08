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
| P2 | New-scam detection regression | `app/src/main/java/com/example/scamshield/ScamTrends.kt` | 0.2 marked `kind == OTHER` as new. 0.4 made it regex-only. 0.5 added a 48-hour window. |
| P4 | Radar news model is weak | `app/src/main/assets/trend_model.json`; news-model training | About 60% for any cyber story. The message model was not retrained for the meter work. |

## Blocked

| Feature | Waiting on | Notes |
| --- | --- | --- |
| Live community reports (feature 16) | Esper’s Firebase login | Must work for the exhibition. |
| Cloud MCP on Render | Esper giving the Render GitHub app access to the private repo | No service created yet. |

## Needs review

| Feature | Coded by | Pull request | Notes |
| --- | --- | --- | --- |
| P1 Risk meter fix + P3 coverage for 22 scam families | Cursor agent | branch `cursor/risk-meter-coverage-8ab0` | Meter percentage, fill, colour and label follow the current message. v0.5.1-demo. Guards on `scoring_testset.csv` hold. `ScamTrends.kt` was not edited. |

## Done

| Feature | Owner | Ended | Handoff |
| --- | --- | --- | --- |
| OTP false-alarm fix | ScamShield Dev | v0.3 | Normal OTP mentions stay LOW; real OTP requests stay HIGH. |
| Scam radar fixes (13) | ScamShield Dev | v0.4 | Real-news tagging, scoring, offline samples. |
| Colour badges, NEW tag, tips | ScamShield Dev | v0.5 | Blue shade kept for new scams. |
| MCP server | ScamShield Dev | `07a9a1f` | `mcp/`, stdio + Streamable HTTP. |
