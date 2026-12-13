# RunNote Android 暖纸澄净 Bento + Material You 混合取色重设计实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 将 `android-native/` 整体重塑为「暖纸澄净 Bento + Material You 混合强调色」的直观速览型健康 + 跑步记录客户端，保持全部隐私隔离、无障碍、离线草稿与户外录制安全契约。

**Architecture:** 先在令牌与主题层锁死中性暖纸/深暖炭表面与 1dp 细边框骨架，并将 Material You 动态取色收敛为经双关 WCAG 校验的 13 项强调色角色；随后自底向上升级共享基础组件（`RunNoteCard`、`RunNoteSheetDefaults`、`RunNoteButton`、`RunNoteFilterChip`）、响应式导航壳层（纤细无胶囊底栏 + `StartRun` 顶栏/Rail 互斥落位），再逐页重构「今天」「记录」「健康（速览摘要 + 单层内页步进编辑 Sheet + 0–10 网格点选）」以及全量次级页面与 83 张黄金截图基线。

**Tech Stack:** Kotlin, Jetpack Compose, Material 3, AndroidX Navigation Compose, Robolectric Native Graphics, Python 3 (`design/tokens/tools/build_android_tokens.py`), Gradle (`ANDROID_HOME="$HOME/Library/Android/sdk"`).

**Spec:** [`docs/superpowers/specs/2026-12-13-android-editorial-bento-redesign.md`](../specs/2026-12-13-android-editorial-bento-redesign.md)

## Global Constraints

- **范围隔离**：不修改后端 API、数据库、Web 前端或 `design/tokens/themes/{light,dark}.json`。
- **零裸常量（`UiTokenPolicyTest`）**：`ui/` 源码（`ui/theme/generated/` 除外）禁止任何裸 `.dp`、`.sp` 或 `Color(0x...)`；`dynamicLightColorScheme` / `dynamicDarkColorScheme` 只允许出现在 `ui/theme/RunNoteTheme.kt`；禁止 `Log.*` / `println`。
- **隐私隔离（`OwnerHealthBoundaryTest`）**：`DashboardScreen.kt` 与 `CompanionViewModels.kt` 禁止引用 `wellbeing`、`healthsync`、`ui.daily` 等包；Health Connect 保持前台只读、仅本机、显式点击才填入或上传。
- **无障碍与触控**：全部可交互元素 `≥ 48×48dp`（间距 `≥ 8dp`），正文与动态强调色对比度 `≥ 4.5:1`，轮廓 `≥ 3.0:1`，`200%` 字体缩放（`320dp`）下无截断溢出；单色壁纸下选中态具备非色相通道。
- **户外安全底线**：`RecordScreen.kt` 保持 `≥ 15:1` 对比度、`≥ 80dp` 主按钮与真实时间戳长按结束；活跃录制中固定黄色 `recording_return_strip` 全顶级页 + 足迹可见。
- **Robolectric 命中规避**：`LazyColumn` 逐行圆角卡片严禁使用非对称 `RoundedCornerShape` `.clip()`，改用 `.background(color, rowShape)` + `Modifier.drawBehind` 绘制外框。
- **Git 护栏（`AGENTS.md` §11）**：未经用户明确授权，不执行 `git commit` / `git push` / `git rebase`。每个 Task 结尾以针对性 Gradle 测试全绿作为交付检查点。

## Review Focus

1. **动态壁纸强调色对净面卡片低对比 / 单色壁纸退化**：动态 `primary` 在系统默认淡底上合法但在 RunNote 纯白 `#FFFFFF` 或深暖炭 `#292725` 卡片上 `< 4.5:1` 时，必须整套回退 `RunNoteBrandScheme`；单色壁纸下激活底栏与选中 0–10 数字格仍可通过顶部指示短线、字重和实底反白清晰区分。（归属 Task 1、Task 3、Task 6 测试）
2. **极窄屏 + 200% 字体缩放（`320dp @ fontScale = 2.0`）**：顶栏「今天 + 日期 + `▶ 开跑`」、「记录 + `足迹` + `筛选` + 刷新」以及编辑 Sheet 内 `0–10` 点选网格均不得截断或重叠——`▶ 开跑` 退化为图标胶囊、`足迹`/`筛选` 退化为图标按钮、`RatingTapGrid` 退化为 `FlowRow` 且单格 `≥ 48×48dp`。（归属 Task 3、Task 5、Task 6 测试）
3. **跨断点缩放互斥渲染（`Compact ↔ Medium ↔ Expanded`）**：在「今天」页从 `390dp` 切换到 `768dp`/`1440dp` 时，`nav_record` 节点数必须恒为 1（绝不出现顶栏 + Rail 双重按钮，也绝不消失）。（归属 Task 3 测试）
4. **编辑 Sheet 中途返回、草稿留存与保存失败/冲突保护**：在 `SLEEP_DURATION` 子视图按系统返回键只退回 `FORM` 而不关闭外层 Sheet；中途关闭 Sheet 后本地草稿保留并在健康主页摘要卡立即呈现 `"有草稿"`；保存失败、离线入队或 409 冲突时 Sheet 保持打开展示错误横幅，仅确认 `Synced` 后自动收起。（归属 Task 6 测试）
5. **活跃录制清场回归**：未录制时 Compact 页不再渲染悬浮 FAB 与 `88dp` 底部死区；一旦开始录制，固定黄色 `recording_return_strip` 出现并立即恢复 `LocalRunNoteCompactFabVisible = true`，所有滚动页末项均可完全滚出黄色胶囊上方。（归属 Task 3 测试）

---

### Task 1: 令牌更新、规范文档同步与 Material You 混合取色引擎

**Files:**
- Modify: `design/tokens/android/android.tokens.json` (`size.navigationBarHeight` → `60dp`，新增 `size.topBarPillHeight = 36dp`、`size.navIndicatorLength = 24dp`、`size.railIndicatorWidth = 3dp`)
- Modify: `design/tokens/tools/build_android_tokens.py:690-696` (`bottomSheetTop` 改为 `RunNoteAndroidRadius.large` `16dp`)
- Regenerate: `android-native/app/src/main/java/com/tingchieh/runnote/ui/theme/generated/RunNoteDimens.kt`, `RunNoteAndroidShapes.kt`（由脚本生成）
- Modify: `design/specs/android/material-you.md`, `design/specs/android/design-system.md`
- Modify: `android-native/app/src/main/java/com/tingchieh/runnote/ui/theme/DynamicColorValidator.kt`
- Modify: `android-native/app/src/main/java/com/tingchieh/runnote/ui/theme/RunNoteTheme.kt`
- Modify: `android-native/app/src/main/java/com/tingchieh/runnote/ui/appearance/AppearanceScreen.kt`
- Test: `android-native/app/src/test/java/com/tingchieh/runnote/theme/RunNoteThemeTest.kt`, `android-native/app/src/test/java/com/tingchieh/runnote/ui/appearance/AppearanceScreenTest.kt`

**Interfaces:**
- Consumes: `RunNoteBrandScheme.colorScheme(darkTheme: Boolean)`、`RunNoteFixedColorSchemes.forTheme(darkTheme: Boolean)`
- Produces:
  - `RunNoteDimens.navigationBarHeight` (`60.dp`)、`topBarPillHeight` (`36.dp`)、`navIndicatorLength` (`24.dp`)、`railIndicatorWidth` (`3.dp`)
  - `RunNoteAndroidShapes.bottomSheetTop` (`RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)`)
  - `internal fun mergeHybridDynamicColorScheme(brand: ColorScheme, dynamic: ColorScheme): ColorScheme` in `RunNoteTheme.kt`
  - `DynamicColorValidator.isValid(scheme: ColorScheme, darkTheme: Boolean? = null): Boolean`（额外校验 `primary` 对卡片净面 `surfaceContainerLowest`（浅）/`surfaceContainer`（深）均 `≥ 4.5`）

- [ ] **Step 1: 更新 `android.tokens.json` 与 `build_android_tokens.py` 并重新生成 Kotlin 令牌**

更新 `size.navigationBarHeight` 为 `"60dp"`，新增 `topBarPillHeight` (`"36dp"`)、`navIndicatorLength` (`"24dp"`)、`railIndicatorWidth` (`"3dp"`)；将 `build_android_tokens.py` 中 `bottomSheetTop` 的 `topStart`/`topEnd` 从 `RunNoteAndroidRadius.extraLarge` 改为 `RunNoteAndroidRadius.large`。运行 `python3 design/tokens/tools/build_android_tokens.py` 重新生成文件，并运行 `--check` 确认无漂移。

- [ ] **Step 2: 编写/更新 `RunNoteThemeTest` 失败用例验证混合取色与卡片净面对比度回退**

在 `RunNoteThemeTest.kt` 中：
1. 更新 `api31WithPreferenceOffUsesBrandSchemeAndReactsToToggle` 与 `api31WithPreferenceOnAppliesValidatedDynamicFixturesAndKeepsFixedColorsIdentical`：断言开启系统取色后，`primary` / `onPrimary` / `primaryContainer` / `onPrimaryContainer` / `secondary*` / `tertiary*` / `inversePrimary` 取自 `fixtureScheme`，而 `background` / `surface` / `onSurface` / `onSurfaceVariant` / `surfaceContainerLowest..Highest` / `outline` / `outlineVariant` / `inverseSurface` / `inverseOnSurface` / `error*` / `scrim` **严格等于 `RunNoteBrandScheme`**。
2. 新增测试 `dynamicPrimaryLowContrastAgainstBrandCardSurfaceFallsBackToBrand()`（Review Focus #1）：构造一个在系统自身暗/浅底上合法、但 `primary` 对 `#FFFFFF`（浅色卡面）或 `#292725`（深色卡面）对比度 `< 4.5` 的动态方案，断言 `RunNoteTheme` 整套回退至 `RunNoteBrandScheme`。

- [ ] **Step 3: 运行 `RunNoteThemeTest` 确认新断言按预期失败**

Run: `export ANDROID_HOME="$HOME/Library/Android/sdk" && cd android-native && ./gradlew --no-daemon testDebugUnitTest --tests "com.tingchieh.runnote.theme.RunNoteThemeTest"`
Expected: FAIL（当前直接返回完整 `fixtureScheme` 导致中性表面不匹配）

- [ ] **Step 4: 实现 `DynamicColorValidator` 双面校验与 `RunNoteTheme` 混合合并**

- `DynamicColorValidator.kt`：`isValid(scheme: ColorScheme)` 在既有校验基础上增加 `scheme.primary to scheme.surfaceContainerLowest`（浅色卡面，按 `relativeLuminance(scheme.surface) >= 0.5` 判断）或 `scheme.primary to scheme.surfaceContainer`（深色卡面）`≥ MIN_TEXT_CONTRAST`。
- `RunNoteTheme.kt`：实现 `internal fun mergeHybridDynamicColorScheme(brand: ColorScheme, dynamic: ColorScheme): ColorScheme`，复制 `brand` 并仅替换 13 个强调角色（`primary`, `onPrimary`, `primaryContainer`, `onPrimaryContainer`, `secondary`, `onSecondary`, `secondaryContainer`, `onSecondaryContainer`, `tertiary`, `onTertiary`, `tertiaryContainer`, `onTertiaryContainer`, `inversePrimary`）且设 `surfaceTint = Color.Transparent`。在 `resolveMaterial3ColorScheme` 中先校验 `DynamicColorValidator.isValid(candidate)`，通过后构造 `hybrid` 并再校验 `DynamicColorValidator.isValid(hybrid)`，双关通过才返回 `hybrid`，否则整套回退 `brand`。

- [ ] **Step 5: 更新 `AppearanceScreen.kt` 与 `design/specs/android/{material-you,design-system}.md`**

- `AppearanceScreen.kt`：将「使用系统取色」副标题更新为 `"跟随系统壁纸调整按钮、导航与选中强调色；页面底色、卡片与数据图表保持澄净固定配色"`；预览色块调整为 `强调色`（`scheme.primary`）、`浅强调容器`（`scheme.primaryContainer`）、`卡片底色`（浅 `surfaceContainerLowest`/深 `surfaceContainer`）、`数据主色`（`fixed.dataPrimary`）、`记录中`（`fixed.recordingPill`）。
- 同步更新 `design/specs/android/material-you.md`（混合取色角色表与双关校验）与 `design/specs/android/design-system.md`（卡片默认净面+细边框、底栏 `60dp`、弹层 `16dp` 顶圆角）。

- [ ] **Step 6: 运行 Task 1 验证**

Run: `export ANDROID_HOME="$HOME/Library/Android/sdk" && cd android-native && ./gradlew --no-daemon verifyDesignTokens testDebugUnitTest --tests "com.tingchieh.runnote.theme.*" --tests "com.tingchieh.runnote.ui.appearance.*"`
Expected: BUILD SUCCESSFUL（全部 PASS）

---

### Task 2: Editorial Bento 基础组件升级（`RunNoteSurfaces`、`RunNoteButtons`、`RunNoteFilters`）

**Files:**
- Modify: `android-native/app/src/main/java/com/tingchieh/runnote/ui/components/RunNoteSurfaces.kt`
- Modify: `android-native/app/src/main/java/com/tingchieh/runnote/ui/components/RunNoteButtons.kt`
- Modify: `android-native/app/src/main/java/com/tingchieh/runnote/ui/components/RunNoteFilters.kt`
- Test: `android-native/app/src/test/java/com/tingchieh/runnote/ui/components/RunNoteBaseComponentsTest.kt`

**Interfaces:**
- Consumes: Task 1 `RunNoteTheme.isDark`, `RunNoteTheme.androidShapes.{small,medium,large,bottomSheetTop}`, `RunNoteTheme.borders.hairline`
- Produces:
  - `object RunNoteCardDefaults`:
    - `@Composable @ReadOnlyComposable fun containerColor(): Color`（浅色 `surfaceContainerLowest`，深色 `surfaceContainer`）
    - `@Composable @ReadOnlyComposable fun wellColor(): Color`（内部凹槽/日期块/徽章：浅色 `surfaceContainer`，深色 `surfaceContainerHigh`）
    - `val shape: Shape get() = RunNoteTheme.androidShapes.medium`
  - `object RunNoteSheetDefaults`:
    - `@Composable @ReadOnlyComposable fun containerColor(): Color`（同 `RunNoteCardDefaults.containerColor()`）
    - `@Composable @ReadOnlyComposable fun contentColor(): Color`（`MaterialTheme.colorScheme.onSurface`）
    - `val shape: Shape get() = RunNoteTheme.androidShapes.bottomSheetTop`
  - `RunNoteCard(modifier, level: RunNoteSurfaceLevel? = null, shape: Shape = RunNoteCardDefaults.shape, bordered: Boolean = true, contentPadding, onClick, content)`

- [ ] **Step 1: 在 `RunNoteBaseComponentsTest.kt` 中补充 Editorial Bento 默认卡片净面与细边框断言**

新增测试 `defaultRunNoteCardUsesCrispSurfaceInLightAndDarkAndHairlineBorder()`：
- 浅色下未传 `level` 的 `RunNoteCard` 渲染 `surfaceContainerLowest`（`#FFFFFF`）并带 `outlineVariant` 边框；
- 深色下未传 `level` 的 `RunNoteCard` 渲染 `surfaceContainer`（`#292725`）并带 `outlineVariant` 边框；
- 显式传 `level = RunNoteSurfaceLevel.*` 时仍严格渲染对应 5 级单调阶梯色（既有 `surfacesExposeDistinctTonalHierarchyAndSoftNestedCards` 继续通过）。

- [ ] **Step 2: 运行 `RunNoteBaseComponentsTest` 确认新测试失败**

Run: `export ANDROID_HOME="$HOME/Library/Android/sdk" && cd android-native && ./gradlew --no-daemon testDebugUnitTest --tests "com.tingchieh.runnote.ui.components.RunNoteBaseComponentsTest"`
Expected: FAIL

- [ ] **Step 3: 升级 `RunNoteSurfaces.kt`、`RunNoteButtons.kt`、`RunNoteFilters.kt`**

- `RunNoteSurfaces.kt`：添加 `RunNoteCardDefaults` 与 `RunNoteSheetDefaults`；更新 `RunNoteCard` 默认参数 `level: RunNoteSurfaceLevel? = null`、`shape: Shape = RunNoteCardDefaults.shape`、`bordered: Boolean = true`，`containerColor = level?.containerColor() ?: RunNoteCardDefaults.containerColor()`。
- `RunNoteButtons.kt`：将 `RunNoteButton` 默认 `shape` 从 `RunNoteTheme.androidShapes.full` 收敛为 `RunNoteTheme.androidShapes.medium`（`12dp`）；`Outlined` 常规边框改用 `scheme.outlineVariant`（禁用时 `outlineVariant.copy(alpha = 0.5f)`）或保持 `scheme.outline` 满足 `≥ 3:1` 控件边框要求（按规范 `outline` `≥ 3:1`，保留 `scheme.outline` 确保 WCAG 无障碍）。
- `RunNoteFilters.kt`：`RunNoteFilterChip` 未选中容器色改为 `RunNoteCardDefaults.containerColor()`，圆角 `small`（`8dp`）；`RunNoteSegmentedSelector` 未选中容器色改为 `RunNoteCardDefaults.containerColor()`，紧致克制圆角。

- [ ] **Step 4: 运行组件测试与令牌策略测试验证**

Run: `export ANDROID_HOME="$HOME/Library/Android/sdk" && cd android-native && ./gradlew --no-daemon testDebugUnitTest --tests "com.tingchieh.runnote.ui.components.RunNoteBaseComponentsTest" --tests "com.tingchieh.runnote.theme.UiTokenPolicyTest"`
Expected: BUILD SUCCESSFUL（全部 PASS）

---

### Task 3: 纤细无胶囊导航壳层与 `StartRun` 顶栏/Rail 互斥落位（`RunNoteScaffold` & `CompanionShell`）

**Files:**
- Modify: `android-native/app/src/main/java/com/tingchieh/runnote/ui/navigation/RunNoteScaffold.kt`
- Modify: `android-native/app/src/main/java/com/tingchieh/runnote/ui/screens/CompanionShell.kt`
- Test: `android-native/app/src/test/java/com/tingchieh/runnote/ui/navigation/RunNoteScaffoldNavigationTest.kt`, `CompanionTabHealthTest.kt`, `ShellScreenshotTest.kt`, `android-native/app/src/test/java/com/tingchieh/runnote/ui/recording/RecordingShellUiTest.kt`

**Interfaces:**
- Consumes: Task 1 `RunNoteDimens.{navigationBarHeight, topBarPillHeight, navIndicatorLength, railIndicatorWidth}`, Task 2 `RunNoteCardDefaults.containerColor()`
- Produces:
  - `RunNoteTopBarAction` 新增可选字段 `val label: String? = null`、`val emphasized: Boolean = false`（用于在常规宽度下展示「足迹」「筛选」轻量边框文字按钮，高字号或超窄屏自动退化为图标按钮）
  - `RunNoteScaffold` 内部对 `primaryFab` 实施响应式互斥渲染：
    - `StartRun` + Compact → 渲染在 `RunNoteTopAppBar` 右侧尾部（`testTag("nav_record")`，`LocalRunNoteCompactFabVisible = false`）；
    - `StartRun` + Medium/Expanded → 仅渲染在 `NavigationRail` 顶部（`testTag("nav_record")`）；
    - `RecordingInProgress` + Compact → 底部悬浮固定黄色 `recording_return_strip`（`LocalRunNoteCompactFabVisible = true`）；
    - `RecordingInProgress` + Medium/Expanded → `NavigationRail` 顶部固定黄色 `recording_return_strip`。

- [ ] **Step 1: 更新并补充导航壳层测试覆盖 Review Focus #2、#3、#5**

在 `RunNoteScaffoldNavigationTest.kt` 与 `CompanionTabHealthTest.kt` 中：
1. 更新「记录」Tab 未录制态断言：`nav_record` 仅在「今天」存在，「记录」「健康」「我的」均不存在；录制开始后 `recording_return_strip` 仍全 4 个顶级 Tab + 足迹可见。
2. 新增测试 `compactAndMediumRenderExactlyOneStartRunNodeOnToday()`（Review Focus #3）：同一壳层从 `390dp` 切到 `768dp` 再切回 `390dp`，断言 `onAllNodesWithTag("nav_record").assertCountEquals(1)`，且 Compact 下位于 `shell_top_bar` 纵坐标范围内、Medium 下位于 `companion_nav_rail` 横坐标范围内。
3. 新增/更新清场测试（Review Focus #5）：验证未录制时 Compact 无悬浮 FAB、开启录制后 `recording_return_strip` 出现且 Dashboard/Activities/Health/Account/Footprints 末项均可完全滚至黄色胶囊上方。
4. 在 `320dp @ fontScale = 2.0` 下断言「今天」顶栏 `nav_record`（自动收折为图标胶囊）和「记录」顶栏 `records_footprints_action` / `records_filter_action`（自动退化为图标按钮）均可见、触控 `≥ 48dp` 且不相互重叠（Review Focus #2）。

- [ ] **Step 2: 实现 `RunNoteScaffold.kt` 纤细底栏、Editorial Rail 与互斥 `StartRun` 顶栏**

- **底栏 `RunNoteBottomNavigationBar`**：移除 M3 `NavigationBar` 与椭圆 `indicatorColor`；使用 `Surface(color = RunNoteCardDefaults.containerColor())` + 顶部 `1dp` `outlineVariant` `HorizontalDivider` + `windowInsetsPadding(WindowInsets.safeDrawing.only(Bottom + Horizontal))` + `defaultMinSize(minHeight = RunNoteTheme.dimens.navigationBarHeight)`。每个目的地为等宽 `Box`（`selectable(selected, role = Role.Tab)`，`defaultMinSize(minWidth = touchMin, minHeight = touchMin)`，`testTag(dest.testTag)`）：选中态在顶部居中渲染 `navIndicatorLength × borders.rule`（`24dp × 2dp`）`primary` 圆角短线 + `primary` 图标 + `FontWeight.SemiBold` `primary` 标签；未选中态为 `onSurfaceVariant`。
- **侧栏 `RunNoteNavigationRail`**：背景 `RunNoteCardDefaults.containerColor()` + 右侧 `1dp` `outlineVariant` 细竖线；自定义纤细 Rail 项（无臃肿椭圆胶囊，选中态左侧 `railIndicatorWidth`（`3dp`）× `navIndicatorLength`（`24dp`）`primary` 竖条 + `primary` 图标与加粗标签，保留 `touchMin` 触控与 `Role.Tab` 语义）；`RailPrimaryAction` 改用紧凑 `androidShapes.medium`（`12dp`）按钮。
- **顶栏 `RunNoteTopAppBar`**：静止与滚动均为 `surface` 底，当 `scrollBehavior.state.overlappedFraction > 0.01f` 时底部渲染 `1dp` `outlineVariant` 细线；支持渲染带 `label` 的紧凑边框按钮（在 `maxWidth >= paneListWidth && fontScale < METRIC_MAX_FONT_SCALE` 时显示文字+图标，否则回退标准 `IconButton`）；当 `!showRail && primaryFab is RunNotePrimaryFabState.StartRun` 时，在顶栏右侧末尾渲染紧凑动态 `primary` 实心 **`▶ 开跑`** 胶囊（视觉高 `topBarPillHeight` `36dp`、外层热区 `≥ 48dp`、`testTag("nav_record")`，高字号或窄屏自动收折为图标胶囊带 `contentDescription = "开跑"`）。
- **悬浮槽 `showScaffoldFab`**：收紧为 `!fullScreenContent && !showRail && primaryFab is RunNotePrimaryFabState.RecordingInProgress`（Compact 仅活跃录制时渲染底部黄色 `recording_return_strip` 并触发 `LocalRunNoteCompactFabVisible = true`）。

- [ ] **Step 3: 更新 `CompanionShell.kt` 的 `StartRun` 路由条件与「记录」顶栏直白标签**

- `val supportsStartRunFab = currentRoute == CompanionTab.Dashboard.route`（未录制仅「今天」展示 `StartRun`）。
- 「记录」页 `footprintsTopBarAction` 补充 `label = "足迹"`，`filterTopBarAction` 补充 `label = "筛选"`、`emphasized = activitiesState.hasActiveFilter`。

- [ ] **Step 4: 运行全部导航与录制壳层测试验证**

Run: `export ANDROID_HOME="$HOME/Library/Android/sdk" && cd android-native && ./gradlew --no-daemon testDebugUnitTest --tests "com.tingchieh.runnote.ui.navigation.RunNoteScaffoldNavigationTest" --tests "com.tingchieh.runnote.ui.navigation.CompanionTabHealthTest" --tests "com.tingchieh.runnote.ui.navigation.PredictiveBackTest" --tests "com.tingchieh.runnote.ui.navigation.ShellScreenshotTest" --tests "com.tingchieh.runnote.ui.recording.RecordingShellUiTest"`
Expected: BUILD SUCCESSFUL（全部 PASS）

---

### Task 4: 「今天」页 Editorial Bento 仪表盘重构（`DashboardScreen`）

**Files:**
- Modify: `android-native/app/src/main/java/com/tingchieh/runnote/ui/screens/DashboardScreen.kt`
- Test: `android-native/app/src/test/java/com/tingchieh/runnote/ui/CompanionScreensUiTest.kt`, `Slice2TodayScreenshotTest.kt`, `CompanionScreenshotTest.kt`, `android-native/app/src/test/java/com/tingchieh/runnote/healthsync/OwnerHealthBoundaryTest.kt`

**Interfaces:**
- Consumes: Task 2 `RunNoteCard`（默认净面+细边框）、`RunNoteCardDefaults.wellColor()`、Task 3 `RunNoteScaffold`
- Produces: 保持 `DashboardScreen(...)` 外部函数签名与既有全部 `testTag`（`today_week_card`、`today_7day_card`、`today_week_distance`、`today_week_submetrics`、`today_week_goal`、`today_7day_bars_row`、`dashboard_open_health`、`today_health_metrics`、`today_health_privacy`、`today_recent_section`、`today_footprint_card`、`today_yearly_total`）向后兼容。

- [ ] **Step 1: 重构 `DashboardScreen.kt` 为 3–4 块高密度 Editorial Bento**

1. **顶部合并 Hero 跑步卡（`WeekAndSevenDayHeroCard`）**：单一默认 `RunNoteCard`（净面 + `1dp` 细边框 + `12dp` 圆角），内部上下两区以 `RunNoteDivider()` 分隔：
   - 上区（带 `Modifier.testTag("today_week_card")`）：`"本周"` + 连续周数紧凑标签、大号 `metricHero`（`tnum`）+ `onSurfaceVariant` `km` 单位、3 列紧凑指标、纤细 `space1`/`space2` 周目标进度条（固定 `fixed.dataPrimary`）。
   - 下区（带 `Modifier.testTag("today_7day_card")`）：`"最近 7 天"` + 固定黄色 `"今天"` 图例 + 选中日期读数 + 7 根柱（固定 `chartSeries` / `dataHighlight` + 浅色 1dp 描边）。
2. **2 列今日健康 Bento（`TodayHealthSection`）**：
   - `TodayHealthState.Ready` 时在 `Modifier.testTag("dashboard_open_health")` + `Modifier.testTag("today_health_metrics")` 容器内并排渲染两张默认细边框 `RunNoteCard`（`isNarrowHighFontScale` 自动降为 1 列，均绑定 `onClick = onOpenHealth`）：
     - 左卡 **昨夜睡眠**：固定 `fixed.wellbeingSleep` 8dp 圆点 + `"睡眠"` + 大号 `metricMedium` 时长 + 简要副行（如入睡–醒来或夜醒次数）。
     - 右卡 **恢复与步数**：`"恢复与步数"` + 紧凑三行等宽读数（`静息心率`、`HRV`、`步数`）。
   - 下方保留安静注脚 `"Health Connect 只读 · 仅本机"`（`today_health_privacy`）。
   - `NeedsConnect` / `Loading` / `Error` 全部改用默认细边框 `RunNoteCard`。
3. **最近跑步卡 & 足迹卡**：改用默认细边框 `RunNoteCard`，`TodayActivityRow` 的 `km` 单位统一改用 `onSurfaceVariant`（与「记录」页及设计规范 §2 一致），清理所有显式 `level = RunNoteSurfaceLevel.Low`。
4. **Expanded（`≥ 840dp`）双列布局**：左列放合并 Hero 跑步卡 + 年度一行，右列放 2 列健康 Bento + 最近跑步 + 足迹。

- [ ] **Step 2: 运行「今天」相关 UI、截图与隐私边界测试验证**

Run: `export ANDROID_HOME="$HOME/Library/Android/sdk" && cd android-native && ./gradlew --no-daemon testDebugUnitTest --tests "com.tingchieh.runnote.ui.CompanionScreensUiTest" --tests "com.tingchieh.runnote.ui.Slice2TodayScreenshotTest" --tests "com.tingchieh.runnote.ui.CompanionScreenshotTest" --tests "com.tingchieh.runnote.healthsync.OwnerHealthBoundaryTest"`
Expected: BUILD SUCCESSFUL（全部 PASS）

---

### Task 5: 「记录」页澄净月度细边框账簿卡升级（`ActivitiesScreen` & `CompanionComponents`）

**Files:**
- Modify: `android-native/app/src/main/java/com/tingchieh/runnote/ui/screens/ActivitiesScreen.kt`
- Modify: `android-native/app/src/main/java/com/tingchieh/runnote/ui/components/CompanionComponents.kt`
- Test: `android-native/app/src/test/java/com/tingchieh/runnote/ui/CompanionScreensUiTest.kt`, `android-native/app/src/test/java/com/tingchieh/runnote/ui/activity/ActivityEditTest.kt`, `android-native/app/src/test/java/com/tingchieh/runnote/ui/Slice3ActivitiesScreenshotTest.kt`

**Interfaces:**
- Consumes: Task 2 `RunNoteCardDefaults.{containerColor, wellColor, shape}`, `RunNoteSheetDefaults`
- Produces: 保持 `ActivitiesScreen(...)` 与 `ActivityListRow(...)` 外部契约及所有 `testTag` 不变。

- [ ] **Step 1: 升级 `ActivitiesScreen.kt` 月度分组卡片外框与弹层**

- 月度分组卡片圆角统一为 `RunNoteTheme.androidShapes.medium`（`12dp`），背景色改为 `RunNoteCardDefaults.containerColor()`（浅 `#FFFFFF` / 深 `#292725`）。
- 使用 `Modifier.drawBehind` 为 `LazyColumn` 逐行分组绘制连续 `1dp` `outlineVariant` 细边框（单行画完整圆角矩形；首行画顶+左+右含顶圆角弧；中间行画左+右竖线；末行画底+左+右含底圆角弧），**绝不调用非对称 `.clip()`**，确保 Robolectric 点击测试零退化。
- `RecordsLoadingSkeleton` 移除显式 `level = RunNoteSurfaceLevel.Low`；`ActivitiesFilterBottomSheet` 与 `MonthPickerBottomSheet` 统一接入 `RunNoteSheetDefaults`（`containerColor`、`contentColor`、`shape`）。

- [ ] **Step 2: 精修 `CompanionComponents.kt` 的 `ActivityListRow`**

- 左侧 `48×48dp` 日期块背景改为 `RunNoteCardDefaults.wellColor()`（浅 `#F2F4EC` / 深 `#312F2C`），分类胶囊同样采用 `wellColor()` + `androidShapes.small`（`8dp`）或紧凑轻胶囊，视觉层次更锐利。

- [ ] **Step 3: 运行「记录」相关全部 UI、编辑与截图测试验证**

Run: `export ANDROID_HOME="$HOME/Library/Android/sdk" && cd android-native && ./gradlew --no-daemon testDebugUnitTest --tests "com.tingchieh.runnote.ui.CompanionScreensUiTest" --tests "com.tingchieh.runnote.ui.activity.ActivityEditTest" --tests "com.tingchieh.runnote.ui.footprints.FootprintsSheetTest" --tests "com.tingchieh.runnote.ui.Slice3ActivitiesScreenshotTest"`
Expected: BUILD SUCCESSFUL（全部 PASS）

---

### Task 6: 「健康」页速览摘要 + 单层内页步进「今日身心」打卡 Sheet + 0–10 网格点选

**Files:**
- Modify: `android-native/app/src/main/java/com/tingchieh/runnote/ui/daily/DailyHealthScreen.kt`
- Modify: `android-native/app/src/main/java/com/tingchieh/runnote/ui/health/HealthSections.kt`
- Modify: `android-native/app/src/main/java/com/tingchieh/runnote/ui/daily/CloudHealthCard.kt`
- Modify: `android-native/app/src/main/java/com/tingchieh/runnote/ui/daily/WellbeingCard.kt`
- Test: `android-native/app/src/test/java/com/tingchieh/runnote/ui/daily/DailyHealthScreenUiTest.kt`, `DailyHealthLayoutTest.kt`, `android-native/app/src/test/java/com/tingchieh/runnote/ui/Slice5HealthScreenshotTest.kt`, `android-native/app/src/test/java/com/tingchieh/runnote/healthsync/OwnerHealthBoundaryTest.kt`

**Interfaces:**
- Consumes: Task 2 `RunNoteCard`、`RunNoteCardDefaults`、`RunNoteSheetDefaults`、既有 `DailyUiState` / `DailyHealthActions` / `HealthReading.Sleep` / `WellbeingRating`
- Produces:
  - 主页 `WellbeingSection` 摘要卡：`testTag("daily_wellbeing_card")`、状态标签 `testTag("wellbeing_status")`、打开编辑按钮 `testTag("wellbeing_open_editor")`
  - 底部快速打卡弹层 `WellbeingEditorSheet`：`testTag("wellbeing_editor_sheet")`、关闭按钮 `testTag("wellbeing_editor_close")`、内部状态机 `enum class WellbeingSheetStep { FORM, SLEEP_DURATION }` + `BackHandler`
  - `RatingTapGrid`（彻底替代 `Slider`）：外层 `testTag("wellbeing_rating_${rating.key}")`，单格 `testTag("wellbeing_rating_${rating.key}_$score")`（`0..10`），再次点按已选分值清除为 `null`

- [ ] **Step 1: 升级 `DailyHealthScreen.kt`、`HealthSections.kt`、`CloudHealthCard.kt` 到 Editorial Bento 与 `RunNoteSheetDefaults`**

- `JournalQuickStrip` 的 `QuickEntryTile`：改用默认 `RunNoteCardDefaults.containerColor()` + `1dp` `outlineVariant` 细边框 + `12dp` 圆角。
- `DailyHealthSummaryCard`：标题改为 `"睡眠与恢复"`，改用默认细边框 `RunNoteCard`；`AllHealthMetricsSheet` 与 `HealthPrivacySheet` 接入 `RunNoteSheetDefaults`。
- `CloudHealthSection`：改用默认细边框 `RunNoteCard`，`cloud_sheet` 接入 `RunNoteSheetDefaults`。

- [ ] **Step 2: 更新 `DailyHealthScreenUiTest.kt` 与 `DailyHealthLayoutTest.kt` 覆盖摘要卡、单层编辑 Sheet 与 0–10 点选网格**

编写/更新测试用例明确验证：
1. 主页默认呈紧凑摘要卡（`daily_wellbeing_card` 与 `wellbeing_open_editor` 可见，编辑表单 `wellbeing_save` 未直接展开在主页），展示已记录指标摘要、Health Connect 睡眠提示与离线/草稿/冲突横幅。
2. 点击 `wellbeing_open_editor` 弹出 `wellbeing_editor_sheet`；点击 `wellbeing_rating_mood_8` 选中 8 分，再次点击 `wellbeing_rating_mood_8` 清除回 `未填写`；在 `390dp` 与 `320dp @ 200%` 字体缩放下所有 `0..10` 格均满足 `≥ 48×48dp` 且不重叠（Review Focus #2）。
3. 在 `wellbeing_editor_sheet` 内点击 `wellbeing_sleep_hours_pick` 原地切换到睡眠时长选择视图（同一 Sheet 内，无双层 Sheet），选定时长点确定返回表单视图，且系统返回键从睡眠选择退回表单而非直接关闭外层 Sheet（Review Focus #4）。
4. 未保存直接关闭 Sheet 后，主页摘要卡立即呈现 `"有草稿"` 且显示刚填入的值；点击保存成功（`Synced`）后自动关闭 Sheet 回到主页；保存失败/冲突/离线入队时保持 Sheet 打开展示错误或冲突操作（Review Focus #4）。
5. Health Connect 一键睡眠填入（`wellbeing_sleep_apply`）继续原子填入时长、夜醒次数与参考质量且绝不自动保存。

- [ ] **Step 3: 实现 `WellbeingCard.kt` 摘要卡、`WellbeingEditorSheet`（单层步进）与 `RatingTapGrid`**

- **主页摘要卡 `WellbeingSummaryCard`**：展示标题 `"今日身心"` / `"这一天的身心"` + 状态标签（`已保存` / `未记录` / `有草稿` / `离线草稿` / `待同步` / `冲突待处理`），异常态内联展示 `RunNoteInlineBanner`；已填指标按 2 列紧凑矩阵展示（配固定 `fixed.wellbeing*` 色点：`mood`、`anxiety`、`energy`、`focus`、`function`、`sleep`、`sleepQuality`、`wakeups`）+ 最多 2 行备注预览；空态展示安静提示与 Health Connect 睡眠摘要；底部操作按钮打开 `WellbeingEditorSheet`。
- **单层快速打卡弹层 `WellbeingEditorSheet`**：
  - 使用 `ModalBottomSheet`（`RunNoteSheetDefaults`，`skipPartiallyExpanded = true`，内容加 `imePadding()`）。
  - 维护 `var step by rememberSaveable { mutableStateOf(WellbeingSheetStep.FORM) }` 与 `BackHandler(enabled = step == WellbeingSheetStep.SLEEP_DURATION) { step = WellbeingSheetStep.FORM }`。
  - 跟踪保存提交触发（`var awaitingSaveClose by remember { mutableStateOf(false) }`）：点击 `wellbeing_save` 时置 `true`，当观察到 `state.status == WellbeingStatus.Synced && !state.dirty` 时自动关闭 Sheet 并重置；进入 `Error` / `Conflict` / `Queued` 时重置 `awaitingSaveClose = false` 并保持 Sheet 打开。
  - `SLEEP_DURATION` 步骤复用现有滚轮 + `5h–10h` 快捷档位 + 对称 `±5 分` 微调 UI（剥离外层嵌套 `ModalBottomSheet`，改为单 Sheet 原地内容页 + 顶部返回条）。
  - **`RatingTapGrid`**：删除 `Slider` 导入；常规宽（`maxWidth >= 340dp` 且 `fontScale < 1.5`）用 2 行 `Row`（第 1 行 `0..5` 6 格、第 2 行 `6..10` 5 格 + `Spacer(Modifier.weight(1f))` 保持同宽对齐，每格 `defaultMinSize(minHeight = touchMin)`）；窄屏/高字号用 `FlowRow` 每格 `defaultMinSize(minWidth = touchMin, minHeight = touchMin)`。选中态 `primary` 实底 + `onPrimary` 加粗 `tnum` 数字，未选态卡片净面 + `1dp` `outlineVariant` 细边框 + `8dp` 圆角，点按已选数字即传 `null` 清除。

- [ ] **Step 4: 更新 `Slice5HealthScreenshotTest.kt` 并运行全部健康页与隐私测试**

Run: `export ANDROID_HOME="$HOME/Library/Android/sdk" && cd android-native && ./gradlew --no-daemon testDebugUnitTest --tests "com.tingchieh.runnote.ui.daily.*" --tests "com.tingchieh.runnote.ui.Slice5HealthScreenshotTest" --tests "com.tingchieh.runnote.healthsync.OwnerHealthBoundaryTest" --tests "com.tingchieh.runnote.theme.UiTokenPolicyTest"`
Expected: BUILD SUCCESSFUL（全部 PASS）

---

### Task 7: 全量次级页面与弹层统一迁移、83 张黄金截图基线审查更新与全仓终验

**Files:**
- Modify (清理显式 `level = RunNoteSurfaceLevel.Low` → 默认 Editorial Bento 卡):
  - `android-native/app/src/main/java/com/tingchieh/runnote/ui/screens/AccountScreen.kt`
  - `android-native/app/src/main/java/com/tingchieh/runnote/ui/screens/ActivityDetailScreen.kt`（含第 491/689 行 `color = scheme.surfaceContainerLow` 同步改为 `RunNoteCardDefaults.containerColor()`）
  - `android-native/app/src/main/java/com/tingchieh/runnote/ui/screens/LoginScreen.kt`
  - `android-native/app/src/main/java/com/tingchieh/runnote/ui/profile/ProfileScreen.kt`
  - `android-native/app/src/main/java/com/tingchieh/runnote/ui/goals/GoalsScreen.kt`
  - `android-native/app/src/main/java/com/tingchieh/runnote/ui/shoes/ShoesScreen.kt`
  - `android-native/app/src/main/java/com/tingchieh/runnote/ui/shoes/ShoeDetailScreen.kt`
  - `android-native/app/src/main/java/com/tingchieh/runnote/ui/server/ServerSettingsScreen.kt`
  - `android-native/app/src/main/java/com/tingchieh/runnote/ui/medications/MedicationsScreen.kt`
  - `android-native/app/src/main/java/com/tingchieh/runnote/ui/trends/WellbeingTrendsScreen.kt`
  - `android-native/app/src/main/java/com/tingchieh/runnote/ui/trends/WellbeingTrendChartCard.kt`
  - `android-native/app/src/main/java/com/tingchieh/runnote/ui/trends/WellbeingSideEffectsCard.kt`
  - `android-native/app/src/main/java/com/tingchieh/runnote/ui/report/WellbeingReportScreen.kt`
  - `android-native/app/src/main/java/com/tingchieh/runnote/ui/report/WellbeingReportSections.kt`（含图表 `haloColor` 改为 `RunNoteCardDefaults.containerColor()`）
- Modify (统一弹层至 `RunNoteSheetDefaults`):
  - `android-native/app/src/main/java/com/tingchieh/runnote/ui/activity/ActivityDetailOverlays.kt`
  - `android-native/app/src/main/java/com/tingchieh/runnote/ui/shoes/ShoeEditSheet.kt`
  - `android-native/app/src/main/java/com/tingchieh/runnote/ui/screens/FootprintsScreen.kt`
- Modify / Update Baselines:
  - `android-native/app/src/test/java/com/tingchieh/runnote/ui/navigation/B3ShellBaselineTest.kt`（如涉及 Compact `StartRun` 位置变更的定位断言同步更新）
  - `android-native/app/src/test/resources/screenshot-baselines/shell/*.png` (25 PNGs)
  - `android-native/app/src/test/resources/screenshot-baselines/components/*.png` (58 PNGs)

**Interfaces:**
- Consumes: Task 2 `RunNoteCard`（默认参数）、`RunNoteCardDefaults`、`RunNoteSheetDefaults`
- Produces: 全 App 零残留旧 `surfaceContainerLow` 卡片/弹层底色割裂；83 张经人工目检的新黄金基线 PNG。

- [ ] **Step 1: 批量迁移全部 14 个次级页面卡片与 3 处剩余弹层**

逐文件移除 `RunNoteCard(level = RunNoteSurfaceLevel.Low, ...)` 中的冗余 `level` 参数，并将 `WellbeingReportSections.kt` 图表 `haloColor` 及 `ActivityDetailOverlays`、`ShoeEditSheet`、`FootprintsScreen` 弹层表面统一至 `RunNoteCardDefaults.containerColor()` / `RunNoteSheetDefaults`。用 `grep` 核对确认业务 `ui/` 目录下不再存在遗漏的 `RunNoteSurfaceLevel.Low` 或裸 `surfaceContainerLow` 弹层。

- [ ] **Step 2: 同步 `B3ShellBaselineTest.kt` 断言并更新 83 张黄金截图基线**

运行本地基线更新模式：
```bash
export ANDROID_HOME="$HOME/Library/Android/sdk" && cd android-native && ./gradlew --no-daemon testDebugUnitTest -Prunnote.updateScreenshots=true \
  --tests "com.tingchieh.runnote.ui.navigation.B3ShellBaselineTest" \
  --tests "com.tingchieh.runnote.ui.components.B4ComponentsBaselineTest"
```
使用 `read_file` 目检抽查关键新生成的基线 PNG 与业务页面渲染 PNG（`shell_390x844_brand_light.png`、`shell_390x844_brand_dark.png`、`shell_390x844_dynamic_blue_light.png`、`shell_320x720_fs2_brand_light.png`、`surfaces_390_dynamic_purple_light.png`、`Slice2/3/5` 截图），确认无重叠、无低对比、无胶囊残留、无底色割裂。

- [ ] **Step 3: 关闭更新模式执行 Android 全量构建与测试 + 全仓 `verify.py` 验证**

Run:
```bash
export ANDROID_HOME="$HOME/Library/Android/sdk" && cd android-native && ./gradlew --no-daemon verifyDesignTokens testDebugUnitTest assembleDebug
```
and
```bash
export PATH="/opt/homebrew/opt/node@24/bin:$PATH" && python3 scripts/verify.py
```
Expected: 全部 1,090+ Android 用例、83 张基线比对、APK 构建与全仓 `verify.py` 全部 PASS。

- [ ] **Step 4: 启动 Android 模拟器安装新 APK 并供实机体验**

按需启动 `runnote_api36` 模拟器，安装 `app-debug.apk`，在浅/深模式与系统取色开/关下实机抽检「今天」「记录」「健康」「今日身心 Sheet」与「我的」，向用户汇报验证结果与改动清单。
