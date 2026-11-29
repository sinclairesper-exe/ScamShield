# ScamShield task board

Work happens on **main**. Before editing, claim a feature here (owner + files).
Do not edit files listed under someone else's in-progress feature.
Times are in Asia/Calcutta.

## In progress

| Feature | Owner | Files | Started | Notes |
| --- | --- | --- | --- | --- |

## Done

| Feature | Owner | Ended | Handoff |
| --- | --- | --- | --- |
| mcp-server | grok | 2026-11-29 12:33 IST | See handoff notes. |

## Handoff notes

### 2026-11-29 12:33 IST — grok / mcp-server

MCP server (stdio + Streamable HTTP) is in mcp/. Cloud/HTTP is bearer-token protected (SCAMSHIELD_MCP_TOKEN), never commits or pushes. Dockerfile adds JDK 17 + Android SDK for run_tests/lint/build_apk when the host has ~4 GB+ RAM. Emulator: use run_emulator / start_android_job → .github/workflows/mcp-android.yml (GitHub Actions + KVM). Recommended free host: Render free for the HTTP server + GitHub Actions for Gradle/emulator. See mcp/README.md and mcp/HOSTING.md. Nothing was deployed or pushed. Branch is sd9-mcp (based on sd6-radar / 4ef1594); origin/main is still 4699a5b.
