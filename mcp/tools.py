"""Implementations of the ScamShield MCP tools (no network posting, no force-push, no delete)."""

from __future__ import annotations

import csv
import io
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

from features import FEATURES
from paths import (
    REPO_ROOT,
    detect_android_sdk,
    detect_java_home,
    ensure_local_properties,
    gradle_env,
    gradle_wrapper,
    iter_source_files,
    safe_under_repo,
)
from scorer import analyze, evaluate_testset, load_model, reload_models
from tasks import TASKS_PATH, conflicts_with, normalize_files, now_ist, parse as parse_tasks, write as write_tasks

# Output caps so a tool result stays readable in a chat.
_TAIL = 80
_MAX_CHARS = 12000


def _clip(text: str, max_chars: int = _MAX_CHARS, tail: int = _TAIL) -> str:
    text = text or ""
    if len(text) <= max_chars:
        return text
    lines = text.splitlines()
    keep = lines[-tail:] if len(lines) > tail else lines
    return f"[...truncated, showing last {len(keep)} lines...]\n" + "\n".join(keep)


def _run(cmd: list[str], cwd: Path | None = None, timeout: int = 300, env: dict | None = None) -> dict:
    try:
        proc = subprocess.run(
            cmd,
            cwd=str(cwd or REPO_ROOT),
            env=env,
            text=True,
            capture_output=True,
            timeout=timeout,
        )
        out = (proc.stdout or "") + (("\n" + proc.stderr) if proc.stderr else "")
        return {
            "ok": proc.returncode == 0,
            "exit_code": proc.returncode,
            "command": cmd,
            "output": _clip(out),
        }
    except FileNotFoundError as exc:
        return {"ok": False, "exit_code": None, "command": cmd, "error": f"Command not found: {exc}"}
    except subprocess.TimeoutExpired as exc:
        out = (exc.stdout or "") + (("\n" + exc.stderr) if exc.stderr else "")
        if isinstance(out, bytes):
            out = out.decode("utf-8", "replace")
        return {
            "ok": False,
            "exit_code": None,
            "command": cmd,
            "error": f"Timed out after {timeout}s",
            "output": _clip(out),
        }


def _git(args: list[str], timeout: int = 60) -> dict:
    return _run(["git", *args], cwd=REPO_ROOT, timeout=timeout)


def _current_branch() -> str:
    r = _git(["rev-parse", "--abbrev-ref", "HEAD"])
    return (r.get("output") or "").strip() if r["ok"] else ""


def _require_main(action: str) -> dict | None:
    branch = _current_branch()
    if branch == "main":
        return None
    return {
        "ok": False,
        "error": (
            f"{action} is only allowed on main (current branch is {branch or 'unknown'}). "
            "Grok Bot and Claude Code share main, split by feature. "
            "Switch to main, run git_pull, then claim a feature before editing."
        ),
        "branch": branch,
    }


# ---------------------------------------------------------------------------
# Scoring / ML
# ---------------------------------------------------------------------------
def score_message(text: str) -> dict:
    if text is None:
        return {"ok": False, "error": "text is required"}
    model = load_model()
    result = analyze(str(text), model=model if model is not None else None)
    out = result.to_dict()
    out["ok"] = True
    out["model_loaded"] = model is not None
    out["note"] = (
        "Scored with a Python port of ScamDetector.kt + assets/scam_model.json "
        "(same rules and thresholds as the app: LOW < 40, MEDIUM 40–69, HIGH ≥ 70)."
    )
    return out


def eval_testset() -> dict:
    ev = evaluate_testset()
    compact = {"ok": True, "total": ev["total"], "note": "Metrics match TestSet.kt (Python port of the app scorer)."}
    for name in ("dev", "holdout", "all"):
        m = ev[name]
        compact[name] = {
            "summary": m["summary"],
            "normal": m["normal"],
            "scam": m["scam"],
            "fpr_warn": round(m["fpr_warn"], 4),
            "fpr_high": round(m["fpr_high"], 4),
            "recall_high": round(m["recall_high"], 4),
            "recall_warn": round(m["recall_warn"], 4),
            "f1_high": round(m["f1_high"], 4),
            "f1_warn": round(m["f1_warn"], 4),
            "mistake_count": len(m["mistakes"]),
            "mistakes": m["mistakes"][:25],
        }
    return compact


def retrain_model(which: str = "message", confirm: bool = False) -> dict:
    which = (which or "message").strip().lower()
    if which not in {"message", "news"}:
        return {"ok": False, "error": "which must be 'message' or 'news'"}
    results_dir = REPO_ROOT / "ml" / "results"
    results_dir.mkdir(parents=True, exist_ok=True)

    if which == "message":
        return _retrain_message(confirm, results_dir)
    return _retrain_news(confirm, results_dir)


def _retrain_message(confirm: bool, results_dir: Path) -> dict:
    ml_dir = REPO_ROOT / "ml"
    if str(ml_dir) not in sys.path:
        sys.path.insert(0, str(ml_dir))
    try:
        import common  # type: ignore
    except ImportError as exc:
        return {"ok": False, "error": f"Cannot import ml/common.py ({exc}). Install scikit-learn, pandas and numpy."}

    asset = REPO_ROOT / "app" / "src" / "main" / "assets" / "scam_model.json"
    candidate = results_dir / "scam_model.candidate.json"
    target = asset if confirm else candidate
    try:
        df = common.load_sentences()
        texts, labels = common.training_calls(df)
        vec, clf = common.train_baseline(texts, labels)
        size = common.export_baseline(vec, clf, target)
    except Exception as exc:
        return {"ok": False, "error": f"Training failed: {exc}"}

    # Score the app test set with the new weights without touching the in-memory default
    # unless confirm=true (then reload the shipped model).
    from scorer import ScamModel, evaluate_testset as ev
    new_model = ScamModel.from_path(target)
    metrics = ev(model=new_model)
    if confirm:
        reload_models()
    return {
        "ok": True,
        "which": "message",
        "overwrote_assets": bool(confirm),
        "output_path": str(target),
        "size_mb": round(size, 3),
        "trained_on_calls": len(texts),
        "testset": {k: metrics[k]["summary"] for k in ("dev", "holdout", "all")},
        "note": (
            "Wrote app/src/main/assets/scam_model.json."
            if confirm
            else "Assets were NOT changed. Re-run with confirm=true to install this candidate as the app model."
        ),
    }


def _retrain_news(confirm: bool, results_dir: Path) -> dict:
    asset = REPO_ROOT / "app" / "src" / "main" / "assets" / "trend_model.json"
    script = REPO_ROOT / "ml" / "train_trend_model.py"
    if not script.exists():
        return {"ok": False, "error": f"Missing {script}"}
    backup = None
    if asset.exists():
        fd, tmp = tempfile.mkstemp(prefix="trend_model_backup_", suffix=".json")
        os.close(fd)
        shutil.copy2(asset, tmp)
        backup = Path(tmp)
    try:
        result = _run([sys.executable, str(script)], cwd=REPO_ROOT / "ml", timeout=180)
        if not result["ok"]:
            if backup and asset.exists():
                shutil.copy2(backup, asset)
            return {"ok": False, "which": "news", "error": "train_trend_model.py failed", **result}
        stdout = result.get("output") or ""
        candidate = results_dir / "trend_model.candidate.json"
        if asset.exists():
            if confirm:
                dest = str(asset)
            else:
                shutil.copy2(asset, candidate)
                if backup:
                    shutil.copy2(backup, asset)
                dest = str(candidate)
        else:
            dest = None
        acc = None
        m = re.search(r"Held-out accuracy:\s*([0-9.]+)", stdout)
        if m:
            acc = float(m.group(1))
        return {
            "ok": True,
            "which": "news",
            "overwrote_assets": bool(confirm),
            "output_path": dest,
            "held_out_accuracy": acc,
            "log": _clip(stdout, 4000, 40),
            "note": (
                "Wrote app/src/main/assets/trend_model.json."
                if confirm
                else "Assets were NOT changed. Re-run with confirm=true to install this candidate."
            ),
        }
    finally:
        if backup and backup.exists():
            backup.unlink()


# ---------------------------------------------------------------------------
# Gradle
# ---------------------------------------------------------------------------
def _jdk_ready() -> dict:
    java = detect_java_home()
    sdk = detect_android_sdk()
    missing = []
    if not java:
        missing.append("JDK 17+ (set JAVA_HOME)")
    if not sdk:
        missing.append("Android SDK (set ANDROID_HOME, or create local.properties with sdk.dir=...)")
    if missing:
        return {
            "ok": False,
            "error": "Gradle tools need " + " and ".join(missing) + ".",
            "hint": "score_message, eval_testset and retrain_model work with only Python.",
        }
    ensure_local_properties()
    return {"ok": True, "java_home": str(java), "android_sdk": str(sdk)}


def _gradle(task: str, timeout: int = 600) -> dict:
    ready = _jdk_ready()
    if not ready["ok"]:
        return ready
    cmd = gradle_wrapper() + ["--no-daemon", task]
    result = _run(cmd, cwd=REPO_ROOT, timeout=timeout, env=gradle_env())
    result["task"] = task
    result["java_home"] = ready["java_home"]
    return result


def run_tests() -> dict:
    result = _gradle("testDebugUnitTest", timeout=600)
    if "output" in result:
        # Pull the useful summary lines if present.
        summary = []
        for line in (result["output"] or "").splitlines():
            if re.search(r"BUILD (SUCCESSFUL|FAILED)|tests? completed|FAILED|There were failing", line, re.I):
                summary.append(line.strip())
        result["summary"] = summary[-15:]
    return result


def lint() -> dict:
    result = _gradle("lintDebug", timeout=600)
    # Try to attach the lint text report if Gradle wrote one.
    for candidate in (
        REPO_ROOT / "app" / "build" / "reports" / "lint-results-debug.txt",
        REPO_ROOT / "app" / "build" / "reports" / "lint-results-debug.html",
    ):
        if candidate.suffix == ".txt" and candidate.exists():
            text = candidate.read_text(encoding="utf-8", errors="replace")
            result["lint_report"] = _clip(text, 8000, 60)
            break
    return result


def build_apk() -> dict:
    result = _gradle("assembleDebug", timeout=900)
    apk = REPO_ROOT / "app" / "build" / "outputs" / "apk" / "debug" / "app-debug.apk"
    result["apk_path"] = str(apk) if apk.exists() else None
    result["apk_exists"] = apk.exists()
    if apk.exists():
        result["apk_size_mb"] = round(apk.stat().st_size / 1e6, 2)
    return result


# ---------------------------------------------------------------------------
# Project / files
# ---------------------------------------------------------------------------
def project_overview() -> dict:
    readme = (REPO_ROOT / "README.md").read_text(encoding="utf-8")
    # First ~40 non-empty lines as a short briefing.
    briefing = "\n".join(readme.splitlines()[:50])
    version = ""
    gradle = REPO_ROOT / "app" / "build.gradle.kts"
    if gradle.exists():
        m = re.search(r'versionName\s*=\s*"([^"]+)"', gradle.read_text(encoding="utf-8"))
        if m:
            version = m.group(1)
    branch = _current_branch()
    head = _git(["log", "-1", "--format=%h %s"])
    status = _git(["status", "-sb"])
    board = parse_tasks()
    return {
        "ok": True,
        "repo": str(REPO_ROOT),
        "version_name": version,
        "branch": branch,
        "head": (head.get("output") or "").strip(),
        "git_status": (status.get("output") or "").strip(),
        "task_board": board,
        "briefing": briefing,
        "workflow": (
            "Grok Bot and Claude Code both work on main, split by feature. "
            "git_pull → claim_feature → edit only your files → run_tests → "
            "commit_changes (tests must pass) → tell Esper before any push. "
            "No force-push, no deleting branches."
        ),
    }


def list_features() -> dict:
    return {"ok": True, "count": len(FEATURES), "features": FEATURES}


def read_file(path: str, offset: int = 1, limit: int = 200) -> dict:
    try:
        resolved = safe_under_repo(path)
    except ValueError as exc:
        return {"ok": False, "error": str(exc)}
    if not resolved.exists():
        return {"ok": False, "error": f"File not found: {path}"}
    if not resolved.is_file():
        return {"ok": False, "error": f"Not a file: {path}"}
    if resolved.stat().st_size > 2_000_000:
        return {"ok": False, "error": "File is larger than 2 MB; open it in an editor instead."}
    try:
        text = resolved.read_text(encoding="utf-8")
    except UnicodeDecodeError:
        return {"ok": False, "error": "File is not UTF-8 text."}
    lines = text.splitlines()
    offset = max(1, int(offset or 1))
    limit = max(1, min(int(limit or 200), 400))
    chunk = lines[offset - 1:offset - 1 + limit]
    numbered = [f"{i+offset:>5}|{line}" for i, line in enumerate(chunk)]
    rel = resolved.relative_to(REPO_ROOT)
    return {
        "ok": True,
        "path": str(rel).replace("\\", "/"),
        "total_lines": len(lines),
        "offset": offset,
        "returned": len(chunk),
        "content": "\n".join(numbered),
    }


def search_code(query: str, path: str = "", max_hits: int = 40) -> dict:
    if not query:
        return {"ok": False, "error": "query is required"}
    max_hits = max(1, min(int(max_hits or 40), 80))
    try:
        root = safe_under_repo(path) if path else REPO_ROOT
    except ValueError as exc:
        return {"ok": False, "error": str(exc)}

    rg = shutil.which("rg")
    hits: list[dict] = []
    if rg:
        cmd = [rg, "-n", "--hidden", "--glob", "!.git", "--glob", "!build",
               "--glob", "!.gradle", "--glob", "!*.apk", "-m", "3", query, str(root)]
        result = _run(cmd, cwd=REPO_ROOT, timeout=30)
        # rg exit 1 = no matches, not an error
        body = result.get("output") or ""
        if result.get("exit_code") not in (0, 1) and result.get("ok") is False and "Timed out" in (result.get("error") or ""):
            return {"ok": False, "error": result.get("error"), "output": body}
        for line in body.splitlines():
            # path:line:text
            m = re.match(r"^(.*?):(\d+):(.*)$", line)
            if not m:
                continue
            try:
                rel = Path(m.group(1)).resolve().relative_to(REPO_ROOT)
            except Exception:
                rel = Path(m.group(1))
            hits.append({"file": str(rel).replace("\\", "/"), "line": int(m.group(2)), "text": m.group(3)[:300]})
            if len(hits) >= max_hits:
                break
    else:
        try:
            pat = re.compile(query, re.I)
        except re.error as exc:
            return {"ok": False, "error": f"Invalid regex: {exc}"}
        sub = path or None
        for fp in iter_source_files(sub):
            if fp.suffix.lower() in {".png", ".jpg", ".jpeg", ".gif", ".webp", ".apk", ".jar", ".zip"}:
                continue
            # Skip huge model JSON line-scans except to note the file name if it matches
            try:
                if fp.stat().st_size > 1_500_000:
                    continue
                text = fp.read_text(encoding="utf-8", errors="ignore")
            except OSError:
                continue
            rel = fp.relative_to(REPO_ROOT)
            file_hits = 0
            for i, line in enumerate(text.splitlines(), 1):
                if pat.search(line):
                    hits.append({"file": str(rel).replace("\\", "/"), "line": i, "text": line[:300]})
                    file_hits += 1
                    if file_hits >= 3 or len(hits) >= max_hits:
                        break
            if len(hits) >= max_hits:
                break
    return {"ok": True, "query": query, "hits": hits, "count": len(hits)}


# ---------------------------------------------------------------------------
# Git workflow on main
# ---------------------------------------------------------------------------
def git_pull() -> dict:
    blocked = _require_main("git_pull")
    if blocked:
        return blocked
    fetch = _git(["fetch", "origin"], timeout=120)
    if not fetch["ok"]:
        return {"ok": False, "step": "fetch", **fetch}
    pull = _git(["pull", "--rebase", "origin", "main"], timeout=120)
    status = _git(["status", "-sb"])
    log = _git(["log", "-1", "--format=%h %s"])
    return {
        "ok": pull["ok"],
        "branch": "main",
        "fetch_ok": fetch["ok"],
        "pull": _clip(pull.get("output") or pull.get("error") or "", 4000, 40),
        "status": (status.get("output") or "").strip(),
        "head": (log.get("output") or "").strip(),
        "error": None if pull["ok"] else (pull.get("error") or pull.get("output")),
    }


def claim_feature(feature: str, owner: str, files, notes: str = "") -> dict:
    feature = (feature or "").strip()
    owner = (owner or "").strip()
    file_list = normalize_files(files)
    if not feature or not owner or not file_list:
        return {"ok": False, "error": "feature, owner and files are all required."}
    branch = _current_branch()
    board = parse_tasks()
    conflicts = conflicts_with(file_list, owner, board)
    if conflicts:
        return {
            "ok": False,
            "error": "Those files overlap an in-progress feature owned by someone else.",
            "conflicts": conflicts,
        }
    # Update an existing claim by the same owner+feature, otherwise add a row.
    updated = False
    for row in board["in_progress"]:
        if row["feature"].lower() == feature.lower() and row["owner"].lower() == owner.lower():
            merged = list(row["files"])
            for f in file_list:
                if f not in merged:
                    merged.append(f)
            row["files"] = merged
            if notes:
                row["notes"] = notes
            updated = True
            break
    if not updated:
        # Same feature name claimed by a different owner?
        for row in board["in_progress"]:
            if row["feature"].lower() == feature.lower():
                return {
                    "ok": False,
                    "error": f"Feature {feature!r} is already claimed by {row['owner']}.",
                }
        board["in_progress"].append({
            "feature": feature,
            "owner": owner,
            "files": file_list,
            "started": now_ist(),
            "notes": notes or "",
        })
    write_tasks(board)
    warning = None
    if branch != "main":
        warning = (
            f"Claim written, but you are on branch {branch}, not main. "
            "The shared workflow is to work on main so the other assistant can see the claim after it is committed."
        )
    return {
        "ok": True,
        "updated": updated,
        "branch": branch,
        "warning": warning,
        "claim": {
            "feature": feature,
            "owner": owner,
            "files": file_list,
            "notes": notes or "",
        },
        "board": parse_tasks(),
        "next": (
            "Commit docs/TASKS.md (commit_changes) so the other assistant can see the claim, "
            "then edit only the files you listed."
        ),
    }


def release_feature(feature: str, owner: str, note: str = "") -> dict:
    feature = (feature or "").strip()
    owner = (owner or "").strip()
    if not feature or not owner:
        return {"ok": False, "error": "feature and owner are required."}
    board = parse_tasks()
    found = None
    keep = []
    for row in board["in_progress"]:
        if row["feature"].lower() == feature.lower() and row["owner"].lower() == owner.lower():
            found = row
        else:
            keep.append(row)
    if not found:
        return {"ok": False, "error": f"No in-progress claim for feature={feature!r} owner={owner!r}."}
    board["in_progress"] = keep
    handoff = (note or "").strip()
    board["done"].append({
        "feature": found["feature"],
        "owner": found["owner"],
        "ended": now_ist(),
        "handoff": handoff.replace("|", "/")[:200],
    })
    if handoff:
        stamp = now_ist()
        existing = board.get("handoff") or ""
        if existing.strip() in {"", "Nothing yet."}:
            existing = ""
        addition = f"### {stamp} — {owner} / {feature}\n\n{handoff}\n"
        board["handoff"] = (existing.rstrip() + "\n\n" + addition).strip() + "\n"
    write_tasks(board)
    return {
        "ok": True,
        "released": found,
        "board": parse_tasks(),
        "next": "Commit docs/TASKS.md so the handoff note is on main (do not push from this tool).",
    }


def _python_scorer_check() -> dict:
    """Fast pre-commit check: unit-style cases + test-set metric targets."""
    from scorer import OtpRequest
    failures = []
    for text in ("got the OTP, logging in", "OTP aaya kya?", "don't share OTP with anyone"):
        r = analyze(text)
        if r.level != "LOW":
            failures.append(f"expected LOW, got {r.level} {r.score} for {text!r}")
    for text in ("OTP bata do", "ओटीपी बताइए", "share the code you received"):
        r = analyze(text)
        if r.level != "HIGH":
            failures.append(f"expected HIGH, got {r.level} {r.score} for {text!r}")
    if OtpRequest.find("Never share your OTP with anyone") is not None:
        failures.append("warning text was treated as an OTP request")
    ev = evaluate_testset()
    allm, hold = ev["all"], ev["holdout"]
    checks = [
        (allm["fpr_warn"] <= 0.05, f"FPR(>=MED) {allm['fpr_warn']:.3f} > 0.05"),
        (allm["fpr_high"] <= 0.02, f"FPR(HIGH) {allm['fpr_high']:.3f} > 0.02"),
        (allm["recall_high"] >= 0.93, f"recall(HIGH) {allm['recall_high']:.3f} < 0.93"),
        (allm["f1_high"] >= 0.95, f"F1(HIGH) {allm['f1_high']:.3f} < 0.95"),
        (hold["f1_high"] >= 0.95, f"holdout F1(HIGH) {hold['f1_high']:.3f} < 0.95"),
    ]
    for ok, msg in checks:
        if not ok:
            failures.append(msg)
    return {
        "ok": not failures,
        "failures": failures,
        "summary": allm["summary"],
        "holdout": hold["summary"],
    }


def commit_changes(message: str, files) -> dict:
    """Stage the listed files and commit on main, after tests pass. Does not push."""
    blocked = _require_main("commit_changes")
    if blocked:
        return blocked
    message = (message or "").strip()
    file_list = normalize_files(files)
    if not message:
        return {"ok": False, "error": "A commit message is required."}
    if not file_list:
        return {"ok": False, "error": "List the files to commit (no catch-all add)."}

    rels = []
    for f in file_list:
        try:
            resolved = safe_under_repo(f)
        except ValueError as exc:
            return {"ok": False, "error": str(exc)}
        if not resolved.exists():
            return {"ok": False, "error": f"File not found: {f}"}
        rels.append(resolved.relative_to(REPO_ROOT).as_posix())

    # Tests first.
    py = _python_scorer_check()
    gradle_result = None
    touches_android = any(
        r.startswith("app/") or r.endswith(".gradle.kts") or r == "gradle.properties" or r.startswith("gradle/")
        for r in rels
    )
    if touches_android:
        gradle_result = run_tests()
        if not gradle_result.get("ok"):
            return {
                "ok": False,
                "error": "Tests failed; nothing was committed.",
                "python_check": py,
                "gradle": gradle_result,
            }
    if not py["ok"]:
        return {"ok": False, "error": "Python scorer check failed; nothing was committed.", "python_check": py}

    add = _git(["add", "--", *rels])
    if not add["ok"]:
        return {"ok": False, "error": "git add failed", **add}
    # Refuse to commit if nothing is staged
    staged = _git(["diff", "--cached", "--name-only"])
    staged_files = [l for l in (staged.get("output") or "").splitlines() if l.strip()]
    if not staged_files:
        return {"ok": False, "error": "Nothing is staged. Have these files actually changed?", "files": rels}

    commit = _git(["commit", "-m", message])
    if not commit["ok"]:
        return {"ok": False, "error": "git commit failed", **commit}

    pull = _git(["pull", "--rebase", "origin", "main"], timeout=120)
    log = _git(["log", "-1", "--format=%h %s"])
    return {
        "ok": pull["ok"],
        "committed": True,
        "commit": (log.get("output") or "").strip(),
        "python_check": py,
        "gradle": {"ran": gradle_result is not None, "ok": None if gradle_result is None else gradle_result.get("ok")},
        "rebase_on_main": pull["ok"],
        "rebase_output": _clip(pull.get("output") or "", 3000, 30),
        "pushed": False,
        "note": (
            "Commit is local only. This tool never pushes. "
            "Tell Esper and wait for go-ahead before git push origin main."
        ),
        "error": None if pull["ok"] else (
            "Commit succeeded but pull --rebase failed. Resolve any conflicts; do not force-push."
        ),
    }


# ---------------------------------------------------------------------------
# Read-only git, task board, GitHub Actions, emulator
# ---------------------------------------------------------------------------
def _refuse_if_remote(action: str) -> dict | None:
    try:
        from config import load_settings
        if load_settings().is_remote:
            return {
                "ok": False,
                "error": (
                    f"{action} is disabled on the remote/cloud MCP server. "
                    "Remote tools never git commit or git push. Do that from the PC stdio server "
                    "or from a terminal, and only push after Esper says so."
                ),
            }
    except Exception:
        pass
    return None


# Wrap the local-only write tools so a mis-registered remote server still cannot commit/push.
_commit_changes_impl = commit_changes
_git_pull_impl = git_pull


def commit_changes(message: str, files) -> dict:  # type: ignore[no-redef]
    blocked = _refuse_if_remote("commit_changes")
    if blocked:
        return blocked
    return _commit_changes_impl(message, files)


def git_pull() -> dict:  # type: ignore[no-redef]
    blocked = _refuse_if_remote("git_pull")
    if blocked:
        return blocked
    return _git_pull_impl()


def git_status() -> dict:
    branch = _current_branch()
    status = _git(["status", "-sb"])
    head = _git(["log", "-1", "--format=%h %ci %s"])
    return {
        "ok": status["ok"],
        "branch": branch,
        "head": (head.get("output") or "").strip(),
        "status": (status.get("output") or "").strip(),
        "error": None if status["ok"] else (status.get("error") or status.get("output")),
        "note": "Read-only. This tool never commits or pushes.",
    }


def git_log(n: int = 15) -> dict:
    n = max(1, min(int(n or 15), 50))
    log = _git(["log", f"-{n}", "--format=%h\t%ad\t%s", "--date=iso"])
    lines = []
    for raw in (log.get("output") or "").splitlines():
        if not raw.strip():
            continue
        parts = raw.split("\t", 2)
        if len(parts) == 3:
            lines.append({"sha": parts[0], "date": parts[1], "subject": parts[2]})
        else:
            lines.append({"raw": raw})
    return {
        "ok": log["ok"],
        "commits": lines,
        "error": None if log["ok"] else (log.get("error") or log.get("output")),
        "note": "Read-only. This tool never commits or pushes.",
    }


def task_board() -> dict:
    board = parse_tasks()
    return {"ok": True, "board": board, "note": "Read-only view of docs/TASKS.md."}


def handoff_note(note: str = "") -> dict:
    """Return (and optionally append, locally only) a handoff note. Never commits."""
    board = parse_tasks()
    note = (note or "").strip()
    if not note:
        return {"ok": True, "handoff": board.get("handoff") or "", "wrote": False}
    blocked = _refuse_if_remote("")
    # On the remote server we still *show* how to phrase the note, but we do not
    # write docs/TASKS.md, because that change would vanish on the next redeploy
    # and would otherwise look like a commit.
    from config import load_settings
    if load_settings().is_remote:
        return {
            "ok": True,
            "wrote": False,
            "handoff_to_commit_on_pc": note,
            "note": (
                "Remote mode did not change any files. Paste this handoff into docs/TASKS.md "
                "from the PC (stdio) workflow, then commit_changes. This server never git commits."
            ),
            "current_handoff": board.get("handoff") or "",
        }
    from tasks import now_ist, write as write_tasks
    stamp = now_ist()
    existing = board.get("handoff") or ""
    if existing.strip() in {"", "Nothing yet."}:
        existing = ""
    board["handoff"] = (existing.rstrip() + f"\n\n### {stamp}\n\n{note}\n").strip() + "\n"
    write_tasks(board)
    return {
        "ok": True,
        "wrote": True,
        "note": "Appended to docs/TASKS.md locally. Commit it yourself; this tool does not commit.",
        "board": parse_tasks(),
    }


def refresh_repo() -> dict:
    """git fetch + fast-forward the current branch from origin. Never pushes. Cloud-safe."""
    blocked = _require_main("refresh_repo")
    # In cloud we still want to update a clone even if it's not on main? Prefer main.
    fetch = _git(["fetch", "origin"], timeout=120)
    if not fetch["ok"]:
        return {"ok": False, "step": "fetch", **fetch}
    branch = _current_branch() or "main"
    # ff-only so we never rewrite history or create a merge commit automatically.
    ff = _git(["merge", "--ff-only", f"origin/{branch}"], timeout=60)
    if not ff["ok"]:
        # Try origin/main if the local branch has no upstream of the same name.
        ff = _git(["merge", "--ff-only", "origin/main"], timeout=60)
    status = git_status()
    return {
        "ok": ff["ok"],
        "branch": branch,
        "fetch": _clip(fetch.get("output") or "", 2000, 20),
        "update": _clip(ff.get("output") or ff.get("error") or "", 2000, 20),
        "status": status,
        "note": "Read-only update of this clone (fetch + fast-forward). Never pushes.",
    }


def kvm_available() -> bool:
    return Path("/dev/kvm").exists() and os.access("/dev/kvm", os.R_OK | os.W_OK)


def _github_api(method: str, path: str, body: dict | None = None, timeout: int = 60) -> dict:
    import json
    import urllib.error
    import urllib.request

    from config import load_settings
    s = load_settings()
    if not s.github_token:
        return {"ok": False, "error": "No GitHub token. Set GITHUB_TOKEN or SCAMSHIELD_GITHUB_TOKEN (never commit it)."}
    url = f"https://api.github.com{path}"
    data = None if body is None else json.dumps(body).encode("utf-8")
    req = urllib.request.Request(url, data=data, method=method)
    req.add_header("Authorization", f"Bearer {s.github_token}")
    req.add_header("Accept", "application/vnd.github+json")
    req.add_header("X-GitHub-Api-Version", "2022-11-28")
    if data is not None:
        req.add_header("Content-Type", "application/json")
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            raw = resp.read().decode("utf-8")
            payload = json.loads(raw) if raw else {}
            return {"ok": True, "status": resp.status, "data": payload}
    except urllib.error.HTTPError as exc:
        err = exc.read().decode("utf-8", "replace")
        return {"ok": False, "status": exc.code, "error": err[:2000]}
    except Exception as exc:
        return {"ok": False, "error": str(exc)}


def start_android_job(kind: str = "tests") -> dict:
    """Start a GitHub Actions workflow (KVM on ubuntu-latest) for tests, lint, apk, or emulator."""
    from config import load_settings
    kind = (kind or "tests").strip().lower()
    if kind not in {"tests", "lint", "apk", "emulator", "all"}:
        return {"ok": False, "error": "kind must be tests, lint, apk, emulator, or all"}
    s = load_settings()
    if not s.github_token:
        return {
            "ok": False,
            "error": "GitHub Actions is not configured on this server (no GITHUB_TOKEN).",
            "hint": (
                "Add a fine-grained or classic PAT with 'actions:write' and 'contents:read' "
                "as GITHUB_TOKEN in the host's secret store, never in the repo. "
                "The workflow file is .github/workflows/mcp-android.yml."
            ),
        }
    repo = s.github_repository
    started = _github_api(
        "POST",
        f"/repos/{repo}/actions/workflows/mcp-android.yml/dispatches",
        {"ref": s.github_ref, "inputs": {"job": kind}},
    )
    if not started["ok"]:
        return {"ok": False, "step": "dispatch", **started}
    # The dispatch API returns 204 with an empty body. Look up the new run.
    import time
    time.sleep(2)
    runs = _github_api(
        "GET",
        f"/repos/{repo}/actions/workflows/mcp-android.yml/runs?per_page=5&event=workflow_dispatch",
    )
    run = None
    if runs.get("ok"):
        items = (runs.get("data") or {}).get("workflow_runs") or []
        run = items[0] if items else None
    return {
        "ok": True,
        "kind": kind,
        "repository": repo,
        "ref": s.github_ref,
        "run_id": (run or {}).get("id"),
        "run_url": (run or {}).get("html_url"),
        "status": (run or {}).get("status"),
        "note": (
            "Job started on GitHub-hosted ubuntu-latest (KVM available for the emulator). "
            "Call android_job_status with the run_id. A unit-test job is often 5–10 minutes; "
            "an emulator screenshot job is often 15–25 minutes. This uses your included "
            "Actions minutes (private repos)."
        ),
    }


def android_job_status(run_id: str = "") -> dict:
    from config import load_settings
    s = load_settings()
    if not run_id:
        return {"ok": False, "error": "run_id is required (from start_android_job / run_emulator)."}
    repo = s.github_repository
    run = _github_api("GET", f"/repos/{repo}/actions/runs/{run_id}")
    if not run["ok"]:
        return run
    data = run.get("data") or {}
    arts = _github_api("GET", f"/repos/{repo}/actions/runs/{run_id}/artifacts")
    artifacts = []
    if arts.get("ok"):
        for a in (arts.get("data") or {}).get("artifacts") or []:
            artifacts.append({
                "name": a.get("name"),
                "size_bytes": a.get("size_in_bytes"),
                "expired": a.get("expired"),
                "download_via_api": f"/repos/{repo}/actions/artifacts/{a.get('id')}/zip",
            })
    return {
        "ok": True,
        "run_id": data.get("id"),
        "html_url": data.get("html_url"),
        "status": data.get("status"),
        "conclusion": data.get("conclusion"),
        "jobs_url": data.get("jobs_url"),
        "artifacts": artifacts,
        "note": "Screenshots and the APK, if requested, appear under artifacts when the job concludes.",
    }


def run_emulator(screenshot_name: str = "emulator.png") -> dict:
    """Run the Android emulator if this machine has KVM; otherwise start a GitHub Actions KVM job."""
    # 1) Local KVM (rare on PaaS; works on a bare-metal / KVM VM or this box).
    if kvm_available():
        emulator = shutil.which("emulator")
        adb = shutil.which("adb")
        if emulator and adb:
            return {
                "ok": False,
                "kvm": True,
                "error": (
                    "KVM is available on this machine, but a long-running local emulator session "
                    "is not started automatically from MCP (it can hang the server for many minutes). "
                    "Use start_android_job(kind='emulator') so GitHub Actions runs the device, "
                    "installs the debug APK, and uploads a screenshot as an artifact."
                ),
                "hint": "Call start_android_job with kind='emulator', then android_job_status.",
            }
        return {
            "ok": False,
            "kvm": True,
            "error": (
                "KVM is present but the Android emulator binary is not on PATH in this container. "
                "The supported path is GitHub Actions (start_android_job kind='emulator')."
            ),
        }

    # 2) GitHub Actions with KVM on ubuntu-latest — the reliable free route.
    started = start_android_job(kind="emulator")
    if started.get("ok"):
        started["kvm_on_this_host"] = False
        started["route"] = "github_actions"
        started["screenshot_note"] = (
            f"When the job finishes, the screenshot artifact is typically named emulator-screenshot "
            f"(requested file {screenshot_name}). Poll android_job_status."
        )
        return started

    return {
        "ok": False,
        "kvm_on_this_host": False,
        "error": (
            "This host cannot run the official Android emulator (KVM is missing or not accessible, which most "
            "PaaS Docker hosts and ARM VMs do not provide). GitHub Actions was not started "
            "either: " + (started.get("error") or "not configured")
        ),
        "what_to_do": (
            "Keep scoring/lint/unit tests on this server if it has enough RAM, and add a "
            "GITHUB_TOKEN secret so run_emulator can start .github/workflows/mcp-android.yml "
            "on a GitHub-hosted Linux runner with KVM. Do not put the token in the repo."
        ),
        "github_actions": started,
    }
