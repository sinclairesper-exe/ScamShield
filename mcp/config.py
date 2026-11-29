"""Runtime mode, secrets and host settings for the ScamShield MCP server."""

from __future__ import annotations

import os
from dataclasses import dataclass
from pathlib import Path

# Never log the value of this variable.
TOKEN_ENV = "SCAMSHIELD_MCP_TOKEN"
MODE_ENV = "SCAMSHIELD_MODE"  # local | cloud


def _truthy(name: str) -> bool:
    return os.environ.get(name, "").strip().lower() in {"1", "true", "yes", "on", "cloud", "http"}


@dataclass(frozen=True)
class Settings:
    mode: str  # "local" or "cloud"
    transport: str  # "stdio" or "http"
    token: str
    host: str
    port: int
    repo_dir: Path
    github_token: str
    github_repository: str  # owner/name
    github_ref: str

    @property
    def is_cloud(self) -> bool:
        return self.mode == "cloud"

    @property
    def is_http(self) -> bool:
        return self.transport == "http"

    @property
    def is_remote(self) -> bool:
        """HTTP or cloud: never commit or push, even if a write tool is invoked."""
        return self.is_cloud or self.is_http


def load_settings(transport: str | None = None) -> Settings:
    explicit = (os.environ.get(MODE_ENV) or "").strip().lower()
    if explicit in {"cloud", "remote", "http"}:
        mode = "cloud"
    elif explicit in {"local", "stdio", "pc"}:
        mode = "local"
    else:
        # HTTP defaults to cloud-safe tool set. stdio defaults to the full local set.
        mode = "cloud" if (transport or os.environ.get("SCAMSHIELD_TRANSPORT", "")).lower() in {
            "http", "streamable-http", "streamable_http"
        } else "local"

    trans = (transport or os.environ.get("SCAMSHIELD_TRANSPORT") or "stdio").strip().lower()
    if trans in {"http", "streamable-http", "streamable_http"}:
        trans = "http"
    else:
        trans = "stdio"

    # Hugging Face Spaces listen on 7860 unless PORT is set. Render/Fly set PORT for you.
    default_port = 7860 if os.environ.get("SPACE_ID") else 8000
    port = int(os.environ.get("PORT") or default_port)

    repo = os.environ.get("SCAMSHIELD_REPO_DIR", "").strip()
    from paths import REPO_ROOT
    repo_dir = Path(repo).resolve() if repo else REPO_ROOT

    return Settings(
        mode=mode,
        transport=trans,
        token=os.environ.get(TOKEN_ENV, "").strip(),
        host=os.environ.get("SCAMSHIELD_HOST", "0.0.0.0"),
        port=port,
        repo_dir=repo_dir,
        github_token=(os.environ.get("GITHUB_TOKEN") or os.environ.get("SCAMSHIELD_GITHUB_TOKEN") or "").strip(),
        github_repository=(
            os.environ.get("SCAMSHIELD_GITHUB_REPOSITORY")
            or os.environ.get("GITHUB_REPOSITORY")
            or "sinclairesper-exe/ScamShield"
        ).strip(),
        github_ref=(os.environ.get("SCAMSHIELD_GITHUB_REF") or "main").strip(),
    )


# Tools allowed when the server is reached over the internet (HTTP / cloud).
# No git commit, no git push, no force-push, no delete.
REMOTE_TOOLS = frozenset({
    "score_message",
    "eval_testset",
    "project_overview",
    "list_features",
    "read_file",
    "search_code",
    "task_board",
    "handoff_note",
    "git_status",
    "git_log",
    "refresh_repo",
    # Gradle / JDK inside the Docker image, when the host has enough RAM.
    "run_tests",
    "build_apk",
    "lint",
    # Official Android emulator, or a GitHub Actions job with KVM.
    "run_emulator",
    "start_android_job",
    "android_job_status",
})

# Full local (stdio on your PC) tools, on top of the remote set.
LOCAL_ONLY_TOOLS = frozenset({
    "retrain_model",
    "git_pull",
    "claim_feature",
    "release_feature",
    "commit_changes",
})
