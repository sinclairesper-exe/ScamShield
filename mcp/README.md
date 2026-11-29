# ScamShield MCP server

A small local-or-cloud server that lets **Claude Desktop**, **Claude Code**, and **claude.ai** (custom connectors) score messages, read the project, run tests, and kick off emulator jobs — using your own Claude account.

It speaks the official MCP protocol:

- **stdio** — Claude starts it on your Windows PC (full tool set, including `commit_changes`, which still never pushes).
- **Streamable HTTP** — you host it in the cloud. Claude's custom connectors call it from Anthropic's servers over HTTPS port 443. Cloud/HTTP mode **never git commits or pushes**. It is protected by a secret bearer token in an environment variable. The token is never committed.

Beginner-friendly setup is below. Hosting choices and prices are in [HOSTING.md](HOSTING.md).

## What the tools do

| Tool | stdio (PC) | Cloud / HTTP | Needs |
| --- | --- | --- | --- |
| `score_message` | yes | yes | Python only |
| `eval_testset` | yes | yes | Python only |
| `project_overview`, `list_features`, `read_file`, `search_code` | yes | yes | Python only |
| `task_board`, `handoff_note` | yes | read / draft only | Python only |
| `git_status`, `git_log`, `refresh_repo` | yes | yes (read-only clone; fetch never pushes) | git |
| `run_tests`, `lint`, `build_apk` | yes, if JDK 17 + Android SDK are on the PC | yes, **if the host has ~4 GB+ RAM** and this Docker image; otherwise use `start_android_job` | JDK 17, Android SDK |
| `run_emulator`, `start_android_job`, `android_job_status` | yes | yes | `GITHUB_TOKEN` to use GitHub Actions with KVM (recommended) |
| `retrain_model` | yes | no | scikit-learn, pandas, numpy |
| `git_pull`, `claim_feature`, `release_feature`, `commit_changes` | yes (`commit_changes` only on `main`, after tests; **never pushes**) | **not registered** | git |

There is no force-push tool and no delete-branch tool.

`score_message` is a Python port of `ScamDetector.kt` plus `app/src/main/assets/scam_model.json`. It matches the app's unit-test cases and the metric targets on `scoring_testset.csv`.

## 1. On your Windows PC (stdio) — 10 minutes

### Install Python

1. Download **Python 3.11 or 3.12** from https://www.python.org/downloads/ (3.13 is fine too).
2. Tick **“Add python.exe to PATH”**, then Install.
3. Open **PowerShell** and check:

```powershell
python --version
```

### Install the server

Replace the folder with wherever you cloned this repo. The path below is an example:

```powershell
cd "C:\Users\RANVEER CHAVAN\Documents\ScamShield"
python -m venv mcp\.venv
mcp\.venv\Scripts\Activate.ps1
```

If PowerShell says scripts are disabled:

```powershell
Set-ExecutionPolicy -Scope CurrentUser RemoteSigned
mcp\.venv\Scripts\Activate.ps1
```

```powershell
pip install -r mcp\requirements.txt
python mcp\test_client.py
```

`score_message` and `eval_testset` should pass with only Python. `run_tests` / `lint` / `build_apk` also need **JDK 17+** and the **Android SDK** (Android Studio installs both). Set:

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
```

### Connect Claude Desktop (local)

1. Quit Claude Desktop completely.
2. Open this file (paste the path into File Explorer):

```
%APPDATA%\Claude\claude_desktop_config.json
```

3. Add the `scamshield` block. Keep any other servers you already have. Use **your** real folder and keep the quotes because of the space in `RANVEER CHAVAN`:

```json
{
  "mcpServers": {
    "scamshield": {
      "command": "C:\\Users\\RANVEER CHAVAN\\Documents\\ScamShield\\mcp\\.venv\\Scripts\\python.exe",
      "args": [
        "C:\\Users\\RANVEER CHAVAN\\Documents\\ScamShield\\mcp\\server.py"
      ]
    }
  }
}
```

4. Start Claude Desktop again. You should see the ScamShield tools.

### Connect Claude Code (local)

In PowerShell, from any folder:

```powershell
claude mcp add scamshield -- "C:\Users\RANVEER CHAVAN\Documents\ScamShield\mcp\.venv\Scripts\python.exe" "C:\Users\RANVEER CHAVAN\Documents\ScamShield\mcp\server.py"
```

## 2. Cloud / HTTP — so claude.ai can use it too

A local stdio server only works on that PC. A **custom connector** on [claude.ai](https://claude.ai) and in Claude Desktop is called **from Anthropic's cloud**, so the server must have a public `https://…/mcp` URL on **port 443**.

### Create a token (do this once)

In PowerShell:

```powershell
python -c "import secrets; print(secrets.token_hex(32))"
```

Copy the value. Put it in the host's **secret / environment** UI as `SCAMSHIELD_MCP_TOKEN`. Never commit it, never paste it into the Dockerfile, never put it in the URL (`?token=` is not allowed).

### Recommended free setup (no credit card)

1. **Render free web service** runs this Dockerfile for scoring and read-only tools (512 MB is too small for Gradle — that is OK).
2. **GitHub Actions** (already included with your GitHub account) runs unit tests, lint, the APK and the emulator. The MCP tools `start_android_job` and `run_emulator` start `.github/workflows/mcp-android.yml`.

Step-by-step (you do this in the browser; nobody has done it for you):

1. Push this repo to GitHub when you are ready (or use the branch that contains the `mcp/` folder).
2. Sign up at https://render.com (GitHub login is fine, no card required).
3. **New → Web Service**. Connect the ScamShield repo. Choose **Docker**. The root `Dockerfile` is used automatically.
4. Instance type: **Free**.
5. Set environment variables:
   - `SCAMSHIELD_MCP_TOKEN` = the secret you generated (mark it secret).
   - `SCAMSHIELD_MODE` = `cloud`
   - `SCAMSHIELD_TRANSPORT` = `http`
   - `PORT` = `8000` (the Dockerfile already defaults to this; Render also injects `PORT`).
   - Optional, for emulator / remote Gradle: `GITHUB_TOKEN` = a fine-grained PAT with **Actions: read and write** and **Contents: read**, and `SCAMSHIELD_GITHUB_REPOSITORY` = `sinclairesper-exe/ScamShield`.
6. Deploy. The URL will look like `https://scamshield-mcp-xxxx.onrender.com`. The MCP endpoint is:

```
https://scamshield-mcp-xxxx.onrender.com/mcp
```

7. The first request after 15 minutes idle can take about a minute (the free service goes to sleep).
8. On GitHub: Settings → Billing → **Budgets** → stop Actions when the included usage is reached, so you cannot be billed by mistake.

To run Gradle **inside** the MCP container instead of Actions, you need ~4 GB+ RAM. The cheapest comfortable option is **Hugging Face PRO + a Docker Space on CPU Basic at $9/month** (16 GB RAM, no extra hourly fee). Details and other prices: [HOSTING.md](HOSTING.md).

### Connect claude.ai and Claude Desktop (remote)

Custom connectors work on Free, Pro, Max, Ultra, Team and Enterprise. **Free plans may use only one custom connector.**

1. Open Claude → **Customize → Connectors → Add custom connector**.
2. Name: `ScamShield`.
3. Server URL (exactly, including `/mcp`):

```
https://YOUR-HOST/mcp
```

4. Authentication: **No sign-in** (this server uses a static bearer token, not OAuth).
5. **Request headers** (if you see this section — it is in beta for some accounts):
   - Header name: `authorization` (pick it from the list).
   - Value: `Bearer ` plus your token, with the space. Example: `Bearer 3f1c…`. Claude does **not** add the word `Bearer` for you.
   - Mark the header **Required**.
6. If you do **not** see Request headers, use the local Desktop bridge below, or check Claude's current docs for static headers.
7. Click Add, then enable the connector in the chat's **Search and tools** menu.

Advanced → Transport should stay **Streamable HTTP** (not the older SSE). Do not put a non-443 port in the URL.

### Claude Desktop remote, if Request headers are missing

This still needs a public HTTPS URL. It uses [mcp-remote](https://www.npmjs.com/package/mcp-remote) as a small local helper (Node 18+):

```json
{
  "mcpServers": {
    "scamshield-remote": {
      "command": "npx",
      "args": [
        "-y", "mcp-remote", "https://YOUR-HOST/mcp",
        "--header", "Authorization:${AUTH_HEADER}",
        "--transport", "http-only"
      ],
      "env": {
        "AUTH_HEADER": "Bearer YOUR_TOKEN"
      }
    }
  }
}
```

There is no space after `Authorization:` in `args` on purpose (Windows does not escape spaces in `args` well). The space after `Bearer` lives in `env`.

## 3. Run the HTTP server on your own machine (for a dry run)

```powershell
$env:SCAMSHIELD_MCP_TOKEN = "dev-only-token"
$env:SCAMSHIELD_MODE = "cloud"
python mcp\server.py --http
```

In a second window:

```powershell
python mcp\test_client.py --http
```

The server refuses to start in HTTP mode if the token is empty. `/health` is open (so Render can ping it). `/mcp` returns 401 without `Authorization: Bearer …`.

## 4. Working together on `main`

Grok Bot and Claude Code use the **same `main` branch**, split by **feature**, not by person-branches.

1. `git_pull` (stdio) or `refresh_repo` (cloud, read-only fast-forward).
2. `claim_feature` (stdio) — write owner + files in `docs/TASKS.md`, then commit that file.
3. Do not edit files listed under someone else's in-progress feature.
4. Run tests.
5. `commit_changes` on main (stdio only, after tests). Then **ask Esper before `git push origin main`**.
6. Leave a handoff note (`release_feature` or `handoff_note`).

See [CLAUDE.md](../CLAUDE.md) and [docs/TEAM.md](../TEAM.md).

## Files in this folder

| File | Role |
| --- | --- |
| `server.py` | FastMCP entry: stdio or `--http` |
| `scorer.py` | Python port of the app's scoring |
| `tools.py` | Tool implementations |
| `config.py` | Mode, token env name, which tools are remote-safe |
| `test_client.py` | Exercises every registered tool; writes `transcripts/` |
| `requirements.txt` | `mcp>=1.28,<2` plus the ML extras |
| `HOSTING.md` | Free vs paid hosts, limits, monthly prices |
| `../Dockerfile` | Cloud image: Python + JDK 17 + Android SDK |
| `../.github/workflows/mcp-android.yml` | KVM unit tests / APK / emulator screenshots |
| `../.env.example` | Env var names (copy to `.env`, never commit `.env`) |
