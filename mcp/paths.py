"""Repo paths and Windows-safe helpers for the ScamShield MCP server."""

from __future__ import annotations

import os
import sys
from pathlib import Path

# mcp/ lives at the repo root.
MCP_DIR = Path(__file__).resolve().parent
REPO_ROOT = MCP_DIR.parent

SKIP_DIR_NAMES = {
    ".git",
    ".gradle",
    "build",
    ".idea",
    ".venv",
    "venv",
    "__pycache__",
    ".ipynb_checkpoints",
    "node_modules",
}


def is_windows() -> bool:
    return os.name == "nt" or sys.platform.startswith("win")


def gradle_wrapper() -> list[str]:
    """Command list that launches the Gradle wrapper on this OS."""
    if is_windows():
        return [str(REPO_ROOT / "gradlew.bat")]
    script = REPO_ROOT / "gradlew"
    return [str(script)]


def detect_java_home() -> Path | None:
    env = os.environ.get("JAVA_HOME")
    if env and (Path(env) / "bin" / ("java.exe" if is_windows() else "java")).exists():
        return Path(env)
    # This box ships a JDK next to the workspace tools (not used on Esper's PC).
    for candidate in (
        Path("/workspace/tools/jdk17"),
        Path("C:/Program Files/Java/jdk-17"),
        Path("C:/Program Files/Eclipse Adoptium/jdk-17"),
        Path("C:/Program Files/Microsoft/jdk-17"),
        Path("C:/Program Files/Android/Android Studio/jbr"),
    ):
        java = candidate / "bin" / ("java.exe" if is_windows() else "java")
        if java.exists():
            return candidate
    return None


def detect_android_sdk() -> Path | None:
    for key in ("ANDROID_HOME", "ANDROID_SDK_ROOT"):
        env = os.environ.get(key)
        if env and Path(env).exists():
            return Path(env)
    local = REPO_ROOT / "local.properties"
    if local.exists():
        for line in local.read_text(encoding="utf-8").splitlines():
            if line.startswith("sdk.dir="):
                raw = line.split("=", 1)[1].strip().replace("\\\\", "\\")
                p = Path(raw)
                if p.exists():
                    return p
    for candidate in (
        Path("/workspace/tools/android-sdk"),
        Path.home() / "AppData" / "Local" / "Android" / "Sdk",
        Path.home() / "Android" / "Sdk",
    ):
        if candidate.exists():
            return candidate
    return None


def gradle_env() -> dict[str, str]:
    env = os.environ.copy()
    java_home = detect_java_home()
    if java_home:
        env["JAVA_HOME"] = str(java_home)
        env["PATH"] = str(java_home / "bin") + os.pathsep + env.get("PATH", "")
    sdk = detect_android_sdk()
    if sdk:
        env.setdefault("ANDROID_HOME", str(sdk))
        env.setdefault("ANDROID_SDK_ROOT", str(sdk))
    gradle_home = os.environ.get("GRADLE_USER_HOME")
    if not gradle_home:
        box_cache = Path("/workspace/tools/gradle-home")
        if box_cache.exists():
            env["GRADLE_USER_HOME"] = str(box_cache)
    return env


def ensure_local_properties() -> Path | None:
    """Create a gitignored local.properties if an Android SDK was found and none exists."""
    dest = REPO_ROOT / "local.properties"
    if dest.exists():
        return dest
    sdk = detect_android_sdk()
    if not sdk:
        return None
    # Gradle on Windows wants backslashes escaped in this file.
    sdk_str = str(sdk).replace("\\", "\\\\")
    dest.write_text(f"sdk.dir={sdk_str}\n", encoding="utf-8")
    return dest


def safe_under_repo(user_path: str | Path) -> Path:
    """Resolve a user-supplied path and refuse anything outside the repo (or under .git)."""
    raw = Path(user_path)
    root = REPO_ROOT.resolve()
    resolved = raw.resolve() if raw.is_absolute() else (root / raw).resolve()
    try:
        rel = resolved.relative_to(root)
    except ValueError as exc:
        raise ValueError(f"Path is outside the ScamShield repo: {user_path}") from exc
    parts = rel.parts
    if parts and parts[0] == ".git":
        raise ValueError("Reading under .git is not allowed.")
    return resolved


def iter_source_files(subpath: str | Path | None = None):
    """Walk repo files, skipping build caches and VCS metadata."""
    root = safe_under_repo(subpath) if subpath else REPO_ROOT.resolve()
    if root.is_file():
        yield root
        return
    for dirpath, dirnames, filenames in os.walk(root):
        dirnames[:] = [d for d in dirnames if d not in SKIP_DIR_NAMES]
        for name in filenames:
            if name.endswith((".pyc", ".apk", ".aab", ".dex")):
                continue
            yield Path(dirpath) / name
