# RunNote Android 整体视觉与交互重设计方案（暖纸澄净 Bento + Material You 混合取色）

- **日期**：2026-12-13
- **范围**：`android-native/`（Kotlin + Jetpack Compose + Material 3）、`design/tokens/android/`、`design/specs/android/`
- **状态**：待审阅确认

---

## 1. 背景与设计目标

### 1.1 当前痛点

经过真机/模拟器审阅与前序迭代，当前 Android 客户端存在以下结构性体验问题：

1. **「太 Material You 了」的视觉膨胀与低对比**：Android 12+ 默认启用全套系统动态取色，将页面底色、卡片和底部栏整体染成低对比的灰紫/粉灰雾面；配合 M3 底部栏超大椭圆选中胶囊、无边界低对比卡片（`#FCFCF7` 叠在 `#F6F7F4` 上，深色 `#201E1C` 叠在 `#1C1B19` 上）、硕大悬浮 `ExtendedFloatingActionButton` 与巨型 `Slider`，整体臃肿且不够澄净。
2. **「健康」页信息过载、层级太深**：主页面直接摊开 8 项身心编辑表单（含多条全宽滑块与按钮），既无法 1 秒速览今日恢复与身心状态，也让高频的「睡眠与身体数据」「用药 / 趋势 / 总结」和表单互相挤压。
3. **「记录」页与「今天」页不够利落**：悬浮开跑 FAB 长期遮挡右下角跑步里程与列表末尾；顶栏图标缺乏直白语义；卡片之间层级弱、扫描路径不够集中。

### 1.2 产品北极星

**「一个直观简约，方便速览的健康 + 跑步记录软件」**。

- **风格定位（已选定 A + B 融合「暖纸澄净 Bento」）**：延续 RunNote 品牌克制的暖纸底色与等宽排版数字（Editorial Receipt），采用纯白/深暖炭卡片 + `1dp` 细边框 + 紧凑克制圆角（`12dp` 卡片、`8dp` 内嵌控件）的 Bento 网格，彻底告别膨胀的 M3 胶囊、大圆角与模糊灰叠灰。
- **Material You 混合取色**：保留并升级 Android 12+ 系统壁纸动态取色能力，但**仅作用于强调色骨架**（主操作按钮、激活导航、选中态、开关、分组强调色），**绝不污染页面底色、卡片表面、细边框与固定数据语义色**。
- **速览优先（View-First）**：「今天」与「健康」主页均以 1 秒速览为主；「今日身心」在主页呈现紧凑摘要卡，编辑收敛进底部快速打卡 Sheet，并以 `0–10` 网格点选彻底替代臃肿滑块。

### 1.3 明确非目标（Non-Goals）

- **不修改后端 API、数据库 Schema、Web 前端或跨端共享语义色源（`design/tokens/themes/{light,dark}.json`）**。
- **不削弱既有安全与隐私边界**：
  - 保留 `OwnerHealthBoundaryTest` 全部隔离规则（身心/用药/云端健康绝不进入「今天」页、`CompanionRepository`、分享、展示页或 AI）。
  - 保留 Health Connect 前台只读、仅本机显示、显式用户点击才填入睡眠/上传云端汇总的铁律。
  - 保留户外跑步记录页 `RecordScreen` 的高对比安全画面（`≥ 15:1`）、`≥ 80dp` 主按钮、真实时间戳长按结束及活跃录制中的固定黄色 `recording_return_strip` 安全返回入口。

---

## 2. 颜色与 Material You 混合取色体系

### 2.1 一句话原则

**暖纸中性骨架保持澄净克制，强调色跟随系统壁纸，数据与安全保持固定。**

### 2.2 三层配色边界

| 层级 | 浅色基准 | 深色基准 | 是否跟随 Material You |
| --- | --- | --- | --- |
| **中性骨架（Surface / Text / Border）** | 底色 `#F6F7F4`（`surface`/`background`）、卡片 `#FFFFFF`（`surfaceContainerLowest`）、凹槽/日期块 `#F2F4EC`（`surfaceContainer`）、正文 `#202D23`、次字 `#5C695E`、细线 `#E0E6DA`（`outlineVariant`）、控件边 `#7C8E82`（`outline`） | 底色 `#1C1B19`（OLED 深暖炭）、卡片 `#292725`（`surfaceContainer`）、凹槽/日期块 `#312F2C`（`surfaceContainerHigh`）、正文 `#F2F0EE`、次字 `#B1ACA6`、细线 `#46433F`（`outlineVariant`）、控件边 `#827D77`（`outline`） | **否**（始终锁定 `RunNoteBrandScheme` 中性角色，杜绝壁纸把卡片染灰/染紫） |
| **动态强调色（Accent Chrome）** | 回退品牌森林绿：`primary = #17745C`，`onPrimary = #FFFFFF`，`primaryContainer = #CFEACD`，`onPrimaryContainer = #14532D`，`secondaryContainer = #E3F3D9`，`onSecondaryContainer = #14532D` | 回退品牌薄荷绿：`primary = #77D4AC`，`onPrimary = #10251B`，`primaryContainer = #2C3A32`，`onPrimaryContainer = #9CE4C3`，`secondaryContainer = #2C3A32`，`onSecondaryContainer = #C7EDB5` | **是**（API ≥ 31 且「使用系统取色」开启时提取动态方案的 `primary*`、`secondary*`、`tertiary*`、`inversePrimary`） |
| **固定数据与安全色（`RunNoteTheme.fixed`）** | 跑步绿 `dataPrimary`/`chartSeries`、今日/峰值黄 `dataHighlight`、睡眠分期 `sleepDeep/Light/Rem/Awake`、身心维度点 `wellbeing*`、状态 `error/warning/success`、户外录制 `recordingSurface/recordingPill` | 同左（深色对应固定色板） | **否**（跨壁纸、跨端语义恒定） |

### 2.3 `resolveMaterial3ColorScheme` 与运行时对比度校验

在 `ui/theme/RunNoteTheme.kt` 中：

1. 先取品牌完整方案 `val brand = RunNoteBrandScheme.colorScheme(darkTheme = darkTheme)`。
2. 当 `supportsDynamicColor(sdkInt) && useSystemColor` 时，获取系统动态方案 `rawDynamic`。
3. 构造混合候选方案 `hybrid`：以 `brand` 为基底，仅覆盖以下 13 个强调色角色并强制 `surfaceTint = Color.Transparent`：
   - `primary`, `onPrimary`, `primaryContainer`, `onPrimaryContainer`
   - `secondary`, `onSecondary`, `secondaryContainer`, `onSecondaryContainer`
   - `tertiary`, `onTertiary`, `tertiaryContainer`, `onTertiaryContainer`
   - `inversePrimary`
4. **双关对比度校验（`DynamicColorValidator`）**：
   - 先校验 `rawDynamic` 本身合法（保持对恶意/低对比壁纸方案整套回退语义）。
   - 再校验 `hybrid` 在**本应用中性基底与卡片面**上的对比度：
     - `onPrimary / primary ≥ 4.5`
     - `onPrimaryContainer / primaryContainer ≥ 4.5`
     - `onSecondaryContainer / secondaryContainer ≥ 4.5`
     - `primary / surface ≥ 4.5`
     - `primary / cardSurface ≥ 4.5`（浅色 `surfaceContainerLowest = #FFFFFF`、深色 `surfaceContainer = #292725`）
     - 以及既有的中性文字与轮廓比值校验。
   - **任一校验不通过时，整套回退到 `brand`**（绝不部分混用）。
5. 同步更新 `design/specs/android/material-you.md`、`AppearanceScreen.kt` 说明文案与色块预览（展示：`强调色`、`浅强调容器`、`卡片底色`、`数据主色`、`记录中`），以及 `RunNoteThemeTest.kt` 断言混合合并行为。

---

## 3. 表面、形状与组件体系（Editorial Bento）

### 3.1 表面与卡片规范（`RunNoteSurfaces.kt`）

- **保留 5 级单调 `RunNoteSurfaceLevel` 枚举**（`Lowest..Highest`），确保现有 `build_android_tokens.py` 明度单调守护与 `RunNoteBaseComponentsTest` 5 级层次测试不退化。
- **Editorial Bento 默认卡片外观**：
  - `RunNoteCard` 增加默认语义卡片色逻辑：当未显式指定 `level`（`level: RunNoteSurfaceLevel? = null`）时，自动解析为 **浅色 `surfaceContainerLowest`（`#FFFFFF`）/ 深色 `surfaceContainer`（`#292725`）**；显式传入 `level` 时仍精确渲染对应阶梯色（仅供需要测试或呈现 5 级单调阶梯的场景使用）。
  - **全量业务页面同步迁移**：将现有 19 个业务 UI 文件中显式传入 `level = RunNoteSurfaceLevel.Low` 的 49 处 `RunNoteCard` 统一迁移为省略 `level`（走默认 Editorial Bento 净面），同步把图表/光晕中的 `surfaceContainerLow` 依赖（如 `WellbeingReportSections.kt`）切换至共享 Editorial Bento 卡片底色 helper，彻底消除深色模式下主 Tab（`#292725`）与次级页面（`#201E1C`）的底色割裂。
  - `RunNoteCard` 默认 **`bordered = true`**（`1dp` `outlineVariant` 细边框），`tonalElevation = 0dp`、`shadowElevation = 0dp`。
  - `RunNoteCard` 默认圆角收紧为 **`RunNoteTheme.androidShapes.medium`（`12dp`）**，告别 `16dp` 泡沫感。
  - 内部凹槽/日期块/徽章底采用 `surfaceContainer`（浅 `#F2F4EC`）/ `surfaceContainerHigh`（深 `#312F2C`），圆角 **`small`（`8dp`）**。
- **按钮、标签与弹层几何收敛**：
  - 标准按钮、分段控件、筛选芯片与输入框保持干净紧凑圆角（`8dp`–`12dp`），仅顶栏「开跑」胶囊、记录中安全状态胶囊及微小状态圆点使用 `full` 胶囊形。
  - 新增统一弹层默认配置 `RunNoteSheetDefaults`：顶部圆角统一为 `16dp`（`large` 顶部两角，更新 `bottomSheetTop` 令牌，告别臃肿 `28dp`），表面统一为 Editorial Bento 卡片净面（浅 `#FFFFFF` / 深 `#292725`）；将全量既有 9 处 `ModalBottomSheet`（含 `ActivitiesScreen`、`HealthSections`、`CloudHealthCard`、`WellbeingCard`、`FootprintsSheet`、`ShoeEditSheet`、`MedicationEditors` 等）一并迁移至 `RunNoteSheetDefaults`。
- **Token 单一事实源**：所有新增尺寸（如精简底栏高度、网格点选单元格尺寸等）一律定义在 `design/tokens/android/android.tokens.json` 并由 `build_android_tokens.py` 生成；严格遵守 `UiTokenPolicyTest`（UI 源码零裸 `.dp` / `.sp` / `Color(0x...)`）。

---

## 4. 全局导航壳层与「开跑」入口重构（`RunNoteScaffold.kt` & `CompanionShell.kt`）

### 4.1 精简无胶囊底部导航栏（Compact `< 600dp`）

- 替换 M3 默认 `80dp` 高度 + 大块椭圆 `indicatorColor` 的 `NavigationBar`，改为 **Editorial 精简底栏**（保留 `companion_bottom_nav` 与 `nav_tab_*` 测试标签、`Role.Tab`、`selected` 语义与 `WindowInsets.safeDrawing` 底部/水平安全区）：
  - 背景：卡片同级净面（浅 `#FFFFFF` / 深 `#292725`），顶部加一条 `1dp` `outlineVariant` 细分隔线。
  - 视觉内容高度：`60dp`（`navigationBarHeight` 更新为 `60dp` 令牌），每个 Tab 项保持 `≥ 48×48dp` 触控热区，支持 200% 字体不裁切。
  - **激活态表达（无臃肿椭圆块）**：Tab 顶部居中一条克制的 `24dp × 2dp` 动态 `primary` 指示短线 + `primary` 图标与加粗（`FontWeight.SemiBold`）标签；未选中态为 `onSurfaceVariant`。即使在黑白单色壁纸下，顶线 + 字重双通道依然清晰可辨。
- **Medium / Expanded 侧边导航栏（`≥ 600dp`）**：同样去除厚重椭圆胶囊，改用净面底 + 右侧 `1dp` `outlineVariant` 细线 + 左侧 `3dp` 动态 `primary` 竖向激活条（或柔和 `8dp` 轻圆角底）+ `primary` 图标与加粗标签，保留 `companion_nav_rail` 与头部 `RailPrimaryAction`。

### 4.2 「开跑」按钮迁移、响应式互斥渲染与活跃录制安全胶囊

**响应式单一事实源（避免平板/折叠屏重复渲染 `nav_record`）**：`CompanionShell` 仅向 `RunNoteScaffold` 声明业务状态 `primaryFab: RunNotePrimaryFabState`（不再把 `▶ 开跑` 手工塞进 `topBar.actions`），由 `RunNoteScaffold` 内部根据 `WindowWidthClass` 互斥渲染到唯一位置：

- **路由可见性规则（Compact 与 Medium/Expanded 一致）**：
  - 未在录制时：**仅「今天」（`Dashboard`）传入 `RunNotePrimaryFabState.StartRun`**；「记录」「健康」「我的」及推入子页均传入 `Hidden`（使「记录」顶栏保持清爽只放 `足迹` / `筛选` / 刷新，且与 `B3ShellBaselineTest` 对「我的」页无 `nav_record` 的断言自然一致）。
  - 正在录制 / 已暂停时：跨全部 4 个顶级 Tab 与「足迹」地图页统一传入 `RunNotePrimaryFabState.RecordingInProgress`。

| 状态 / 屏幕宽度 | Compact（`< 600dp`） | Medium / Expanded（`≥ 600dp`） |
| --- | --- | --- |
| **未在录制（`StartRun`，仅「今天」）** | **取消底部悬浮 `ExtendedFloatingActionButton`**，释放右下角内容视野！`RunNoteScaffold` 自动将 `StartRun` 渲染到 **`RunNoteTopAppBar` 右侧尾部**，呈现精致的动态 `primary` 实心 **`▶ 开跑`** 胶囊按钮（`testTag("nav_record")`，触控高 `≥ 48dp`、视觉高 `36dp`；`fontScale ≥ 1.5` 或超窄屏自动收折为带 `contentDescription = "开跑"` 的紧凑图标胶囊防溢出）。此时 `LocalRunNoteCompactFabVisible = false`，滚动页底部不再需要 `88dp` 空余清场。 | `RunNoteScaffold` 仅在 `NavigationRail` 顶部渲染 `RailPrimaryAction`（`testTag("nav_record")`，紧凑圆角 `12dp` 动态 `primary` 按钮），**顶栏绝不重复渲染**。 |
| **正在录制 / 已暂停（`RecordingInProgress`，全顶级页 + 足迹）** | **保留悬浮固定高对比黄色安全胶囊**（`recording_return_strip`，`#F5C519` 底 + `#1E2C22` 墨字，`"● 记录中 · X.XX km · 返回"`），此时 `LocalRunNoteCompactFabVisible = true`，各滚动页自动留出底部清场边距，避免遮挡末行。 | 仅在 `NavigationRail` 顶部渲染固定黄色安全块（`recording_return_strip`）。 |

### 4.3 顶栏规范（`RunNoteTopAppBar`）

- 静止底色与页面暖纸底 `surface` 融合（0 阴影），滚动后底部浮现一条克制的 `1dp` `outlineVariant` 细线（不再整块变灰）。
- 标题采用加粗清晰字阶（`titleLarge` / `SemiBold`），「今天」保留日期副标题（如 `12月13日 周日`）。
- 支持轻量自定义右侧操作位（如「今天」的 `▶ 开跑` 胶囊、「记录」的文字边框按钮 `足迹` / `筛选`），同步/离线状态优先于普通刷新图标显示。

---

## 5. 四大核心界面蓝图

### 5.1 「今天」页（`DashboardScreen.kt`）—— 1 秒速览仪表盘

保持 `OwnerHealthBoundaryTest` 零触碰（不加载、不展示私人身心评分），将现有零散卡片整合成 3–4 块清晰 Bento：

1. **顶栏**：左侧 `"今天"` + `"12月13日 周日"`；右侧 `[同步/刷新图标]` + 动态强调色 **`▶ 开跑`** 胶囊（`nav_record`）。
2. **Hero Bento 卡 — 本周跑步 + 最近 7 天**（单一纯白/深暖炭细边框卡片，内部以一条 `1dp` 细线分隔上下两区，保留 `today_week_card` 与 `today_7day_card` 语义与测试标签）：
   - **上半区（本周汇总）**：左 `"本周"` 强调小标，右 `"连续 X 周"` 紧凑标签；大号 `metricHero`（`tnum`）距离 + `onSurfaceVariant` `km` 单位；三列紧凑指标（`次数` · `总用时` · `平均配速`）；下方紧跟 `6dp` 纤细周目标进度条（固定 `dataPrimary` 绿）与剩余公里数。本周 0 次时给出简洁空态与 `"开跑"` 轻量引导。
   - **下半区（最近 7 天柱图）**：紧凑标题 `"最近 7 天"` + 固定黄色 `"今天"` 图例 + 选中日期实时读数行 + 7 根直角微圆角柱（固定 `chartSeries` 绿，今日用固定 `dataHighlight` 黄配浅色 `1dp` 描边，点击切换选中日）。
3. **2 列健康速览 Bento 卡（`TodayHealthSection`，仅 Health Connect 授权就绪时）**：
   - 两个等宽并排的细边框 Bento 小卡（`fontScale ≥ 1.5` 自动降为单列），点击任意一卡直接跳转「健康」Tab（外层保留 `dashboard_open_health` 与 `today_health_metrics`）：
     - **左卡 · 昨夜睡眠**：固定 `wellbeingSleep` 色点 + `"睡眠"` 标签 + 大号 `tnum` 时长（如 `7 小时 24 分`）+ 副信息（如入睡–醒来时间或夜醒次数，无则静默省略）。
     - **右卡 · 恢复与活动**：`"恢复与步数"` 标签 + 紧凑三行/双值等宽读数：`静息心率`（bpm）、`HRV`（ms）、`步数`（步）。
   - 下方一行极简隐私注脚 `"Health Connect 只读 · 仅本机"`（`today_health_privacy`）。
   - `NeedsConnect` 状态保持单行细边框轻入口卡；`Hidden` 时完全隐藏。
4. **最近跑步卡（`RecentRunsSection`）**：
   - 分区标题 `"最近跑步"` + 右侧 `"全部记录 →"`；纯白/深暖炭细边框卡片内列最近 3 次跑步，行内采用轻量日期副标 + 标题 + 分类/配速 + 右侧 `metricSmall` 公里数，行间用 `1dp` `outlineVariant` 细线分隔。
5. **足迹摘要与年度一行**：有足迹数据时保留单行细边框足迹入口卡（`today_footprint_card`）；页尾一行静默 `tnum` 年度累计（`2026 · 842.5 km · 108 次`）。
6. **Expanded（`≥ 840dp`）双列布局**：左列放 Hero 跑步卡 + 年度一行，右列放 2 列健康 Bento + 最近跑步 + 足迹，比例均衡。

### 5.2 「记录」页（`ActivitiesScreen.kt` & `CompanionComponents.kt`）—— 澄净账簿列表

1. **顶栏直白操作**：左侧 `"记录"`；右侧紧凑边框/轻量标签按钮 **`足迹`**（`records_footprints_action`）与 **`筛选`**（`records_filter_action`，有激活筛选时切为动态 `primaryContainer` 底 + 徽标圆点），加刷新/离线状态图标。`fontScale ≥ 1.5` 或宽度不足时自动降级为带完整无障碍描述的图标按钮，杜绝挤压换行。
2. **激活筛选条**：仅在已选分类/月份时出现，简洁列出当前筛选芯片 + 匹配条数 + `"清除"`。
3. **按月分组细边框卡片**：
   - 吸顶月标题（暖纸 `surface` 底，左侧 `2026 年 12 月` 动态强调 `titleSmall`，右侧 `34.2 km · 4 次` `tnum` 汇总）。
   - 当月记录包进纯白/深暖炭 `12dp` 圆角卡片，并沿卡片外缘绘制连续 **`1dp` `outlineVariant` 细边框**（在 `LazyColumn` 逐行渲染中通过 `Modifier.drawBehind` 绘制左/右及首行顶、末行底圆角描边 + `.background(cardBg, rowShape)`，**不使用非对称 `.clip()`**，确保 Robolectric 与真机触控命中 100% 稳定）。
   - **单行结构**：左侧 `48×48dp` 凹槽日期块（`07` / `周一`，`8dp` 圆角）；中栏标题 + 分类小胶囊 + 用时 · 配速；右侧大号 `metricMedium` 距离 + 淡色 `km`。行间使用从文本起点缩进的 `1dp` 细线。

### 5.3 「健康」页（`DailyHealthScreen.kt`、`HealthSections.kt`、`WellbeingCard.kt`、`CloudHealthCard.kt`）—— 速览优先，编辑收进 Sheet

彻底告别「打开健康页先面对 8 条滑块」的负担，整页按 4 个清晰模块自上而下排布，一屏即可速览全貌：

1. **日期切换条（`HealthDateBar`）**：简洁单行 `<` `12月13日 周日 · 今天` `>`，非今日时在右侧或下方显露轻巧 `"回到今天"` 按钮。
2. **顶部 3 格快捷 Bento 条（`JournalQuickStrip`）**：三个等宽纯白/深暖炭细边框小卡（`用药 · X 条`、`趋势 · 7/14/30天`、`总结 · 报告/CSV`），`fontScale ≥ 1.5` 时自动单列铺开。
3. **卡片一 · 睡眠与恢复（`DailyHealthSummaryCard`）**：
   - 顶行 `"睡眠与恢复"` + 右侧 `"全部 12 项 ›"`（`daily_hc_show_all`，打开 `AllHealthMetricsSheet`）。
   - 睡眠主区：大号 `metricMedium` 睡眠时长 + 单行元信息（入睡–醒来 · 在床 · 夜醒 X 次）+ `8dp` 分期条（深睡/浅睡/REM/清醒固定色 + 图例）。
   - `1dp` 细线分隔。
   - 底部 3 列指标：`静息心率`、`HRV`、`步数`（等宽 `metricSmall`）。
   - 未授权 / 读取中 / 失败 / 不支持状态保持清晰单卡兜底（设备不支持时退居身心卡下方，不喧宾夺主）。
4. **卡片二 · 今日身心摘要卡（`WellbeingSection` — 速览优先！）**：
   - **不再直接展开表单！** 主页只呈现清晰的状态摘要：
     - 标题 `"今日身心"`（历史日 `"这一天的身心"`）+ 右侧简洁状态标签（`已保存` / `未记录` / `有草稿` / `离线草稿` / `冲突待处理`）。
     - 若存在离线、恢复草稿、同步错误或云端冲突，卡片内紧接标题展示对应 `RunNoteInlineBanner`，确保异常状态绝不被隐藏。
     - **已有记录或草稿时**：以紧凑 2 列/芯片矩阵展示已填项目（如睡眠时长/质量/夜醒、开心/焦虑/精力/专注/功能分值，每项配固定 `wellbeing*` 语义小色点，未填项静默省略不刷屏）+ 最多 2 行截断的当日备注预览。
     - **尚未记录时**：简短一句 `"今天还没有记录状态"`；若当天已有 Health Connect 睡眠数据，卡片内展示轻量提示条（`"已读取 Health Connect 睡眠：7 小时 24 分 · 夜醒 1 次 · 参考质量 9/10"`），底部提供一键操作。
     - **底部主按钮**：未记录时为 `"记录今日身心"`（有 Health Connect 睡眠时旁边/内联支持打开 Sheet 直接一键填入）；已有记录/草稿/冲突时为 `"编辑今日身心"` / `"继续编辑草稿"` / `"处理冲突"`（`testTag("wellbeing_open_editor")`）。点击弹出 **「今日身心」快速打卡 Sheet**。
5. **卡片三 · 底部单行数据与隐私入口（`CloudHealthSection`）**：
   - 纯白/深暖炭细边框单行列表卡（`云端副本 · 未开启 / 已开启 · X 天` + 隐私副标题 + 右箭头），点击打开现有 `cloud_sheet` 底部表单。

### 5.4 「今日身心」快速打卡 Sheet（`WellbeingEditorSheet`）—— 0–10 网格点选 + 滚轮睡眠选择

点击「健康」页「今日身心」摘要卡的记录/编辑按钮后弹出全高度 `ModalBottomSheet`（`skipPartiallyExpanded = true`，支持 `imePadding()`，`testTag("wellbeing_editor_sheet")`）：

1. **Sheet 顶栏**：左 `"今日身心"` + 日期副标（如 `12月13日 周日`），右同步状态文字 + 关闭按钮（`✕`，`48dp` 触控区）。
2. **Health Connect 一键睡眠填入条（`HealthSleepFillStrip`）**：
   - 当天有睡眠读数且与表单未完全一致时显示：`7 小时 24 分 · 参考质量 9/10 · 夜醒 1 次` + 单个 `"一键填入"` 按钮（`wellbeing_sleep_apply`），点击原子填入时长、夜醒次数与参考质量（绝不自动保存，用户可继续微调）。已一致时静默显示 `"已按 Health Connect 填入"`。
3. **分组一 · 睡眠**：
   - **睡眠时长行（`wellbeing_sleep_hours`）**：采用**单层 Sheet 内页步骤切换（`WellbeingSheetStep.FORM ↔ SLEEP_DURATION`）**，**绝不叠弹双层 `ModalBottomSheet`**（避免双层暗幕、双拖拽条与下滑手势/预测性返回冲突）。点击睡眠时长行后，`WellbeingEditorSheet` 原地切换为睡眠时长选择子视图（顶栏 `← 返回` + `"选择睡眠时长"`、大字 `7 小时 30 分` 读数、1-tap `5h`–`10h` 快捷档位、双滚轮 `rememberSnapFlingBehavior`、对称 `±5 分` 微调与 `"确定"` / `"取消"`），并通过 `BackHandler` 让系统返回键平滑退回表单页而不误关整个编辑 Sheet；表单行已填时右侧提供 `"清除"`。
   - **夜间醒来行（`wellbeing_sleep_wakeups`）**：紧凑单胶囊 `−` `1 次` `+` 步进器 + 已填时 `"清除"`。
   - **睡眠质量（`0–10` 网格点选）**：彻底移除 M3 `Slider`！
4. **分组二 · 身心状态（`开心程度` / `焦虑程度` / `精力状态` / `专注度` / `日常功能`）**：
   - **全部采用 `0–10` 网格点选器（`RatingTapGrid`）**：
     - 标题行：左侧固定 `wellbeing*` 语义圆点 + 维度名称 + 轻巧两端锚点提示（如 `很差 – 很好` / `无 – 很强`）；右侧当前分数胶囊（如 `8 / 10` 或淡色 `未填写`）。
     - **网格布局与触控保障**：
       - 常规手机宽（`≥ 340dp` 且 `fontScale < 1.5`）：采用 **2 行均布网格（第 1 行 `0..5` 共 6 格，第 2 行 `6..10` 共 5 格 + 末位占位保持同宽对齐）**；在 `390dp` 屏宽下每格宽约 `52dp` × 高 `48dp`，**天然满足 `≥ 48×48dp` 触控热区且绝不拥挤**。
       - 超窄屏或 `fontScale ≥ 1.5`：自动回退 `FlowRow` 换行布局，每格锁定 `defaultMinSize(minWidth = 48dp, minHeight = 48dp)`。
     - **点选交互**：单击数字立刻选中（动态 `primary` 实心底 + `onPrimary` 加粗 `tnum` 数字）；**再次点按当前已选数字即取消选中回退为 `未填写`**，省去每行多余的「清除」按钮。未选格采用纯白/深暖炭底 + `1dp` `outlineVariant` 细边框 + `8dp` 圆角。
     - **无障碍**：每格标记 `Role.RadioButton`、`selected` 状态与完整 `contentDescription`（如 `"开心程度 8 分，已选中，再次点按清除"`）；容器保留 `wellbeing_rating_<key>` 与子项 `wellbeing_rating_<key>_<n>` 测试标签。
5. **分组三 · 当日备注**：沿用 `RunNoteTextField`（`wellbeing_note`，多行输入 + 字符计数）。
6. **操作区与草稿/冲突闭环**：
   - 冲突态展示 `载入云端版本` / `用我的版本覆盖`。
   - 常态展示全宽主按钮 `"保存今日状态"` / `"保存这一天"`（`wellbeing_save`）及次操作 `"放弃修改"` / `"删除这一天"`（`wellbeing_discard` / `wellbeing_delete`）。
   - **保存成功自动收起**：点击保存后若成功进入 `WellbeingStatus.Synced`，自动关闭编辑 Sheet 回到「健康」摘要卡并即时展示已保存数据；若保存失败、冲突或离线入队，保持 Sheet 打开并展示对应横幅。
   - **下拉/点 `✕` 关闭不丢数据**：编辑过程沿用 `DailyHealthViewModel` 本地草稿持久化，中途关闭 Sheet 后摘要卡立即显示 `"有草稿"` 及最新已选分值，随时点回继续保存。

### 5.5 「我的」页与全部次级页面统一迁移

`AccountScreen`、`AppearanceScreen`、`ProfileScreen`、`GoalsScreen`、`ShoesScreen`、`ShoeDetailScreen`、`ShoeEditSheet`、`ActivityDetailScreen`、`FootprintsSheet`、`LoginScreen`、`ServerSettingsScreen`、`MedicationsScreen`、`MedicationEditors`、`WellbeingTrendsScreen`、`WellbeingTrendChartCard`、`WellbeingSideEffectsCard`、`WellbeingReportScreen`、`WellbeingReportSections` 均同步将显式 `RunNoteCard(level = RunNoteSurfaceLevel.Low)` 清理为默认 `RunNoteCard(...)`，并将既有 `ModalBottomSheet` 统一接入 `RunNoteSheetDefaults`（浅 `#FFFFFF` / 深 `#292725` + `16dp` 顶部圆角），确保全 App 零底色割裂。其中 `AppearanceScreen` 额外更新系统取色文案与 5 色预览块。

---

## 6. 技术约束、设计决策记录与验证门槛

### 6.1 本次设计中已确定的关键细节（供核对）

1. **「今天」页不展示私人身心评分**：严格遵守 `OwnerHealthBoundaryTest` 的隐私隔离架构，「今天」页 2 列健康 Bento 展示 Health Connect 睡眠 + 恢复/步数，点击直达「健康」页。
2. **「开跑」统一仅在「今天」页展示（未录制态）**：`RunNoteScaffold` 按屏幕宽度互斥渲染 `StartRun`（Compact 放「今天」顶栏右侧 `▶ 开跑` 胶囊、Medium/Expanded 放 Rail 顶部），彻底消除悬浮 FAB 遮挡列表，且「记录」顶栏专留 `足迹` / `筛选` / 刷新；活跃录制中则全顶级页 + 足迹页继续保留固定黄色 `recording_return_strip` 安全胶囊。
3. **睡眠时长选择采用单层 Sheet 内页切换**：`WellbeingEditorSheet` 内部管理 `FORM ↔ SLEEP_DURATION` 步骤与 `BackHandler`，彻底避免 M3 双层嵌套 `ModalBottomSheet` 的暗幕叠加与手势冲突。
4. **「今日身心」0–10 点选网格采用 6+5 两行排布**：确保常规手机下每个数字键均 ≥ `48×48dp`，避免单行 11 格造成 `31dp` 误触与无障碍违规。
5. **全量次级页面与 9 个弹层一并迁移至 Editorial Bento 净面**：清理全部 49 处业务侧显式 `RunNoteSurfaceLevel.Low` 与 9 处 `surfaceContainerLow` 弹层硬编码，使深/浅色模式下整套 App 视觉完全一致。
6. **「记录」页月度分组卡片外框**：使用 `Modifier.drawBehind` + `.background(cardBg, rowShape)` 绘制连续 `1dp` 细边框，不使用非对称 `.clip()`，避免 Robolectric `ShadowPath` 命中失效。

### 6.2 影响面与测试/基线更新清单

| 领域 | 变更文件与守护 |
| --- | --- |
| Token & 规范 | `design/tokens/android/android.tokens.json`、`build_android_tokens.py` 重新生成 `ui/theme/generated/*`、`design/specs/android/material-you.md`、`design/specs/android/design-system.md` |
| 主题与混合取色 | `RunNoteTheme.kt`、`DynamicColorValidator.kt`、`AppearanceScreen.kt`、`RunNoteThemeTest.kt` |
| 壳层与基础组件 | `RunNoteSurfaces.kt`（含 `RunNoteSheetDefaults`）、`RunNoteButtons.kt`、`RunNoteFilters.kt`、`RunNoteScaffold.kt`、`CompanionShell.kt`、`RunNoteBaseComponentsTest.kt`、`RunNoteScaffoldNavigationTest.kt`、`CompanionTabHealthTest.kt` |
| 四大核心页面 | `DashboardScreen.kt`、`ActivitiesScreen.kt`、`CompanionComponents.kt`、`DailyHealthScreen.kt`、`HealthSections.kt`、`WellbeingCard.kt`、`CloudHealthCard.kt` + 对应 UI/Layout/Screenshot 测试（`Slice2/3/5`、`DailyHealthLayoutTest`、`DailyHealthScreenUiTest`、`CompanionScreensUiTest`） |
| 次级页面与弹层统一 | `AccountScreen.kt`、`ProfileScreen.kt`、`GoalsScreen.kt`、`ShoesScreen.kt`、`ShoeDetailScreen.kt`、`ShoeEditSheet.kt`、`ActivityDetailScreen.kt`、`FootprintsSheet.kt`、`LoginScreen.kt`、`ServerSettingsScreen.kt`、`MedicationsScreen.kt`、`MedicationEditors.kt`、`WellbeingTrendsScreen.kt`、`WellbeingTrendChartCard.kt`、`WellbeingSideEffectsCard.kt`、`WellbeingReportScreen.kt`、`WellbeingReportSections.kt`（含图表 `haloColor`）+ 对应 `Slice1/4/6/7` 与布局测试 |
| 黄金截图基线 | 在审阅所有渲染 PNG（浅/深 × 品牌/蓝/紫/橙/单色/回退 × 320dp 200% 字体）后，使用 `-Prunnote.updateScreenshots=true` 有意更新 83 张 `shell/` + `components/` 基线并去掉参数复跑全量通过 |

### 6.3 验收标准

1. **规范与单测全绿**：`./gradlew verifyDesignTokens testDebugUnitTest assembleDebug` 100% 通过（含 `UiTokenPolicyTest`、`OwnerHealthBoundaryTest`、`RunNoteThemeTest`、`B3ShellBaselineTest`、`B4ComponentsBaselineTest`、`DailyHealthLayoutTest`、`DailyHealthScreenUiTest`、`RunNoteScaffoldNavigationTest`）。
2. **全仓验证通过**：`python3 scripts/verify.py` 全部 PASS（零跨端回归）。
3. **视觉实查**：逐张检查关键场景渲染 PNG（浅色/深色、开启/关闭 Material You 动态取色、`320dp @ 200%` 字体缩放）并在 Android 模拟器（`runnote_api36`）实机演示交互。
