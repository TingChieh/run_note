<div align="center">

<img src="docs/assets/hero.png" alt="RunNote" width="100%">

# RunNote

**Running data management and visual analytics**
Turn GPX / TCX / Mi Fitness runs into calendars, trends, footprint maps and shareable posters.

[![CI](https://github.com/TingChieh/run_note/actions/workflows/ci.yml/badge.svg)](https://github.com/TingChieh/run_note/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE)
![Python](https://img.shields.io/badge/Python-3.14-3776AB?logo=python&logoColor=white)
![SvelteKit](https://img.shields.io/badge/SvelteKit-3-FF3E00?logo=svelte&logoColor=white)
![PostGIS](https://img.shields.io/badge/PostgreSQL-18%20%2B%20PostGIS-336791?logo=postgresql&logoColor=white)

[简体中文](README.md) · **English** · [Live site](https://run.aisaka.cc)

</div>

> The application UI is in Simplified Chinese. Design and operations docs under `docs/` are also in Chinese.

## Features

- **Multi-source import**: GPX, TCX and Mi Fitness, with batch import, hash/fingerprint de-duplication and data-quality warnings.
- **Server-authoritative metrics**: distance, duration and pace are computed and aggregated by the backend; the frontend only renders them.
- **Dashboard and personal records**: see the yearly calendar, weekly and monthly trends, streaks, personal bests and stats across years. Sign in to open a monthly or yearly running recap and export a share image, or explore an annual story with milestones and an animated footprint map. [Running recap](docs/92-running-recap.md) · [Annual story](docs/93-annual-running-story.md)
- **Receipt-first web UI**: the web app uses a receipt design language derived from the annual-recap stub poster, with paper surfaces, perforated tear lines, dot-leader ledger rows, boxed status stamps and a punch-card bar chart for mileage, records and trends. The dashboard came first; the run list and detail, footprints, records and recaps, settings, frequent routes, live recording, together map, AI assistant, wellbeing, admin and privacy policy pages followed. Light/dark themes, responsive layouts and accessible data tables are preserved. [Dashboard design](docs/108-receipt-first-dashboard-phase1.md) · [Remaining pages](docs/107-editorial-receipt-remaining-web.md)
- **Health Connect and local alignment (Android)**: reads 12 read-only Health Connect metrics (including sleep stages, HRV, SpO2, VO2 max, weight and body fat), matches RunNote runs on-device and previews missing distance, calories, steps and heart-rate values before filling them. Existing values and GPS distance are never overwritten, and no activity is created automatically. Daily summary upload is off by default; when enabled, only allowlisted aggregates are uploaded and can be deleted or disabled at any time. [Health Connect sync](docs/108-health-connect-sync.md)
- **Running diary**: record mood, perceived exertion (RPE), weather and notes on your own run details, with up to six private photos per entry. [Running diary](docs/94-running-diary.md)
- **Footprint map and city exploration**: overlay all tracks, see the heatmap and highlighted regions, and revisit places you've run through the city catalog and exploration views. The map falls back to a local background if OpenFreeMap fails to load.
- **Frequent routes and route wall**: repeated routes are grouped automatically; the wall shows every run as a card.
- **Share posters**: route, sport, ticket-stub and big-number styles for a single run or the route wall, exported as PNG.
- **Automatic titles**: default titles become "Lakeside run", "Park run", etc., based on nearby OpenStreetMap features, computed entirely inside your own PostGIS.
- **AI running assistant**: sign in and consent to data use to start a conversation with a quick prompt, receive streaming replies and revisit saved chats. Server-side tools run predefined read-only queries for the current account's running statistics, activity metrics, personal records, goals and footprints. They cannot run arbitrary SQL or write data. [Assistant design](docs/engineering/runnote-ai-assistant-design.md)
- **Shoes, goals and settings**: assign shoes to runs, track their mileage and see reminders as they approach or reach the configured replacement distance. Set weekly, monthly and yearly mileage goals in Goals & Privacy. Settings also includes Account Overview and Shoes, with Site Settings and User Management available to the owner.
- **Owner showcase and managed accounts**: visitors can browse the owner's data without logging in; the admin can enable per-user showcases at `/p/{username}`. Open registration is disabled.
- **Dark mode and responsive layout**: follows the system, with a manual override; liquid-glass refraction is enabled on Chromium.

## Screenshots

<table>
  <tr>
    <td width="50%"><img src="docs/assets/2026-11-28-receipt-first-dashboard/after-dashboard-1440-light.png" alt="Receipt-first dashboard (light)"></td>
    <td width="50%"><img src="docs/assets/2026-11-28-receipt-first-dashboard/after-dashboard-1440-dark.png" alt="Receipt-first dashboard (dark)"></td>
  </tr>
  <tr>
    <td align="center">Receipt-first dashboard</td>
    <td align="center">Dark mode</td>
  </tr>
  <tr>
    <td><img src="docs/assets/activity-light.png" alt="Run detail"></td>
    <td><img src="docs/assets/activities-light.png" alt="Run list"></td>
  </tr>
  <tr>
    <td align="center">Run detail and route</td>
    <td align="center">Run list</td>
  </tr>
  <tr>
    <td><img src="docs/assets/footprints-light.png" alt="Footprints"></td>
    <td><img src="docs/assets/footprints-dark.png" alt="Footprints dark"></td>
  </tr>
  <tr>
    <td align="center">Footprints</td>
    <td align="center">Footprints (dark)</td>
  </tr>
</table>

<p align="center">
  <img src="docs/assets/poster-sport.png" alt="Sport poster" height="380">
  &nbsp;
  <img src="docs/assets/poster-ticket.png" alt="Run ticket" height="380">
  &nbsp;
  <img src="docs/assets/wall-classic.png" alt="Route wall · classic" height="380">
  &nbsp;
  <img src="docs/assets/wall-sport.png" alt="Route wall · sport" height="380">
  &nbsp;
  <img src="docs/assets/phone-activity.png" alt="Mobile" height="380">
</p>

> Screenshots are generated from synthetic data and contain no real tracks or personal information.

## Live site

**<https://run.aisaka.cc>** is the owner's public showcase. Visitors can browse the dashboard, runs and footprints without logging in.

## Android companion

The web app remains the primary supported experience. Since `2.7.4` the Android client is a native Kotlin / Jetpack Compose app (`android-native/`), and the released APK is built from it. It keeps the `com.tingchieh.runnote` application id and the same release signing key, so installs upgrade in place (the native app has its own sign-in, so you will be asked to sign in again). The legacy Capacitor 8 project now lives in `capacitor/`, is frozen and is no longer released.

- **Current version**: App `2.8.0` (`versionCode 20800999`, 2026-12-05); the signed APK is published on GitHub Releases (sideload only; no store listing yet). The mobile redesign merged on `main` after `2.8.0` is not released yet.
- **Native client capabilities**:
  - **Sign-in and read-only companion**: mobile Bearer sign-in, dashboard, run list, activity detail map and footprints.
  - **Health Connect, offline cache and incremental sync**: 12 read-only Health Connect metrics (no write, background-read, exercise-route, blood-pressure or temperature permissions), an account-isolated offline cache and incremental sync, cleared on sign-out or account switch. [Health Connect sync](docs/108-health-connect-sync.md)
  - **Native GPS recording**: foreground location service (without `ACCESS_BACKGROUND_LOCATION`), privacy-redacted lock-screen notification, pause/resume, process recovery and idempotent offline upload via `POST /api/v1/gpx-imports` (`Idempotency-Key`).
  - **Self-hosted server URL**: enter and validate a self-hosted RunNote URL in the app (HTTPS required for normal hosts; HTTP only for loopback in debug builds), checked against `/api/v1/health/ready` and confirmed before switching; a switch clears on-device credentials and the offline cache and requires a fresh sign-in. No self-signed certificate bypass. [Self-hosted server URL](docs/109-self-hosted-server-url.md)
  - **Health and wellbeing (owner only)**: a daily screen with the Health Connect sleep and recovery summary and the wellbeing check-in; medications and stock, dose side effects, 7/14/30-day trend charts, and a wellbeing summary report with CSV export. Writes are online only, Health Connect readings are never filled into the form automatically, and the cloud daily summary is off by default. [Daily screen](docs/110-native-health-wellbeing-daily.md) · [Medications](docs/111-native-medications.md) · [Side effects](docs/112-native-symptoms.md) · [Trends](docs/113-native-wellbeing-trends.md) · [Report and export](docs/114-native-wellbeing-report.md)
- **Mobile-specific UI (in progress)**: the design foundation is in place (Android token split, brand/Material You theme, adaptive navigation shell, Material 3 base components and screenshot baselines). Screens are being redesigned slice by slice: top-level navigation is now Today / Records / Health / Account, and Footprints opens from Today and Records. Slices 0–3 (navigation structure; sign-in, server settings and Account; Today; Records list) are merged on `main`, slice 4 (activity detail, edit, delete and shoe binding) is in PR review, and later slices such as goals and shoes have not started.
- **Still needed before a store release**:
  - Full real-device acceptance covering sign-in, Health Connect (grant/deny/revoke/no data), offline recording and recovery, plus domestic-ROM background/process-kill testing;
  - Google Play foreground-service location policy, Data Safety declaration and store review;
  - Full real-backend E2E verification.
- **History (Chinese)**: Capacitor [Phase 0](docs/95-android-capacitor-phase0.md) · [Phase 1](docs/97-android-capacitor-phase1.md) · [Phase 2](docs/98-android-capacitor-phase2.md) · [Phase 3](docs/99-android-capacitor-phase3.md)

## Stack and architecture

```text
Browser ──► Caddy (HTTPS) ─┬─ /api/*  ──► FastAPI (Uvicorn)  ──► PostgreSQL 18 + PostGIS 3.7
                           └─ others  ──► SvelteKit (Node)   ──► same-origin /api proxy ──┘
```

| Layer | Technology |
| --- | --- |
| Frontend | SvelteKit 3, Svelte 5 (runes), TypeScript, Tailwind 4, MapLibre GL, ECharts |
| Backend | Python 3.14, FastAPI, Pydantic 2, SQLAlchemy 2 (sync), Alembic, GeoAlchemy2, gpxpy |
| Database | PostgreSQL 18 + PostGIS 3.7, the single source of truth |
| Deployment | Native install (systemd + Caddy), **no Docker**; scripted release, migration, backup and restore drills |

The backend is a modular monolith with feature modules such as activities, footprints, statistics, ai_assistant, sharing and showcase organised around `router / service / schema / model`. The JSON API uses a `{data, error, meta.request_id}` envelope. The assistant streams replies with server-sent events (SSE).

## Quick start

Requirements are macOS or Linux, PostgreSQL 18 + PostGIS 3.7, Python 3.14 and Node.js 24. See `packageManager` for the pinned pnpm version. [`frontend/package.json`](frontend/package.json)

```bash
# 1. Configure (edit .env: database URL, etc.)
test -e .env || cp .env.example .env

# 2. Database: create it, enable PostGIS, then migrate
cd backend
python3.14 -m venv .venv
.venv/bin/python -m pip install --require-hashes -r requirements.lock
.venv/bin/alembic upgrade head
cd ..

# 3. Create the owner account offline and start the backend (port 8000 by default)
backend/.venv/bin/python scripts/site-owner.py create
backend/.venv/bin/python scripts/local-auth.py init
backend/.venv/bin/python scripts/local-auth.py serve

# 4. Start the frontend (another terminal)
cd frontend
pnpm install --frozen-lockfile
pnpm dev
```

Open <http://127.0.0.1:5173>. The admin entry is `/admin`. The Chinese docs cover local setup, test databases, deployment, the owner showcase and managed accounts. [Docs](docs/) · [Production deployment](docs/66-production-deployment.md) · [Owner showcase](docs/55-single-owner-showcase.md) · [Managed accounts](docs/56-admin-users-personal-showcase.md) · [Legacy README](docs/00-legacy-readme.md)

## Configuration and operations

- **Optional AI assistant**. Set `AI_BASE_URL`, `AI_MODEL` and `AI_API_KEY` in the backend environment to enable new prompts. Set `AI_ASSISTANT_ENABLED=false` to disable new prompts while keeping saved chats available to view. Store secrets only in the server environment (locally, the Git-ignored root `.env`). Keep them out of `PUBLIC_*` variables and the repository. [Environment example](.env.example) · [Assistant design](docs/engineering/runnote-ai-assistant-design.md)
- **Database upgrades**. Before using the new UI, upgrade the database to the release's Alembic head, which includes `0032_running_diary`, `0033_ai_assistant`, `0034_drop_ai_reports`, `0035_mobile_sessions` and `0036_health_daily_summaries` (`0034_drop_ai_reports` irreversibly drops the legacy `ai_reports` table; `0036_health_daily_summaries` adds isolated private health-preference and daily-summary tables). Back up existing production databases and rehearse the restore before migrating. These migrations guard against unsafe downgrades when tables hold data or after irreversible drops. To recover after a migration, fix forward or restore the pre-migration backup according to the deployment guide. Restoring discards writes made after the backup. [Production deployment](docs/66-production-deployment.md)
- **Versioning and releases**. Web (frontend, backend and server release bundle) and the Android app have independent version numbers in [`versions/web`](versions/web) and [`versions/app`](versions/app), kept in sync with their manifests by `scripts/version.py --target web|app`. Releases happen only when a maintainer pushes a `web-v*` or `app-v*` tag; merging to `main` never publishes a release. [Release pipeline](docs/102-release-pipeline.md)
- **Streaming proxy**. Reverse proxies must forward `text/event-stream` promptly, without buffering the response for compression or delivery. The bundled Caddy config sets `flush_interval -1` and a 60-second response-header timeout on the assistant message endpoint. The backend sends SSE headers before waiting for the model. The SvelteKit proxy allows 195 seconds for this endpoint, covering the backend's per-turn streaming deadline (90 seconds by default, up to 180 seconds). [Caddy config](infra/native/Caddyfile) · [Assistant design](docs/engineering/runnote-ai-assistant-design.md)

## Tests

```bash
# Backend
(cd backend && .venv/bin/pytest tests/unit -q && .venv/bin/ruff check app migrations tests)

# Frontend
(cd frontend && pnpm test && pnpm check && pnpm build)
```

Backend integration tests and e2e tests need a dedicated `_test` PostGIS database and never touch the development database; they are skipped when it is not configured.

## Privacy

- Email, file names, notes and raw GPX/TCX never appear in public responses.
- The browser renders track GeoJSON. The basemap service receives requests for public styles, fonts, sprites and tiles for the current viewport.
- After you consent, the assistant sends the configured model service a system prompt with the date and time zone, your current prompt, recent messages from the same chat, available tool definitions and allowlisted query results. These can include running statistics, individual activity metrics with UUIDs and dates, coarse place names such as provinces and cities with footprint counts, and frequent-route group summaries. Tool results exclude activity titles, tags, notes, precise coordinates, raw imports and their filenames, photos, account information and other users' data. Text you enter in the chat goes to the model with your prompt. You can revoke consent in the assistant. [Assistant design](docs/engineering/runnote-ai-assistant-design.md)
- Health Connect data stays on-device by default. Only after the user enables "daily summary upload" does RunNote upload allowlisted daily aggregates (steps, distance, active calories, heart rate, sleep stages, HRV, SpO2, VO2 max, weight and body fat). It never uploads raw samples, GPS tracks or exercise-session details. Users can delete the server data and disable upload at any time. Activity fills are written only after preview and confirmation, and only into missing fields. [Health Connect sync](docs/108-health-connect-sync.md)
- Running diaries and photos are accessible only to the account that owns them and stay out of public showcases, share posters and AI context. Uploads become metadata-free PNGs. RunNote discards the originals and stores the processed images in PostgreSQL as part of the database backups. The separate wellbeing journal is also private to its owner and excluded from AI context. [Running diary](docs/94-running-diary.md)

## Documentation

Design, verification and operations records, the UI design system and the coding agent guide are maintained in the repository. [Docs](docs/) · [Design system](docs/design-system/README.md) · [Agent guide](AGENTS.md)

## License

[MIT](LICENSE) © 2026 TingChieh
