# RunNote Android 设计系统规范

适用于 `android-native/`（Kotlin + Jetpack Compose + Material 3）。所有数值以 [`design/tokens/android/android.tokens.json`](../../tokens/android/android.tokens.json) 与生成物为唯一事实源。

## 1. 颜色体系

颜色拆分为两套独立生成对象：

1. **`RunNoteBrandScheme`**（M3 `ColorScheme`）：完整界面色方案。中性骨架（底色、卡片、文字、细线）始终取自本方案；开启“使用系统取色”且通过校验时，仅 13 个强调色角色替换为系统壁纸取色（见 [`material-you.md`](material-you.md)）。
2. **`RunNoteFixedColors`**（通过 `RunNoteTheme.fixed` 提供）：跨方案不变的固定扩展角色，包含品牌识别、图表数据、记录安全画面、“记录中”胶囊、语义状态、地图/足迹/热力与健康指标色。全部引用 `design/tokens/themes/{light,dark}.json` 中的共享语义色，不新增脱离共享色板的原始色值。

### 1.1 品牌 M3 角色（`RunNoteBrandScheme`）

| M3 角色 | 浅色 | 深色 | 说明 |
| --- | --- | --- | --- |
| `primary` / `onPrimary` | `#17745c` / `#ffffff` | `#77d4ac` / `#10251b` | 主操作、FAB、选中开关、分组标题；单屏面积目标 ≤ 10% |
| `primaryContainer` / `onPrimaryContainer` | `#cfeacd` / `#14532d` | `#2c3a32` / `#9ce4c3` | 头像、列表前导图标容器 |
| `secondary` / `onSecondary` | `#17745c` / `#ffffff` | `#77d4ac` / `#10251b` | 次级强调 |
| `secondaryContainer` / `onSecondaryContainer` | `#e3f3d9` / `#14532d` | `#2c3a32` / `#c7edb5` | 导航指示器、选中筛选 Chip / 分段按钮 |
| `tertiary` / `onTertiary` | `#e0ab00`（`graphicOnly`） / `#1e2c22` | `#f5c519` / `#1c1b19` | 非数据点缀；不承担峰值/今天/记录中高亮 |
| `tertiaryContainer` / `onTertiaryContainer` | `#f5c519` / `#1e2c22` | `#3a3020` / `#f5d391` | 非数据点缀容器 |
| `background` / `surface` | `#f6f7f4` | `#1c1b19` | 深色采用 OLED 更深基底 |
| `surfaceContainerLowest` | `#ffffff` | `#161514` | 浅色明度最高（浅色卡片净面），深色明度最低 |
| `surfaceContainerLow` | `#fcfcf7` | `#201e1c` | — |
| `surfaceContainer` | `#f2f4ec` | `#292725` | 浅色内嵌凹槽/日期块；深色卡片净面、底栏与弹层 |
| `surfaceContainerHigh` | `#eff2e9` | `#312f2c` | 骨架块；深色内嵌凹槽/日期块 |
| `surfaceContainerHighest` | `#eaece4` | `#3a3735` | 浅色明度最低，深色明度最高 |
| `onSurface` / `onSurfaceVariant` | `#202d23` / `#5c695e` | `#f2f0ee` / `#b1aca6` | 正文与辅助信息 |
| `outline` / `outlineVariant` | `#7c8e82` / `#e0e6da` | `#827d77` / `#46433f` | 控件边框（≥ 3:1）与 1dp 分隔线 |
| `error` / `onError` / `errorContainer` / `onErrorContainer` | `#a52b32` / `#ffffff` / `#fff1f1` / `#a52b32` | `#ffadb1` / `#10251b` / `#40252a` / `#ffadb1` | 错误角色 |
| `inverseSurface` / `inverseOnSurface` / `inversePrimary` | `#202d23` / `#f6f7f4` / `#77d4ac` | `#f2f0ee` / `#1c1b19` / `#17745c` | Snackbar |
| `scrim` | `#00000080` | `#00000080` | 模态遮罩 |

强制不变量：
- `surfaceTint` 固定为 `Color.Transparent`，层级完全由 `surfaceContainer*` 表达。
- `surfaceContainer*` 明度严格单调：浅色 `Lowest > Low > Container > High > Highest`，深色 `Lowest < Low < Container < High < Highest`。

### 1.2 固定扩展角色（`RunNoteFixedColors`）

| 角色组 | 浅色 | 深色 | 用途 |
| --- | --- | --- | --- |
| `brand` / `onBrand` | `#17745c` / `#ffffff` | `#77d4ac` / `#10251b` | Logo 方块与品牌标识 |
| `dataPrimary` / `dataPrimarySoft` | `#17745c` / `#cfeacd` | `#77d4ac` / `#2c3a32` | 图表主序列、趋势柱、7 日条 |
| `dataHighlight` | `#e0ab00`（`graphicOnly`） | `#f5c519` | 峰值柱（浅色必须配文字标签与 1dp `onSurface` 描边） |
| `dataHighlightContainer` / `onDataHighlightContainer` | `#f5c519` / `#1e2c22` | `#3a3020` / `#f5d391` | “今天”标记 |
| `recordingSurface` / `onRecording` | `#fcfcf7` / `#10251b` | `#161514` / `#f6f4f1` | 记录中、暂停、进程恢复户外高对比画面（对比度 ≥ 15:1） |
| `recordingPill` / `onRecordingPill` / `recordingLive` | `#f5c519` / `#1e2c22` / `#f5c519` | `#f5c519` / `#1e2c22` / `#f5c519` | “记录中”状态胶囊、Rail 记录入口与状态点（双主题固定黄底深墨字） |
| `error*` / `warning*` / `success*` | 共享 `status.*` | 共享 `status.*` | 状态指示（图标 + 文字 + 容器，不再使用 3dp 左边线状态条） |
| `map*` / `chart*` / `wellbeing*` / `sleep*` | 共享语义色 | 共享语义色 | 地图底色/路线/起终点/足迹 6 色/热力 5 档、图表日历色阶、健康与睡眠分期 |

## 2. 字体与字阶

使用系统无衬线字体（Roboto / Noto Sans CJK SC），不打包自定义字体；所有数字角色启用 `fontFeatureSettings = "tnum"`，不再用等宽字体承载普通数字与元信息（等宽仅用于诊断信息）。最小字号 `12sp`。

| 角色 | 字号 / 行高 (sp) | 字重 | 说明 |
| --- | --- | --- | --- |
| `displaySmall` | 36 / 44 | 400 | 保留，少用 |
| `headlineLarge` | 32 / 40 | 600 | Large TopAppBar 展开标题 |
| `headlineSmall` | 24 / 32 | 600 | 空态/权限页标题 |
| `titleLarge` | 22 / 28 | 500 | Small TopAppBar 标题、活动详情名 |
| `titleMedium` | 16 / 24 | 600 | 分区标题、列表主文字、卡片标题 |
| `titleSmall` | 14 / 20 | 600 | 设置分组标题、吸顶月份标题 |
| `bodyLarge` / `bodyMedium` / `bodySmall` | 16/24 · 14/20 · 12/16 | 400 | 正文、副文字、坐标轴/时间戳 |
| `labelLarge` / `labelMedium` / `labelSmall` | 14/20 · 12/16 · 12/16 | 500 | 按钮、分段、筛选、导航与指标标签 |
| `metricHero` / `metricHeroExpanded` | 56/60 · 64/68 | 700 (`-0.02em`, `tnum`) | 首页与详情主距离 |
| `metricLarge` / `metricMedium` / `metricSmall` | 32/36 · 22/28 · 17/22 | 600 (`tnum`) | 关键指标、指标网格、列表尾部距离 |
| `recordHeroMax` / `recordSecondaryMax` | 上限 120 · 上限 52 | 700 (`tnum`) | 记录中按宽适配的大数字 |
| `unitHero` / `unit` | 20/24 · 14/18 | 500 | 单位使用 `onSurfaceVariant`，不用主色 |

字体缩放：正文与标签不设上限；`metric*` 与 `record*` 允许 `maxFontScale = 1.5`，200% 字体缩放下正文不截断、指标网格允许降列或换行。

## 3. 间距、尺寸、形状与高度

- **间距**：4dp 网格（`space1=4dp` 至 `space12=48dp`）；页面水平边距 Compact `16dp`、Medium/Expanded `24dp`；分区间距 Compact `24dp`、Expanded `32dp`。
- **Android 布局与组件尺寸**：`contentMaxWidthSingle = 640dp`、`paneListWidth = 360dp`、`listItemHeight1/2/3 = 56/72/88dp`、`activityRowLeading = 48dp`、`chartHeightCompact = 160dp`、`mapHeroHeight = 240–420dp`（约 40% 屏高）、`topAppBarSmallHeight = 64dp`、`navigationBarHeight = 60dp`、`glassDockHeight = 62dp`、`glassDockHorizontalInset = 16dp`（窄屏/高字号 `8dp`）、`glassDockBottomOffset = 8dp`、`glassLensHeight = 50dp`、`glassLensIndicatorWidth = 20dp`、`glassSliderLensWidth = 32dp`、`glassSliderLensHeight = 22dp`、`glassSliderMaxStretch = 6dp`、`navIndicatorLength = 24dp`、`railIndicatorWidth = 3dp`、`topBarPillHeight = 36dp`、`fabSize / fabExtendedHeight = 56dp`、`smallFabSize = 40dp`、`recordPrimaryPrepare = 96dp`、`recordPrimaryLive = 80dp`、`bottomSheetPeekHeight = 112dp`、`touchMin = 48dp`、`touchGapMin = 8dp`。
- **形状（三层统一 Liquid Bento 体系）**：`extraSmall = 4dp`、`small = 8dp`、`medium = 12dp`、`large = 16dp`、`extraLarge = 28dp`、`full = 50%`；`bottomSheetTop` 为 `large` 顶部两角（`16dp`）。
  - **交互胶囊与状态标签（`full`）**：全部按钮（`RunNoteButton` 全 4 级、顶栏操作胶囊、记录/跑步机操作胶囊）、筛选与预设 Chip（`RunNoteFilterChip`）、单行分段器（`RunNoteGlassSegmentBar` / `RunNoteSegmentedSelector`）、状态徽章（`RunNoteTintedStatusPill`、`今天`、`未记录`、`常亮`）、液态进度条（`RunNoteLiquidProgressBar`）、圆形图标底托、单行悬浮玻璃底栏与读数胶囊均统一为 `full`。
  - **内容卡片与大面板（`large` = `16dp`）**：全部顶层内容卡片（`RunNoteCardDefaults.shape`、月分组活动卡片、地图框、底部 Sheet 顶角与 Snackbar）统一 `16dp`。
  - **卡片内嵌子块与输入框（`medium` = `12dp`）**：内嵌凹槽（`WeekMetricColumn`、`BentoMetricWell`、`DetailMetricCell`、身心摘要块）、`RunNoteTextField`、内联提示横幅（`RunNoteInlineBanner`）、刻度尺与 `40dp` 液态滑块轨道统一 `12dp`，与外层 `16dp` 卡片构成自然同心层级；模态弹窗与双行悬浮玻璃底座使用 `extraLarge`（`28dp`），内嵌 `full` 胶囊按钮配 `8dp` 内边距保持视觉同心。
- **Editorial Bento 卡片**：`RunNoteCard` 默认净面（`RunNoteCardDefaults.containerColor()`：浅 `surfaceContainerLowest` `#ffffff` / 深 `surfaceContainer` `#292725`）+ 1dp `outlineVariant` 细边框 + `large`（`16dp`）圆角 + 0 阴影；内嵌凹槽/日期块用 `RunNoteCardDefaults.wellColor()`（浅 `surfaceContainer` / 深 `surfaceContainerHigh`）+ `medium`（`12dp`）。所有编辑型 `ModalBottomSheet` 使用 `RunNoteSheetDefaults`（实色卡片净面 + `bottomSheetTop`）。仅需展示 5 级色阶时才显式传 `level`。
- **Liquid Glass 悬浮材质（`ui/glass/`）**：严格限定在浮于内容或地图之上的导航与控制层（Compact 悬浮玻璃底栏与按住/滑动跟随的浮起式光学放大 `Loupe` 水滴、滚动顶栏底边微高光与磨砂 Snackbar、足迹/详情实时 `TextureView` 地图悬浮控件及可滑动分段器、外观页可拖动折射预览、身心评分滑块与力量训练主观强度滑块（共用 `RunNoteLiquidSlider`）拖动时的液态水滴放大镜、力量训练数值格按住拖动时浮起的相邻数值 `Loupe`，以及跑步机准备/校准页的圆形玻璃返回钮、模式与坡度分段器、悬浮玻璃操作底栏、精密距离刻度尺与详情里程标尺按住时浮起的 `Loupe` 放大镜）；**所有数据卡片、编辑弹窗/Sheet、足迹非模态底栏、下拉菜单、`RecordScreen` 户外与室内实时计时安全画面（≥ 15:1）与固定黄底记录中胶囊严禁玻璃化**。通过 `RunNoteGlassBackdropHost`（`rememberGraphicsLayer()` 单次录屏 + 滚动失效信号实时重绘，按住跟随时按需启用嵌套录屏驱动浮起 `Loupe`）+ `RunNoteGlassSurface` 实现，按设备能力自动四级降级：API 33+ `FullOptical`（轻度光学 `RenderEffect` 模糊 + 与 Web 同源的 AGSL 斯涅耳定律圆角边缘折射、RGB 色散、中心光学放大与 `-120°` 双边缘镜面高光）、API 31–32 `BlurOnly`（原生 `RenderEffect` 模糊 + 菲涅尔高光边）、API 29–30 / Robolectric `SpecularFallback`（无离屏捕捉、高不透明高光玻璃）、以及用户关闭开关或系统省电模式下的 `Solid` 实色回退。
- **高度与分隔**：内容区 `level0 = 0dp`；仅悬浮玻璃底栏与记录中悬浮胶囊（`level3 = 6dp`）、地图浮动玻璃控件与菜单（`level2 = 3dp`）、模态 Sheet（`level1 = 1dp`）使用阴影；`Lens` 嵌在另一层玻璃里且大半透明，不投阴影。分隔使用 1dp `outlineVariant`（列表从文字起点缩进）；禁止卡片套卡片、禁止 2dp 墨色节线与打孔虚线。

## 4. 导航、组件与状态模式

- **导航**：顶栏与页面暖纸底融合，滚动后底部浮现微高光与 1dp `outlineVariant` 细线；Compact 为悬浮 `62dp` Liquid Glass 胶囊底栏（离底 `8dp` + 系统导航栏安全区，水平缩进 `16dp`、窄屏/高字号缩进 `8dp`；内容可延伸至底栏后方触发实时模糊与折射，选中态为弹簧滑动 `Lens` 胶囊 + 顶部 `20×2dp` `primary` 短线 + `primary` 图标与加粗标签，确保单色壁纸同样清晰）；Medium/Expanded 为净面侧栏（右侧 1dp 细线，选中态左侧 `3×24dp` `primary` 竖条 + 柔光 `Lens` 衬底）。「开跑」未录制时仅在「今天」出现：Compact 渲染在顶栏右侧 `▶ 开跑` 胶囊（高字号/窄屏收折为图标胶囊），Medium/Expanded 仅渲染在侧栏顶部，两处互斥。录制中全部顶级页与足迹显示固定黄色 `recording_return_strip`（Compact 悬浮于玻璃底栏上方 `8dp`，侧栏布局置于侧栏顶部）。系统返回/预测性返回保持不变。
- **核心组件**：优先复用 M3 `ListItem`、`FilterChip`、`SegmentedButton`、`BottomSheet`、`Snackbar`、`AlertDialog`。自定义数据可视化（`TrendChart`、`MapHero`）保持直角柱/无网格线、静态地图进入全屏交互以避免滚动陷阱、拖动读数 + 数据表兜底。
- **状态**：加载用静态 `surfaceContainerHigh` 骨架（无 shimmer，> 300ms 显示）；空态与整页错误用图标 + 标题 + 一句说明 + 单一操作；错误 `liveRegion = Assertive`，警告/离线 `Polite`；有已有数据时刷新失败改用带“重试”的 Snackbar。

## 5. 动效、系统栏、自适应与无障碍

- **动效**：统一通过 `RunNoteMotionSpecs` 与 `RunNoteTheme.motion` 驱动：顶级页按 Tab 顺序做微水平位移动态淡入（`200ms`）、子页推入/返回为 M3 共享 X 轴 + 背景微视差（`300ms`，Emphasized Decelerate/Accelerate 曲线）、足迹/记录与活动详情全屏地图为容器变换缩放淡入（`400ms`）、图表选中与读数切换 `150ms`、悬浮底栏与顶栏「开跑」胶囊出入带轻量弹簧（`dampingRatio = 0.8, stiffness = 380`）、悬浮底栏 Lens 滑动弹簧 `dampingRatio = 0.8, stiffness = 420`、按住/滑动放大镜 `Loupe` 具备惯性跟随与体积守恒果冻拉伸、滑块液态水滴变形弹簧 `dampingRatio = 0.72, stiffness = 600`；可点击卡片/按钮/Chip/快捷入口采用克制的按压缩放（`0.96–0.985`，静止严格 `1.0`）；日期/年份步进器、周目标/7日柱/趋势折线入场与垂直游标、签到弹窗双步骤、筛选条与提示横幅均提供对应方向性或平滑折叠动效。骨架屏严禁 shimmer。
- **减少动态效果**：`LocalReduceMotion` 读取 `Settings.Global.ANIMATOR_DURATION_SCALE == 0f`，开启时所有过渡直达终态；**长按结束计时必须以真实时间戳判定，独立于动画缩放**。
- **Edge-to-Edge 与系统栏**：全页 edge-to-edge；状态栏与导航栏图标深浅跟随 App 解析后的实际明暗主题（而非仅系统暗色模式）；表单页 `imePadding()` 且 IME 可见时隐藏底部导航。
- **自适应布局**：基于 `WindowSizeClass` 分为 Compact（`< 600dp`）、Medium（`600–839dp`）、Expanded（`≥ 840dp`），折叠屏状态切换保持列表滚动、选中项与地图视口。
- **无障碍与触控**：全部可交互元素 `≥ 48×48dp` 且间距 `≥ 8dp`；颜色不是唯一信息（峰值带文字标签与描边、选中有勾选图标、状态带图标与文字）；顶部栏标题为页面首个 heading；记录页主按钮 `≥ 80dp`，结束需暂停后长按或确认对话框（TalkBack 提供自定义结束动作）。
