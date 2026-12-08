# ScamShield — agent rules

Read [CLAUDE.md](CLAUDE.md) and [docs/TEAM.md](docs/TEAM.md) before you change anything.
The live board is [docs/TASKS.md](docs/TASKS.md). Where things stand is [docs/HANDOFF.md](docs/HANDOFF.md).

## Hard rules

- Fix bugs only. Keep working features exactly as they are. Never rewrite them.
- Vision: catch **investment scams** for people in India, in **Hindi and Hinglish**, before anyone loses money. Say how a change fits that vision.
- Claim the feature in `docs/TASKS.md` (owner + files) before you edit. Do not edit files owned by someone else's in-progress claim.
- Work on **your own branch**, and open a **pull request**. Do not push to `main`. Never force-push.
- ScamShield Dev reviews the pull request against the vision. Esper approves the merge.
- Run the unit tests before committing (`./gradlew testDebugUnitTest`). If you changed `mcp/`, also run `python mcp/test_client.py`.
- Never commit secrets. The Firebase key stays out of the repo. So do tokens, passwords, `.env` files and keystores.
- Small commits, with a clear message.
- Do not build or ship APKs unless Esper asks.
- Esper is a beginner. Explain changes in plain words.

## Who does what

Cursor agents and Claude do most of the day-to-day coding, including every open bug, on their own branches and via pull requests.
**ScamShield Dev** (Grok Bot) plans, runs emulator tests with screenshots, reviews changes against the app vision, and does setup (Render, Firebase, GitHub).
The `sd13-bugfix` risk-meter work is stopped and will not continue. Cursor agents own that fix.
