# RunNote Android 液态玻璃（Liquid Glass）视觉与交互设计方案

- **日期**：2026-12-14
- **范围**：`android-native/`（Kotlin + Jetpack Compose + Material 3）、`design/tokens/android/`、`design/specs/android/`
- **前置基线**：Editorial Bento + 混合 Material You（`docs/superpowers/specs/2026-12-13-android-editorial-bento-redesign.md`）、`RunNoteMapViews.kt` `TextureView` 地图渲染、跨端双层原则（`docs/design-system/brand.md §8.1`）
- **状态**：已在 App 2.8.3 实施；2026-12-14 真机（API 36 模拟器）复核后调整：足迹底栏与下拉菜单保持实底、滑块不显示悬浮读数气泡、Lens 不投阴影（见 §10）

---

## 1. 设计目标与品牌同源原则

### 1.1 一句话原则

**内容层是暖纸澄净 Editorial Bento，交互浮层是通透克制的 Liquid Glass——两层各司其职，互不越界。**

RunNote Web 端已经在 `docs/design-system/brand.md §8.1` 确立了双层设计体系（内容区实底印刷感 × 壳层/浮层液态玻璃）。本方案将同一视觉家族原生引入 Android（`minSdk 29` / `compileSdk 36`），避免廉价的「整页全糊毛玻璃」，而是让玻璃只出现在**真正悬浮于页面或地图之上、或发生即时触控形变的少数关键触点**。

此外，`RunNoteMapViews.kt` 已切换至 `TextureView` 渲染，使 MapLibre 地图进入 Compose 正常绘制树——Android 端现在可以**真实采样并折射实时地图瓦片与滚动卡片**，不再受限于 `SurfaceView` 的黑洞打孔问题。

### 1.2 玻璃边界（硬性规则）

| 区域 | 材质策略 | 原因 |
| --- | --- | --- |
| **Compact 悬浮底栏（Floating Glass Dock）+ 滑动透镜指示器** | **Liquid Glass（导航配方）** | 悬浮于滚动内容之上，切换 Tab 时形成标志性的物理玻璃透镜滑移 |
| **滚动态顶栏（`RunNoteTopAppBar`）与顶栏轻操作胶囊** | **Liquid Glass（轻磨砂配方）** | 顶部静止完全融于暖纸，滚动后柔和过渡，消除文字在顶栏边缘硬截断 |
| **足迹页地图浮层控件**（返回、标题、底图、模式/年份分段、步进、缩放） | **Liquid Glass（地图光学配方）** | 悬浮于实时 `TextureView` 地图之上，最能体现真实光学折射与空间层级 |
| **全屏路线图浮层 + 详情页静态地图右上「全屏」胶囊** | **Liquid Glass（地图光学配方）** | 浮于路线与底图上方，轻盈不遮挡地图视野 |
| **身心打卡滑块（`WellbeingSlider`）拖动透镜旋钮 + 悬浮读数胶囊** | **Liquid Glass（内容透镜配方）** | 延续 Web 端 `liquid-glass-slider.ts` 的水滴透镜手感；拖动时手指不再遮挡当前分值 |
| **下拉菜单（`DropdownMenu`）与轻量浮层 `Snackbar`** | **Liquid Glass（轻磨砂高不透明配方）** | 对应 Web `.rn-glass-menu`，清晰区隔浮层菜单与下方卡片 |
| **全部 Editorial Bento 数据卡片（`RunNoteCard`）** | **禁止玻璃（100% 实底）** | 统计数字、列表、7 日概况与图表必须保持纯白 `#FFFFFF` / 深暖炭 `#292725` 最高可读性 |
| **编辑类 `ModalBottomSheet` 正文区**（打卡表单、筛选、用药、云端） | **保持实底净面（100% 实底）** | 密集表单、彩色指标点与滑块需要纯净中性基底，避免下方内容串色干扰判断 |
| **户外跑步记录页（`RecordScreen`）与固定黄色「记录中」胶囊** | **绝对禁止玻璃（安全红线）** | 户外强光必须维持 `≥ 15:1` 实底对比度与固定黄 `#F5C519` + `#1E2C22` 识别度 |
| **图表序列、地图轨迹/热力、隐私边界** | **不变** | 固定 `RunNoteTheme.fixed` 语义色；零触碰 `OwnerHealthBoundaryTest` 与 Health Connect 边界 |

---

## 2. 光学配方：五层 Liquid Glass 材质模型

区别于普通半透明模糊，RunNote Android Liquid Glass 由**五层结构**构成，参数与 Web 端 `DEFAULT_GLASS_SETTINGS`（`lightAngle = -120°`、`ior ≈ 1.48`、按场景区分导航/浮层/透镜配方）保持一致：

```text
┌──────────────────────────────────────────────────────────┐
│ Layer 5 · 触控弹性与高光扫光（Spring Press & Velocity Stretch）│  ← 交互控件专属
│ Layer 4 · 方向性镜面高光边（-120° Fresnel Rim + 1dp 内描边）  │  ← 全 API 29–36 可见
│ Layer 3 · 暖纸中性半透底幕（Brand Neutral Tint，杜绝壁纸染灰）  │  ← 保障 WCAG ≥ 4.5:1
│ Layer 2 · AGSL 边缘透镜折射（API 33+ RuntimeShader SDF 折射） │  ← 中心零畸变，仅边缘弯折
│ Layer 1 · 实时背景采景 + 高斯模糊 + 轻提饱和（API 31+ RenderEffect）│ ← 采样滚动内容 / TextureView 地图
└──────────────────────────────────────────────────────────┘
```

### 2.1 四套场景配方（按背景复杂度与文本密度微调）

所有数值均纳入 `design/tokens/android/android.tokens.json`（生成 `RunNoteGlassTokens.kt`），**UI 源码零硬编码 `.dp` / `Color(0x...)`**：

| 配方代号 | 适用组件 | 模糊半径 | 边缘折射 (`refraction`) | 边缘带 (`bezel`) | 色散 (`chroma`) | 浅色底幕 (`#FFFFFF`) | 深色底幕 (`#292725`) | 饱和提升 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| **`Dock`**（导航底栏） | Compact 悬浮底栏 | `16dp` | `6dp`（克制，不扭曲文字） | `10dp` | `0` | `74%` | `72%` | `1.18×` |
| **`Chrome`**（顶栏 / 菜单） | 滚动态顶栏、下拉菜单、Snackbar、足迹 Sheet 顶缘 | `14dp` | `0dp`（纯平磨砂，极致可读） | `0dp` | `0` | `82%`（顶栏用暖纸 `#F6F7F4`） | `80%`（顶栏用 `#1C1B19`） | `1.12×` |
| **`MapOverlay`**（地图浮层） | 足迹地图控件、全屏路线图胶囊、静态地图「全屏」键 | `14dp` | `10dp`（明显玻璃水感） | `12dp` | `0.06` | `70%` | `66%` | `1.25×` |
| **`Lens`**（微透镜） | 底栏选中态滑块透镜、`WellbeingSlider` 拖动水滴旋钮 | `0dp`（内容透镜不糊自身，同 Web `contentOptics`） | `12dp` | `10dp` | `0.10` | 亮面折射 + `14%` 强调/指标染色 | 亮面折射 + `18%` 强调/指标染色 | `1.20×` |

> **关键设计决定（与 Web `contentOptics` 一致）**：
> - **`Dock` 与 `Chrome` 色散为 `0`**：列表与文字在其下方高频滚动，零色散 + 较高底幕不透明度（`72%–82%`）保证无论滚过白底、绿柱还是亮黄「今天」标记，导航图标和文字始终清晰不发花。
> - **`Lens` 模糊为 `0dp`**：滑块透镜与底栏激活透镜直接透视其下方的轨道/图标，只做边缘弧面折射与镜面高光，避免把轨道和数字糊掉。
> - **暖纸锁定（兼容混合 Material You）**：玻璃底幕永远锚定品牌中性色（浅白 `#FFFFFF` / 暖纸 `#F6F7F4`，深暖炭 `#292725` / `#1C1B19`），**不取壁纸的灰紫 `surfaceContainer`**；仅选中态透镜的微弱染色与图标文字跟随混合 Material You `primary`。

---

## 3. 核心界面与组件蓝图

### 3.1 Compact 悬浮液态玻璃底栏（`RunNoteBottomNavigationBar`）

- **形态**：由全宽贴边实底条升级为**悬浮圆角胶囊 Dock**：
  - 高度 `62dp`（令牌 `glassDockHeight`），形状 `full`（全胶囊），左右外边距 `16dp`（`space4`），底部悬浮于 `safeDrawing.bottom + 8dp`（`space2`）。
  - 页面内容（`Scaffold` 内容区）延伸至 Dock 后方，保留并微调 `runNoteScrollBottomPadding()`（增加 `space2` 悬浮余量），确保页面末尾卡片与按钮依然能完全滚出 Dock 上方。
  - **视觉层级**：`Dock` 配方实时模糊下方滚过的周柱图、睡眠分期条和列表；顶部边缘呈现 `-120°` 亮白镜面高光，底部配柔和环境阴影（`elevation = level2`）使 Dock 轻浮于纸面之上。
- **选中态：滑动液态玻璃透镜（`GlassNavLens`）**：
  - 切换 Tab 时，一颗内嵌 `50dp` 高、水平充满当前槽位（内缩 `6dp`）的胶囊玻璃透镜以弹簧物理（`dampingRatio = 0.80, stiffness = 420`）水平滑向目标 Tab，运动中产生轻微速度拉伸（上限 `+6dp`）。
  - **单色壁纸 / 高对比双通道保障**：透镜内同时保留 `primary` 着色图标、`FontWeight.SemiBold` 加粗标签以及胶囊顶部克制的 `20×2dp` `primary` 细光条，确保在单色/低彩度壁纸或关闭玻璃时依然一眼辨认当前页。
- **响应式与极端视口退化**：
  - **`320dp` 或 `fontScale ≥ 1.5`**：外边距收紧至 `space2`（`8dp`），透镜内缩减为 `space1`（`4dp`），保证 4 个 Tab 均满足 `≥ 48dp` 触控热区且标签零截断。
  - **Medium / Expanded（`≥ 600dp` 侧栏 `RunNoteNavigationRail`）**：侧栏底板保持克制实底（避免侧栏长期贴边占用 GPU 采景），仅**选中项指示底**改为柔和圆角玻璃片 + 左侧 `3×24dp` `primary` 竖条。
  - **录制中安全共存**：当 `recording_return_strip`（固定实底黄色安全胶囊）出现时，依然悬浮在 Dock 上方 `12dp` 处，保持 100% 实底高对比，绝不半透明。

### 3.2 滚动态磨砂顶栏（`RunNoteTopAppBar`）与顶栏轻胶囊

- **静止态（`overlappedFraction <= 0.01f`）**：100% 融于暖纸底 `surface`，零边框、零模糊，保持首屏绝对干净。
- **滚动态（`overlappedFraction > 0.01f`）**：按 `overlappedFraction` 平滑过渡为 `Chrome` 配方磨砂顶栏（`blur = 14dp`，暖纸 `82%` / 深暖炭 `80%`），底部浮现 `1dp` 柔和镜面/细线分隔。
- **顶栏操作按钮**：
  - 「记录」页顶栏的 `足迹`、`筛选` 按钮改为轻圆角玻璃胶囊（常态透明细边，激活筛选时采用 `primaryContainer` 轻透底 + 镜面边 + 徽标点）。
  - 「今天」页顶栏的 **`▶ 开跑`** 主按钮维持**高对比实心 `primary` 胶囊**，仅在顶部内缘叠加一道极克制的 `1dp` 镜面高光弧（不降低任何文字对比度）。

### 3.3 实时地图液态玻璃浮层（足迹页 + 全屏路线图 + 详情 Hero）

受益于 `RunNoteMapViews.kt` 的 `TextureView` 渲染，所有地图浮层统一切换为共享组件 `RunNoteGlassSurface(recipe = GlassRecipe.MapOverlay)`：

1. **足迹页（`FootprintsMapOverlay.kt`）**：
   - `MapFloatingSurface`（返回、`"足迹"` 标题胶囊、刷新/离线按钮、底图切换、年份步进、右侧缩放 `+ / − / 居中` 胶囊组、加载进度胶囊）全部呈现真实折射地图纹理的液态玻璃质感。
   - `MapSegments`（`轨迹 | 热力`、`全部 | 按年`）升级为**玻璃分段胶囊**：外框为 `MapOverlay` 玻璃槽，选中项为内嵌滑动 `Lens` 玻璃片 + `primary` 勾选图标与加粗字。
   - 底部非模态 `BottomSheetScaffold` 改为高不透明磨砂顶缘（`88%` 浅 / `86%` 深 + `14dp` 模糊 + 顶部 `1dp` 镜面高光弧），让地图色彩在把手区域透出微光，同时列表与省份数据依然锐利。
2. **全屏路线图（`ActivityDetailOverlays.kt`）与静态路线 Hero（`RunNoteMapViews.kt`）**：
   - 顶部返回圆键、活动名称长胶囊、左下角 `起点 / 终点` 图例胶囊、底图失败提示条、以及详情页静态路线图右上角「全屏」胶囊全部统一接入 `MapOverlay` 玻璃胶囊。

### 3.4 身心打卡滑块液态玻璃透镜（`WellbeingSlider.kt`）

直接致敬 RunNote Web 端 `liquid-glass-slider.ts`，兼顾静止克制与拖动惊喜：

- **未填写（`value == null`）**：保持现有空轨道 + `0 / 0.5 / 1` 微锚点，无旋钮，干净直观。
- **已填静止态（`value != null && !dragging`）**：保持现有 `16dp` 简洁空心圆环（白/炭底 + `2dp` 指标色描边），整张表单 7 条滑块一眼扫清、不显花哨。
- **按住/拖动激活态（`dragging == true`）**：
  - 旋钮通过弹性动画（`stiffness = 600, dampingRatio = 0.72`）平滑变形为 **`32×22dp` 透明液态玻璃胶囊透镜**（随拖动速度沿水平方向微拉伸最多 `+6dp`）：
    - 透镜内部清晰透出并微幅折射穿过它的彩色进度轨道（零模糊，同 Web `contentOptics`）；
    - 外缘绘制 `-120°` 镜面高光弧 + 指标色微弱菲涅尔色边 + 轻柔投影。
  - 透镜正上方 `8dp` 处浮现一颗紧凑**微型液态玻璃读数气泡**（如 `7/10` 或 `2 次`，`tnum` 等宽数字），随手指实时平移并在边缘自动夹紧不超出表单宽度——**彻底解决手指盖住旋钮、眼睛必须来回抬头看右上角数字的痛点**。
  - 离手后，透镜回弹收缩为简洁圆环，悬浮气泡平滑淡出（`reduceMotion` 或关闭液态玻璃时直接跳过形变与拉伸，保留轻量按压晕环与清晰读数）。

### 3.5 下拉菜单与浮层提示（`DropdownMenu` & `Snackbar`）

- 底图选择菜单、药物卡片更多操作菜单、个人页菜单、以及底部 `Snackbar` 统一提供 `Chrome` 配方半透磨砂容器（`84%` 不透明 + 镜面细边），在浮出卡片上方时建立自然的空间深度。

---

## 4. Android 原生技术架构与三档硬件降级

### 4.1 零重型第三方依赖：内建 `ui/glass/` 轻量引擎

项目 `gradle/libs.versions.toml` 一贯极度精简，且需要 100% 兼容 Robolectric 4.14.1 软件渲染与 83+ 张黄金截图基线。因此不引入外部重型玻璃库，而是基于 Compose BOM `2025.05.01`（Compose UI 1.8）原生能力自建轻量 `com.tingchieh.runnote.ui.glass` 模块（约 300–400 行 Kotlin + ~60 行 AGSL）：

```text
android-native/app/src/main/java/com/tingchieh/runnote/ui/glass/
  GlassTier.kt            # 运行时档位判定（SDK、省电、系统减弱动效/透明度、用户偏好、Robolectric 检测）
  GlassRecipe.kt          # Dock / Chrome / MapOverlay / Lens 四套配方定义（读取生成令牌）
  GlassBackdropHost.kt    # 基于 rememberGraphicsLayer() 的背景捕获宿主 + LocalGlassBackdropState
  GlassRuntimeShader.kt   # API 33+ AGSL RuntimeShader（SDF 胶囊边缘折射 + 可选色散 + 镜面高光）
  RunNoteGlassSurface.kt  # 统一玻璃容器 Composable（自动路由 Tier A / B / C / Solid）
```

### 4.2 背景采景机制（避免嵌套性能陷阱）

1. 仅在真正承载浮层的 **4 个顶层容器**外包一层 `RunNoteGlassBackdropHost`：
   - `RunNoteScaffold` 的主内容区（供悬浮底栏与滚动顶栏采样）
   - `FootprintsScreen` 的地图层（供足迹浮层控件与 Sheet 顶缘采样）
   - `ActivityFullscreenMap` 的地图层（供全屏路线浮层采样）
   - `RunNoteRouteMap` 非全屏静态 Hero 地图层（供右上角「全屏」胶囊采样）
2. 宿主用 `rememberGraphicsLayer()` 在单次绘制中将底层内容录制到 GPU 纹理，同时正常绘制到屏幕；前景的 `RunNoteGlassSurface` 通过 `onGloballyPositioned` 获取自身相对宿主的窗口坐标矩形，绘制时平移裁剪该矩形并挂上 `RenderEffect`——**每帧仅 1 次底层录制，不重绘子组件树，不产生循环依赖**。
3. 当 `GlassTier` 处于 Tier C 或 Solid 时，**直接跳过 `GraphicsLayer` 录制**，零额外显存与 GPU 消耗。

### 4.3 三档硬件 + 无障碍优雅降级

| 运行环境 / 条件 | 生效档位 | 渲染路径 | 性能与观感 |
| --- | --- | --- | --- |
| **Android 13+（API 33–36）** + 硬件加速 + 开关开启 | **Tier A · 完整液态玻璃** | `GraphicsLayer` 采景 + `RenderEffect.createChainEffect(AGSL 折射 Shader, BlurEffect)` + 暖纸底幕 + `-120°` 镜面高光 | 完整折射、模糊、边缘光泽，与 Web 同源 |
| **Android 12（API 31–32）** + 硬件加速 + 开关开启 | **Tier B · 实时磨砂玻璃** | `GraphicsLayer` 采景 + `RenderEffect.createBlurEffect` + 暖纸底幕 + Compose 镜面高光边 | 真实实时背景模糊 + 清晰液态玻璃光泽边缘 |
| **Android 10–11（API 29–30）** 或 **Robolectric 渲染** + 开关开启 | **Tier C · 镜面半透降级** | 零离屏采景；高不透明暖纸底（`90–92%`）+ 顶部 `-120°` 镜面高光边 + 轻投影 | 零额外 GPU 开销，视觉克制通透，Robolectric 100% 确定性 |
| **用户关闭「液态玻璃」开关** / **系统省电模式** / **高对比度文字模式** | **Solid · 纯净实底回退** | 100% 实底 `RunNoteCardDefaults.containerColor()` + `1dp` `outlineVariant` 边框，无形变拉伸 | 与现有 Editorial Bento 完全一致，最高续航与可读性 |

> **系统无障碍与省电联动**：
> - `PowerManager.isPowerSaveMode` 为 `true` 时自动降至 `Solid`（通过 `ACTION_POWER_SAVE_MODE_CHANGED` 实时响应，不重启 App）。
> - `LocalReduceMotion == true` 时保留静态玻璃材质，但**关闭全部弹簧拉伸、透镜飞行动画与高光扫光**，直达终态。
> - `UiTokenPolicyTest` 保持 100% 绿灯：AGSL shader 与玻璃尺寸/透明度全部来自 `design/tokens/android/android.tokens.json` 生成的 `RunNoteGlassTokens`。

---

## 5. 用户偏好设置（「我的 › 外观」）

沿用设备级 `SharedPreferences`（`runnote_device_appearance`，永不同步服务端、退出登录不清除），在 `AppearancePreference` 新增：

```kotlin
data class AppearancePreference(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val useSystemColor: Boolean = true,
    val useLiquidGlass: Boolean = true,
)
```

在 [AppearanceScreen.kt](file:///Users/tingchieh/cs-learning/run_note/android-native/app/src/main/java/com/tingchieh/runnote/ui/appearance/AppearanceScreen.kt) 落地：
1. 在「配色」分区下新增**「材质」**（或并入「外观材质」行）开关：`液态玻璃浮层`（默认开）。
   - API 31+ 副标题：`为底部导航栏、地图浮层与滑块启用半透折射效果；内容卡片与记录安全页始终保持实底清晰`
   - API 29–30 副标题：`为底部导航栏与地图浮层启用高光半透效果；实时背景模糊需要 Android 12 及以上版本`
2. 在「当前效果预览」卡片底部增加一条迷你实景预览：一条横跨品牌绿与数据黄的柔和色带上方悬浮一颗 `Liquid Glass` 示例小胶囊，切换开关时**即时可见实底 ↔ 液态玻璃变化**。

---

## 6. 对比度、单色壁纸与无障碍红线

1. **最坏背景对比度校验**：
   - 在浅色最坏背板（纯黑 `#202D23` 滚动到白玻璃下）与深色最坏背板（纯白 `#F2F0EE` / 亮黄 `#F5C519` 滚动到深炭玻璃下）下，通过调整 `Dock`（`74%/72%`）与 `Chrome`（`82%/80%`）的最小底幕不透明度，确保 `onSurface` 与 `primary` 文字对比度始终 `≥ 4.5:1`，图标 `≥ 3.0:1`。
   - 新增单元测试 `GlassContrastTest`，对所有玻璃配方在浅/深主题 × 品牌/动态蓝/紫/橙/单色夹具 × 最坏背板色做程序化 WCAG 2.x 复合色对比度断言。
2. **单色 / 低彩度壁纸**：
   - 悬浮底栏激活态叠加三重非色相通道：玻璃透镜胶囊边框 + 顶部 `20×2dp` `primary` 光条 + `SemiBold` 字重。
   - 地图玻璃分段按钮保留勾选图标（`ic_rn_check`）+ 加粗字重。
3. **触控热区与防误触**：
   - 悬浮底栏每个 Tab 仍满足 `≥ 48×62dp`；地图圆钮 `≥ 48×48dp` 且间距 `≥ 8dp`；滑块悬浮读数气泡设为不可拦截触控且 `hideFromAccessibility()`（TalkBack 仍直接读取滑块自身语义）。

---

## 7. 设计令牌增量（单一事实源）

在 `design/tokens/android/android.tokens.json`（及 `android.schema.json`、`build_android_tokens.py`）新增：

- **`size` 新增**：
  - `glassDockHeight`: `62dp`
  - `glassDockHorizontalInset`: `16dp`
  - `glassDockBottomOffset`: `8dp`
  - `glassLensHeight`: `50dp`
  - `glassSliderLensWidth`: `32dp`
  - `glassSliderLensHeight`: `22dp`
  - `glassSliderMaxStretch`: `6dp`
  - `glassBlurDock`: `16dp`、`glassBlurChrome`: `14dp`、`glassBlurMap`: `14dp`
  - `glassBezelDock`: `10dp`、`glassBezelMap`: `12dp`、`glassBezelLens`: `10dp`
  - `glassRefractionDock`: `6dp`、`glassRefractionMap`: `10dp`、`glassRefractionLens`: `12dp`
- **`motion` 新增**：
  - `glassLensSpringStiffness`: `420`、`glassLensSpringDamping`: `0.80`
  - `glassKnobSpringStiffness`: `600`、`glassKnobSpringDamping`: `0.72`
- **`glass` 透明度/色散常量**（生成 `RunNoteGlassTokens.kt`）：浅/深四套配方底幕 alpha、高光边 alpha、色散与饱和度系数，全部可验证且无裸字面量。

---

## 8. 分阶段落地路线与验收标准

建议拆分为 **4 个独立可验收增量**，每步独立过全量单测与真机/模拟器目检：

| 阶段 | 内容 | 核心验证 |
| --- | --- | --- |
| **Phase 1 · 令牌与玻璃引擎** | `android.tokens.json` 生成 `RunNoteGlassTokens`、`ui/glass/` 引擎（Tier A/B/C/Solid）、`AppearancePreference.useLiquidGlass` 与外观页开关/预览 | `verifyDesignTokens`、`UiTokenPolicyTest`、`GlassContrastTest`、`AppearanceScreen` 开关与省电降级单测 |
| **Phase 2 · 悬浮底栏与磨砂顶栏** | `RunNoteScaffold` 接入 `RunNoteGlassBackdropHost`、Compact 悬浮液态玻璃底栏 + 滑动透镜、滚动态磨砂顶栏、顶栏轻胶囊 | `RunNoteScaffoldNavigationTest`、320dp @ 200% 防截断测试、审阅并更新 `shell/` 黄金截图基线 |
| **Phase 3 · 地图液态玻璃浮层** | `FootprintsScreen` / `FootprintsMapOverlay`、`ActivityDetailOverlays` 全屏路线图、`RunNoteRouteMap`「全屏」胶囊接入 `MapOverlay` 玻璃与 `BackdropHost` | `Slice4` / `Slice6` 截图、API 36 模拟器实测真地图折射与缩放流畅度 |
| **Phase 4 · 打卡滑块玻璃透镜与菜单** | `WellbeingSlider` 拖动水滴透镜形变 + 悬浮读数气泡、`DropdownMenu` / `Snackbar` 磨砂容器、`design-system.md` / `material-you.md` 同步 | `DailyHealthScreenUiTest`、`DailyHealthLayoutTest`、`Slice5` 截图、真机/模拟器手势与 TalkBack 实测 |

---

## 9. 关键取舍备忘（待审阅确认）

以下默认判断在设计中已暂定，如你希望调整，请在审阅设计稿时直接指出：

1. **底栏改悬浮胶囊（Floating Dock）还是保留贴边全宽？** 本稿采用 **悬浮胶囊 Dock**（与 Web 手机端 `MobileTabBar` 呼应，玻璃存在感最强），320dp/200% 大字号时收紧外边距防裁切。如偏好更保守的贴边全宽玻璃栏，可一键切换。
2. **编辑 Sheet 正文保持实底，不做整张半透**：避免打卡 7 色滑块被背后卡片串色，只给地图的非模态 `FootprintsSheet` 顶缘做轻微磨砂。
3. **默认开启 `useLiquidGlass = true`**：与 `useSystemColor = true` 一致，开箱即呈现完整质感，同时在「我的 › 外观」提供随时一键关闭的开关，且省电模式自动回退实底。
4. **原生自研轻量引擎而非第三方库**：保证零外部依赖、API 29–36 全版本稳定、Robolectric 截图零崩溃。

---

## 10. 实施后复核调整（2026-12-14）

在 API 36 模拟器上实测 `FullOptical` 档后，以下三处与 §1–§3 的设想不同，按实际效果调整：

1. **足迹非模态底栏与底图下拉菜单保持实底**：二者不经过 `RunNoteGlassBackdropHost` 采景，只能做「半透明无模糊」，地图注记（如国名、海名）会透到统计数字和菜单项后面。恢复为 `RunNoteSheetDefaults.containerColor()` 与 `surfaceContainerHigh`，并删除 `GlassRecipe.Sheet` 及其令牌。
2. **滑块不显示悬浮读数气泡**：气泡位于滑块上方一行，拖到两端时正好压住行标题的数值和 × 清除键，且半透明叠字；行标题本身已实时显示数值，气泡属于重复信息。保留拖动时的玻璃透镜变形，删除气泡与 `glassSliderBubbleHeight`。
3. **`Lens` 不投阴影**：透镜大半透明，阴影会从自身透出，选中态呈灰色脏块（底栏与地图分段尤为明显）。`RunNoteGlassSurface` 对 `Lens` 一律不画阴影。

