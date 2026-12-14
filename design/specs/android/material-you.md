# RunNote Android Material You 系统取色规范

本文件规范 `android-native/` 的系统动态取色行为，替代 `design/specs/cross-platform.md` §2 与 `design/tokens/README.md` 中“禁用动态取色”的旧规则。

一句话原则：**暖纸中性骨架保持澄净克制，强调色跟随系统壁纸，数据与安全保持固定。**（2026-12-13 Editorial Bento 混合取色，见 `docs/superpowers/specs/2026-12-13-android-editorial-bento-redesign.md`）

## 1. 启用条件与默认值

| 条件 | 生效方案 |
| --- | --- |
| API ≥ 31（Android 12+）且“使用系统取色”= 开（**默认**） | 混合方案：以 `RunNoteBrandScheme` 为基底，仅替换 §3.1 的 13 个强调色角色；系统方案与混合方案均通过 §4 双关校验后生效 |
| API ≥ 31 且“使用系统取色”= 关 | `RunNoteBrandScheme`（品牌色方案） |
| API ≤ 30（Android 11 及以下） | `RunNoteBrandScheme`（忽略已存开关值；外观页不显示开关，仅显示版本说明） |
| 系统方案或混合方案未通过 §4 运行时校验 | 整套回退到 `RunNoteBrandScheme`（不会只保留部分强调色） |

所有方案均强制 `surfaceTint = Color.Transparent`。

## 2. 外观偏好与存储边界

- 偏好结构：`AppearancePreference(themeMode = SYSTEM | LIGHT | DARK, useSystemColor = true, useLiquidGlass = true)`。
- **本机按设备保存**：存储于独立设备偏好（`SharedPreferences` 文件 `runnote_device_appearance`，键 `theme_mode`、`use_system_color`、`use_liquid_glass`），不同步服务端，不按账号分库，退出登录不清除，绝不混入 `AccountCacheStore` 或 `KeystoreTokenStore`。
- 入口：位于“我的 › 外观”，包含主题模式、系统取色（API 31+）与液态玻璃浮层开关及实时预览。
- 切换外观模式、系统取色或液态玻璃开关立即重组生效，不重启 App、不打断后台 GPS 记录；系统栏图标深浅跟随解析后的 `darkTheme`，系统省电模式开启时液态玻璃自动切为实色（`GlassTier.Solid`）。

## 3. 角色边界：跟随系统 vs 固定

### 3.1 跟随系统：仅 13 个强调色角色

`mergeHybridDynamicColorScheme(brand, dynamic)`（`ui/theme/RunNoteTheme.kt`）只从系统方案取以下角色：

- `primary` / `onPrimary` / `primaryContainer` / `onPrimaryContainer`：「开跑」胶囊、Filled 按钮、底栏与侧栏激活短线/图标/标签、开关、设置分组标题。
- `secondary` / `onSecondary` / `secondaryContainer` / `onSecondaryContainer`：选中筛选 Chip、分段按钮选中态、Tonal 按钮。
- `tertiary` / `onTertiary` / `tertiaryContainer` / `onTertiaryContainer`、`inversePrimary`。

### 3.2 锁定品牌中性骨架（不跟随系统）

`background`、`surface`、`surfaceVariant`、`surfaceContainerLowest..Highest`、`onSurface`、`onSurfaceVariant`、`outline`、`outlineVariant`、`inverseSurface`、`inverseOnSurface`、`error*`、`scrim` 始终取 `RunNoteBrandScheme`，杜绝壁纸把页面与卡片染成灰紫雾面。卡片净面为浅色 `surfaceContainerLowest`（`#FFFFFF`）/ 深色 `surfaceContainer`（`#292725`），由 `RunNoteCardDefaults.containerColor()` 统一提供。

### 3.3 必须固定（`RunNoteTheme.fixed` / 共享语义色）

| 固定层 | 原因 |
| --- | --- |
| Logo 方块（`brand` / `onBrand`） | 保持 RunNote 品牌识别 |
| 图表主序列（`dataPrimary` / `dataPrimarySoft` / `chartSeries`）与峰值黄（`dataHighlight` / `dataHighlightContainer`） | 数据语义跨端、跨配色一致，避免橙/黄壁纸与峰值撞色 |
| 地图底色、路线、起终点、足迹 6 色、热力 5 档、日历色阶、健康与睡眠指标色 | 同一路线和指标在两端颜色含义不变 |
| 状态色（`error*` / `warning*` / `success*`） | 状态一眼可辨且与 Web 一致 |
| 记录安全画面（`recordingSurface` / `onRecording`）与“记录中”胶囊（`recordingPill` / `onRecordingPill` = 固定黄底深墨字） | 户外高对比安全画面；即使在单色壁纸下，“记录中”胶囊也能与普通开跑 FAB 明显区分 |

## 4. 运行时对比度校验

每次解析时执行两关 WCAG 2.x 校验（`DynamicColorValidator.isValid`）：先校验系统原始方案本身，再校验合并后的混合方案（此时背景为品牌暖纸与卡片净面）。任一关任一项不通过则整套回退 `RunNoteBrandScheme`：

| 前景 / 背景 | 最低比值 |
| --- | --- |
| `onPrimary` / `primary` | ≥ 4.5 |
| `onPrimaryContainer` / `primaryContainer` | ≥ 4.5 |
| `onSecondary` / `secondary` | ≥ 4.5 |
| `onSecondaryContainer` / `secondaryContainer` | ≥ 4.5 |
| `onTertiary` / `tertiary` | ≥ 4.5 |
| `onTertiaryContainer` / `tertiaryContainer` | ≥ 4.5 |
| `onSurface` / `surface` | ≥ 4.5 |
| `onSurfaceVariant` / `surface` | ≥ 4.5 |
| `onSurfaceVariant` / `surfaceContainerHighest` | ≥ 4.5 |
| `primary` / `surface` | ≥ 4.5 |
| `primary` / 卡片净面（浅 `surfaceContainerLowest`、深 `surfaceContainer`；深浅由 `darkTheme` 或 `surface` 明度判定） | ≥ 4.5 |
| `inverseOnSurface` / `inverseSurface` | ≥ 4.5 |
| `outline` / `surface` | ≥ 3.0 |

退化配色要求：
- **单色/低彩度壁纸**：选中态必须叠加非色相通道（底栏顶部短线 + 加粗标签、勾选图标、滑块旋钮位置与行标题数值或字重变化）；“记录中”胶囊因固定黄色与黑/白「开跑」胶囊明确区分。
- **绿/橙/黄壁纸**：峰值柱与“今天”必须配有文字标签（且浅色峰值带 1dp `onSurface` 描边），不单靠色相区分。
- **系统高对比度（Android 14+）**：直接使用系统生成的对比度方案；品牌回退高对比版本列为后续项。

## 5. 代码守护与测试夹具

- `dynamicLightColorScheme` / `dynamicDarkColorScheme` 只允许出现在 `ui/theme/RunNoteTheme.kt`（由 `UiTokenPolicyTest` 强制）。
- 地图、图表与记录安全绘制代码不得依赖动态 `MaterialTheme.colorScheme` 承载数据或安全色，必须读取 `RunNoteTheme.fixed`（`map/` 中调用 `RunNoteGlassSurface` 必须显式传入固定暖纸/墨色参数）。
- 液态玻璃浮层在全 4 种配方（`Dock` / `Chrome` / `MapOverlay` / `Lens`，其中对比度测试覆盖前三种承载文字的配方）× 全 4 档降级 × 品牌及 4 套动态夹具下均通过最坏背板 WCAG AA 对比度测试（`GlassEngineTest`）。
- 确定性测试夹具位于 [`design/tokens/android/dynamic-fixtures.json`](../../tokens/android/dynamic-fixtures.json)（覆盖蓝/紫/橙 `SchemeTonalSpot`、灰 `SchemeMonochrome` 浅/深以及故意不合格的回退用例），不为此引入生产依赖。
