# RunNote Android Screenshot Baselines (Phase B5)

Deterministic Robolectric Native Graphics (`@GraphicsMode(GraphicsMode.Mode.NATIVE)`) + Compose UI screenshot baselines for the **B3 adaptive navigation shell** and **B4 Material 3 base components**.

## Paths

- Baseline PNGs (checked into test resources):
  - `android-native/app/src/test/resources/screenshot-baselines/shell/` (25 PNGs)
  - `android-native/app/src/test/resources/screenshot-baselines/components/` (58 PNGs)
- Capture & comparator helper:
  - `android-native/app/src/test/java/com/tingchieh/runnote/testing/ScreenshotBaselineSupport.kt`
- Tests:
  - `android-native/app/src/test/java/com/tingchieh/runnote/testing/ScreenshotComparatorTest.kt`
  - `android-native/app/src/test/java/com/tingchieh/runnote/ui/navigation/B3ShellBaselineTest.kt`
  - `android-native/app/src/test/java/com/tingchieh/runnote/ui/components/B4ComponentsBaselineTest.kt`
- Diff artifacts on failure (gitignored under `build/`):
  - `android-native/app/build/outputs/screenshot-diffs/<baseline>/` (`expected.png`, `actual.png`, `diff.png`)

## Matrix Coverage (160dpi / `mdpi`)

### B3 Shell (`shell/`)

- **Viewports**:
  - `390×844` (`w390dp-h844dp-mdpi`, Compact bottom navigation bar + Extended FAB)
  - `390×720` (`w390dp-h720dp-mdpi`, Compact short size already used by `RunNoteScaffoldNavigationTest` & `ShellQaHarnessTest`)
  - `320×720` (`w320dp-h720dp-mdpi`, `fontScale = 2.0`, Compact narrow + 200% font accessibility check)
  - `768×1024` (`w768dp-h1024dp-mdpi`, Medium `NavigationRail` with labels + header FAB)
  - `1440×900` (`w1440dp-h900dp-mdpi`, Expanded permanent `NavigationRail` with labels + header FAB)
- **Themes & Color Schemes**:
  - Light and dark
  - `RunNoteBrandScheme` plus deterministic dynamic-color fixtures from `design/tokens/android/dynamic-fixtures.json` (`blue`, `purple`, `orange`, `monochrome`, and `invalidLowContrast` contrast-fallback verification; no real wallpaper dependency)
- **Shell States & WindowInsets Behavior**:
  - Selected states across `今天` / `记录` / `健康` / `我的` (plus 3-tab fallback when health is unavailable)
  - Pushed footprints page (bottom navigation hidden, fixed-yellow recording pill preserved)
  - `StartRun` FAB vs fixed-yellow `RecordingInProgress` pill (`#F5C519`) in both Compact and Rail modes
  - TopAppBar actions (refresh & offline warning icon), pushed detail back-navigation bar (`showNavigationChrome = false`), and `WindowInsets` (`statusBars`, `navigationBars`, `displayCutout`)
  - **Zero-inset vs inset-injected baselines**: Default Robolectric viewport matrices (`390×844`, `390×720`, `768×1024`, `1440×900`) run with `0dp` system bars (`WindowInsets` = 0, matching `ShellScreenshotTest`), where unmodified B3 `RunNoteTopAppBar` (`defaultMinSize(minHeight = 64.dp)`) positions its title cleanly inside `0..33dp` and action touch target inside `0..48dp` within the `0..64dp` app bar. Dedicated inset tests (`compact390x844SystemInsetsAndPushedRoute` and `medium768x1024SystemInsetsWithRail`) re-dispatch synthetic `WindowInsetsCompat` (`24dp` status bar, `48dp`/`24dp` navigation bar, `16dp` display cutout) after each route mount so `TopAppBar` absorbs status-bar padding (`bottom >= 80dp`).

### B4 Components (`components/`)

- **Component families & states**:
  - `buttons`: `RunNoteButton` (`Filled`, `Tonal`, `Outlined`, `Text`, leading icon, `loading`, `enabled = false`, `danger`, `fullWidth`) + `RunNoteIconAction` (standard, `tonal`, `enabled = false`)
  - `fields`: `RunNoteTextField` (empty + placeholder + supporting text, filled, `errorText`, `enabled = false`)
  - `surfaces`: `RunNoteSectionHeader` (standard & `compact`), all 5 `RunNoteSurfaceLevel` tiers, clickable & nested `RunNoteCard`, `RunNoteDivider` (full & inset)
  - `states`: `RunNoteSkeleton` (captured at `t = 400ms` after its 300ms delay), `RunNoteEmptyState`, `RunNoteErrorState`
  - `banners`: `RunNoteInlineBanner` (`Error`, `Warning`, `Success`, `Info`)
  - `rows`: `RunNoteListRow` (1-line, 2-line + leading icon + trailing + inset divider, 3-line), `RunNoteKeyValueRow` (formatted metric + missing `—`), `RunNoteDisclosure` (collapsed & expanded)
  - `filters`: `RunNoteFilterChip` (`selected` × `enabled`), `RunNoteSegmentedSelector` (horizontal row + narrow/large-font vertical stack fallback, `enabled` & `disabled`)
- **Viewports, Font Scales, Themes & Schemes**:
  - `390dp` (`fontScale = 1.0`) across Light/Dark, Brand + `blue` / `purple` / `orange` / `monochrome` / `invalidLowContrast`
  - `320dp` (`fontScale = 2.0`, long labels) and `390dp` (`fontScale = 2.0`, dynamic `blue`)
  - `768dp` and `1440dp` (`fontScale = 1.0`) responsive component widths
  - All component snapshots are tightly cropped to the root component container (`baseline_crop_root`)

## Verification & Intentional Baseline Updates

Normal verification (fails on missing baselines or pixel diffs exceeding tolerance):

```bash
cd android-native
./gradlew --no-daemon testDebugUnitTest \
  --tests "com.tingchieh.runnote.testing.ScreenshotComparatorTest" \
  --tests "com.tingchieh.runnote.ui.navigation.B3ShellBaselineTest" \
  --tests "com.tingchieh.runnote.ui.components.B4ComponentsBaselineTest"
```

Intentional update mode (ONLY locally after reviewing design/token changes and inspecting diffs; refused automatically by both Gradle and `ScreenshotBaselineSupport` whenever `CI` or `GITHUB_ACTIONS` is set):

```bash
cd android-native
./gradlew --no-daemon testDebugUnitTest -Prunnote.updateScreenshots=true \
  --tests "com.tingchieh.runnote.ui.navigation.B3ShellBaselineTest" \
  --tests "com.tingchieh.runnote.ui.components.B4ComponentsBaselineTest"
```

After updating, inspect `git diff --stat` and review the changed PNGs before committing, and re-run without `-Prunnote.updateScreenshots=true` to verify clean comparison pass.

## Guardrails & Comparator Limitations

- **Comparison gates (`PixelComparisonConfig`)**:
  - `maxChannelDelta = 2` (out of 255) per ARGB channel.
  - Global budget: `maxDiffPixelFraction = 0.002` (0.2% of pixels); no default `maxAbsoluteDiffPixels` cap (`null`, opt-in supported) so legitimate wide 1px anti-aliasing seams across `1440×900` pass without false failures.
  - Localized tile budget: overlapping `32×32` windows stepped by `16px` (`maxTileDiffPixels = 48` per full tile) so small high-signal regressions (such as a missing spinner, top-bar icon, label text, or single selected rail item on `1440×900`) fail deterministically while minor subpixel anti-aliasing stays tolerated.
  - Contiguous hairline run budget: `maxContiguousRunPixels = 63` at `runChannelDelta = 12` along any single row or column so `1dp` dividers and hairline borders (which fit under `48px` per `32×32` tile at `mdpi`) fail deterministically if removed while faint `<= 12`-delta subpixel anti-aliasing edges still pass.
- **Animation determinism**: `B4ComponentsBaselineTest` disables auto-advancing `mainClock`, primes a minimal layout root, mounts each case into an isolated empty host, and steps identically (`+2` frames, `+400ms`, `+1` frame) so `CircularProgressIndicator` (`InfiniteTransition`) and `RunNoteSkeleton` capture identical animation phases regardless of case order.
- **CI update-mode & failure artifacts**: `-Prunnote.updateScreenshots=true` (`true`/`1`/`yes`/`on` enable; `no`/`off`/`false`/`0` disable) is rejected in both `android-native/app/build.gradle.kts` and `ScreenshotBaselineSupport.requireUpdateAllowed` when `CI` or `GITHUB_ACTIONS` is set; CI uploads `android-native/app/build/outputs/screenshot-diffs/` and `android-native/app/build/reports/tests/testDebugUnitTest/` on failure.
- **Bidirectional manifest check**: `B3ShellBaselineTest`, `B4ComponentsBaselineTest`, and `ScreenshotComparatorTest` verify bidirectionally that the checked-in `shell/`, `components/`, and root `screenshot-baselines/` directories contain the exact expected 83 PNGs (both missing baselines and extra/orphan files fail).
- **Limitations**: Uses a minimal in-repo ARGB pixel comparator with no external image-diff library and no perceptual/SSIM metric; requires exact 1:1 `width × height` pixel match; relies on Robolectric's bundled Android 15 system fonts (`15-robolectric-12650502-i7`) and software/Skia native graphics (real device OEM fonts, hardware GPU shaders, live wallpapers, and TalkBack focus rings are outside Robolectric's scope).
