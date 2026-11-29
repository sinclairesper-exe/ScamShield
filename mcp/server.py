#!/usr/bin/env python3
"""ScamShield MCP server.

Two ways to run it:

  stdio (Claude Desktop / Claude Code on your PC):
      python mcp/server.py

  Streamable HTTP (cloud / custom Claude connector):
      SCAMSHIELD_MCP_TOKEN=... SCAMSHIELD_MODE=cloud \\
        python mcp/server.py --http

The token is read from the environment and is never written to the repo.
HTTP / cloud mode never exposes git commit or push tools.
"""

from __future__ import annotations

import argparse
import hmac
import logging
import os
import sys
from pathlib import Path

MCP_DIR = Path(__file__).resolve().parent
if str(MCP_DIR) not in sys.path:
    sys.path.insert(0, str(MCP_DIR))

from mcp.server.fastmcp import FastMCP  # noqa: E402

import tools  # noqa: E402
from config import LOCAL_ONLY_TOOLS, REMOTE_TOOLS, TOKEN_ENV, load_settings  # noqa: E402

logging.basicConfig(level=logging.INFO, stream=sys.stderr, format="%(levelname)s %(name)s: %(message)s")
log = logging.getLogger("scamshield-mcp")

INSTRUCTIONS_LOCAL = (
    "Local tools for the ScamShield Android app. "
    "Grok Bot and Claude Code both work on the main branch, split by feature. "
    "Before editing: git_pull, then claim_feature (owner + files). "
    "Do not touch files owned by someone else's in-progress feature. "
    "Run tests before commit_changes. commit_changes only works on main and never pushes. "
    "There is no force-push or delete tool."
)

INSTRUCTIONS_CLOUD = (
    "Remote ScamShield tools (read, score, Gradle, and optional GitHub Actions emulator). "
    "This server never git commits or pushes. "
    "score_message / eval_testset need only Python. "
    "run_tests / lint / build_apk need JDK and the Android SDK in the image, and enough RAM (4 GB+). "
    "run_emulator starts a GitHub Actions job with KVM when GITHUB_TOKEN is set; "
    "most PaaS Docker hosts cannot run the official emulator themselves. "
    "Task board and git_log are read-only views of the clone."
)


def build_mcp(settings) -> FastMCP:
    mcp = FastMCP(
        "ScamShield",
        instructions=INSTRUCTIONS_CLOUD if settings.is_remote else INSTRUCTIONS_LOCAL,
        host=settings.host,
        port=settings.port,
        json_response=True,
        stateless_http=True,
    )

    def add(fn, name: str, description: str):
        return mcp.tool(name=name, description=description)(fn)

    # ---- always (local + remote) ----
    add(tools.score_message, "score_message",
        "Score a message the way the ScamShield app does (offline AI model + red-flag rules). "
        "Returns score (0-99), level (LOW / MEDIUM / HIGH) and reasons. English, Hindi and Hinglish.")
    add(tools.eval_testset, "eval_testset",
        "Evaluate the Python scorer on app/src/test/resources/scoring_testset.csv. Needs only Python.")
    add(tools.project_overview, "project_overview",
        "Repo briefing: version, git branch and status, the task board, and the top of the README.")
    add(tools.list_features, "list_features",
        "List ScamShield features, what each one does, and the source files that implement it.")
    add(tools.read_file, "read_file",
        "Read a text file inside the ScamShield repo, with optional 1-based offset and line limit. "
        "Paths outside the repo or under .git are refused.")
    add(tools.search_code, "search_code",
        "Search repo source for a regex/text query. Restricted to the ScamShield repo root.")
    add(tools.task_board, "task_board",
        "Read the shared feature-claim board in docs/TASKS.md. Read-only.")
    add(tools.handoff_note, "handoff_note",
        "Show or draft a handoff note. On the remote server this does not write or commit files.")
    add(tools.git_status, "git_status",
        "Read-only git status of this clone. Never commits or pushes.")
    add(tools.git_log, "git_log",
        "Read-only git log of this clone (default 15 commits). Never commits or pushes.")
    add(tools.refresh_repo, "refresh_repo",
        "git fetch + fast-forward this clone from origin. Updates the server's copy only. Never pushes.")
    add(tools.run_tests, "run_tests",
        "Run Android unit tests (./gradlew testDebugUnitTest). Needs JDK 17+ and the Android SDK, and about 4 GB RAM.")
    add(tools.lint, "lint",
        "Run Android lint (./gradlew lintDebug). Needs JDK 17+ and the Android SDK.")
    add(tools.build_apk, "build_apk",
        "Build the debug APK (./gradlew assembleDebug) and return its path. Needs JDK 17+ and the Android SDK.")
    add(tools.start_android_job, "start_android_job",
        "Start a GitHub Actions job: kind=tests, lint, apk, emulator, or all. "
        "Needs GITHUB_TOKEN. Use this when the cloud host does not have enough RAM for Gradle. "
        "Then poll android_job_status.")
    add(tools.run_emulator, "run_emulator",
        "Start an Android emulator test. If this host has no KVM, dispatches "
        ".github/workflows/mcp-android.yml on a GitHub-hosted Linux runner that does. "
        "Needs GITHUB_TOKEN. Then poll android_job_status.")
    add(tools.android_job_status, "android_job_status",
        "Check a GitHub Actions job started by run_emulator or start_android_job. Pass run_id.")

    if not settings.is_remote:
        add(tools.retrain_model, "retrain_model",
            "Retrain the message or news model. confirm=false writes a candidate under ml/results/ "
            "and leaves app assets unchanged.")
        add(tools.git_pull, "git_pull",
            "Fetch and git pull --rebase origin main. Only works on main. Local stdio only.")
        add(tools.claim_feature, "claim_feature",
            "Claim a feature in docs/TASKS.md before you edit (owner + files). Local stdio only.")
        add(tools.release_feature, "release_feature",
            "Mark a claimed feature done and append a handoff note. Local stdio only. Does not push.")
        add(tools.commit_changes, "commit_changes",
            "Run tests, commit the listed files on main, then pull --rebase. Never pushes. Local stdio only.")

    return mcp


# ASGI middleware: require Authorization: Bearer <token> on every HTTP path
# except /health (for the host's health check). Not Starlette BaseHTTPMiddleware —
# that can break Streamable HTTP streaming.
class BearerTokenMiddleware:
    def __init__(self, app, token: str):
        self.app = app
        self.token = token

    async def __call__(self, scope, receive, send):
        if scope["type"] != "http":
            await self.app(scope, receive, send)
            return
        path = scope.get("path") or ""
        method = (scope.get("method") or "GET").upper()
        if path in {"/health", "/healthz"} or method == "OPTIONS":
            if path in {"/health", "/healthz"} and method == "GET":
                body = b'{"ok":true,"service":"scamshield-mcp"}'
                await send({
                    "type": "http.response.start",
                    "status": 200,
                    "headers": [
                        (b"content-type", b"application/json"),
                        (b"content-length", str(len(body)).encode()),
                    ],
                })
                await send({"type": "http.response.body", "body": body})
                return
            await self.app(scope, receive, send)
            return

        headers = {k.decode("latin1").lower(): v.decode("latin1") for k, v in scope.get("headers") or []}
        auth = headers.get("authorization", "")
        expected = "Bearer " + self.token
        # hmac.compare_digest requires equal-length strings; reject quickly otherwise.
        ok = (len(auth) == len(expected)) and hmac.compare_digest(auth, expected)
        if not ok:
            body = b'{"ok":false,"error":"unauthorized"}'
            await send({
                "type": "http.response.start",
                "status": 401,
                "headers": [
                    (b"content-type", b"application/json"),
                    (b"content-length", str(len(body)).encode()),
                    (b"www-authenticate", b'Bearer realm="ScamShield MCP"'),
                ],
            })
            await send({"type": "http.response.body", "body": body})
            return
        await self.app(scope, receive, send)


def _http_app(mcp: FastMCP, token: str):
    # Prefer the SDK helper; fall back if the name differs across 1.x versions.
    if hasattr(mcp, "streamable_http_app"):
        inner = mcp.streamable_http_app()
    elif hasattr(mcp, "http_app"):
        inner = mcp.http_app()
    else:
        raise RuntimeError("This mcp SDK has no streamable_http_app(); upgrade mcp>=1.28,<2")
    return BearerTokenMiddleware(inner, token)


def run_http(settings) -> None:
    if not settings.token:
        log.error(
            "HTTP mode requires %s to be set to a long random secret. "
            "Refusing to start with an open server.",
            TOKEN_ENV,
        )
        sys.exit(2)
    import uvicorn

    mcp = build_mcp(settings)
    # Build the Streamable HTTP Starlette app (creates session_manager + lifespan).
    inner = mcp.streamable_http_app()
    app = BearerTokenMiddleware(inner, settings.token)
    log.info(
        "ScamShield MCP HTTP on %s:%s/mcp (cloud tools only; token required)",
        settings.host,
        settings.port,
    )

    # Lifespan (session manager) is on the inner Starlette app. The bearer
    # wrapper forwards non-HTTP scopes, so uvicorn will start it correctly.
    uvicorn.run(app, host=settings.host, port=settings.port, log_level="info")


def main(argv: list[str] | None = None) -> None:
    parser = argparse.ArgumentParser(description="ScamShield MCP server")
    parser.add_argument("--http", action="store_true", help="Serve Streamable HTTP (cloud / custom connector)")
    parser.add_argument("--stdio", action="store_true", help="Serve stdio (default)")
    args = parser.parse_args(argv)

    env_transport = os.environ.get("SCAMSHIELD_TRANSPORT", "").strip().lower()
    use_http = args.http or env_transport in {"http", "streamable-http", "streamable_http"}
    settings = load_settings("http" if use_http else "stdio")

    if use_http:
        run_http(settings)
        return

    mcp = build_mcp(settings)
    mcp.run()


if __name__ == "__main__":
    main()
