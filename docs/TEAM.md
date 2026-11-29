# How Grok Bot and Claude Code work on ScamShield

Esper asked that both assistants work on the **same version**, on **`main`**, and split the work by **feature**. There are no separate `grok/` or `claude/` branches.

## Before you type a single line

1. Update `main`: `git pull --rebase origin main` (MCP: `git_pull` on the PC, or `refresh_repo` on the cloud server — that one only fast-forwards, it never pushes).
2. Open `docs/TASKS.md`. If the files you need are already claimed by the other assistant, **stop** and pick a different feature, or wait.
3. Claim your feature: name, owner (`grok`, `claude`, or your name), and the file paths you will touch. Commit `docs/TASKS.md` so the claim is visible.

## While you work

- Stay on `main`. Do not create a person-branch for “Grok work” or “Claude work”.
- Only edit the files you claimed. If you need another file, add it to your claim first and check for overlap.
- Leave working features as they are. Change only what is broken, or what the claimed feature needs.
- Keep each commit small and about one thing.
- Run the relevant tests before you commit.

## When you commit

- On the PC MCP server, `commit_changes` will run the checks, commit only the files you list, and `git pull --rebase origin main`. It **never pushes**.
- On the **cloud** MCP server, commit and push tools are **not available**.
- After a successful commit, **ask Esper before `git push origin main`**.

## When you stop

- Add a handoff note: what changed, what is still open, which files moved.
- `release_feature` (PC) marks the claim done and appends the note. Then commit `docs/TASKS.md`.

## Cloud vs PC

The cloud MCP server is for scoring, reading the repo, Gradle (if the host has enough RAM), and starting GitHub Actions jobs (tests / APK / emulator). It is deliberately not allowed to change git history. Collaboration claims still land on `main` from the PC, or from a terminal, with Esper's go-ahead to push.
