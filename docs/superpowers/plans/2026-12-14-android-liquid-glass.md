# RunNote Android Liquid Glass Implementation Plan

> **For agentic workers:** Implementing inline per user confirmation ("都可以，合并到283一起做"). Steps use checkbox (`- [ ]`) syntax for tracking. Do NOT `git commit` or tag without explicit user authorization (`AGENTS.md §11`).

**Goal:** Add a cohesive, RunNote-branded Liquid Glass layer to `android-native/` (Floating Glass Bottom Dock with sliding lens, frosted scroll top bar & pills, live `TextureView` map glass overlays, `WellbeingSlider` glass lens knob with floating readout bubble, glass menus/snackbars, and an Appearance toggle) merged into App `2.8.3`.

**Architecture:** Zero new third-party dependencies. Define all glass dimensions, motion springs, blur/refraction/tint constants in `design/tokens/android/android.tokens.json` (generated into `RunNoteDimens.kt`, `RunNoteMotion.kt`, and `RunNoteGlassTokens.kt`). Build a focused `com.tingchieh.runnote.ui.glass` engine using Compose 1.8 `rememberGraphicsLayer()` + Android `RenderEffect` (API 31+) + AGSL `RuntimeShader` (API 33+) with automatic 4-tier degradation (`FullOptical` API 33+ → `BlurOnly` API 31–32 → `SpecularFallback` API 29–30 / Robolectric → `Solid` when disabled or power-save mode).

**Tech Stack:** Kotlin 2.1.21, Jetpack Compose BOM 2025.05.01, Material 3, Android `RenderEffect` (API 31+) & AGSL `RuntimeShader` (API 33+), Python 3 token generator (`build_android_tokens.py`), JUnit4 + Robolectric 4.14.1.

**Spec:** [2026-12-14-android-liquid-glass-design.md](../specs/2026-12-14-android-liquid-glass-design.md)

**Post-review changes (2026-12-14):** after checking on the API 36 emulator, the slider's floating readout bubble, the translucent Footprints sheet (`GlassRecipe.Sheet`), the translucent basemap menu, and lens drop shadows were removed. See spec §10. The steps below describe the original plan.

## Global Constraints

- `minSdk = 29`, `compileSdk = 36`, zero new Maven dependencies in `gradle/libs.versions.toml`.
- `UiTokenPolicyTest`: zero hardcoded `.dp`, `.sp`, or `Color(0x...)` literals anywhere in `ui/` outside `ui/theme/generated/`; `map/` must never read `MaterialTheme.colorScheme`; `dynamicLightColorScheme`/`dynamicDarkColorScheme` only in `RunNoteTheme.kt`.
- **Forbidden zones (must stay 100% solid):** all Editorial Bento `RunNoteCard` data cards, `WellbeingEditorSheet` & other editing `ModalBottomSheet` bodies, `RecordScreen` outdoor safety surface (`≥ 15:1`), and fixed yellow `recording_return_strip` (`#F5C519` / `#1E2C22`).
- **Neutral glass anchor:** glass tint veils always derive from brand neutral card/surface colors (`#FFFFFF`/`#F6F7F4` light, `#292725`/`#1C1B19` dark), never wallpaper-tinted neutral surfaces.
- **Privacy & preference isolation:** `useLiquidGlass` is stored only in device-local `SharedPreferences` (`runnote_device_appearance`), never synced to server or account caches; `OwnerHealthBoundaryTest` remains untouched.

## Review Focus

- **Robolectric / software canvas safety:** `RuntimeShader` and `RenderEffect` backdrop recording can fail or distort Robolectric software captures; `resolveGlassTier()` must route Robolectric (`Build.FINGERPRINT == "robolectric"`) cleanly to `GlassTier.SpecularFallback` (or `Solid` when disabled) so all 1116+ tests and golden baselines remain deterministic.
- **Floating dock bottom clearance & recording pill coexistence:** Compact pages extend behind the floating dock for live refraction, yet every scrollable screen's last element must still scroll completely above the dock (idle) and above `recording_return_strip` (recording) with zero overlap or wasted dead zone (`RunNoteScaffoldNavigationTest`).
- **320dp @ 200% font scale:** Floating dock horizontal inset narrows (`16dp` → `8dp`) and lens padding tightens so 4 tabs never truncate or drop below `48dp` touch target.
- **WCAG worst-case contrast on glass:** Even with dark ink scrolling behind light glass or bright yellow behind dark glass, composited text contrast on `Dock` (`74%/72%`), `Chrome` (`82%/80%`), and `MapOverlay` (`70%/66%`) must remain `≥ 4.5:1` (`GlassContrastTest`).
- **Slider glass lens & floating bubble clamping:** Dragging `WellbeingSlider` to `0` or `10` must clamp the floating value bubble inside the canvas width, never intercept touches, hide the bubble from TalkBack (`hideFromAccessibility()`), and skip morph/stretch when `reduceMotion || !useLiquidGlass`.

---

### Task 1: Design Tokens, Glass Engine & Appearance Toggle (Phase 1)

**Files:**
- Modify: `design/tokens/android/android.schema.json`
- Modify: `design/tokens/android/android.tokens.json`
- Modify: `design/tokens/tools/build_android_tokens.py`
- Generate: `android-native/app/src/main/java/com/tingchieh/runnote/ui/theme/generated/RunNoteDimens.kt`, `RunNoteMotion.kt`, `RunNoteGlassTokens.kt`
- Create: `android-native/app/src/main/java/com/tingchieh/runnote/ui/glass/GlassTier.kt`
- Create: `android-native/app/src/main/java/com/tingchieh/runnote/ui/glass/GlassRecipe.kt`
- Create: `android-native/app/src/main/java/com/tingchieh/runnote/ui/glass/GlassRuntimeShader.kt`
- Create: `android-native/app/src/main/java/com/tingchieh/runnote/ui/glass/GlassBackdropHost.kt`
- Create: `android-native/app/src/main/java/com/tingchieh/runnote/ui/glass/RunNoteGlassSurface.kt`
- Modify: `android-native/app/src/main/java/com/tingchieh/runnote/ui/theme/AppearancePreference.kt`
- Modify: `android-native/app/src/main/java/com/tingchieh/runnote/ui/theme/RunNoteTheme.kt`
- Modify: `android-native/app/src/main/java/com/tingchieh/runnote/MainActivity.kt`
- Modify: `android-native/app/src/main/java/com/tingchieh/runnote/ui/appearance/AppearanceScreen.kt`
- Test: `android-native/app/src/test/java/com/tingchieh/runnote/glass/GlassEngineTest.kt`
- Test: `android-native/app/src/test/java/com/tingchieh/runnote/theme/AppearancePreferenceTest.kt`
- Test: `android-native/app/src/test/java/com/tingchieh/runnote/ui/appearance/AppearanceScreenUiTest.kt`

**Interfaces:**
- Produces:
  - `RunNoteTheme.glass: RunNoteGlassTokens`, `RunNoteTheme.useLiquidGlass: Boolean`, `RunNoteTheme.glassTier: GlassTier`
  - `enum class GlassTier { FullOptical, BlurOnly, SpecularFallback, Solid }`
  - `enum class GlassRecipe { Dock, Chrome, MapOverlay, Lens }`
  - `resolveGlassTier(sdkInt: Int, useLiquidGlass: Boolean, powerSaveMode: Boolean, isRobolectric: Boolean): GlassTier`
  - `@Composable fun RunNoteGlassBackdropHost(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit)`
  - `@Composable fun RunNoteGlassSurface(recipe: GlassRecipe, shape: Shape, modifier: Modifier = Modifier, tintAccent: Color? = null, shadowElevation: Dp = ..., contentColor: Color = ..., content: @Composable () -> Unit)`
  - `AppearancePreference.useLiquidGlass: Boolean = true`, `AppearancePreferenceStore.setUseLiquidGlass(enabled: Boolean)`

- [ ] **Step 1:** Extend `android.schema.json`, `android.tokens.json`, and `build_android_tokens.py` with glass sizes, springs, and `glass` recipe alphas/chroma/saturation; run `python3 design/tokens/tools/build_android_tokens.py` and verify `--check`.
- [ ] **Step 2:** Implement `ui/glass/` (`GlassTier`, `GlassRecipe`, `GlassRuntimeShader`, `GlassBackdropHost`, `RunNoteGlassSurface`) strictly without raw `.dp`/`.sp`/`Color(0x...)` literals.
- [ ] **Step 3:** Wire `useLiquidGlass` through `AppearancePreference`, `SharedPreferencesAppearanceStore`, `InMemoryAppearanceStore`, `RunNoteTheme` (including `PowerManager.isPowerSaveMode` live listener via `BroadcastReceiver` when `glassTierOverride == null`), `MainActivity`, and `AppearanceScreen` (new `液态玻璃浮层` switch + mini preview pill).
- [ ] **Step 4:** Add `GlassEngineTest` (4-tier resolution, worst-case WCAG 2.x contrast verification across all fixtures, `PowerSave` fallback) and update `AppearancePreferenceTest` & `AppearanceScreenUiTest`.
- [ ] **Step 5:** Run `./gradlew verifyDesignTokens :app:testDebugUnitTest --tests "com.tingchieh.runnote.glass.*" --tests "com.tingchieh.runnote.theme.*" --tests "com.tingchieh.runnote.ui.appearance.*"` and confirm PASS.

---

### Task 2: Floating Liquid Glass Bottom Dock & Frosted Top Bar (Phase 2)

**Files:**
- Modify: `android-native/app/src/main/java/com/tingchieh/runnote/ui/navigation/RunNoteScaffold.kt`
- Modify: `android-native/app/src/test/java/com/tingchieh/runnote/ui/navigation/RunNoteScaffoldNavigationTest.kt`
- Modify: `android-native/app/src/test/java/com/tingchieh/runnote/ui/navigation/B3ShellBaselineTest.kt` (review & update `shell/` PNG baselines if intentional visual change)

**Interfaces:**
- Consumes: `RunNoteGlassBackdropHost`, `RunNoteGlassSurface`, `GlassRecipe.Dock`, `GlassRecipe.Chrome`, `GlassRecipe.Lens`, `RunNoteTheme.glass`, `RunNoteTheme.dimens.glassDock*`, `RunNoteTheme.motion.glassLensSpring*`
- Produces: `LocalRunNoteFloatingDockInset`, updated `runNoteScrollBottomPadding()` accounting for floating dock clearance (`glassDockHeight + glassDockBottomOffset + safeDrawingBottom` when Compact dock visible) plus recording pill clearance when active.

- [ ] **Step 1:** Wrap `RunNoteScaffold`'s Compact content area in `RunNoteGlassBackdropHost` so content flows behind the Floating Glass Bottom Dock while keeping `topBar` top inset intact (preserving `content.top == topBar.bottom` across all 18 screens).
- [ ] **Step 2:** Redesign `RunNoteBottomNavigationBar` into a floating capsule `RunNoteGlassSurface(GlassRecipe.Dock, shape = full)` (`62dp` tall, `16dp` horizontal inset or `8dp` at narrow/large-font, `safeDrawing.bottom + 8dp` bottom offset) with a spring-animated sliding `GlassRecipe.Lens` capsule indicator (`animateFloatAsState` with `glassLensSpring`, snapped when `reduceMotion`) plus retained `20×2dp` primary top micro-bar and `SemiBold` label for monochrome accessibility.
- [ ] **Step 3:** Upgrade `RunNoteTopAppBar` scroll state (`scrolled == true`) to frosted `Chrome` surface tint + specular sheen + hairline divider, refine `TopBarLabeledAction` & `TopBarStartRunPill` top specular highlight, and give `RunNoteNavigationRail` active item a subtle glass lens chip behind the left `3×24dp` primary bar; keep `CompactPrimaryFab` (`recording_return_strip`) 100% solid fixed yellow floating cleanly above the dock.
- [ ] **Step 4:** Update `RunNoteScaffoldNavigationTest` (floating dock inset contract + verify last items clear dock when idle and clear recording pill when active) and verify `RunNoteScaffoldNavigationTest` & `CompanionTabHealthTest`.

---

### Task 3: Live `TextureView` Map Liquid Glass Overlays (Phase 3)

**Files:**
- Modify: `android-native/app/src/main/java/com/tingchieh/runnote/ui/screens/FootprintsScreen.kt`
- Modify: `android-native/app/src/main/java/com/tingchieh/runnote/ui/footprints/FootprintsMapOverlay.kt`
- Modify: `android-native/app/src/main/java/com/tingchieh/runnote/ui/activity/ActivityDetailOverlays.kt`
- Modify: `android-native/app/src/main/java/com/tingchieh/runnote/map/RunNoteMapViews.kt`

**Interfaces:**
- Consumes: `RunNoteGlassBackdropHost`, `RunNoteGlassSurface`, `GlassRecipe.MapOverlay`, `GlassRecipe.Chrome`, `GlassRecipe.Lens`
- Notes: Keep `RunNoteMapViews.kt` free of `MaterialTheme.colorScheme` (enforced by `UiTokenPolicyTest.mapDrawingCodeDoesNotReadDynamicMaterialThemeColorScheme`!) — pass explicit `glassSurfaceColor` / `onGlassColor` derived from `RunNoteTheme.colors` or apply the glass pill inside `ui/` / using `RunNoteTheme.colors` & `RunNoteTheme.fixed` without reading `MaterialTheme.colorScheme` in `map/`.

- [ ] **Step 1:** Wrap `FootprintsScreen`'s map + overlay `Box` in `RunNoteGlassBackdropHost`; upgrade `MapFloatingSurface`, `MapSegments` (glass capsule with inner `Lens` selected chip + checkmark), `FootprintsProgressPill`, `FootprintsMapNotice`, basemap fallback notice, and `FootprintsScreen` sheet top surface (`GlassRecipe.Chrome` high-opacity frosted top edge).
- [ ] **Step 2:** Wrap `ActivityFullscreenMap` (`ActivityDetailOverlays.kt`) in `RunNoteGlassBackdropHost`; upgrade top back button, activity title pill, and bottom-left `起/终` legend pill to `RunNoteGlassSurface(GlassRecipe.MapOverlay)`.
- [ ] **Step 3:** Upgrade `RunNoteRouteMap`'s static hero top-right 「全屏」 pill and fullscreen basemap fallback bar (using `RunNoteTheme.colors`/`RunNoteTheme.fixed` without touching `MaterialTheme.colorScheme` in `map/`).
- [ ] **Step 4:** Run map, footprints, Slice4, Slice6, and `UiTokenPolicyTest` suites and confirm PASS.

---

### Task 4: WellbeingSlider Glass Lens Knob, Menus/Snackbars, Docs & Full Regression (Phase 4)

**Files:**
- Modify: `android-native/app/src/main/java/com/tingchieh/runnote/ui/daily/WellbeingSlider.kt`
- Modify: `android-native/app/src/main/java/com/tingchieh/runnote/ui/navigation/RunNoteScaffold.kt` (frosted `Snackbar`)
- Modify: `android-native/app/src/main/java/com/tingchieh/runnote/ui/footprints/FootprintsMapOverlay.kt` & overflow menus where applicable
- Modify: `android-native/app/src/test/java/com/tingchieh/runnote/ui/daily/DailyHealthScreenUiTest.kt`
- Modify: `design/specs/android/design-system.md`, `design/specs/android/material-you.md`, `CHANGELOG.md`

- [ ] **Step 1:** Enhance `WellbeingSlider` with animated spring morph on `dragging == true` (`useLiquidGlass && !reduceMotion`): hollow ring morphs into a `32×22dp` translucent liquid glass capsule lens (with horizontal velocity stretch up to `+6dp`, visible underlying colored track, specular crescent, and subtle measure-colored Fresnel rim) plus a floating clamped glass readout bubble (`stateText(value)`) above the thumb (non-touchable, `hideFromAccessibility()`).
- [ ] **Step 2:** Style `RunNoteScaffold`'s `SnackbarHost` with compact frosted `Chrome` glass surface while keeping high-contrast readable text.
- [ ] **Step 3:** Add slider glass-lens / reduce-motion / glass-off tests in `DailyHealthScreenUiTest`.
- [ ] **Step 4:** Update `design/specs/android/design-system.md`, `design/specs/android/material-you.md`, and `CHANGELOG.md` (under `[App 2.8.3]`) to document Liquid Glass accurately.
- [ ] **Step 5:** Inspect rendered Robolectric screenshots across `shell/`, `slice2/`, `slice3/`, `slice4/`, `slice5/`, `slice6/`, update `shell/` golden baselines if visual diff matches design intent (`-Prunnote.updateScreenshots=true`), then re-run full `verifyDesignTokens testDebugUnitTest assembleDebug` WITHOUT update flag + `python3 scripts/version.py check` + `validate-tag app-v2.8.3`.
