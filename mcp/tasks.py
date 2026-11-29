"""Read and update docs/TASKS.md — the shared feature-claim board on main."""

from __future__ import annotations

import re
from datetime import datetime
from pathlib import Path
from zoneinfo import ZoneInfo

from paths import REPO_ROOT

IST = ZoneInfo("Asia/Calcutta")
TASKS_PATH = REPO_ROOT / "docs" / "TASKS.md"

TEMPLATE = """# ScamShield task board

Work happens on **main**. Before editing, claim a feature here (owner + files).
Do not edit files listed under someone else's in-progress feature.
Times are in Asia/Calcutta.

## In progress

| Feature | Owner | Files | Started | Notes |
| --- | --- | --- | --- | --- |

## Done

| Feature | Owner | Ended | Handoff |
| --- | --- | --- | --- |

## Handoff notes

Nothing yet.
"""


def now_ist() -> str:
    return datetime.now(IST).strftime("%Y-%m-%d %H:%M") + " IST"


def _ensure() -> None:
    TASKS_PATH.parent.mkdir(parents=True, exist_ok=True)
    if not TASKS_PATH.exists():
        TASKS_PATH.write_text(TEMPLATE, encoding="utf-8")


def _split_files(raw: str) -> list[str]:
    return [p.strip().rstrip("/") for p in re.split(r"\s*;\s*", raw) if p.strip()]


def _join_files(files: list[str]) -> str:
    return "; ".join(files)


def parse() -> dict:
    _ensure()
    text = TASKS_PATH.read_text(encoding="utf-8")
    in_progress, done = [], []
    section = None
    for line in text.splitlines():
        if line.startswith("## In progress"):
            section = "in_progress"
            continue
        if line.startswith("## Done"):
            section = "done"
            continue
        if line.startswith("## Handoff"):
            section = "handoff"
            continue
        if not line.startswith("|"):
            continue
        cells = [c.strip() for c in line.strip().strip("|").split("|")]
        if not cells or cells[0] in {"Feature", "---"} or set(cells[0]) <= {"-"}:
            continue
        if section == "in_progress" and len(cells) >= 3:
            in_progress.append({
                "feature": cells[0],
                "owner": cells[1],
                "files": _split_files(cells[2]),
                "started": cells[3] if len(cells) > 3 else "",
                "notes": cells[4] if len(cells) > 4 else "",
            })
        elif section == "done" and len(cells) >= 2:
            done.append({
                "feature": cells[0],
                "owner": cells[1],
                "ended": cells[2] if len(cells) > 2 else "",
                "handoff": cells[3] if len(cells) > 3 else "",
            })
    handoff = ""
    if "## Handoff notes" in text:
        handoff = text.split("## Handoff notes", 1)[1].strip()
    return {"in_progress": in_progress, "done": done, "handoff": handoff, "path": str(TASKS_PATH)}


def _render(data: dict) -> str:
    lines = [
        "# ScamShield task board",
        "",
        "Work happens on **main**. Before editing, claim a feature here (owner + files).",
        "Do not edit files listed under someone else's in-progress feature.",
        "Times are in Asia/Calcutta.",
        "",
        "## In progress",
        "",
        "| Feature | Owner | Files | Started | Notes |",
        "| --- | --- | --- | --- | --- |",
    ]
    for row in data["in_progress"]:
        lines.append(
            f"| {row['feature']} | {row['owner']} | {_join_files(row['files'])} "
            f"| {row.get('started', '')} | {row.get('notes', '')} |"
        )
    lines += [
        "",
        "## Done",
        "",
        "| Feature | Owner | Ended | Handoff |",
        "| --- | --- | --- | --- |",
    ]
    for row in data["done"]:
        lines.append(
            f"| {row['feature']} | {row['owner']} | {row.get('ended', '')} "
            f"| {row.get('handoff', '')} |"
        )
    handoff = (data.get("handoff") or "").strip() or "Nothing yet."
    lines += ["", "## Handoff notes", "", handoff, ""]
    return "\n".join(lines)


def write(data: dict) -> None:
    _ensure()
    TASKS_PATH.write_text(_render(data), encoding="utf-8")


def normalize_files(files) -> list[str]:
    if files is None:
        return []
    if isinstance(files, str):
        parts = re.split(r"[,;\n]+", files)
        return [p.strip().rstrip("/").replace("\\", "/") for p in parts if p.strip()]
    return [str(p).strip().rstrip("/").replace("\\", "/") for p in files if str(p).strip()]


def paths_overlap(a: str, b: str) -> bool:
    a, b = a.replace("\\", "/").rstrip("/"), b.replace("\\", "/").rstrip("/")
    if a == b:
        return True
    # directory prefix: "app" covers "app/src/..."
    return a.startswith(b + "/") or b.startswith(a + "/")


def conflicts_with(files: list[str], owner: str, board: dict | None = None) -> list[dict]:
    board = board or parse()
    owner_l = owner.strip().lower()
    hits = []
    for row in board["in_progress"]:
        if row["owner"].strip().lower() == owner_l:
            continue
        for theirs in row["files"]:
            for ours in files:
                if paths_overlap(ours, theirs):
                    hits.append({
                        "feature": row["feature"],
                        "owner": row["owner"],
                        "file": ours,
                        "claimed_as": theirs,
                    })
    return hits
