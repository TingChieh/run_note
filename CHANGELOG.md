# Changelog

All notable changes to RunNote (Web, Backend, and Android Companion) are documented in this file.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and RunNote adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html) (`MAJOR.MINOR.PATCH` and `-(alpha|beta|rc).N` prereleases):
- Routine small updates and bug fixes use **patch** increments (`2.6.1`, `2.6.2`, …, `2.6.10`, up to `99`).
- Backwards-compatible feature updates use **minor** increments, including multi-digit minors (`2.10.0`, `2.11.0`, …, up to `2.99.0`); never collapse `2.10.0` to `2.1.0` and never zero-pad (e.g., `2.010.0` is invalid).
- **Major** increments are reserved for true major/breaking releases.
- `alpha` / `beta` / `rc` prereleases stay monotonically ordered before their target final release.

> **Release history note**: Prior to establishing the automated `v*` GitHub Release pipeline, RunNote tracked versions in `backend/pyproject.toml` (starting at `1.0.0` in PR #96) and deployed native server tarballs without Git tags or GitHub Releases. Releases `v2.7.0` through `v2.8.0` were legacy combined releases using unprefixed `v*` tags. Starting after `v2.8.0`, Web (frontend + backend + native server package, driven by `versions/web`, tagged `web-vX.Y.Z`) and Android App (`android-native/`, driven by `versions/app`, tagged `app-vX.Y.Z`) follow **independent** version streams and release entries:
> - Web releases use `## [Web X.Y.Z] - YYYY-MM-DD` (validated by `scripts/version.py validate-tag web-vX.Y.Z`).
> - App releases use `## [App X.Y.Z] - YYYY-MM-DD` (validated by `scripts/version.py validate-tag app-vX.Y.Z`).
> - Each stream's release entry is independent; a Web release does not require an App entry and vice versa.

## [Unreleased]

### Added
- **Web visitor statistics** (optional, off by default): set `ANALYTICS_SCRIPT_URL` and `ANALYTICS_WEBSITE_ID` in the frontend environment to report page views to a self-hosted Umami. Only signed-out visitors are counted, and only the route template is sent, never the address, title or any ID. The privacy page describes it.
- **Web 数据说明 page** at `/guide` (also under `/workspace` and `/p/{username}`). How figures are counted, how maps work, and who sees what now live in one place; pages link to the matching section.

### Changed
- **Web phone navigation**. Below 800 px the bottom tab bar is gone; a floating top bar with a menu replaces it. The bar hides when scrolling down and returns when scrolling up. The menu holds 开跑, every section, settings and sign-out. A tap on the menu button while the page is still loading opens the menu as soon as it can.
- **Web motion**. Page changes fade in as they slide, and chart draw-ins, folding sections and easing curves share one set of tokens.
- **Web disclosures** share one style, and data tables are titled 查看…. The dashboard's coverage figures are a table.
- **Web wellbeing on phones** sets each answer on a horizontal bar instead of a dial; the value sits beside the name and can be typed. Tablets and desktops keep the dials.
- **Web user management** lays every user out as a block when the table does not fit, so all switches and actions are on screen.
- **Web settings tabs on phones** stay on one row that scrolls sideways.
- **Web back links** sit above the title on every child page, named after the parent page.
- **Web distances** in the recap, annual story, 一起跑步 and their share images show at most one decimal, like the rest of the site.
- **Web AI assistant** shows the data-use notice first; quick prompts appear once it is accepted.
- **Web site settings** no longer offer 侧栏副标题, which was shown nowhere. The stored value and the API field are unchanged.
- **Web section headings** are Chinese only. English numbered labels stay on share images and the annual story.
- **Web dividers**: perforations separate sections; hairlines separate everything inside one.
- **Web phone headers** are shorter. Secondary actions of 跑步记录 and AI 助手 move into a ⋯ menu.
- **Web dashboard on phones** lists the week, month and year goals as one table, followed by the streak.
- **Web corners** follow one scale by role: 2 px for chart marks, 4 px for labels, 10 px for anything pressed or typed into, 12 px for blocks and maps, 16 px for a sheet of paper, 24 px for floating layers.
- **Web dialogs** share one frame. Cancel comes first and the action last; buttons in a dialog have the same height and shape. Deleting a shoe, a workout or a template now uses the red button.
- **Web date fields** for a shoe's purchase date and for back-filling medicine use the shared date picker; date and time fields have the same outline and height as text fields.
- **Web activity detail on phones** no longer shows the footprint card deck, nor loads the list behind it.

### Fixed
- **Web footprint map** keeps the country names on one line. With many countries they were squeezed into two or three lines each; the row now scrolls sideways and shows the chosen country.
- **Web wellbeing and device-health notes** no longer claim nothing is sent to the AI assistant; the guide states what is sent after consent.
- **Web privacy policy** now says that, after consent, assistant questions may use daily health totals, strength training and wellbeing ratings, sleep, symptoms and medicine counts. It previously said wellbeing and health data were never sent. Effective 2026-12-24.
- **Web records on phones** no longer show a stray dashed line down the left edge of the 10K and total panels.
- **Web dashboard recent records** are all the same size; long titles are cut with an ellipsis instead of making their card taller.
- **Web spacing**. Run details, the finished-run receipt, recording dialogs, city exploration and the annual story regain gaps that had collapsed to zero.
- **Web login and privacy pages on phones** start at the same height as every other page, and an empty dashboard trend no longer leaves a chart-sized gap.
- **Web wellbeing drafts**. When a session expires in any wellbeing tab, signing back in with the same account in the same browser tab restores unfinished journal, dose, side-effect and medication forms when reopened. Drafts expire after two hours.
- **Web wellbeing**. Editing a dose now rejects a pill count combined with a manual amount or unit, leaving the record and stock unchanged. If a device summary request detects an expired session while switching tabs, the journal keeps unsaved day answers for the same account in the current tab.

## [Web 2.10.1] - 2026-12-16

### Added
- **Strength training log** (#252, #254). Record workouts at `/activities/strength` or `/workspace/activities/strength`. The private `/api/v1/me/strength/*` API provides exercise suggestions, training volume, estimated one-rep max and personal bests.
- **Templates and set check-off**. Save up to 50 named templates per account from workout details. Starting a template lays out the planned sets. Only checked sets are saved. Replacing work in progress or overwriting a template requires confirmation.
- **AI assistant long-term memory** (`docs/118`): per-user `soul.md` / `memory.md` documents with 50 revisions, the `/ai/memory` page (edit, history, restore, import/export), the `update_memory` tool with in-chat undo, and read tools for strength training, Health Connect daily summaries and wellbeing ratings/sleep/symptoms/dose counts (`get_wellbeing` is offered only while both wellbeing switches are on; notes and dosages are never sent).

### Changed
- **Simpler strength entry form** (Web 2.10.0): one narrow column on a centred slip (also used by the workout detail page). Exercises are divided by hairlines instead of boxes; the date uses the shared `DatePicker`, perceived effort a 1–10 scale with words (未填写 until chosen), and tapping a set number marks a warm-up. A library exercise shows its last session ("上次 11.20 · 45 kg × 12，50 kg × 10") with a one-tap 照上次.
- Drag to change weight, reps or seconds. On touch screens, hold briefly before dragging so a swipe can still scroll the page. The effort slider shows the selected value above the thumb.
- AI quick prompts now cover strength review and next-week planning.

### Fixed
- **Strength workout entry** (Web 2.10.1): pressing Enter in a set number field finishes editing without saving a partial workout. Removing a completed set or an exercise with completed sets requires confirmation and returns focus to the remaining form.
- **Strength and AI memory pages match the Web design** (Web 2.9.1): `/activities/strength` (list, detail, entry/edit) and `/ai/memory` now use the receipt sheet shell of 跑步记录 / AI 助手 (yellow ticket cap, desk background, binder holes, serrated edge, colophon). The entry form follows the 目标与隐私 layout (section titles on the left, perforated rules between sections, one well per exercise with labelled set columns and units inside the inputs), and on a 320px phone each set wraps onto two lines.

### Breaking
- AI consent changes to `ai-assistant-v2`. Previous consent no longer authorizes assistant requests. Review the new scope on `/ai` before using the assistant again.

### Upgrade notes
- From Web 2.8.23, use `ship.py --migrate` for `0037_strength_training`, `0038_ai_agent_memory` and `0039_strength_templates` after backup and restore verification. Web 2.10.0 already has these migrations.
- No new required environment variables. The minimum mobile app version stays at 2.6.0.

## [App 2.10.0] - 2026-12-16

### Added
- **Strength training** (#252, #255). Open 我的 › 训练 › 力量训练 for monthly totals, templates and the current workout. Start from a template or a blank session, reorder exercises, reuse the last session and tick off completed sets. Saved workouts include effort and warm-up flags.
- **Offline sessions**. Resume a draft after leaving the screen or restarting the app. Drafts, cached templates and previous sets are isolated by server and account. Queued uploads keep the same idempotency key across retries and can be viewed while pending.
- **Workout details** show sets, estimated one-rep max and personal records. Save a workout as a template with confirmation before overwriting an existing name.

### Changed
- Type numbers or hold for 200 ms and drag in steps of 2.5 kg, one rep or five seconds. TalkBack offers increase and decrease actions. The effort scale shares the wellbeing slider.

### Fixed
- Preserve weights on timed sets and ask before removing completed sets. Ignore stale responses and refresh history after queued uploads.

### Breaking
- Existing installations can upgrade in place. Only checked sets are included when saving a workout in the new editor.

### Upgrade notes
- Use Web 2.10.1 for all strength features. The templates section stays hidden on servers without the templates API. Android version code is `21000999`.

## [Web 2.8.23] - 2026-12-16

### Added
- **Manual and treadmill activity API** (#250):
  - `POST /api/v1/activities` creates manual/treadmill activities without GPS geometry (`source = "manual"`, `temporal_quality = "manual"`, `metrics_version = "manual-v1"`), returning `201` on creation and `200` with the current persisted view on same-payload `Idempotency-Key` replays (`409 IDEMPOTENCY_CONFLICT` on mismatched payload). Rejects unknown fields via `StrictInput`, validates `distance_m` and `timer_seconds` / `elapsed_seconds` with `Decimal` quantization, computes pace server-side via `pace_seconds_per_km`, checks `expected_owner_id` (`409 ACCOUNT_MISMATCH`) and `shoe_id` ownership/status (`404 RESOURCE_NOT_FOUND` / `409 SHOE_RETIRED`), and strips internal `_idempotency_key` / `_idempotency_hash` keys from serialized responses.
  - `PATCH /api/v1/activities/{identifier}` accepts optional `distance_m`, `timer_seconds`, `elapsed_seconds`, `calories_kcal`, `steps`, `avg_heart_rate_bpm`, `max_heart_rate_bpm`, and `incline_pct` only for `manual` activities without track segments (recomputing pace server-side). Imported runs (GPX / TCX / Mi Fitness) always return `422 METRICS_READ_ONLY` without modifying data or bumping the data version.
  - Regenerated `frontend/src/lib/api/generated/api.ts` and added unit and PostGIS integration tests covering manual activity creation, idempotency, ownership, and read-only enforcement.

### Changed
- **Consistent one-decimal distances on Web** (#247): `dashboardDistance` / `formatDistance`, the footprint province map, and remaining dashboard, goal, week-punch, and wellbeing device-metric views now always display distances with one decimal (e.g. `8.0 km`, `0.0 km`), keeping goal target inputs unchanged.
- **Tooling and cleanup**: removed unused sharing helpers from `frontend/src/lib/api/sharing.ts`, adjusted `infra/native/ops/build-release.sh`, `infra/native/ops/offsite.sh`, and ops test scripts to resolve ShellCheck `SC2337`, and enabled `pnpm lint:style` in CI and `scripts/verify.py`.

### Upgrade notes
- This release adds **no new database migration** (reuses existing `activities` and `quality_summary` JSONB; Alembic head remains `0036_health_daily_summaries`). Upgrading from `2.8.22` does not require `--migrate`; upgrading from an older schema baseline still requires `--migrate` after a backup and restore drill.
- No dependency lockfiles (`backend/requirements.lock`, `frontend/pnpm-lock.yaml`), required environment variables, or authentication/CSRF settings changed.
- `MIN_MOBILE_APP_VERSION` remains `2.6.0`; the new manual activity endpoint and optional `PATCH` metric fields are additive and backwards-compatible with existing clients.
- `App 2.8.3` is released alongside this version; uploading treadmill runs and editing manual metrics from the Android app require Web `>= 2.8.23`.

## [App 2.8.3] - 2026-12-16

### Added
- **Last-7-days overview on Health**: a card at the top of the Health tab shows how many of the last 7 days have a check-in, plus average sleep, mood, anxiety and energy, each with seven mini bars (a short tick marks a day with no entry). Tapping it opens Trends. It reads the existing `GET /api/v1/me/wellbeing/trends?days=7` and refreshes when the tab is shown and after a save or delete. If the data can't be read, the card is hidden; a failed refresh keeps the last result.
- **Liquid Glass floating chrome & map overlays** (opt-out toggle under 我的 › 外观 › 液态玻璃浮层, default on):
  - **Floating Glass Bottom Dock**: phones now use a floating 62dp Liquid Glass dock above the system navigation inset so scrolling cards softly frost and refract along its curved bezel with live scroll invalidation; the active tab glides inside a spring-animated translucent lens capsule with a 20×2dp primary bar and SemiBold label so monochrome wallpapers remain distinguishable. Pressing and holding or sliding horizontally across the dock lifts a crystal-clear optical magnifying Loupe over the tabs that tracks the finger with velocity stretch, haptic boundary ticks, and live Snell's-law refraction over icons and labels, then settles cleanly back on release. Tablets keep the navigation rail with a subtle lens highlight behind the selected item.
  - **Live TextureView map overlays**: Footprints floating controls, track/heatmap and all/year segmented pills (also supporting press-and-drag Loupe scrubbing), basemap fallback/notice surfaces, fullscreen route map bar and start/end legend, and the activity detail map fullscreen button now float on live Liquid Glass over the TextureView map. The Footprints sheet and the basemap menu stay solid so map labels never show through their text.
  - **Tactile check-in slider droplet**: dragging a wellbeing slider morphs the knob into an elongated crystal-clear glass lens with internal track magnification, a diagonal specular rim, and subtle horizontal velocity stretch (skipped when Reduced Motion or Solid mode is active). The value stays in the row header, so no extra readout covers the header or its ×.
  - **Adaptive 4-tier rendering & safety boundaries**: API 33+ uses real-time light optical RenderEffect blur + AGSL Snell's-law squircle-bezel refraction, RGB chromatic dispersion, and −120° double-rim specular lighting (matching Web's liquid-glass physics); API 31–32 uses native blur + specular Fresnel rim; API 29–30 uses a zero-capture high-opacity specular fallback; and disabling the toggle or enabling system Power Save mode drops cleanly to opaque Editorial Bento surfaces. Data cards, modal editor sheets, the outdoor Record screen, and the fixed-yellow live recording pill always stay solid.
- **Cohesive Editorial Bento motion across all screens** (all token-driven and skipped under system Reduced Motion):
  - **Navigation & shell**: top-level tabs glide horizontally by tab order with subtle depth (`200ms`); sub-screens use Material 3 shared-axis X transitions (`300ms`, emphasized easing + subtle background parallax); Footprints and Record open with `400ms` container-transform scale + fade; the floating dock, top-bar `开跑` pill, scrolled top-bar hairline/specular rim, and top-bar title animate cleanly in and out.
  - **Tactile & data-driven motion**: clickable cards, buttons, filter chips, and Health quick tiles respond with subtle spring press scale (`0.96–0.985`, zero visual change at rest) and smooth icon/spinner/selection transitions; Today's weekly goal bar and 7-day bars grow smoothly with bottom-anchored selection pop and animated readout crossfade; Records rows animate reordering and filter bar expand/collapse; Activity detail fullscreen map uses a `400ms` container-transform toggle; Footprints year stepper (`全部 ↔ 按年`), notices, and summary figures transition smoothly; Health/Medications date bars, 7-day overview mini bars, check-in form ↔ sleep-picker sheet steps, Trends chart reveal + sliding scrubber guide line, Report custom range inputs, Goals banners, Shoe detail status, Account banners, and offline banners all animate cleanly without shimmer on skeletons.
- **Indoor treadmill running flow** (#250):
  - **Mode switch & live timer**: tapping `开跑` now offers a Liquid Glass segmented bar to switch between **户外 GPS** and **跑步机** without requesting location permission or turning on GPS. The live treadmill screen stays on a ≥ 15:1 solid high-contrast safety surface with a large elapsed timer, wake-lock toggle, speed (`km/h`) and incline (`%`) liquid sliders with `− / +` steppers and drag `Loupe` magnification (estimating reference distance/pace from selected speed segments without fabricating distance when speed is unset), smooth pause/resume morphing, a fixed-yellow return pill (`● 跑步机 · MM:SS · 返回`) when navigating away or locking the screen, and hold-to-finish calibration.
  - **Quick-log & calibration review**: **跑完了？直接记一笔** and post-run calibration open a review sheet with direct distance entry, `±0.1 km` nudges, a scrollable precision ruler with a `Loupe` lens, `3 / 5 / 8 / 10 km` presets, duration slider/presets and exact minute/second entry, date/time picker, incline Liquid Glass segmented selector (`0% / 1.0% / 2.0% / 5.0%`), active shoe binding, and collapsible extra fields (heart rate, calories, steps, title, default category `跑步机`, notes).
  - **Indoor distance ruler & offline queue**: manual runs without GPS render an interactive indoor distance ruler in Activity Detail with drag `Loupe` kilometer split estimates. Unuploaded runs are persisted atomically to `noBackupFilesDir/runnote_treadmill_v1.json` isolated by `(server, account)` hash—leaving `RecordingDatabase` v1 schema and Android permissions unchanged—and uploaded automatically in the foreground using `Idempotency-Key`.

### Changed
- **Editorial Bento redesign with hybrid Material You**:
  - Every card uses one face (white on warm paper in light mode, warm charcoal in dark mode) with a hairline border and a unified three-tier corner radius system (#250): `full` for pills, buttons, filter chips, segmented bars, status badges, and progress bars; `16dp` (`large`) for top-level cards, grouped month cards, map frames, bottom-sheet top corners, and snackbars; `12dp` (`medium`) for recessed sub-metric wells, row date tiles, text fields, inline banners, rulers, and `40dp` slider tracks; and `28dp` (`extraLarge`) for modal dialogs and two-row floating glass docks.
  - Material You now takes only the accent colours from the wallpaper. Neutral surfaces stay on the brand palette, and the combined scheme must pass the same contrast checks against the card face, otherwise the brand scheme is used. The checks also cover text on the secondary and tertiary colours and containers.
  - Navigation:
    - Compact phones use a floating 62dp Liquid Glass dock with a sliding lens capsule and 20×2dp top primary bar; wider screens use a navigation rail with a 3×24dp leading bar and subtle lens highlight.
    - `开跑` appears only on Today: as a top-bar pill on phones, at the head of the rail on wider screens.
    - Only the live recording pill floats above the dock/content in fixed yellow; snackbars use frosted glass chrome.
    - The top bar keeps the warm paper surface and adds a subtle specular bevel and 1dp hairline once the page scrolls.
  - Today merges the week and the 7-day bars into one card with recessed Bento sub-metric wells, a `28dp` liquid-fill weekly goal pill with semantic progress badges, horizontal scrub-enabled 7-day liquid gradient bars with a floating Liquid Glass readout capsule, a route sparkline badge on Footprints, and sleep/recovery as two small cards.
  - Health, Trends, Records, Activity Detail, Shoes, Goals, and Footprints adopt the same tactile Editorial Bento × Liquid Glass language: Health date bars float in a Liquid Glass capsule; quick-entry tiles (`用药` / `趋势` / `总结`) carry tinted vector emblems; the 7-day overview and check-in summary show live vector glyphs and Chinese state pills; Trends adds a press-and-drag Liquid Glass range selector (`7 天 / 14 天 / 30 天`) and 120fps horizontal chart scrubbing with a soft area gradient, glowing cursor bead, and floating Liquid Glass readout chip; Records uses opaque editorial sticky month bars that reveal a 1dp bottom hairline when pinned; Activity Detail and Footprints summary stats use recessed Bento wells; Shoes add liquid mileage wear bars with status pills (`状态良好` / `临近更换` / `建议更换`); and Goals add one-tap km preset chips.
- **Records, Activity Detail, filter sheet, and top-bar polish** (#250):
  - Removed the `⚠` quality warning indicator from Today and Records list rows, and clipped grouped month card press ripples to the `16dp` outer contour with the border drawn on top.
  - Streamlined Activity Detail by removing the `数据质量` and `地图与隐私说明` bottom sections, adding matching vector icons on primary/detail metrics and the `私密` badge, laying out `步数` as a full-width closing row, and supporting manual-only editing of distance, duration, and incline.
  - Updated `筛选记录` with a Liquid Glass `月份` segmented bar and flat tonal filter chips, and redesigned `选择月份` with a unified flat tonal year capsule (`回到今年` shortcut when viewing another year) and a 3×4 Bento month grid showing actual run counts and highlighting the current month.
  - Switched top-bar action pills on solid paper surfaces to flat borderless tonal pills with press ripples clipped inside the pill contour, reserving Liquid Glass for overlays floating above scrolling content or maps.
- **Daily check-in editor**:
  - The Health tab shows a summary of the day's check-in using human Chinese state words instead of raw `x/10` digits; editing opens a bottom sheet grouped into 睡眠 and 身心状态.
  - Each 0–10 rating uses a thick `40dp` rounded liquid-pill track in the measure's colour with a live-morphing minimal vector glyph (moon glow, smile arc, anxiety wave, energy bars, focus rings, balance beam) and a tinted Chinese state pill (e.g. 踏实, 愉快, 轻微) instead of raw numbers. Unanswered tracks show a dashed recessed well with subtle anchor dots and a prompt; dragging lifts a crystal-clear Liquid Glass Loupe over the fill edge with optical magnification and light haptic ticks while vertical swipes still scroll the sheet.
  - Night wake-ups use fast one-tap quick chips (`整晚没醒`, `1 次`, `2 次`, `3 次`, `4+`), with an expandable `4–10` fine stepper when `4+` is selected, preserving full 0–10 backend precision and TalkBack range semantics.
  - Sleep duration stays a tappable row that opens the hour/minute picker; a value it can't read shows 请重新选择.
  - All check-in controls stay accessible with TalkBack, which reads each row's name and state once, then its ×.
  - At 200% font size the sleep-duration row puts the value under the label, night wake-up chips wrap cleanly, and the 7-day overview moves the mini bars underneath so nothing wraps awkwardly or gets cut off.
- **Health, medications, trends and report on the native design** (#246): receipt-style elements are replaced with Material 3 surfaces, banners and buttons. Medicine cards keep 吃了/补货/盘点 and move the rarer actions into an overflow menu; report periods are filter chips.
- **Records list** (#248): filters are chosen only in the top-bar sheet. While any filter is active, one row shows the selected chips, the count and 清除. Each run takes two lines.
- **Distances always show one decimal** (#247), e.g. `8.0 km` and `0.0 km`, rounded half-up to match the Web. Goal targets keep what was typed, and the live recording readout keeps two decimals.

### Fixed
- The 7-day overview now refreshes when a queued check-in for any day is saved on retry; previously only a manual save, delete, or returning to the Health tab refreshed it.
- The full-screen route map no longer leaves a black strip at the bottom. Maps now render through a TextureView, which follows the size change when the top and bottom bars go away.
- **Footprints transition jump and initial open stutter** (#250): preserved standard top-bar content insets on barred routes with smooth top-bar fade transitions so opening Footprints no longer shifts Today or Records into the status bar; split GeoJSON simplification and external style merging into separate `Dispatchers.Default` tasks, deferred native `MapLibre` surface mounting behind a lightweight map-paper veil until after the transition, and added a session-level style cache in `OpenFreeMapStyleFetcher`.
- **Top-bar long-press ripple clipping** (#250): moved the ripple indication inside the clipped pill container so long-pressing top-bar actions no longer renders a square highlight.
- **Manual edit precision, review timezone, and quick-log idempotency** (#250): omitted untouched sub-display-precision metric fields from `PATCH` payloads during title/metadata-only edits, aligned quick-log default date/time with the resolved account timezone used on submission, and reused a single saved `Idempotency-Key` across quick-log retries while blocking duplicate concurrent submissions.

### Upgrade notes
- No database migration is required when upgrading from `2.8.2`. Existing features remain compatible with older servers (if the 7-day trends endpoint is missing, the overview card stays hidden). Uploading new treadmill runs and editing manual activity metrics require **Web `>= 2.8.23`**; against an older server (`404`/`405`), queued treadmill runs stay safely on device with a prompt to upgrade.
- Zero new Android permissions are added, and `RecordingDatabase` v1 schema is unchanged.
- Native Android APK installs upgrade in place with the same `com.tingchieh.runnote` application id and release keystore (`versionCode 20803999`).
- Visual QA: Robolectric screenshots (including updated B3/B4 shell and component baselines) across light, dark, dynamic palettes, 320dp at 200% font, map overlays, and the check-in editor, plus live API 36 hardware-GPU emulator verification covering scrolled Today & Records docks, Appearance live refraction preview, live TextureView Footprints map opening/panning, dark mode, the full treadmill recording/calibration/quick-log flow, top-bar tonal pills and long-press ripple clipping, grouped-row ripple clipping, filter/month-picker sheets, and Activity Detail. No physical device was checked.
- `Web 2.8.23` is released alongside this version.

## [Web 2.8.22] - 2026-12-12

### Added
- **Uploaded daily health summaries in Settings** (#244): 设置 → 目标与隐私 → 设备健康数据 has a read-only “查看已上传的每日汇总” list (GET only, read when opened), so the summaries stay viewable when 身心健康 is turned off.

### Changed
- **Restock and stock-count responses carry the stock they started from** (#244): `POST /api/v1/me/wellbeing/medications/{id}/stock` and `/stock/count` now also return `stock_before` (pills on hand just before this change, `null` before the first stock entry) and `stock_after`, read while the medicine row is locked. The fields are additive; existing clients can ignore them.
- **A dose can switch between pills and amount** (#244): `PATCH /api/v1/me/wellbeing/doses/{id}` with `dose_amount` and `dose_unit` but no pill count (or with `pills: null`) turns the dose into an amount-only dose and clears its pills, so it no longer counts against stock; sending `pills` turns it back. A lone `pills: null`, or only one of amount and unit on a pill dose, is refused with 422 and leaves the dose unchanged. The Web dose editor offers 按颗数 / 按剂量 on every dose.

### Fixed
- **Stale “原有” in stock notices** (#244): restock and count notices on Web used the stock from the page's last list read, so a dose or restock from another device in between showed the wrong starting stock. They now use the server's `stock_before` / `stock_after`.
- **First restock after earlier doses** (#244): when a medicine had no stock entry yet, the first restock's `stock_after` was just the restocked amount; it now subtracts the doses logged before it, matching the medicine's reported stock. `stock_before` stays `null`.
- **Medicine choice after a partial save** (#244): when a dose with a newly typed medicine saved but a side effect and the medicine-list refresh both failed, the editor collapsed the typed name and showed no medicine selected. The typed name now stays in “其他药物” until the list is read, then its own choice is selected; a retry still edits the saved dose without writing it or its side effects twice.
- **Duplicate print caveat** (#244): the printed wellbeing report showed two overlapping “not a cause” notes under side effects when preceding doses were listed; it now shows one.
- **docs/115 wording** (#244): “站主” → “本人” and “设置 → 偏好” → “设置 → 目标与隐私”.

### Upgrade notes
- This release adds no new database migration (`pills` was already nullable). The release package contains the current server and the accumulated migrations; production is deployed directly from its existing baseline with `--migrate`, after a backup and a restore drill.
- Two known limits listed for `2.8.21` no longer apply: a pill dose can now be switched to an amount, and the uploaded daily summaries are viewable from Settings without wellbeing enabled.
- The App stream is unchanged by this release (App remains at `2.8.2`).

## [Web 2.8.21] - 2026-12-09

### Added
- **Web wellbeing parity with the native Android app** (#242): the Web `/wellbeing` page now covers the same medication, report and health-summary flows as the Android client. This is a frontend-only change; there is no backend, API or database schema change in this release.
- **Medication doses by amount and unit** (#242): a dose can be recorded by amount and unit as well as by pills.
- **设备 tab with uploaded daily health summaries** (#242): a read-only view of the daily health summaries uploaded from the Android app. It only reads (`GET`), shows only the metrics that were actually uploaded, and has empty, error and signed-out states.

### Changed
- **Stock notices show before and after** (#242): restock and stock-count notices state the stock before and after the change.
- **Wellbeing report** (#242): timed side effects show the preceding dose (on screen and in print); the report shows an on-screen non-diagnostic coverage caveat and a reason when a custom date range is invalid; no comparison claim is made when the preceding period could not be read.
- **Trends summary line** (#242): the summary line uses the day count of the data shown.

### Fixed
- **Side-effect save failure recovery** (#242): when a side effect failed to save after its dose was saved, the dose editor closed and the day was not re-read. The editor now stays open and re-reads the day, and a retry writes neither the dose nor the same side-effect name twice.

### Upgrade notes
- This release adds no new database migration. The release package contains the current server and the accumulated migrations; production is deployed directly from its existing baseline with `--migrate`, after a backup and a restore drill.
- Known limits:
  - A dose already recorded in pills cannot be switched to an amount, because `PATCH` can replace `pills` but cannot clear it.
  - The 设备 tab lives inside the wellbeing page, so it requires wellbeing to be enabled for the account.
  - Visual QA was done with synthetic API and synthetic data only; no manual check was made against a real backend or a real device upload.
- The App stream is unchanged by this release (App remains at `2.8.2`).

## [App 2.8.2] - 2026-12-09

### Changed
- **Android 14+ predictive back across the native Android app** (#240): system back gesture previews are enabled app-wide. The manifest opt-in and Navigation Compose's preview for in-app page pops were already present in `2.8.1`; this release closes the gaps listed below. Surfaces that handle back themselves, such as dialogs and the full-screen activity map, still close on release without a page preview.
- **Native Android login → Server Settings transition** (#240): the one page that is not a navigation destination now has a seekable predictive transition. The back gesture previews the login screen, cancelling restores Server Settings, and releasing closes it once, the same as `取消`. Opening and closing it with buttons now uses the same shared-axis motion as the signed-in app; under reduce-motion the gesture does not scrub and the pages swap without animation.

### Fixed
- **Native Android medication editor back-press while saving** (#240): back no longer falls through and leaves the medication page in the middle of a save; it is ignored until the save finishes.

### Added
- **Predictive back regression tests** (#240): Robolectric tests drive gesture start, progress, cancel and release for tab and pushed pages, the unsaved-edit confirmation, the recording screen (leaving it never pauses, finishes, discards or uploads a run), the medication editor and Server Settings.

### Upgrade notes
- No database migration or server-side change is required when upgrading from `2.8.1`.
- Native Android APK installs upgrade in place with the same `com.tingchieh.runnote` application id and release keystore (`versionCode 20802999`).
- Visual QA on an Android 14+ device was not performed. The automated tests check routing, state and composition during the gesture, not rendered pixels or frame timing.

## [App 2.8.1] - 2026-12-08

### Changed
- **Native Android navigation shell IA** (#227): migrated top-level navigation to four bottom tabs / rail destinations (`今天` Today, `记录` Records, `健康` Health, and `我的` Account, falling back to three tabs when health is unavailable), moved Footprints to a pushed full-screen route reachable from Today and Records, scoped the StartRun FAB to Today and Records, kept the live fixed-yellow recording pill visible across all tabs and Footprints, and added repeated-tap scroll-to-top and midnight rollover handling.
- **Native Android login, server settings, and My hub** (#228): redesigned Login, Server Settings (with bare-host URL normalization, live target preview, connectivity check, and recording-in-progress switch lock), and the My account hub in native Material 3.
- **Native Android Today dashboard** (#229): redesigned Today in native Material 3 with localized date header, weekly distance hero and weekly goal progress, 7-day interactive distance bars (including cross-year calendar support), foreground-only today health summary (4 metrics cleared on leave/background), recent 3 runs, footprints summary card, yearly total, offline cache snapshots (`calendar`, `streaks`, `goals`), and an expanded two-column layout.
- **Native Android Records list** (#230): redesigned Records with native Material 3 list rows, category and month filter chips, a Year+Month picker sheet, sticky month headers with cached calendar totals, automatic pagination with retry preserving loaded rows, offline banner/cache support, and 320dp + 200% font scale and TalkBack accessibility support.
- **Native Android Activity Detail** (#231): redesigned Activity Detail with a 280dp static map hero that opens an edge-to-edge full-screen interactive map, core and 7-item detail metric grids, and data quality warnings.
- **Native Android Health & wellbeing** (#234): redesigned the Health tab with a 30-day date bar, 4 key metrics expandable to all 12 grouped Health Connect metrics (keeping private health data local-only on device), single-action permission/error recovery states, 0–10 sliders for the six existing wellbeing ratings (`开心程度`, `焦虑`, `精力`, `注意力`, `日常功能`, `睡眠质量`), an hour/minute sleep duration picker and night wake-up stepper, and moved the optional opt-in daily cloud summary copy under `数据与隐私`.
- **Native Android Footprints** (#236): redesigned Footprints as an edge-to-edge full-screen map with floating controls (route/heatmap mode, all/yearly range, basemap picker including Liberty, fit/zoom/refresh) and a non-modal nested-scroll bottom sheet showing summary counts, recent routes, and province list, preserving camera and sheet state per session without changing geometry, aggregation, or basemap privacy behavior.
- **Native Android recording screen visual alignment** (#238): aligned `RecordScreen` layout, typography, spacing, surfaces, button sizes, and tokens with the native Material 3 redesign (strictly visual; recording state machine, foreground service, GPS tracking, upload queue, notifications, hold-to-finish timing, and fixed recording safety surfaces are unchanged).

### Added
- **Native Android appearance & profile management** (#228): added an Appearance page (theme mode selector and API 31+ Material You dynamic color toggle, enabled by default, while keeping fixed data and safety colors unchanged) and Profile management (display name, bio, IANA timezone, Photo Picker avatar upload/delete, username change, and password change without persisting credentials or avatars to offline cache).
- **Native Android activity editing, deletion, and shoe binding** (#231): added native activity edit, deletion with confirmation dialog, and active shoe binding from Activity Detail.
- **Native Android running goals and shoes management** (#237): added Running Goals (weekly, monthly, and yearly distance targets with immediate Today update on weekly goal save) and Shoes management (active/retired list, detail, create/edit, retire/reactivate, and confirmed delete when unused) under My, plus `管理跑鞋 →` links from Activity Detail's shoe row and picker.

### Upgrade notes
- No database migration or server-side change is required when upgrading from `2.8.0`.
- Native Android APK installs upgrade in place with the same `com.tingchieh.runnote` application id and release keystore (`versionCode 20801999`); users may need to sign in again if the native session is invalid.

## [Web 2.8.0] - 2026-12-05

> Legacy combined `v2.8.0` release baseline (shared with App `2.8.0` prior to splitting Web and App version streams).

### Changed
- Recorded as the `2.8.0` Web/server baseline with no backend, frontend, or database schema changes from `2.7.4`.

### Upgrade notes
- No database migration or server-side change is required when upgrading from `2.7.4`.

## [App 2.8.0] - 2026-12-05

> Legacy combined `v2.8.0` release baseline (shared with Web `2.8.0` prior to splitting Web and App version streams).

### Added
- Native Android "健康与身心" daily screen (item 272 phase 1): Health Connect sleep/recovery summary with all 12 metrics, the daily wellbeing check-in (load, save, delete, local drafts that survive process death, foreground-only retry, conflict-safe saves), and the optional, default-off cloud daily health summary with explicit upload and delete. No server-side change is required.
- Native Android "用药" screen (item 272 phase 2A), opened from the daily health screen: medications CRUD with server-side stock, average use and days left; per-day doses (quick log with undo, custom dose by pills or amount, edit, delete, multi-day backfill with created/skipped counts); restock and stock count with before/after feedback. Owner-only, online-only writes (no offline queue). No server-side change is required.
- Native Android side effects on doses (item 272 phase 2B): the dose editor offers "副作用（可选，点选）" (the medicine's own side effects, the nine common ones, earlier names, plus "其他副作用"); side effects are saved after the dose, edited by editing the dose (only added/removed names are written), shown as one-line tags with "+N" under each dose, and old unlinked side effects can be deleted after confirming. A side-effect failure after the dose was saved keeps the editor and re-reads the day; a retry never writes the same name twice. No server-side change is required.
- Native Android "趋势" screen (item 272 phase 3A), opened from the daily health screen (also reachable without medications): 7 / 14 / 30 account-local day range selector, five Compose Canvas trend charts (mood, anxiety, energy & focus, functioning, and above/below-baseline sleep with wakeups) preserving missing-day gaps with accessible summaries and collapsible per-day data tables, and a side-effect calendar summary reading unique names from `GET /days/{date}`. Owner-only, memory-only, no backend change required.
- Native Android "总结" wellbeing report & CSV export screen (item 272 phase 3B), opened from the daily health or trends screen: 7 / 14 / 30 day presets plus validated custom date range (≤ 366 days) comparing against the immediately preceding range of equal length, faithful summary sections (overview, five rating measures, sleep, medications & dose changes, symptoms & preceding doses, expandable notes, and non-diagnostic coverage caveats), and owner-only CSV exports (`entries`, `doses`, `symptoms`) cached under `FileProvider` with stale-file cleanup and Android share sheet handoff. No backend change required.

### Upgrade notes
- No database migration or server-side change is required when upgrading from `2.7.4`.
- Native Android APK installs upgrade in place with the same `com.tingchieh.runnote` application id and release keystore (`versionCode 20800999`); users may need to sign in again if the native session is invalid.

## [2.7.4] - 2026-12-05

### Added
- Native Android client (Kotlin + Jetpack Compose, `android-native/`): Compose scaffold, design token theme and mobile Bearer auth (#205); read-only Companion with dashboard, activities, activity detail map and footprints (#208); read-only Health Connect with offline cache and account-isolated incremental sync (#210); native GPS recording with foreground service, process recovery and offline upload (#213, hardening in #214).
- Native Android Phase B: specs, Android token split and brand/Material You theme (#215), unified adaptive navigation shell (#216), Material 3 base component layer (#217) and shell/component screenshot baselines (#218).
- Native Android in-app self-hosted server URL (#219).

### Changed
- The Android release APK (`runnote-android-v*.apk`) is now built from the native client in `android-native/` and signed with the existing release keystore; the legacy Capacitor app is no longer the released APK. `release.yml` builds, audits and signs `android-native`.
- The legacy Capacitor Android project moved from `android/` to `capacitor/`, and its legacy CI was dropped (#211).
- CI: cached Noto CJK fonts and rebalanced frontend-ui across 6 shards (#206).

### Upgrade notes
- No database migration or server-side change is required when upgrading from `2.7.3`.
- Android installs of `2.7.3` or earlier upgrade in place (same `com.tingchieh.runnote` application id and release keystore, `versionCode 20704999`). The native app keeps its own sign-in, so you will be asked to sign in again after upgrading.

## [2.7.3] - 2026-12-02

### Added
- Cross-platform design system source of truth: tokens, component specs, assets and reference docs (#201).

### Fixed
- Activity share image: Save PNG / Share stay disabled until the redrawn image matches the current style and data; failed redraws offer a retry (#202).
- Session expiry keeps unsaved drafts on wellbeing, activity edit, profile, goals/privacy and running goal forms, and wellbeing restores over a newer save show a conflict instead of overwriting (#202).

### Upgrade notes
- No database migration is required when upgrading from `2.7.2`.

## [2.7.2] - 2026-12-02

### Changed
- **Editorial Receipt Web UI**: Receipt-first redesigns of the together map (#191), AI assistant (#193), wellbeing (#194), admin (#196), and privacy policy (#197) pages.
- CI: sharded and rebalanced the Playwright UI suite across 4 shards (#195).

### Fixed
- Resolved UI audit P2 issues RN195-03 and RN195-04 (#199).
- Pinned wellbeing history clock dates in tests (#192).

### Upgrade notes
- No database migration is required when upgrading from `2.7.1`.

## [2.7.1] - 2026-11-28

### Fixed
- **Android Companion Full Web UI Loading**:
  - Restored remote RunNote origin loading (`CapConfig.Builder.setServerUrl(serverUrl)` via build-time `RUNNOTE_SERVER_URL`) as the default Android `MainActivity` entry point instead of the P0 local offline shell, restoring full Web UI navigation (dashboard, activities, activity detail, footprints, and login).
  - Restored `ServerUrlPolicy` startup validation, `RunNoteWebViewClient` same-origin enforcement against `RUNNOTE_SERVER_URL`, and `CookieManager.flush()` on `onPause()` / `onStop()` without clearing WebView cookies on launch.
  - Preserved the P0 static mobile bundle (`frontend/src/mobile-routes`), `RunNoteTransport` plugin/core code, and P0 tests intact for future work.

### Breaking
- None. Existing Android installations (`2.5.1` / `2.7.0`) upgrade in place (`versionCode 20701999`) when signed with the same release keystore.

### Upgrade notes
- No database migration or server-side change is required when upgrading from `2.7.0`.

---

## [2.7.0] - 2026-11-28

### Added
- **Unified Version Management & Automated Release Pipeline** (#159):
  - Added repository-root `VERSION` as the single source of truth across Web (`frontend/package.json`), Backend (`backend/pyproject.toml`), and Android (`android/package.json` and `android/native/app/build.gradle`), managed by `scripts/version.py` (`show`, `check`, `sync`, `set`, `bump`, `validate-tag`, `verify-cert-pin`).
  - Added SemVer prerelease support (`alpha` / `beta` / `rc`) across backend `/api/v1/admin/version`, frontend version/capabilities parsing, and a strictly monotonic Android `versionCode` formula (`MAJOR * 10_000_000 + MINOR * 100_000 + PATCH * 1_000 + STAGE_CODE`, where `alpha.N = 100+N`, `beta.N = 200+N`, `rc.N = 300+N`, final `= 999`).
  - Added `v*` tag-triggered GitHub Actions release workflow (`.github/workflows/release.yml`) with SemVer/manifest/changelog/non-overwrite validation, full backend/frontend/infra/Android quality and compatibility gates, secret-backed Android release APK signing, `aapt2`/`apksigner`/permission verification, SHA-256 checksums, and atomic draft-to-published GitHub Release creation.
  - Added `CHANGELOG.md` and standalone release operations guide (`docs/102-release-pipeline.md`).
- **Mobile Offline Shell & Native Bearer Auth** (#156, #157):
  - Added backend mobile bearer authentication (`/api/v1/mobile/auth/login`, `/refresh`, `/logout`), opaque token rotation with replay revocation, `GET /api/v1/client/capabilities` version/feature negotiation, and Alembic migration `0035_mobile_sessions`.
  - Added static mobile bundle build (`pnpm build:mobile` into `android/public`), Android `RunNoteTransport` native plugin with Android Keystore token storage, APK minimal-permission audit (`android/scripts/audit-apk-permissions.py`), and Android CI job.
- **Editorial Receipt Design — Foundation & Mobile Six-Screen Experience** (#158, #174):
  - Introduced shared Editorial Receipt foundation tokens, paper/receipt/ledger primitives, and refreshed the Web Data Summary page (`/dashboard`), removing the redundant floating phone top bar below `800px` (`docs/101-editorial-receipt-phase1.md`).
  - Delivered the Editorial Receipt mobile six-screen experience (`docs/107-editorial-receipt-mobile.md`):
    - **Home (`/dashboard`)**: `<800px` goal ordering (`week → streak → month → year`) and a `<640px` 7-day stacked-block weekly punch card (`week-punch.ts`) cached independently of the browsed calendar year, handling cross-year weeks and rendering an active dot with zero blocks for missing- or zero-distance active days.
    - **Pre-run (`/activities/record`)**: High-contrast GPS accuracy readout, ruled pre-run checklist, sticky primary start action, and flat hairline upload queue.
    - **Outdoor Recording & Paused (`/activities/record`)**: `<800px` immersive high-contrast mode with a single-line status indicator (recording state, GPS accuracy, offline badge), `min(8.5rem, 31vw)` hero distance, two-column `3.25rem` duration/pace figures, touch-lock button, native live per-km split extraction (`recording-splits.ts` with 7-decimal point backfill, bounded 2-retry bridge recovery, in-place stationary timing, pause-segment isolation, 950–999 m partial-tail labeling, and full-km-only fastest-split comparison), plus a paused resume action and 1.5-second hold-to-finish-and-save with a WCAG 2.5.1 safe-area-centered confirmation dialog kept visible above the fold at `320×640`.
    - **Done Receipt (`/activities/record`)**: Serrated receipt sheet (`.receipt-sheet.receipt-serrated`) on `--desk` with per-km split preview, fastest full-km highlight, honest sync `.status-strip`, and automatic scroll-to-top after save.
    - **Activity Detail (`/activities/[id]`)**: `<800px` map-first layout with aligned visual, DOM, and keyboard Tab order (`map → toolbar → stub → pace`), `<640px` edge-to-edge map canvas (without clipping basemap notices), and a 3-column hairline core summary promoting average heart rate into the top three metrics.
    - **Share Dialogs (`StoryShareDialog`, `RecapShare`, `ActivityPosterDialog`)**: Aligned with Editorial Receipt styling while retaining `data-glass-overlay`, resolved `.underline-tabs > button` glass contrast conflicts in `liquid-glass.css`, and ensured the PNG save action stays visible above the fold at `320×640`.
- **Extended Synthetic-API Browser CI Suite** (#175):
  - Added a parallel `frontend-ui-extended` Playwright CI job (`frontend/playwright.ui-extended.config.ts`, also wired into `scripts/verify.py --full`) covering `route-groups.spec.ts`, `wellbeing.spec.ts`, and `together.spec.ts` so `frontend-ui` remains comfortably within its timeout.

### Changed
- **Editorial Receipt Web Migration Across All Routes** (#160, #161, #162, #163, #164, #168, #169, #170, #171):
  - **Activities & Activity Detail** (#160, #161): Migrated `/activities` (plus workspace/public aliases) to the `ledger` table layout with whole-page GPX/TCX drag-and-drop import, and migrated `/activities/[id]` (plus `PublicActivityPage`) to the receipt stub + 560 px `RouteMap appearance="sheet"`, replay-backed `ActivityPaceChart` with per-km split bars and `<details>` data table, hairline sub-sections, and delete moved into the More (`...`) menu (`docs/102-editorial-receipt-activities.md`, `docs/103-editorial-receipt-activity-detail.md`).
  - **Footprints & City Exploration** (#162): Migrated `/footprints` and `/footprints/exploration` (and aliases) to underline view tabs, `FootprintMap`/`ExplorationMap` `appearance="sheet"` with `data-glass-overlay` controls, a two-column exploration ledger with 3-part summary, city atlas with distance ratio bars, and coverage trend bars (`docs/104-editorial-receipt-footprints.md`).
  - **Running Recap, Records & Annual Story** (#163, #168): Migrated `/workspace/records/recap` to the receipt paper sheet with punch-card rhythm, hairline distribution/rhythm panels, and persistent `RecapShare` poster dock (`docs/105-editorial-receipt-report.md`); migrated `/records` (and aliases) with `RecordsBanner appearance="ledger"`, `RecordsChart appearance="receipt"`, and hairline `PeriodReportCard`, and `/workspace/records/story` with a receipt-paper prologue, chapter rules (01–05), underline year/chapter tabs, and `StoryShareDialog` (`data-glass-overlay`).
  - **Routes & Together** (#169): Migrated `/routes`, `/routes/[id]`, and `/together` (and aliases) to underline sorting/period tabs, ledger `RouteGroupCard`, `RouteMap appearance="sheet"`, Editorial Receipt `RouteGroupTrend`, and `/together` milestone hero + 4 px leaderboard bars + `FootprintMap appearance="sheet"` + `TogetherRecordSheet` (`data-glass-overlay`).
  - **AI Assistant & Wellbeing** (#170): Migrated `/ai` (and `/workspace/ai`) to a two-column ruled workspace with hairline session ledger, monospace quota text, `.status-strip` notices/disclaimers, dot-state consent card, and `TrendChart appearance="receipt"`; aligned `/wellbeing` (and `/workspace/wellbeing`) header, 5-section underline tabs, ruled trend/summary headers, paper history/notes, and hairline export section while intentionally preserving `--well-*` color tokens, dial/ring controls, and the floating Liquid Glass `SaveBar`.
  - **Settings Hub, Admin, Privacy & Remaining Web Routes** (#164, #171): Migrated `/settings`, `/settings/shoes`, `/settings/preferences`, `/settings/site`, and `/admin/users` (and workspace aliases) to operational Editorial Receipt layouts with underline `SettingsTabs`, flat `SaveBar`, and hairline form/table groups (`docs/106-editorial-receipt-settings.md`); completed the remaining-route migration and full route audit (`docs/107-editorial-receipt-remaining-web.md`) covering the `/admin` logged-in hub, anonymous login (`AuthForm`, kept outside `.editorial-page` so the submit button preserves the Liquid Glass contract), `/admin/users/[id]/activities` and activity detail (`AdminActivityPage`), `/privacy` (8 ruled sections and deletion callout preserving legal disclosures), and `/activities/record` / `/workspace/activities/record` Web operational cleanup.
- **Version Source & `RELEASE` Metadata** (#159):
  - Updated `VERSION` from the prior `2.6.0` baseline to `2.7.0`, bringing drifted `android/package.json` (`2.5.0`) back into sync across all platforms.
  - Updated `infra/native/ops/build-release.sh` to include `version=<semver>` in the generated `RELEASE` metadata file alongside `id`, `git_sha`, `built_at`, and `node`.
  - Updated Android unit test `ServerUrlPolicyTest` to verify `BuildConfig.VERSION_NAME` and `BuildConfig.VERSION_CODE` directly against root `VERSION`.
  - Expanded `.gitignore` and `android/.gitignore` to block keystores, base64-encoded keystores, signing property files, and built APKs/AABs from being committed.

### Fixed
- **Routes Detail Run Table & CI Timeout** (#173, follow-up to #169):
  - Switched `/routes/[id]` run table to `table-layout: fixed` with responsive column widths and wrapping on the title/date columns so date, distance, duration, and pace stay visible without horizontal overflow across 320/390/768/1440 px (including 6-char and 120-char titles).
  - Restored `aria-live="polite"` result-count announcements on `/routes`, restored `/settings` underline section-tab navigation coverage in `top-navigation.spec.ts`, updated stale design-system/settings docs that still described `/routes` sorting or `/settings` sections as glass segments, and raised the `frontend-ui` CI job `timeout-minutes` from 30 to 45.
- **Editorial Receipt Audit P2/P3 Fixes & Test Isolation** (#175):
  - Aligned `<800px` `GoalOverview` DOM, keyboard Tab, and screen-reader order (`week → streak → month → year`) with visual layout via responsive keyed rendering instead of CSS-only reordering.
  - Hardened mobile `RecordingWorkspace` 1.5-second hold-to-finish flag cleanup so a failed stop does not swallow a subsequent tap, and unified `findFastestFullSplit` with `row.fastest` (requiring at least two complete 1,000 m splits with a ≥0.5 s pace spread).
  - Updated `/workspace/records/story` chapter index tabs from `aria-current="page"` to `aria-current="location"` with matching `.underline-tabs` active and `forced-colors` styles.
  - Enforced a 44×44 px (`2.75rem`) minimum touch target on the `AuthForm` password visibility toggle.
  - Reset the synthetic `ui-api` test fixture's admin user timezone to `Asia/Shanghai` on login to avoid cross-test timezone leakage.
- **Recap Report & Settings Hub Follow-ups** (#165, #167):
  - Fitted the `/workspace/records/recap` sticky share desk within `1440×768` viewports (including `scrollY = 0`) and hatched ongoing partial punch-card months, including zero-distance ongoing months (#165).
  - Restored Editorial Receipt settings focus/error states, 44 px compact buttons on `/admin/users`, and `/settings/site` `SaveBar` sticky scope (#167).
- **Mobile Safe-Area Layout** (#155):
  - Respected the bottom safe-area inset on pages where the mobile bottom tab bar is hidden.

### Breaking
- None. Existing Web session auth, public showcase endpoints, and non-Docker native deployment layouts remain compatible.

### Upgrade notes
- **Database migration required (`0035_mobile_sessions`)**: Upgrading from `2.6.0` (`0034_drop_ai_reports`) adds the `mobile_sessions` table and extends the auth rate-limit scope constraint with `mobile-refresh-ip`. Take a verified backup and deploy with `--migrate` (`infra/native/ops/ship.py --migrate` or `ops/deploy.sh --migrate`).
- **Android `versionCode` jump**: Moving from the legacy `MAJOR * 10000 + MINOR * 100 + PATCH` scheme (`20600` for `2.6.0`) to the monotonic prerelease-capable scheme (`20700999` for `2.7.0`) is strictly increasing, so existing Android installations upgrade in place without uninstalling provided the same release signing keystore is used.
- **Mobile client floor**: `GET /api/v1/client/capabilities` reports `min_mobile_app_version = "2.6.0"` and `mobile_api_version = 1`.
- **GitHub Release secrets (one-time maintainer setup)**: Configure `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`, and `ANDROID_RELEASE_SERVER_URL` (plus recommended `ANDROID_SIGNING_CERT_SHA256` certificate fingerprint pinning) in repository secrets/variables before pushing the first `v*` tag (see `docs/102-release-pipeline.md`).

---

## [2.6.0] - 2026-11-26 (untagged baseline, commit `0212004`)

> Recorded as the pre-pipeline baseline on `main` (PR #152); no Git tag or GitHub Release was published for this version.

### Added
- **Mobile Phone Shell** (#152): Added the mobile 4+1 bottom tab bar shell and responsive mobile navigation (`docs/100-mobile-shell-navigation.md`).

### Changed
- **Android Version Alignment** (#152, #154): Bumped `backend/pyproject.toml`, `frontend/package.json`, and `android/native/app/build.gradle` to `2.6.0` (`versionCode 20600`) after prior Android Companion Phase 1–3 milestones (`2.3.0` #144, `2.4.0` #145, `2.5.0` #146, `2.5.1` #153/#154).

### Fixed
- **Reachable Login & Health Refresh** (#150, #151, #153): Added a reachable login entry in the public shell, public privacy policy and data deletion request flow, and Health Connect permission/summary refresh on foreground return (landed in the `2.5.x` commits leading into `2.6.0`).

### Breaking
- None.

### Upgrade notes
- Earlier pre-tag version history (`1.0.0` through `2.5.1`) is documented across `docs/88-version-info.md` through `docs/99-android-capacitor-phase3.md` and the merged PR history on `main`.
