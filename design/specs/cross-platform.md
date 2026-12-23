# Cross-platform：跨平台一致性与 Android 原生重设计

原则：**共享品牌原色、数据语义与资产，不共享网页页面结构或组件实现**。Android 客户端（Kotlin + Jetpack Compose + Material 3）消费共享语义色（[`tokens.json`](../tokens/tokens.json)）与 Android 分层令牌（[`android.tokens.json`](../tokens/android/android.tokens.json)），其页面架构、字阶、间距、形状、组件、系统取色与交互以 [`android/`](android/README.md) 为规范依据；未来 iOS（SwiftUI）按自身平台惯例实现。不把 Web 布局或 Receipt 页面骨架 1:1 搬进 Compose。

## 1. 共享层 vs 平台原生层

### 1.1 必须跨端一致（共享层）

| 项 | 一致到什么程度 | 理由 |
| --- | --- | --- |
| 品牌原色与语义数据/状态色 | 含义与原色值来自同一份 `design/tokens/themes/{light,dark}.json`（墨绿、票据黄、状态色、地图路线/足迹 6 色/热力 5 档、图表与日历色阶、健康指标色） | 用户在 Web 与 App 间切换时品牌记号与数据语义不变；Android 开启系统取色时仅替换 M3 界面角色，不改变数据/状态/记录安全色 |
| 图标风格 | 24 viewBox 线性、圆头、统一描边；唯一实心例外为 `play`（开跑） | 同一套图标资产（`assets/icons`）；Android 可按同风格补充缺失图标 |
| Logo 与地图资产 | 同一套资产（`assets/logo`、`assets/maps` 本地样式）。**Logo 最终方案仍待负责人签收**：签收前两端都以 `assets/logo` 现有矢量为准、不另行改动 | 品牌与地图识别资产 |
| 单位与数字格式 | `km`、`/km`、`h:mm:ss`、配速 `5'13"`、中文日期、缺失值 `—`、数字 tabular（`tnum`）；距离固定 1 位小数（`8.0 km`，记录中实时 2 位），目标值按输入显示 | 两端同一数字写法一致 |
| 数据权威与隐私边界 | 距离/用时/配速以服务端为准（记录中本机预览注明）；健康数据不进入分享/海报/Widget/通知；分享图不含坐标 | `AGENTS.md` §3、§8 |
| 无障碍原则 | WCAG AA 对比度、颜色不是唯一信息、缺失值有朗读说明、图表有结论描述与数据表兜底 | 实现方式各端原生，底线一致 |
| 产品术语与文案语气 | 「Do not narrate the interface」，中文简洁、可操作，同一概念同一叫法 | 同一产品声音 |

> 注：Web 端的 Editorial Receipt 页面骨架（字阶 28/20/18/16/14/12、票头色带、2px 墨色节线、打孔虚线、点线引导）继续由 Web（`docs/design-system/` 与 `foundations.md`）维护，**不再作为 Android 原生页面的跨端强制一致项**；Android 端的颜色角色、字阶、间距、形状、组件与自适应布局见 [`android/design-system.md`](android/design-system.md)。

### 1.2 Android 原生重设计（Android 层）

| 项 | Android 做法 | Web 做法 | 理由 |
| --- | --- | --- | --- |
| 导航与返回 | Navigation Compose；系统返回 + **predictive back**（Android 14+ 返回预览动画） | 浏览器历史 / 返回链接 | 系统手势是 Android 用户的肌肉记忆 |
| 底部导航 | M3 `NavigationBar`（≥48dp 项）；Medium/Expanded 宽度改 `NavigationRail` | 顶部条加菜单 | 平台组件自带无障碍、窗口尺寸适配；玻璃浮动栏在 Android 上性能与可读性差 |
| 「开跑」入口 | 标签栏中间的强调项（或 FAB），点击进入全屏记录 | 中间动作链接 | 保持「拇指区唯一主入口」，形式用原生 |
| 弹窗 / 底部抽屉 | M3 `AlertDialog`（确认）、`ModalBottomSheet`（选项、详情、海报设置）、全屏 Dialog（长流程） | 原生 `<dialog>`、Popover | 手机上底部抽屉更好够到；系统返回关闭 |
| 菜单 | `DropdownMenu` | 玻璃弹出菜单 | 平台一致 |
| 日期/时间选择 | M3 `DatePicker` / `TimePicker`（或 `DateRangePicker`） | 自绘日历与滚轮弹层 | 系统选择器支持读屏、键盘、本地化 |
| 权限（定位、通知、健康数据） | 系统权限对话框前先展示一次说明页；拒绝后给「去设置」 | 浏览器权限提示 | 遵守 Android 权限模型与后台定位政策 |
| 分享 | 系统分享面板 `Intent.ACTION_SEND`（图片 URI，FileProvider） | Web Share API / 下载 PNG | 平台入口 |
| 通知 / Widget | 记录中前台服务通知（必须）；Glance Widget 展示本周里程（可选） | 无 | 后台记录需要前台服务；Widget 是原生独有 |
| 系统栏 / edge-to-edge | `enableEdgeToEdge()`；内容画到状态栏/导航栏下，用 WindowInsets 留白；状态栏图标深浅随主题 | `viewport-fit=cover` + `env(safe-area-*)` | Android 15 强制 edge-to-edge |
| 触控目标 | ≥48dp | 44px | Material 无障碍下限 |
| 键盘 / IME | `imePadding()`，`KeyboardOptions`（数字键盘、下一项/完成）；键盘弹出时底部导航隐藏 | 无底部栏，不需要处理 | 平台 IME 行为 |
| 地图 SDK 控件 | MapLibre Native Android；缩放用手势 + 可选按钮；定位按钮、图层按钮用 M3 `SmallFloatingActionButton` 或 IconButton（实底/半透明，不做 SVG 折射玻璃） | MapLibre GL JS + 玻璃控件 | 原生 SDK 的控件与手势 |
| 图表交互 | 触摸拖动显示读数（`pointerInput`），长按锁定；无悬停态 | 悬停/聚焦读数条 | 触屏没有 hover |
| 滚动 / 列表 | `LazyColumn`（`key` 稳定）、粘性月份头 `stickyHeader`、下拉刷新 `PullToRefreshBox` | 分页按钮 | 原生列表惯例；分页用无限加载 + limit/offset |
| 触觉反馈 | 开始/暂停/结束记录、长按确认时 `HapticFeedbackType.LongPress` / `Confirm` | 无 | 户外操作确认 |
| 玻璃材质 | **不移植 SVG 折射玻璃**。交互层用 M3 表面 + 轻微半透明（`surface.default` 90–95%）与模糊（Android 12+ `RenderEffect`，低端机关闭） | Liquid Glass | 性能与可读性；Web 玻璃本身已在 WebKit 降级为磨砂 |
| 页面切换动效 | M3 共享轴 / 淡入；predictive back 跟手 | ≥800 左右滑 | 平台惯例 |

## 2. Material You 动态取色（Android 独有能力）

**规范（负责人已确认）：Android 12+（API 31+）默认开启系统动态取色，可在「我的 › 外观」中关闭并切回 RunNote 品牌色；Android 11 及以下固定使用品牌色。** 完整规则见 [`android/material-you.md`](android/material-you.md)。

- **作用边界**：系统取色仅驱动 M3 界面角色（主操作、FAB、导航与筛选选中、开关、表面与容器、头像与分隔）。
- **固定层不变**：Logo 方块、图表主序列与峰值黄、地图路线/足迹 6 色/热力 5 档、健康与睡眠指标色、状态色（错误/警告/成功）、记录中户外高对比画面以及固定黄色的「记录中」胶囊绝不跟随壁纸变化。
- **运行时校验与回退**：系统生成的动态方案必须通过关键 WCAG AA 对比度校验；任意一项不通过时整套回退到 `RunNoteBrandScheme`，不逐角色混用。
- **存储边界**：外观偏好（深浅模式 + 使用系统取色）按设备本地保存，不同步服务端，退出登录不清除，不与账户缓存混用。

## 3. Web 组件 → Compose 映射（历史参考）

> **Phase B 生效说明**：下表记录早期从 Web 迁移至 Compose 时的概念对照。自 Phase B 起，Android 原生客户端的规范组件、排版、形状、导航与颜色角色一律以 [`android/design-system.md`](android/design-system.md) 与 `design/tokens/android/android.tokens.json` 为准，不再以 Web Receipt 组件结构作为 Android 验收标准。

| Web 组件 / 模式 | Compose 实现 | 关键 token | 行为差异 | 验收点 |
| --- | --- | --- | --- | --- |
| `AppNavigation` 顶部条（≥800） | 不移植；Expanded 宽度用 `NavigationRail` + 顶部 `TopAppBar` | `nav.active`、`nav.on-active`、`icon.size.nav` | 无玻璃浮动条 | 当前项可辨（颜色 + 字重），TalkBack 读出选中 |
| 底部导航（仅 App；Web 为 `.mobile-bar` 顶部条加菜单） | M3 `NavigationBar` + 4 个 `NavigationBarItem` + 中间强调项 | `surface.default`、`nav.active`（indicator）、`brand.primary`（开跑） | 记录中隐藏；键盘弹出隐藏 | 每项 ≥48dp；开跑项永不是选中态 |
| 公开页头 | 不移植（App 只服务已登录账户；未登录只有登录页） | — | — | — |
| `PageHeader` / 票头 | 自定义 `ReceiptCap` Composable（色带 + h1 + 等宽 meta + 动作）；滚动时折叠进 `TopAppBar` 标题 | `receipt.cap-*`、`typography.role.page-title`、`meta-mono`、`radius.header` | 动作超过 1 个时收进溢出菜单 | 色值与 Web 一致；h1 28sp/700；meta 等宽 |
| `.underline-tabs` 视图切换 | M3 `SecondaryTabRow`（指示器 2dp、`border.rule` 色）或 `SingleChoiceSegmentedButtonRow` | `border.rule`、`text.muted`、`typography.role.label` | 可横滑 | 选中 600 + 下划线；≥48dp |
| Primary / Secondary / Text 按钮 | `Button` / `OutlinedButton` / `TextButton`，`shape = RoundedCornerShape(10.dp)`，`minHeight = 48.dp` | `brand.primary`、`border.control`、`radius.control-editorial`、`opacity.disabled-button` | 无悬停；按下用 ripple（颜色 `brand.primary` 12%） | 无阴影（`elevation = 0`）；禁用 45% |
| `AnchoredPanel` / 玻璃菜单 | `DropdownMenu` 或 `ModalBottomSheet` | `surface.default`、`radius.card` | 手机上优先底部抽屉 | 系统返回关闭；焦点回触发器 |
| `<dialog>` 确认 | `AlertDialog` | `surface.default`、`status.error`（危险） | — | 危险操作二次确认；文字不只靠颜色 |
| `RoutePosterDialog` / `ActivityPosterDialog` | 全屏 Dialog：上方 9:16 预览，下方 `ModalBottomSheet` 选项；保存/分享常驻底部 | 海报令牌（固定主题） | 用系统分享面板 | 同一数据、同一版式 → 与 Web 输出 PNG 视觉一致（容差见 acceptance） |
| `TogetherRecordSheet` | `ModalBottomSheet` | `surface.paper`、`radius.receipt-sheet` | 拖拽关闭 | — |
| `ReceiptSurface` / `PerforatedDivider` / `LedgerRow` / `Stamp` / `ReceiptSection` | 自定义 Composable（`Canvas` 画虚线、缺口、锯齿、点线） | `surface.paper`、`receipt.*`、`elevation.sheet`、`border.perforation` | 只在票据页/档案页使用 | 线宽 2/1dp，点线 2dp dotted，锯齿 18×10 |
| `MetricSummary` / 三联指标 | `Row` + 竖发丝线分隔的自定义 Composable | `typography.size.stat`、`unit-mono`、`border.hairline` | 不画图标（receipt 外观） | 数字 tabular；缺失 `—` + contentDescription |
| `ActivityTimeline` / `ActivityCard` | `LazyColumn` + `stickyHeader`（月份 + 合计）+ 行 Composable | `border.hairline`、`typography.role.*`、`map.route-thumbnail` | 无限加载代替分页按钮；编辑模式 = 多选 ActionMode | 行 ≥64dp；数字右对齐 |
| `ActivityPreview`（≥1024 右栏） | Expanded 宽度用 `ListDetailPaneScaffold` | — | 手机直接进详情 | 平板双栏 |
| `PunchChart` / `TrendChart` / 配速条 / 日历 | 自定义 `Canvas` Composable（不引入通用图表库的默认样式） | `brand.primary`、`chart.peak`、`chart.calendar-*` | 触摸拖动读数，无 hover | 柱直角；峰值黄 + 加粗文字 + 墨边（浅色）；`semantics { contentDescription = 结论 }` + 可展开数据表 |
| `GoalOverview` | 自定义：周/连续/月/年纵排 | `brand.primary`、4dp 直条 | — | 不用环形进度 |
| `RouteMap` / `FootprintMap` / `ProvinceMap` | MapLibre Native（`MapView` in `AndroidView`）；本地样式用 [`assets/maps`](../assets/maps/) | `map.*` | 外部底图失败不阻断轨迹；主题切换只改图层 paint | 路线色、线宽 4dp、起终点 28dp 圆标与 Web 一致 |
| `BasemapPicker` | `ModalBottomSheet` 单选列表 | — | — | 选择保存在本机 |
| 回放 `ReplayPlayer` | 自定义 + MapLibre 动画 | `map.replay-*` | 视频导出走原生 MediaCodec | — |
| `RecordingWorkspace` | 全屏 Activity/Route，前台服务 + 通知；锁屏可见 | `surface.recording`、`text.recording`、`typography.size.rec-*`、`touch-target.record-action` | 后台持续定位（原生独有）；触觉确认 | 对比 ≥15:1；主按钮 76dp；结束需长按确认 |
| `.text-field` / 字段组 | `OutlinedTextField`（`shape 10.dp`，`minHeight 48.dp`，字 16sp） | `border.control`、`control.accent`、`status.error` | 错误用 `supportingText` + `isError` | 标签常驻；错误有文字 |
| `DatePicker` / `TimePicker` | M3 `DatePickerDialog` / `TimePicker` | `brand.primary`（选中） | 原生选择器 | 键盘与 TalkBack 可用 |
| 开关 `.rn-switch` | M3 `Switch`（`checkedTrackColor = brand.primary`） | `brand.primary`、`border.control` | 无玻璃滑块 | 立即生效语义不变 |
| 原生 select | `ExposedDropdownMenuBox` | — | — | — |
| `.file-pick` 导入 | 系统文件选择器（`ActivityResultContracts.OpenMultipleDocuments`，GPX/TCX MIME） | — | 拖放不适用 | — |
| `SaveBar` | 底部 `BottomAppBar` 样式保存条，或 TopAppBar「保存」动作 | `surface.default` | 避让 IME 与导航栏 | 仅在有修改时出现 |
| `FeedbackState` / `PageSkeleton` / 状态条 | 自定义 Composable；骨架用 `surface.muted` 灰条（减少动态效果时不闪烁） | `status.*`、`surface.muted` | 下拉刷新代替「重新读取」按钮（错误态仍给重试按钮） | 错误 `liveRegion = Assertive`，其他 Polite |
| 无 Toast | M3 `Snackbar`（`SnackbarHost` 在 Scaffold 中） | `surface.default`、`brand.primary`（动作） | 只用于已完成、无需处理的反馈 | 不用于错误 |
| `ThemeToggle` | 设置 → 外观：跟随系统 / 浅色 / 深色 | — | 偏好存本机 DataStore | — |

## 4. 平台行为差异备注

- **数据权威**：两端都只格式化服务端的距离/用时/配速；记录中的本机预览注明「以服务端计算为准」。
- **离线**：App 有本地缓存与待上传队列；状态条文案沿用 Web（「已保存在本机，联网后自动上传一次」）。
- **主题**：App 跟随系统并允许覆盖；海报主题与页面主题分离。
- **隐私边界**与 Web 相同：身心健康数据不进入分享、海报、Widget、通知；分享图不含坐标。

## 5. iOS 备注（未来）

| 项 | iOS 做法 |
| --- | --- |
| 导航 | `TabView` 底部标签 + `NavigationStack`；左缘返回手势 |
| 弹层 | `.sheet` + `presentationDetents([.medium, .large])`、`.confirmationDialog`、`.alert` |
| 选择器 | `DatePicker`（`.graphical` / `.wheel`） |
| 字体 | SF Pro / PingFang SC + SF Mono；`Font.system(size:weight:)` 搭配 `relativeTo:` 支持 Dynamic Type；数字 `.monospacedDigit()` |
| 触控 | ≥44pt（HIG） |
| 材质 | 交互层可用系统 `.ultraThinMaterial`（Liquid Glass 的原生对应），数据内容层仍实底 |
| 地图 | MapLibre Native iOS（与 Android 同一样式 JSON），或 MapKit 仅作底图，轨迹层颜色不变 |
| 分享 | `ShareLink` / `UIActivityViewController` |
| 图标 | SF Symbols **不替换**品牌图标；只在系统控件（返回、分享）用 SF Symbols |
| 实时记录 | Live Activity / 锁屏 Widget 展示距离与用时（全墨色规则同样适用） |
| 动态色 | iOS 无动态取色；Tint 固定为 `brand.primary` |
