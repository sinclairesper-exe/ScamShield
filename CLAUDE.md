# ScamShield — notes for Claude Code

This is an Android (Kotlin) app plus a Python ML pipeline and a local/cloud MCP server. Esper is the owner. Grok Bot and Claude Code work on the **same `main` branch**, split by **feature**, not by separate `grok/` or `claude/` branches.

## Workflow (read this first)

1. `git pull` (or the MCP tool `git_pull`) so you have the latest `main`.
2. Claim your work in `docs/TASKS.md` with `claim_feature` (feature name, owner, files you will touch) **before** you edit. Commit that claim so the other assistant can see it.
3. Do **not** edit files listed under someone else's in-progress feature.
4. Run tests before you commit (`./gradlew testDebugUnitTest`, and `python mcp/test_client.py` if you changed `mcp/`).
5. Make a **small** commit on `main`, then `git pull --rebase origin main`.
6. **Do not `git push` unless Esper has said to push this change.** There is no force-push and no branch-delete tool.
7. Leave a short handoff note (`release_feature` or a new section in `docs/TASKS.md`) when you stop.

Details: `docs/TEAM.md`. The live board: `docs/TASKS.md`.

## Product headline

Catch **investment scams** for people in India, in **English, Hindi and Hinglish**, before anyone loses money. Leave features that already work alone; only change what is broken.

## Everyday commands

```bash
./gradlew testDebugUnitTest          # JVM unit tests (no phone)
./gradlew lintDebug
./gradlew assembleDebug              # APK at app/build/outputs/apk/debug/app-debug.apk
python mcp/server.py                 # stdio MCP (Claude Desktop / Claude Code)
SCAMSHIELD_MCP_TOKEN=... python mcp/server.py --http
python mcp/test_client.py
python mcp/test_client.py --http
```

JDK 17+ and the Android SDK (compileSdk 36) are required for Gradle. Scoring and `eval_testset` need only Python.

## Layout

- `app/src/main/java/com/example/scamshield/ScamDetector.kt` — message score (rules + AI)
- `ScamModel.kt` — on-device TF-IDF model (`assets/scam_model.json`)
- `ScamTrends.kt`, `ScamRadarActivity.kt` — scam radar
- `ml/` — training and evaluation
- `mcp/` — MCP server (stdio + Streamable HTTP)
- `docs/` — team workflow and the task board

## Remote MCP

Cloud/HTTP mode is token-protected (`SCAMSHIELD_MCP_TOKEN`). It never exposes `commit_changes`, `git_pull` (write-rebase), or any push. Emulator screenshots should go through GitHub Actions (`.github/workflows/mcp-android.yml`) because most cloud Docker hosts have no `/dev/kvm`. See `mcp/README.md` and `mcp/HOSTING.md`.
