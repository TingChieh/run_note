# RunNote Android Screenshot Baselines (Phase B5)

Deterministic Robolectric Native Graphics (`@GraphicsMode(GraphicsMode.Mode.NATIVE)`) + Compose UI screenshot baselines for the **B3 adaptive navigation shell** and **B4 Material 3 base components**.

## Paths

- Baseline PNGs (checked into test resources):
  - `android-native/app/src/test/resources/screenshot-baselines/shell/` (19 PNGs)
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
  - `768×1024` (`w768dp-h1024dp-mdpi`, Medium `NavigationRail` with labels + header FAB)
  - `1440×900` (`w1440dp-h900dp-mdpi`, Expanded permanent `NavigationRail` with labels + header FAB)
- **Themes & Color Schemes**:
  - Light and dark
  - `RunNoteBrandScheme` plus deterministic dynamic-color fixtures from `design/tokens/android/dynamic-fixtures.json` (`blue`, `purple`, `orange`, `monochrome`, and `invalidLowContrast` contrast-fallback verification; no real wallpaper dependency)
- **Shell States**:
  - Selected states across `今天` / `记录` / `足迹` / `我的`
  - `StartRun` FAB vs fixed-yellow `RecordingInProgress` pill (`#F5C519`) in both Compact and Rail modes
  - TopAppBar actions (refresh & offline warning icon), pushed detail back-navigation bar (`showNavigationChrome = false`), and `WindowInsets` (`statusBars`, `navigationBars`, `displayCutout`)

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

- **Three comparison gates (`PixelComparisonConfig`)**:
  - `maxChannelDelta = 2` (out of 255) per ARGB channel.
  - Global budgets: `maxDiffPixelFraction = 0.002` (0.2%) and `maxAbsoluteDiffPixels = 600`.
  - Localized tile budget: overlapping `32×32` windows stepped by `16px` (`maxTileDiffPixels = 48` per full tile) so small high-signal regressions (such as a missing icon, badge, or glyph on `1440×900`) fail deterministically while minor anti-aliasing jitter stays tolerated.
- **CI update-mode guard**: `-Prunnote.updateScreenshots=true` (or `-Drunnote.updateScreenshots=true`) is rejected in both `android-native/app/build.gradle.kts` and `ScreenshotBaselineSupport.requireUpdateAllowed` when `CI` or `GITHUB_ACTIONS` is set.
- **Bidirectional manifest check**: `B3ShellBaselineTest`, `B4ComponentsBaselineTest`, and `ScreenshotComparatorTest` verify bidirectionally that the checked-in `shell/`, `components/`, and root `screenshot-baselines/` directories contain the exact expected 77 PNGs (both missing baselines and extra/orphan files fail).
- **Limitations**: Uses a minimal in-repo ARGB pixel comparator with no external image-diff library and no perceptual/SSIM metric; requires exact 1:1 `width × height` pixel match; relies on Robolectric's bundled Android 15 system fonts (`15-robolectric-12650502-i7`) and software/Skia native graphics (real device OEM fonts, hardware GPU shaders, live wallpapers, and TalkBack focus rings are outside Robolectric's scope).
