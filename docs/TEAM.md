# How the team works on ScamShield

Work is split by **feature**. Esper approved the split on 8 Dec 2026, 8:04 PM IST, and updated it at 8:07 PM IST: the `sd13-bugfix` risk-meter work is stopped. Cursor agents fix **all** bugs, including the risk meter.

## Who does what

| Who | Does |
| --- | --- |
| **Cursor agents and Claude** | Day-to-day coding, including every open bug. Each agent uses its **own branch** and opens a **pull request**. |
| **ScamShield Dev** (Grok Bot) | Planning. Emulator testing, with screenshots. Reviewing pull requests against the app vision. Setup work: Render, Firebase, GitHub. |
| **Esper** | Approves merges into `main`. |

## App vision

Catch **investment scams** for people in India, in **Hindi and Hinglish**, before anyone loses money.

Features 16 (live community reports) and 19 (scam radar) must work for the exhibition.

## Before you edit

1. Update from `main`: `git fetch origin` and branch from `origin/main`.
2. Read [HANDOFF.md](HANDOFF.md) and [TASKS.md](TASKS.md).
3. Claim a **free** item in `TASKS.md`: feature name, your name, the branch, and the files you will touch.
4. Do not touch files listed under someone else's in-progress claim.

## Hard rules

- Fix bugs only. Keep working features exactly as they are. Never rewrite them.
- Work on your own branch and open a pull request. Do **not** push to `main`. **Never force-push.**
- ScamShield Dev reviews the pull request against the vision. Esper approves the merge.
- Run unit tests before committing.
- Never commit secrets (Firebase key, tokens, passwords, `.env`, keystores).
- Small commits with clear messages.
- Do not build or ship APKs unless Esper asks.
- Esper is a beginner: explain the change in plain words.

## How to give Claude a task

Open an issue describing the bug and write @claude. It replies and opens a PR. ScamShield Dev reviews. Esper approves the merge.

Only the repo owner, an organization member, or a collaborator can start that run. A comment from anyone else, even one that contains @claude, does not run.

## How a Cursor or Claude change gets reviewed

1. Finish the change on your own branch. Run the tests. Open a pull request. Do not push to `main`.
2. Add a short note at the top of [HANDOFF.md](HANDOFF.md):
   - what changed, in plain words
   - branch and pull request
   - which files
   - test results
   - how it fits the vision (investment scams, Hindi/Hinglish, warning before money is lost)
   - anything still open
3. In [TASKS.md](TASKS.md), mark that feature **needs review** (owner stays the person who coded it).
4. **ScamShield Dev** reviews the pull request against the vision, checks the tests, and does emulator testing with screenshots when the change is user-facing.
5. ScamShield Dev writes the review result in `HANDOFF.md` (ok, or what to fix) and updates `TASKS.md`.
6. **Esper approves the merge.** No one else merges to `main`, and no one force-pushes.
