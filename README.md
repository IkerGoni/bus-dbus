<div align="center">

# Bus Donostia — Badator! (Android)

### Know when your bus is coming. Get an alert instead of checking again.

<p align="center">
  <a href="README.md"><img src="https://img.shields.io/badge/English-147e79?style=for-the-badge" alt="English" /></a>
  <a href="README.es.md"><img src="https://img.shields.io/badge/Espa%C3%B1ol-2f363d?style=for-the-badge" alt="Español" /></a>
</p>

**Live GPS arrivals · Offline stop discovery · Adaptive one-shot alerts (with Alarm mode)**  
Native Android app (**Badator!**, Kotlin + Jetpack Compose) for Donostia / San Sebastián — currently in **Google Play closed testing (`alpha`, `v1.2.0`)**. The former Telegram bot ([ADR 010](docs/03-architecture/adrs/010-archivo-bot-telegram.md)) and PWA ([ADR 011](docs/03-architecture/adrs/011-archivo-pwa.md)) are archived in Git tags.

[![GitHub Release](https://img.shields.io/github/v/release/IkerGoni/bus-dbus?label=GitHub%20Release&color=147e79)](https://github.com/IkerGoni/bus-dbus/releases/latest)
[![Node CI](https://github.com/IkerGoni/bus-dbus/actions/workflows/ci.yml/badge.svg)](https://github.com/IkerGoni/bus-dbus/actions/workflows/ci.yml)
[![Android CI](https://github.com/IkerGoni/bus-dbus/actions/workflows/android.yml/badge.svg)](https://github.com/IkerGoni/bus-dbus/actions/workflows/android.yml)
![Kotlin](https://img.shields.io/badge/Kotlin-Android-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=android&logoColor=white)
![TypeScript](https://img.shields.io/badge/TypeScript-Node%2022%2B-3178C6?logo=typescript&logoColor=white)
![License: MIT](https://img.shields.io/badge/License-MIT-147e79.svg)

<p align="center">
  <a href="https://github.com/IkerGoni/bus-dbus/releases/latest"><strong>Download APK (MVP Base v1.1.0)</strong></a> ·
  <a href="#why-this-project-matters-for-engineering-teams">Engineering Highlights</a> ·
  <a href="#architecture-at-a-glance">Architecture</a> ·
  <a href="#key-engineering-decisions--trade-offs">Trade-offs & ADRs</a> ·
  <a href="#feedback--roadmap">Feedback & Roadmap</a>
</p>

<sub>Independent open-source product built by <strong>Iker Goñi Cuesta (Dev Igoni)</strong>. Not affiliated with Dbus.</sub>

</div>

---

## Why this project matters for engineering teams

**Bus Donostia** started from an everyday friction — repeatedly reopening a transit app just to know *when to leave for the bus* — and became an end-to-end case study in **shipping a real, native Android product with production discipline and AI-assisted velocity**.

| Signal | Verified evidence in this repository |
|---|---|
| **Shipped, not a prototype** | **Badator! `v1.2.0`** (`versionCode 3`, Alarm mode + v4 redesign) in Google Play closed testing (`alpha`), plus signed **`v1.1.0`** release APK (`2.39 MB`, `minSdk 26`, `targetSdk 36`, R8) in [GitHub Releases](https://github.com/IkerGoni/bus-dbus/releases/latest) — consuming real municipal transit data (zero mocks). |
| **Disciplined engineering velocity** | Root commit (`2eabe0f`) to merged Android Sprint 4 alert engine (`0fbdd74`) in **12h 42m** of verifiable Git wall-clock time via parallel multi-agent worktrees — followed by adversarial audits, ES/EU/EN parity, release hardening, and deliberate product consolidation (archiving the bot and PWA in ADR 010/011). |
| **Automated quality gates** | **245 automated tests** (`54` TypeScript in `packages/**` + `191` Android debug / `179` release JVM & Robolectric), cross-language TS/Kotlin parity against real API fixtures, strict Android Lint (`HardcodedText` & `MissingTranslation = error`), compile-time `DesignTokens`, GitHub Actions CI, and a public-identity leak guard (`tools/repo/check-identity.mjs`). |
| **Pragmatic architecture** | Deliberate native Android focus ([ADR 009](docs/03-architecture/adrs/009-android-nativo-mvp.md), [ADR 010](docs/03-architecture/adrs/010-archivo-bot-telegram.md), [ADR 011](docs/03-architecture/adrs/011-archivo-pwa.md)) with **zero custom backend**, zero ads/trackers, KMP-ready pure Kotlin `domain/` (no Android or `java.time.*` imports), and instant offline discovery (`548` stops, `39` lines, `127` itineraries). |

---

## Product showcase & current status (`v1.2.0` in Play `alpha`)

| Nearby stops (offline OSM) | Live stop arrivals | One-shot alert setup | Active alerts |
|:---:|:---:|:---:|:---:|
| ![Nearby stops](docs/readme/nearby-stops.png) | ![Stop detail](docs/readme/stop-detail.png) | ![New alert](docs/readme/new-alert.png) | ![My alerts](docs/readme/my-alerts.png) |

### Try Badator! (Android)

- **Google Play closed testing (`alpha`):** **`v1.2.0` (`versionCode 3`)** with Alarm mode for alerts and v4 visual polish.
- **Public GitHub Release APK (`v1.1.0 — MVP Base`):** [Download APK & SHA-256 checksums](https://github.com/IkerGoni/bus-dbus/releases/latest) (`minSdk 26` / Android 8.0+).
- **Google Play upgrade note:** the GitHub Release APK is signed with the project release key. When switching later to Google Play (Play App Signing), uninstall the GitHub APK first.

### Active product & shared contract modules

| | Native Android app — **Badator!** (`apps/android`) | Shared domain, contracts & tooling (`packages/`, `tools/`) |
|---|---|---|
| **Role** | Primary consumer product: live arrivals, offline stop discovery, favorites, one-shot adaptive alerts with Alarm mode, **ES / EU / EN** | Single source of truth for real API fixtures, stop catalogue (`548` stops, `514` geocoded, `39` lines, `127` itineraries), design tokens, and TS/Kotlin parity |
| **Stack** | Kotlin, Jetpack Compose, Material 3, Room, OkHttp, `kotlinx.serialization`, R8 | Node 22+, pnpm, TypeScript, Vitest, Biome, Overpass/Dbus catalogue generators |
| **Verification** | `191` debug / `179` release JVM & Robolectric tests + Android Lint + signed release AAB & APK | `54` unit/parity tests + live Dbus contract suite (`vitest.live.config.ts`) + Biome + `tsc -b` + public-identity guard |
| **Status** | **`v1.2.0` in Google Play `alpha`**; `v1.1.0` APK in [GitHub Releases](https://github.com/IkerGoni/bus-dbus/releases/latest) | Active; weekly catalogue refresh (`tools/catalog/`) and daily live API check |

Badator! consumes live arrivals directly from the Dbus JSON API. The bundled stop catalogue (`548` stops, `39` lines, `127` itineraries) powers instant offline search and proximity sorting — **it never invents or extrapolates arrival times**. The former Telegram bot (`archive/bot-2026-11-29`, [ADR 010](docs/03-architecture/adrs/010-archivo-bot-telegram.md)) and PWA (`archive/pwa-2026-11-29`, [ADR 011](docs/03-architecture/adrs/011-archivo-pwa.md)) are archived to focus all effort on Android.

---

## Built fast. Improved deliberately.

The Git history is a transparent engineering log. In the published Git tree, the repository went from its root commit (`2eabe0f`) to the merge of Android Sprint 4 (`0fbdd74`) — including the on-device adaptive alert engine — in **12 hours and 42 minutes of elapsed wall-clock time** (workspace bootstrap started earlier on Nov 21 at 18:32 UTC per session notes; that pre-history is outside Git), followed by adversarial architecture audits, localization parity, token governance, PostgreSQL migration, and release hardening.

| Elapsed from root (`2eabe0f`) | Recorded milestone |
|---|---|
| **0h 00m** | Root repository commit (`2eabe0f`) · **Nov 22, 2026, 03:56 UTC** |
| **0h 52m** | Live Dbus JSON API integration in Telegram bot (`b724cd1`) · **04:49 UTC** |
| **2h 19m** | Monorepo split extracting `@dbus/core` and `@dbus/contracts` (`643540b`) · **06:16 UTC** |
| **7h 59m** | First Android Jetpack Compose foundation (`20479eb`) · **11:56 UTC** |
| **9h 50m** | Stops, stop detail and lines screens (`281e6c0`) · **13:46 UTC** |
| **10h 34m** | Home, alerts, settings and onboarding (`45e8fb0`) · **14:31 UTC** |
| **11h 34m** | Android foreground service alert and notification engine (`172aee5`) · **15:31 UTC** |
| **12h 42m** | Sprint 4 integrated into `main` (`0fbdd74`) · **16:39 UTC** |
| **Afterwards** | Adversarial audits, adaptive polling, ES/EU/EN parity, compiled `DesignTokens`, PostgreSQL migration, Play Store & GitHub Release pipeline |

<sub>Elapsed times and UTC timestamps come directly from Git commit dates (truncated to the minute).</sub>

> **What this demonstrates:** wall-clock delivery verifiable via `git log` — not shortcuts around testing or architecture. Speed comes from **parallel multi-agent orchestration under strict human engineering guardrails**.

```mermaid
flowchart LR
    A["Root commit (2eabe0f)<br/>22 Nov · 03:56 UTC"] --> B["Android foundation<br/>22 Nov · 11:56 UTC"]
    B --> C["Core screens<br/>22 Nov · 14:31 UTC"]
    C --> D["Alert engine<br/>22 Nov · 15:31 UTC"]
    D --> E["Sprint 4 merged (0fbdd74)<br/>22 Nov · 16:39 UTC"]
    E --> F["Audits, ES/EU/EN,<br/>Postgres & MVP Base"]
    classDef milestone fill:#e6f6f4,stroke:#147e79,color:#143b41;
    class A,B,C,D,E,F milestone;
```

---

## AI-assisted engineering, human-led architecture

High output only compounds when the codebase stays coherent, observable, and releasable. This repository demonstrates how I operate **multiple AI agents in parallel** while keeping **architecture, product scope, code integration, and release gates strictly under human ownership**:

- **Collision-free parallel lanes:** while one agent implements features or tests inside an isolated **Git worktree** within its assigned **lane** (`apps/android/**` or additive changes in `packages/**`), another workstream focuses in parallel on ADRs, UX specs, contract parity, or adversarial security/release audits.
- **Written engineering guardrails:** every contributor and agent operates under [`AGENTS.md`](AGENTS.md) (non-negotiable domain rules, lane boundaries, 3-tier config/token policy, zero opaque internal IDs in UI) and [`docs/contributing/`](docs/contributing/README.md) (Conventional Commits, worktree isolation, and explicit human approval before remote or destructive Git actions).
- **Automated truth over trust:** cross-language domain rules are locked by shared real-API fixtures in `packages/contracts/` and parity tests across TypeScript and Kotlin, backed by **245 automated tests**, Biome, Android Lint, GitHub Actions CI, and automated Play Store verification scripts (`tools/play-store/`).

```mermaid
flowchart LR
    DEV["Engineer (Owner)<br/>Product scope, ADRs & release gates"]

    subgraph PARALLEL["Parallel AI-assisted workstreams"]
        direction TB
        W1["Lane A · Isolated Git worktree<br/>Feature implementation & unit tests"]
        W2["Lane B · Architecture & Design<br/>ADRs, diagrams, UX specs & token guards"]
        W3["Lane C · Audit & Release<br/>Adversarial reviews, privacy & Play checks"]
    end

    DEV --> W1
    DEV --> W2
    DEV --> W3

    W1 --> REV["Human review + Automated gates<br/>AGENTS.md · Lint · 245 tests · TS/Kotlin parity"]
    W2 --> REV
    W3 --> REV

    REV --> GATE{"Passes all gates?"}
    GATE -- "No" --> DEV
    GATE -- "Yes" --> INT["Clean commit, docs sync & release"]
```

---

## Architecture at a glance

One focused monorepo, one native Android product, **zero custom backend**.

```mermaid
flowchart TB
    EXT["Dbus live arrivals API (JSON)"]

    subgraph SHARED["Shared contracts & tooling — Node.js / TypeScript"]
        CORE["@dbus/core<br/>reference TS domain & live API contract test"]
        CONTRACTS["@dbus/contracts<br/>Real API fixtures, design tokens & stop catalogue"]
        TOOLS["tools/catalog & tools/play-store<br/>Catalogue refresh & release guards"]
        TOOLS --> CONTRACTS
        CONTRACTS --> CORE
    end

    subgraph KT["Android lane — Kotlin / Compose"]
        APP["Badator! UI<br/>Jetpack Compose + Material 3"]
        DOMAIN["Pure Kotlin domain &<br/>adaptive FGS alert engine"]
        ROOM["Room + SharedPreferences<br/>local-only persistence"]
        APP --> DOMAIN
        DOMAIN --> ROOM
    end

    EXT --> DOMAIN
    EXT -. "contract test" .-> CORE
    CONTRACTS -. "build-time merge & parity" .-> DOMAIN
```

Android maintains a pure, **KMP-ready Kotlin domain layer** (`domain/` has zero Android or `java.time.*` dependencies) verified against the exact same real-API contract fixtures as `@dbus/core` and built directly from the single stop catalogue in `packages/contracts/data/`.

### Repository map

```text
apps/
  android/             Badator! — native Kotlin + Jetpack Compose app (Gradle)
packages/
  core/                @dbus/core — shared TypeScript domain logic
  contracts/           @dbus/contracts — real API fixtures, schemas, design tokens & stop catalogue (data/)
tools/
  catalog/             Stop catalogue generators (Dbus API + OSM) & weekly refresh
  play-store/          Privacy, Data Safety, Euskara review & release verification scripts
  repo/                Public-identity & local-path leak guard (CI-enforced)
docs/
  03-architecture/     ADRs (including ADR 009: native Android pivot)
  08-engineering-plan/ Post-MVP engineering roadmap (tokens, performance, KMP/iOS)
  auditoria/           Adversarial audits & publication readiness logs
  contributing/        Commit conventions, worktree workflow & Git security rules
  privacy/             Published ES / EU / EN privacy policies (GitHub Pages)
.github/
  ISSUE_TEMPLATE/      Structured bug & feedback forms (ES / EU / EN)
  workflows/           ci.yml (Node workspaces), android.yml (Gradle), integration.yml
AGENTS.md              Engineering guardrails and lane ownership
```

---

## Key engineering decisions & trade-offs

- **Native Android over PWA & bot ([ADR 009](docs/03-architecture/adrs/009-android-nativo-mvp.md), [ADR 010](docs/03-architecture/adrs/010-archivo-bot-telegram.md), [ADR 011](docs/03-architecture/adrs/011-archivo-pwa.md)):** a PWA prototype and a Telegram bot were built first and later archived deliberately instead of splitting focus — concentrating on Kotlin + Compose unlocked reliable background alert lifecycles, offline local persistence, and native UX without running a paid backend or Firebase.
- **Real API behavior over idealized specs:** public GTFS-RT `.pb` feeds returned `403 AccessDenied`, so Badator! and `@dbus/core` integrate defensively with Dbus's live JSON endpoint — handling stale feeds, arrival source types (`tipo=1` GPS vs scheduled), and public vs internal line IDs (e.g., public line `28` vs internal ID `32`).
- **One-shot adaptive alerts over battery-draining polling:** pick stop, line, and lead time → on-device Foreground Service adapts polling cadence (`30s` / `60s` / `120s` and extended backoff tiers from `config.json`) → prefers GPS over timetable → notifies once (notification or Alarm mode) and clears automatically (7-day expiration). Recurring alerts were explicitly ruled out (2026-11-29).
- **3-tier config & compile-time design tokens:** operational parameters live in `assets/config.json` (ready for optional HTTPS override with host/header allowlists), while UI spacing and motion tokens compile from `packages/contracts/design-tokens.json` into Kotlin constants (`DesignTokens` / `MotionTokens`, guarded by `DesignTokensGuardTest`) — zero runtime JSON parsing overhead, full `@Preview` support, and strict `ANIMATOR_DURATION_SCALE` accessibility.
- **Privacy & operability by design:** zero analytics, zero ads, zero trackers, `android:allowBackup="false"`, ephemeral in-memory location only on demand, and CI-enforced public-identity guards.

---

## Verification & getting started

### Requirements

- **Node.js 22+** and **pnpm** (shared packages and catalog tooling)
- **JDK 17** and **Android SDK** (Android app; see [`apps/android/README.md`](apps/android/README.md))

### Verify TypeScript workspaces (lint + typecheck + identity guard + 54 tests)

```bash
pnpm install --frozen-lockfile
pnpm run verify:offline
pnpm run build:ci
```

### Verify and build Android (Android Lint + 191 debug / 179 release JVM tests + APK)

```bash
cd apps/android
./gradlew check assembleDebug
```

> The Telegram bot is archived (ADR 010). Its code lives in the `archive/bot-2026-11-29` tag; see the ADR for how to bring it back.

---

## Feedback & Roadmap

We are currently in **Google Play closed testing (`alpha`, `v1.2.0`)** gathering real-world feedback from everyday commutes in Donostia to drive the next milestones. Full roadmap in [`docs/08-engineering-plan/ROADMAP.md`](docs/08-engineering-plan/ROADMAP.md).

### Share feedback (ES / EU / EN welcome)

- **Found a bug or unexpected arrival/alert behavior?** [Open a bug report](https://github.com/IkerGoni/bus-dbus/issues/new?template=bug_report.yml)
- **Have UX feedback or an improvement idea?** [Share feedback / suggest a feature](https://github.com/IkerGoni/bus-dbus/issues/new?template=feedback.yml)
- **Direct contact:** `dev.mail.igoni@gmail.com`

### Roadmap

- **M1 — Badator! in production (Google Play)**
  - Complete Play closed testing (`alpha`: 12 testers × 14 days), native Euskara store-listing review, and on-device verification of privacy policies and Alarm mode.
- **M2 — `v1.3` "Reliable"**
  - Android robustness & maintainability (`AppContainer` / recomposition & UI logic cleanup P7/P8, splitting 500+ line composables, Baseline Profile, measured cold start & APK size).
- **M3 — `v1.4` (usage-driven)**
  - Favorite-stop home screen widget, app shortcuts, and refinements prioritized from real Play Store usage.
- **Out of scope / on hold**
  - Recurring alerts (`SPRINT-7`) are discarded (one-shot alerts only). KMP + native iOS (`SPRINT-8`) is on hold pending production usage data from Google Play.

---

## Status, limitations & external dependencies

- **External data source:** Badator! relies on Dbus's public, unofficial JSON endpoint (`app.dbus.eus`, scoped HTTP cleartext only for that host via `network_security_config.xml`). Availability and schema are controlled by the transit operator.
- **Android notifications:** alert timing on Android is subject to OS battery optimization, notification permissions, and network connectivity.
- **Archived products:** the Telegram bot ([ADR 010](docs/03-architecture/adrs/010-archivo-bot-telegram.md), tag `archive/bot-2026-11-29`) and the PWA ([ADR 011](docs/03-architecture/adrs/011-archivo-pwa.md), tag `archive/pwa-2026-11-29`) are archived in Git history.

---

## Privacy, Google Play & Licensing

- **Author / Support:** **Iker Goñi Cuesta (Dev Igoni)** · `dev.mail.igoni@gmail.com`
- **Privacy policies (Badator!):**
  - [Español](https://ikergoni.github.io/bus-dbus/privacy/privacy-policy-es.html) · [Euskara](https://ikergoni.github.io/bus-dbus/privacy/privacy-policy-eu.html) · [English](https://ikergoni.github.io/bus-dbus/privacy/privacy-policy-en.html)
- **License:** original source code is licensed under the [MIT License](LICENSE). Bundled typography in `apps/android/licenses/` remains under SIL Open Font License 1.1. Stop coordinates use OpenStreetMap data (`© OpenStreetMap contributors, ODbL`). Dbus trademarks and live transit data belong to their respective owners.
- **Further reading:** [`AGENTS.md`](AGENTS.md) · [`docs/README.md`](docs/README.md) · [`docs/contributing/`](docs/contributing/README.md) · [`README.es.md`](README.es.md)
