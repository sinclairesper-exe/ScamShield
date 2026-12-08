# How the team works on ScamShield

Everyone works on the **same `main`**, split by **feature**. There are no separate person-branches for day-to-day coding.

Esper approved this split on 8 Dec 2026, 8:04 PM IST.

## Who does what

| Who | Does |
| --- | --- |
| **Cursor agents and Claude** | Most of the day-to-day coding on `main`: bug fixes and features that are free on the task board. |
| **ScamShield Dev** (Grok Bot) | Planning. Emulator testing, with screenshots. Reviewing changes against the app vision. Setup work: Render, Firebase, GitHub. |

ScamShield Dev may also be mid-way through a fix on a side branch. That work is listed as **claimed** in [TASKS.md](TASKS.md). Do not edit those files until the claim is released.

## App vision

Catch **investment scams** for people in India, in **Hindi and Hinglish**, before anyone loses money.

Features 16 (live community reports) and 19 (scam radar) must work for the exhibition.

## Before you edit

1. `git pull --rebase origin main`.
2. Read [HANDOFF.md](HANDOFF.md) and [TASKS.md](TASKS.md).
3. Claim a **free** item in `TASKS.md`: feature name, your name, and the files you will touch.
4. Do not touch files listed under someone else's in-progress claim.

## Hard rules

- Fix bugs only. Keep working features exactly as they are. Never rewrite them.
- Run unit tests before committing.
- Never commit secrets (Firebase key, tokens, passwords, `.env`, keystores).
- Never force-push.
- Small commits with clear messages.
- Do not build or ship APKs unless Esper asks.
- Esper is a beginner: explain the change in plain words.
- Do not `git push` unless Esper has said to push that change.

## How a Cursor or Claude change gets reviewed

1. Finish the change on `main` (or on the branch named in your claim). Run the tests.
2. Add a short note at the top of [HANDOFF.md](HANDOFF.md):
   - what changed, in plain words
   - which files
   - test results
   - how it fits the vision (investment scams, Hindi/Hinglish, warning before money is lost)
   - anything still open
3. In [TASKS.md](TASKS.md), mark that feature **needs review** (keep the owner as the person who coded it).
4. **ScamShield Dev** reviews it against the vision, checks the tests, and does emulator testing with screenshots when the change is user-facing.
5. ScamShield Dev writes the review result in `HANDOFF.md` (ok, or what to fix) and updates `TASKS.md`.
6. Push to `main` only after Esper says so, and only as a fast-forward. Never force-push.
