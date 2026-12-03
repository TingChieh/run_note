# RunNote Android Material You 系统取色规范

本文件规范 `android-native/` 的系统动态取色行为，替代 `design/specs/cross-platform.md` §2 与 `design/tokens/README.md` 中“禁用动态取色”的旧规则。

一句话原则：**界面骨架跟随系统，数据与安全保持固定。**

## 1. 启用条件与默认值

| 条件 | 生效方案 |
| --- | --- |
| API ≥ 31（Android 12+）且“使用系统取色”= 开（**默认**） | `dynamicLightColorScheme` / `dynamicDarkColorScheme`，经运行时对比度校验通过后生效 |
| API ≥ 31 且“使用系统取色”= 关 | `RunNoteBrandScheme`（品牌色方案） |
| API ≤ 30（Android 11 及以下） | `RunNoteBrandScheme`（忽略已存开关值；外观页不显示开关，仅显示版本说明） |
| 动态方案未通过 §3 运行时校验 | 整套回退到 `RunNoteBrandScheme`（绝不逐角色混用） |

所有方案均强制 `surfaceTint = Color.Transparent`。

## 2. 外观偏好与存储边界

- 偏好结构：`AppearancePreference(themeMode = SYSTEM | LIGHT | DARK, useSystemColor = true)`。
- **本机按设备保存**：存储于独立设备偏好（`SharedPreferences` 文件 `runnote_device_appearance`），不同步服务端，不按账号分库，退出登录不清除，绝不混入 `AccountCacheStore` 或 `KeystoreTokenStore`。
- 入口：位于“我的 › 外观”（UI 在 Phase C3 落地，存储与主题状态持有者在 Phase B2 落地）。
- 切换外观模式或系统取色开关立即重组生效，不重启 App、不打断后台 GPS 记录；系统栏图标深浅跟随解析后的 `darkTheme`。

## 3. 角色边界：跟随系统 vs 固定

### 3.1 跟随系统（M3 `MaterialTheme.colorScheme`）

- `primary*`：开跑 FAB、Filled 按钮、准备页开始按钮、开关、文字按钮、设置分组标题。
- `primaryContainer*` / `secondaryContainer*`：头像底、列表前导图标底、导航指示器、选中筛选 Chip 与分段按钮、Tonal 按钮。
- `surface`、`surfaceContainerLowest..Highest`、`onSurface`、`onSurfaceVariant`、`outline`、`outlineVariant`、`inverseSurface`、`inverseOnSurface`、`inversePrimary`。

### 3.2 必须固定（`RunNoteTheme.fixed` / 共享语义色）

| 固定层 | 原因 |
| --- | --- |
| Logo 方块（`brand` / `onBrand`） | 保持 RunNote 品牌识别 |
| 图表主序列（`dataPrimary` / `dataPrimarySoft` / `chartSeries`）与峰值黄（`dataHighlight` / `dataHighlightContainer`） | 数据语义跨端、跨配色一致，避免橙/黄壁纸与峰值撞色 |
| 地图底色、路线、起终点、足迹 6 色、热力 5 档、日历色阶、健康与睡眠指标色 | 同一路线和指标在两端颜色含义不变 |
| 状态色（`error*` / `warning*` / `success*`） | 状态一眼可辨且与 Web 一致 |
| 记录安全画面（`recordingSurface` / `onRecording`）与“记录中”胶囊（`recordingPill` / `onRecordingPill` = 固定黄底深墨字） | 户外高对比安全画面；即使在单色壁纸下，“记录中”胶囊也能与普通开跑 FAB 明显区分 |

## 4. 运行时对比度校验

每次解析动态 `ColorScheme` 时必须执行以下 WCAG 2.x 对比度校验，任一项不通过则整套回退 `RunNoteBrandScheme`：

| 前景 / 背景 | 最低比值 |
| --- | --- |
| `onPrimary` / `primary` | ≥ 4.5 |
| `onPrimaryContainer` / `primaryContainer` | ≥ 4.5 |
| `onSecondaryContainer` / `secondaryContainer` | ≥ 4.5 |
| `onSurface` / `surface` | ≥ 4.5 |
| `onSurfaceVariant` / `surface` | ≥ 4.5 |
| `onSurfaceVariant` / `surfaceContainerHighest` | ≥ 4.5 |
| `primary` / `surface` | ≥ 4.5 |
| `inverseOnSurface` / `inverseSurface` | ≥ 4.5 |
| `outline` / `surface` | ≥ 3.0 |

退化配色要求：
- **单色/低彩度壁纸**：选中态必须叠加勾选图标或字重变化；“记录中”胶囊因固定黄色与黑/白 FAB 明确区分。
- **绿/橙/黄壁纸**：峰值柱与“今天”必须配有文字标签（且浅色峰值带 1dp `onSurface` 描边），不单靠色相区分。
- **系统高对比度（Android 14+）**：直接使用系统生成的对比度方案；品牌回退高对比版本列为后续项。

## 5. 代码守护与测试夹具

- `dynamicLightColorScheme` / `dynamicDarkColorScheme` 只允许出现在 `ui/theme/RunNoteTheme.kt`（由 `UiTokenPolicyTest` 强制）。
- 地图、图表与记录安全绘制代码不得依赖动态 `MaterialTheme.colorScheme` 承载数据或安全色，必须读取 `RunNoteTheme.fixed`。
- 确定性测试夹具位于 [`design/tokens/android/dynamic-fixtures.json`](../../tokens/android/dynamic-fixtures.json)（覆盖蓝/紫/橙 `SchemeTonalSpot`、灰 `SchemeMonochrome` 浅/深以及故意不合格的回退用例），不为此引入生产依赖。
