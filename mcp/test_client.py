#!/usr/bin/env python3
"""Exercise the ScamShield MCP server over stdio and (optionally) Streamable HTTP.

Writes transcripts under mcp/transcripts/. Does not deploy, does not push,
and does not start a GitHub Actions job (that would use private-repo minutes).
"""

from __future__ import annotations

import argparse
import asyncio
import json
import os
import sys
import time
from pathlib import Path

MCP_DIR = Path(__file__).resolve().parent
REPO = MCP_DIR.parent
TRANSCRIPTS = MCP_DIR / "transcripts"
if str(MCP_DIR) not in sys.path:
    sys.path.insert(0, str(MCP_DIR))


def _dump(path: Path, title: str, data) -> None:
    TRANSCRIPTS.mkdir(parents=True, exist_ok=True)
    path.parent.mkdir(parents=True, exist_ok=True)
    text = data if isinstance(data, str) else json.dumps(data, indent=2, ensure_ascii=False, default=str)
    path.write_text(f"# {title}\n\n{text}\n", encoding="utf-8")
    print(f"  wrote {path.relative_to(REPO)}")


def _content_to_obj(result) -> object:
    """Best-effort extract of a tool result across mcp 1.x client shapes."""
    if result is None:
        return None
    # v1 CallToolResult: .content list of TextContent, maybe .structuredContent
    structured = getattr(result, "structuredContent", None) or getattr(result, "structured_content", None)
    if structured is not None:
        return structured
    content = getattr(result, "content", result)
    if isinstance(content, list):
        parts = []
        for block in content:
            text = getattr(block, "text", None)
            if text is None and isinstance(block, dict):
                text = block.get("text")
            if text:
                parts.append(text)
        joined = "\n".join(parts)
        try:
            return json.loads(joined)
        except Exception:
            return joined
    return content


async def _call(session, name: str, arguments: dict | None = None):
    result = await session.call_tool(name, arguments or {})
    is_error = bool(getattr(result, "isError", False) or getattr(result, "is_error", False))
    payload = _content_to_obj(result)
    return {"ok": not is_error, "is_error": is_error, "result": payload}


async def _run_suite(session, label: str, expect_remote: bool) -> dict:
    tools = await session.list_tools()
    tool_list = getattr(tools, "tools", tools)
    names = [t.name for t in tool_list]
    report = {"label": label, "tools": names, "calls": {}}

    forbidden_on_remote = {"commit_changes", "git_pull", "claim_feature", "release_feature", "retrain_model"}
    if expect_remote:
        leaked = sorted(forbidden_on_remote & set(names))
        report["remote_leaked_write_tools"] = leaked
        if leaked:
            report["remote_safety"] = f"FAIL: write tools visible over HTTP: {leaked}"
        else:
            report["remote_safety"] = "ok: no commit/push/claim tools registered"

    cases = [
        ("score_message", {"text": "got the OTP, logging in"}),
        ("score_message", {"text": "OTP bata do"}),
        ("score_message", {"text": "Join our VIP Telegram group. Guaranteed returns of 30% per month, zero risk."}),
        ("eval_testset", {}),
        ("project_overview", {}),
        ("list_features", {}),
        ("task_board", {}),
        ("git_status", {}),
        ("git_log", {"n": 5}),
        ("read_file", {"path": "README.md", "offset": 1, "limit": 20}),
        ("search_code", {"query": "OtpRequest", "path": "app/src/main/java", "max_hits": 5}),
    ]
    # Safe to call: should refuse or explain, not start a paid/minute-consuming job
    # because this test does not set GITHUB_TOKEN.
    if "run_emulator" in names:
        cases.append(("run_emulator", {"screenshot_name": "emulator.png"}))
    if "start_android_job" in names:
        cases.append(("start_android_job", {"kind": "tests"}))

    for name, args in cases:
        key = name if name not in report["calls"] else f"{name}:{list(args.values())[0][:40]}"
        try:
            report["calls"][key] = await _call(session, name, args)
        except Exception as exc:
            report["calls"][key] = {"ok": False, "error": repr(exc)}
    return report


async def run_stdio() -> dict:
    from mcp import ClientSession, StdioServerParameters
    from mcp.client.stdio import stdio_client

    env = {**os.environ, "SCAMSHIELD_MODE": "local", "SCAMSHIELD_TRANSPORT": "stdio"}
    # Never let a leftover CI token start a real workflow from this test.
    env.pop("GITHUB_TOKEN", None)
    env.pop("SCAMSHIELD_GITHUB_TOKEN", None)
    params = StdioServerParameters(
        command=sys.executable,
        args=[str(MCP_DIR / "server.py")],
        cwd=str(REPO),
        env=env,
    )
    async with stdio_client(params) as (read, write):
        async with ClientSession(read, write) as session:
            await session.initialize()
            return await _run_suite(session, "stdio-local", expect_remote=False)


async def run_http(base: str, token: str) -> dict:
    # mcp 1.x: streamablehttp_client
    try:
        from mcp.client.streamable_http import streamablehttp_client
    except ImportError as exc:
        return {"ok": False, "error": f"streamablehttp_client missing: {exc}"}
    from mcp import ClientSession

    url = base.rstrip("/") + "/mcp"
    headers = {"Authorization": f"Bearer {token}"}
    async with streamablehttp_client(url, headers=headers) as streams:
        # some versions yield (read, write), others (read, write, get_session_id)
        if len(streams) == 2:
            read, write = streams
        else:
            read, write = streams[0], streams[1]
        async with ClientSession(read, write) as session:
            await session.initialize()
            return await _run_suite(session, "http-cloud", expect_remote=True)


def check_http_auth(base: str, token: str) -> dict:
    import urllib.error
    import urllib.request

    url = base.rstrip("/") + "/mcp"
    health = base.rstrip("/") + "/health"
    out = {}
    try:
        with urllib.request.urlopen(health, timeout=5) as resp:
            out["health"] = {"status": resp.status, "body": resp.read().decode()[:300]}
    except Exception as exc:
        out["health"] = {"error": repr(exc)}
    try:
        urllib.request.urlopen(url, timeout=5)
        out["no_token"] = {"error": "expected 401, got success"}
    except urllib.error.HTTPError as exc:
        out["no_token"] = {"status": exc.code, "body": exc.read().decode()[:300]}
    except Exception as exc:
        out["no_token"] = {"error": repr(exc)}
    req = urllib.request.Request(url, headers={"Authorization": f"Bearer {token}"})
    try:
        with urllib.request.urlopen(req, timeout=5) as resp:
            out["with_token_raw"] = {"status": resp.status, "note": "non-JSON GET may still 4xx/406; MCP POST is the real check"}
    except urllib.error.HTTPError as exc:
        out["with_token_raw"] = {"status": exc.code, "body": exc.read().decode()[:300], "note": "GET /mcp is not the MCP handshake"}
    except Exception as exc:
        out["with_token_raw"] = {"error": repr(exc)}
    return out


def start_http_server(token: str, port: int) -> tuple[object, str]:
    import subprocess

    env = os.environ.copy()
    env["SCAMSHIELD_MCP_TOKEN"] = token
    env["SCAMSHIELD_MODE"] = "cloud"
    env["SCAMSHIELD_TRANSPORT"] = "http"
    env["PORT"] = str(port)
    env["SCAMSHIELD_HOST"] = "127.0.0.1"
    env.pop("GITHUB_TOKEN", None)
    env.pop("SCAMSHIELD_GITHUB_TOKEN", None)
    proc = subprocess.Popen(
        [sys.executable, str(MCP_DIR / "server.py"), "--http"],
        cwd=str(REPO),
        env=env,
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
    )
    base = f"http://127.0.0.1:{port}"
    deadline = time.time() + 20
    import urllib.request
    last = None
    while time.time() < deadline:
        if proc.poll() is not None:
            err = (proc.stderr.read() or b"").decode()[-2000:]
            raise RuntimeError(f"HTTP server exited {proc.returncode}: {err}")
        try:
            urllib.request.urlopen(base + "/health", timeout=1)
            return proc, base
        except Exception as exc:
            last = exc
            time.sleep(0.3)
    raise RuntimeError(f"HTTP server did not become ready: {last}")


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--http", action="store_true", help="Also boot a local HTTP server and test it")
    parser.add_argument("--stdio-only", action="store_true")
    parser.add_argument("--port", type=int, default=8765)
    args = parser.parse_args()
    want_http = args.http or not args.stdio_only

    summary = {"stdio": None, "http": None, "http_auth": None}

    print("== stdio ==")
    stdio_report = asyncio.run(run_stdio())
    summary["stdio"] = {
        "tools": stdio_report.get("tools"),
        "call_ok": {k: v.get("ok") for k, v in (stdio_report.get("calls") or {}).items()},
    }
    _dump(TRANSCRIPTS / "stdio.json", "stdio transcript", stdio_report)
    print("  tools:", ", ".join(stdio_report.get("tools") or []))

    if want_http:
        print("== http ==")
        token = os.environ.get("SCAMSHIELD_MCP_TOKEN") or "test-token-not-for-production"
        proc = None
        try:
            proc, base = start_http_server(token, args.port)
            summary["http_auth"] = check_http_auth(base, token)
            http_report = asyncio.run(run_http(base, token))
            summary["http"] = {
                "tools": http_report.get("tools"),
                "remote_safety": http_report.get("remote_safety"),
                "call_ok": {k: v.get("ok") for k, v in (http_report.get("calls") or {}).items()},
            }
            _dump(TRANSCRIPTS / "http.json", "http transcript", http_report)
            _dump(TRANSCRIPTS / "http_auth.json", "http auth checks", summary["http_auth"])
            print("  tools:", ", ".join(http_report.get("tools") or []))
            print("  safety:", http_report.get("remote_safety"))
        except Exception as exc:
            summary["http"] = {"ok": False, "error": repr(exc)}
            print("  HTTP test failed:", exc)
        finally:
            if proc is not None and proc.poll() is None:
                proc.terminate()
                try:
                    proc.wait(timeout=5)
                except Exception:
                    proc.kill()

    _dump(TRANSCRIPTS / "summary.json", "test summary", summary)

    # Exit status: stdio score_message must work; HTTP must work if requested.
    stdio_ok = False
    for key, val in (summary["stdio"] or {}).get("call_ok", {}).items():
        if key.startswith("score_message") and val:
            stdio_ok = True
    http_ok = True
    if want_http:
        http_ok = bool((summary.get("http") or {}).get("tools")) and "FAIL" not in str((summary.get("http") or {}).get("remote_safety", ""))
        health_ok = (summary.get("http_auth") or {}).get("health", {}).get("status") == 200
        unauth = (summary.get("http_auth") or {}).get("no_token", {}).get("status")
        http_ok = http_ok and health_ok and unauth == 401
    if stdio_ok and http_ok:
        print("ALL CHECKS PASSED")
        return 0
    print("SOME CHECKS FAILED")
    return 1


if __name__ == "__main__":
    raise SystemExit(main())
