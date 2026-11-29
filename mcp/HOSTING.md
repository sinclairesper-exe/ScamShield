# Where to host the ScamShield MCP server

Checked on 29 November 2026. Prices and free-tier rules change, so read the host's own page before you sign up. This file does **not** create any account or deploy anything.

Claude custom connectors (claude.ai and Claude Desktop) call your server from **Anthropic's cloud**, over **HTTPS on port 443**. A laptop-only process, a VPN, or `https://example.com:8443/mcp` will not work. Local stdio on your PC is a separate, still-supported mode.

Two different jobs get mixed up. Split them:

| Job | What it needs |
| --- | --- |
| Score messages, read the repo, show git log | Python, ~512 MB–1 GB RAM, a public HTTPS URL |
| `./gradlew test` / lint / APK | JDK 17, Android SDK, **about 4 GB RAM** (8 GB is comfortable) |
| Official Android emulator + screenshot | **/dev/kvm** (hardware virtualisation) plus ~8 GB RAM. Typical Docker PaaS and ARM VMs do not have this. |

## Recommendation (free, no card)

**Host the MCP server on [Render](https://render.com/docs/free)'s free web service**, and **run Gradle plus the emulator on [GitHub Actions](https://docs.github.com/en/actions)** by calling `start_android_job` / `run_emulator`.

Why:

- Render's free web service needs **no credit card**, gives a public `https://….onrender.com` URL on port 443, and can run this Docker image for scoring and read-only tools. It has only **512 MB RAM**, so in-container `run_tests` / `build_apk` / `lint` will usually run out of memory. That is expected. Point those tools at GitHub Actions instead.
- GitHub-hosted **ubuntu-latest** runners are **x86_64, 2 vCPU, 8 GB**, and they **expose `/dev/kvm`**. That is the only well-known **free** place that can run the official Android emulator with hardware acceleration. The workflow is `.github/workflows/mcp-android.yml`.
- Your repo is **private**. GitHub Free includes about **$12 / month of Actions compute** (~**2,000 minutes** of `ubuntu-latest` at $0.006/min). A unit-test job is often 5–10 minutes; an emulator screenshot job is often 15–25 minutes. Public repos have free standard runners with no minute cap, but you should not make ScamShield public just to save minutes.
- Hugging Face Docker Spaces now need a **paid PRO plan** ($9/month) to create, so they are not a no-card option.
- Fly.io's no-card credit is **$1 for 7 days**, then you must add a card.
- Oracle Cloud Always Free can run **Gradle** (12 GB ARM) but **cannot** run the official KVM emulator, often asks for card verification, and may reclaim idle VMs.

Set a **zero spend budget** on GitHub (Settings → Billing → Budgets: stop Actions when the included amount is used up) so a busy month cannot run up a bill.

## Free and “almost free”

| Host | Card? | Monthly cost | Score MCP | In-container Gradle | Official emulator | Caveats |
| --- | --- | --- | --- | --- | --- | --- |
| **Render free web service** | No | $0 | Yes (HTTPS, Docker) | No — 512 MB RAM | No KVM | Sleeps after **15 minutes** idle; wake takes about **1 minute**. 750 instance hours/month. Ephemeral disk. Extra bandwidth without a card **suspends** the service until next month. |
| **GitHub Actions** `ubuntu-latest` | No (you already have GitHub) | $0 within included minutes | Not a 24/7 server | **Yes** (8 GB) | **Yes (KVM)** | Private repo: ~2,000 min/month on Free, ~3,000 on Pro ($4/mo). Over the cap is billed ($0.006/min) unless you set a spend limit. |
| **Hugging Face Spaces (Docker)** | **Yes** (PRO) | See paid table | Yes, 16 GB | Yes | No KVM | Free accounts **cannot create** Docker Spaces (HTTP 402). Sleeps after **48 hours** idle on CPU Basic. Public source unless you use Protected (PRO). |
| **Oracle Cloud Always Free** Ampere A1 | Often **card verification** | $0 if you stay in the Always Free caps | Yes, if you put HTTPS in front (443) | **Yes** — **2 OCPU + 12 GB RAM** (ARM) | **No** — Ampere VMs have **no nested virtualisation / KVM** | “Out of host capacity” is common. Idle VMs (<20% CPU/RAM/network for 7 days) can be reclaimed. You must keep a public HTTPS:443 URL (Caddy/nginx + a domain, or a tunnel that still terminates on 443). |
| **Fly.io Free** | No for $1, **card** for ongoing | $1 credit for **7 days**; $5/month usage **after a card is added** | Yes | Tight (stay on 1 Machine, `--ha=false`) | No KVM on typical VMs | When the $5 is used up the org can flip to Pay As You Go and the **whole month** is billed. Easy to spend money by mistake. |
| **Cloudflare Workers** (free) | No | $0 | Poor fit | No | No | 10 ms CPU / request, 100k requests/day. This Python + JDK server does not run there. **Containers need the $5 Workers Paid plan.** |

## Cheap paid (if you want Gradle *inside* the MCP container, always-on)

None of these give you a KVM emulator. Keep using GitHub Actions for screenshots.

| Option | Monthly | RAM | Gradle in the MCP container? | Emulator | Notes |
| --- | --- | --- | --- | --- | --- |
| **Hugging Face PRO + Docker Space, CPU Basic** | **$9** | **16 GB**, 2 vCPU | **Yes**, and CPU Basic has no hourly add-on | No KVM | Best cheap way to run `run_tests` / `build_apk` *on the server itself*. Sleeps after 48 h idle (wakes on the next request). Needs a card. Protected visibility (code hidden, URL public) is a PRO feature — use it so `scam_model.json` and the app source are not world-readable. |
| GitHub Pro (Actions only) | $4 | n/a (CI) | In CI, 8 GB | KVM yes | Extra ~1,000 minutes. The MCP server still needs a host. |
| Render 1 CPU / 2 GB (`1c-2g`) | **$25** | 2 GB | Borderline / often tight | No | Always-on. 512 MB paid plan ($7) is not enough for Gradle. 4 GB is **$85**. |
| Render 2 CPU / 4 GB | **$85** | 4 GB | Yes | No | Comfortable for Gradle, expensive for a student project. |
| DigitalOcean droplet 4 GB | about **$18–24** | 4 GB | Yes | No, unless you buy a rare nested-virt plan | You must set up Docker + TLS on port 443 yourself. |
| Hetzner CX22 / CX32 | about **€4–8** | 4–8 GB | Yes | Usually no KVM | Card required. Same DIY TLS. |
| Fly.io after adding a card | $5 credit then standard rates | varies | Maybe | No | Easy to leave the Free plan; read the billing page. |
| Cloudflare Containers | **$5** Workers Paid + usage | billed per second | Maybe | No | Not on the free plan. |

A **4 GB always-on box just so Gradle lives next to the MCP process** is usually **$18–25/month**. For a student project, **$0 Render + GitHub Actions**, or **$9 Hugging Face PRO** if you want in-container builds, is enough.

## What will cost money if you are careless

- GitHub Actions minutes **after** the included $12, if no spend limit is set ($0.006 per ubuntu-latest minute; one 20-minute emulator run ≈ $0.12).
- Hugging Face PRO ($9/month) and any **upgraded Space hardware** (CPU Upgrade is $0.03/hour; GPUs cost much more and this app does not need a GPU).
- Render paid compute, and **bandwidth overage if a card is on the account**.
- Fly.io flipping to Pay As You Go when the $5 credit runs out.
- Oracle is free only inside Always Free caps; upgrading the account and creating billable shapes costs money.

Do not put `SCAMSHIELD_MCP_TOKEN` or `GITHUB_TOKEN` in the Dockerfile, in git, or in a public Space. Use the host's secret / environment UI.
