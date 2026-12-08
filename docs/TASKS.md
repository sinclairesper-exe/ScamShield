# ScamShield task board

Work happens on **main**. Before editing, claim a feature here (owner + files).
Do not edit files listed under someone else's in-progress feature.
Times are in Asia/Calcutta.

After a coding change, leave a note in [HANDOFF.md](HANDOFF.md) and mark the row **needs review** so ScamShield Dev can review and test it.

## Claimed (in progress)

| Feature | Owner | Files | Started | Notes |
| --- | --- | --- | --- | --- |
| Scam risk meter fix + all-scam coverage retrain | ScamShield Dev | `ScamDetector.kt`; scoring and meter UI; `app/src/main/assets/scam_model.json`; `ml/` training | branch `sd13-bugfix`, not on main | Others must not touch these files until this lands. |

## Free to claim

| Feature | Status | Files | Notes |
| --- | --- | --- | --- |
| New-scam detection regression | free | `app/src/main/java/com/example/scamshield/ScamTrends.kt` | 0.2 marked `kind == OTHER` as new. 0.4 made it regex-only. 0.5 added a 48-hour window. |
| Radar news model is weak | free | `app/src/main/assets/trend_model.json`; news-model training | About 60% for any cyber story. Do not touch message-model training (`scam_model.json`, `ml/` training) while `sd13-bugfix` is open. |

## Blocked

| Feature | Waiting on | Notes |
| --- | --- | --- |
| Live community reports (feature 16) | Esper’s Firebase login | Must work for the exhibition. |
| Cloud MCP on Render | Esper giving the Render GitHub app access to the private repo | No service created yet. |

## Needs review

| Feature | Coded by | Notes |
| --- | --- | --- |
|  |  |  |

## Done

| Feature | Owner | Ended | Handoff |
| --- | --- | --- | --- |
| OTP false-alarm fix | ScamShield Dev | v0.3 | Normal OTP mentions stay LOW; real OTP requests stay HIGH. |
| Scam radar fixes (13) | ScamShield Dev | v0.4 | Real-news tagging, scoring, offline samples. |
| Colour badges, NEW tag, tips | ScamShield Dev | v0.5 | Blue shade kept for new scams. |
| MCP server | ScamShield Dev | `07a9a1f` | `mcp/`, stdio + Streamable HTTP. |
