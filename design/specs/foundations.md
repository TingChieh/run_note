# Foundations：基础设计语言

所有数值来自 [`../tokens/tokens.json`](../tokens/tokens.json)（由 Web 实现生成，带 `file:line`）。本文解释怎么用；表里的十六进制值只为阅读方便，实现时引用令牌名。Web 的详细规则仍在 `docs/design-system/brand.md`、`tokens.md`，本文是跨端可执行的摘要。

## 0. 品牌命题

**Every run leaves a receipt.** RunNote 是个人跑步档案：每次跑步一张可核对的小票，周期结束汇总成账页（`docs/design-system/brand.md` §1）。跨端都成立的识别要素：

1. 暖白纸色 + 墨绿字 + 唯一的票据黄标记；
2. 超大等宽数字主数字 + 等宽小写单位（`km`、`/km`）；
3. 打孔虚线 + 1px 发丝线的账页结构（排版而不是容器）；
4. 直角细柱、峰值黄、进行中斜线的图表语言；
5. 票据页的黄票头、打孔虚线、点线引导（只在记录/报告/分享场景）。

两层体系：**内容层 = Editorial Receipt**（数据、排版、留白，实底），**交互层 = Liquid Glass**（导航、浮动控件、菜单、弹层）。玻璃不承载数据。原生客户端保留这个分层，但交互层用平台材质实现（见 [cross-platform.md](cross-platform.md)）。

场景分级决定能用哪些票据元素：

| 级别 | 页面 | 允许 |
| --- | --- | --- |
| 票据页 | 跑步详情、跑步完成、月度/年度回顾、年度故事、分享图 | 黄票头、纸面、打孔+缺口、点线引导、印刷条；锯齿边仅完成页与分享图；印章仅分享图 |
| 档案页 | 数据汇总、跑步记录、足迹、个人记录、常跑路线 | 节线+发丝线、大数字、印刷柱、热力日历（Receipt-first 重构后数据汇总/记录页也用了纸面，见截图） |
| 操作页 | 设置、导入、编辑、站点与用户管理、身心健康录入 | 节线分组、标准控件；不加票据装饰 |
| 记录中 | 准备开跑、记录中、暂停 | 无装饰；全墨色高对比 |

## 1. 颜色

### 1.1 品牌与表面

| 令牌 | 浅色 | 深色 | 用途 |
| --- | --- | --- | --- |
| `color.brand.primary` | #17745c | #77d4ac | 唯一强调色：数字单位、链接、进度、开关、主操作 |
| `color.brand.on-primary` | #ffffff | #10251b | 强调色实底上的文字 |
| `color.brand.primary-soft` | #e8f6df | #2c3a32 | 轻选择表面 |
| `color.brand.logo` / `on-logo` | #218538 / #ffffff | #f2f0ee / #1d1c1a | 仅 Logo 方块（深色是中性浅灰，不是绿色） |
| `color.surface.background` | #f6f7f4 | #292725 | 页面底（暖白 / 暖炭灰） |
| `color.surface.paper` | #fcfcf7 | #312f2c | 票据纸面 |
| `color.surface.desk` | #eaece4 | #201e1c | 纸面背后的桌面 |
| `color.surface.well` | #f2f4ec | #272523 | 纸面内凹槽：图表、地图、累计条 |
| `color.surface.default` | #ffffff | #33312f | 输入框、弹层、底部操作条 |
| `color.surface.header` | #fbf0bd | #3a3735 | 未迁移页面的 PageHeader 底 |
| `color.text.default` | #202d23 | #f2f0ee | 正文、主数字、2px 节线（`color.border.rule`） |
| `color.text.muted` | #5c695e | #b1aca6 | 标签、元信息 |
| `color.border.default` | #e0e6da | #46433f | 结构发丝线（**不**用于控件描边） |
| `color.border.control` | #7c8e82 | #827d77 | 输入框、次级按钮描边（对纸 ≥3:1） |
| `color.border.focus` | #17745c | #d9d5cf | 焦点环 |

深色外观是中性偏暖的炭灰，越悬浮越浅（背景 #292725 → 卡片 #33312f → 玻璃 #474544）；**数据色不随主题变**：日历色阶、图表序列、轨迹区分色、状态色前景保持各自含义（`docs/design-system/tokens.md`「深色里的数据色不变」）。

### 1.2 票据

| 令牌 | 浅色 | 深色 | 用途 |
| --- | --- | --- | --- |
| `color.receipt.cap-bg` / `cap-ink` / `cap-muted` | #f5c519 / #1e2c22 / #383d14 | #1c1b19 / #f2f0ee / #a9b6ae | 票头色带（浅：品牌黄；深：暖炭黑） |
| `color.receipt.mark` | #e0ab00 | #f5c519 | 纸面上的黄标记：峰值、今天、最快一公里。浅色对纸仅 2.04:1，**必须同时有加粗标签与数值**，图表峰值加 1px 墨边 |
| `color.receipt.edge` / `perforation` / `leader` | #d4dcd0 / #c4cfc0 / #ccd5c8 | #4a4641 / #56514b / #524d47 | 纸边、撕裂虚线、点线引导 |

### 1.3 状态

| 令牌组 | 浅色 前景/浅底/描边 | 深色 |
| --- | --- | --- |
| `color.status.error*` | #a52b32 / #fff1f1 / #efc9cc | #ffadb1 / #40252a / #91525c |
| `color.status.success*` | #176448 / #ecf7ef / #bcdcca | #9fe1b6 / #24392d / #4c8362 |
| `color.status.warning*` | #805412 / #fff8e9 / #ead7b3 | #f5d391 / #3a3020 / #806b41 |

状态只表示状态，不作装饰；状态条 = 3px 左边线 + soft 底 + 图标 + 一句可操作文字。文本与图形共同表意，不能只靠颜色。

### 1.4 图表、地图与遮罩

- 主序列 `color.brand.primary`（通用图表 `color.chart.series` #27815c / #77d4ac，brand.md 拟并入 primary）；峰值 `color.chart.peak` = `receipt.mark`，每图最多一个。
- 日历热力 `color.chart.calendar-0..4`：浅 #edf0ed → #105332；深 #3e3b39 → #c7edb5（深色反向变亮）。
- 地图（MapLibre 绘制色，非 CSS 变量）：`color.map.local-background` #edf3ef / #302e2c，`color.map.route` #14785b / #77d4ac，足迹 6 色 `color.map.footprint-route-1..6`（深色各有提亮配对），热力 5 档 `color.map.heat-*`（不随主题），回放 `color.map.replay-*`，全球足迹地球 `color.map.globe-*`。
- 遮罩 `color.overlay.scrim` = 黑 50%；弹层阴影色 `color.overlay.shadow-popover`。
- 身心健康 `color.wellbeing.*` 是私人模块的「一个量一种色」，不是状态色，不得出现在公开/分享界面。

### 1.5 对比度（脚本按 WCAG 2.x 计算，`tokens.json` → `$extensions.runnote.contrast`）

| 组合 | 浅色 | 深色 |
| --- | --- | --- |
| text.default / surface.background | 13.37 | 13.09 |
| text.muted / surface.background | 5.37 | 6.61 |
| text.muted / surface.paper | 5.61 | 5.92 |
| brand.primary / surface.paper | 5.53 | 7.50 |
| brand.on-primary / brand.primary | 5.69 | 9.06 |
| receipt.cap-ink / receipt.cap-bg | 8.96 | 15.14 |
| **receipt.mark / surface.paper** | **2.04** | 8.19 |
| border.control / surface.paper | 3.37 | 3.27 |
| text.recording / surface.recording | 15.67 | 16.61 |

只有 `receipt.mark` 在浅色下低于 3:1，这是已知且由「加粗标签 + 数值 + 墨边」补偿的取舍（brand.md §12 第 5 条）。玻璃上的文字要按实际合成背景核对，不能只算静态值。

## 2. 字体与字阶

- 字族：`typography.family.body` = 系统字体栈（system-ui / -apple-system / Segoe UI / PingFang SC / Microsoft YaHei）；`typography.family.mono` = ui-monospace / SFMono / Menlo / Consolas。**不打包品牌字体**。Android 原生用系统 Roboto/Noto Sans CJK + 系统等宽（`FontFamily.Monospace`）；iOS 用 SF Pro / PingFang + SF Mono。
- 等宽只用于：日期/时段/周期、单位、元信息行、月份标题、坐标轴刻度、分享图眉题；数字一律 tabular（`fontFeatureSettings = "tnum"` / `.monospacedDigit()`）。中文标题不用等宽。
- 字重只用 400/500/600/700（禁止 550/650/750：苹方没有这些档）。

| 角色（`typography.role.*`） | 字号 | 字重 | 行高 | 说明 |
| --- | --- | --- | --- | --- |
| `page-title` | 28（`size.stat`） | 700 | 1.25 | 页面 h1；不是首屏最大元素 |
| `section-title` | 20 | 600 | 1.4 | 区块 h2 |
| `card-title` | 18 | 600 | 1.4 | 设置分组、弹层标题 |
| `body` | 16 | 400 | 1.65 | 正文；移动端输入框字号下限 |
| `label` | 14 | 500–600 | 1.4 | 标签、按钮、表头 |
| `caption` | 12 | 400 | 1.4 | 元信息、图例；最小字号 |
| `meta-mono` | 14 等宽 | 400 | 1.4 | PageHeader 元信息行 |
| `eyebrow-mono` | 12 等宽 | 700 | — | 分享图与年度故事的眉题（`CHAPTER 01`），caps 字距 .12em |
| `figure` | 64→88 | 700 | 1（`line-height.solid`） | 单次跑步主数字，字距 −.03em |
| `period-hero` | 56→128 | 700 | 1（`line-height.solid`） | 档案页周期主数字 |
| `unit-mono` | 14 等宽 | 600 | 1 | 数字后的小写单位，`brand.primary` |

数字阶梯：主数字（figure / period-hero / recap-hero）→ KPI 40 → 卡片 28 → 行内 20 → 16。实时记录另有 `size.rec-*`：主距离 `min(136px, 31vw)`，≥100 km / ≥1000 km 降档到 96 / 80；用时与配速 52（极窄屏 32–40）；行高 0.9，字距 −.04em。

**响应式**：Web 用 `clamp()` 随视口连续变化；原生不逐像素插值，而是按 WindowSizeClass 取 `compose.minSp`（Compact）/ 中间值（Medium）/ `compose.maxSp`（Expanded），且**必须用 sp**，让系统字体缩放生效（大号展示数字可以设 `maxFontScale` 上限避免溢出，但正文不设）。

## 3. 间距与网格

- 间距阶梯 `spacing.1/2/3/4/6/8/12` = 4/8/12/16/24/32/48。区块之间 48，区块标题到内容 16，行内上下 10–14（brand.md §3.5）。不为 .7rem、1.4rem 等业务光学值强行取整。
- 页面水平内边距 Web `clamp(16px, 3vw, 48px)`；App 手机 20dp、平板 32dp（`layout.app-page-margin-*`）。
- 网格：Web ≥1024 12 栏、栏距 32；800–1023 12 栏按 7/5、8/4 降为单栏、栏距 24；<800 单栏，三联指标三等分。App 平板 600–1023dp 双栏（列表/地图 + 详情）。内容最大宽 `layout.content-max-width` 1376px。

## 4. 圆角、线与阴影

| 令牌 | 值 | 用途 |
| --- | --- | --- |
| `radius.control-editorial` | 10 | 同 `radius.control`，旧名 |
| `radius.control` | 10 | 按钮、输入框、选择器、缩略图（跨端标准） |
| `radius.field` | 10 | 同 `radius.control`，旧名 |
| `radius.mark` | 2 | 图表柱、热力格、图例 |
| `radius.sheet` | 4 | 静态标签、印章 |
| `radius.receipt-sheet` | 16（<640 为 12） | 整张票据纸 |
| `radius.well` | 12 | 内容块：票井、地图、卡片、提示框 |
| `radius.header` | 16 | 页头色带 |
| `radius.card` | 24 | 浮层：对话框、弹层、菜单 |
| `radius.pill` | 9999 | 顶部条（桌面与手机）、地图浮层控件、开关 |

- 线：`border.hairline` 1px 发丝线用于区块内的分组、行、列；`border.perforation` 2px 虚线 + 两侧半圆缺口用于大区块之间；`border.rule` 墨色只作当前标签下划线与选中描边；点线引导 2px dotted。
- 焦点：2px `border.focus` + 3px 外偏移；字段聚焦外加 3px 光晕（control.accent 20%）。
- 阴影只用于浮层、悬浮条、标签栏和票据纸影：`elevation.sheet`、`elevation.popover`、`elevation.floating-bar`。**按钮与内容区没有阴影**（`elevation.level-0`）。Compose 中 tonal elevation 设为 0，避免 Material 自动染色改变表面颜色。

## 5. 深浅主题

- 外观默认跟随系统，支持手动浅/深并可恢复自动；偏好只存本机（Web `runnote-theme`）。原生客户端同样：跟随系统 + App 内三态开关，不同步到服务器。
- 两套语义色见 [`../tokens/themes/`](../tokens/themes/)。深色不是简单反色：Logo、当前导航、主操作都改为中性灰；薄荷绿与黄色只作强调。
- 分享图（海报）有固定浅/深两套，不跟随页面主题（`[data-poster-theme]`），原生生成海报时同样显式选择。
- canvas/地图/图表在主题切换时只改 paint，不重建实例（Web 规则；原生对应「重组时只换颜色，不重建 MapView / 图表状态」）。

## 6. 动效

| 令牌 | 值 | 用途 |
| --- | --- | --- |
| `motion.duration.control` | 150ms ease | 控件颜色/边框 |
| `motion.duration.reveal` | 180ms ease-out | 淡入、数值替换 |
| `motion.duration.hover` | 200ms (.22,.61,.36,1) | 悬停抬升（触屏无） |
| `motion.duration.popover-exit` | 220ms (.4,0,.7,1) | 弹层收回 |
| `motion.duration.enter` | 320ms (.22,.61,.36,1) | 反馈条/工具栏进场（淡入 + 上移） |
| `motion.duration.popover-enter` | 380ms (.2,1.22,.32,1) | 菜单从触发控件展开，轻微回弹 |
| `motion.duration.page-enter` | 420ms (.22,.61,.36,1) | 页面进入 |
| `motion.duration.stagger` | 45ms | 列表错峰，最多 12 档 |

- **减少动态效果**：Web `prefers-reduced-motion` 关闭全部动画与过渡；原生读取系统「移除动画」/动画时长缩放为 0 时直接落到终态（数字不滚动、地图不飞行、进度条不画）。最终值始终是默认状态，动画只是过程。
- 玻璃引擎的弹簧物理不在 tokens 里，原生用平台弹簧（Compose `spring()`，iOS `.spring`），不复制 Web 参数。

## 7. 图标

- 线性图标，viewBox 24，`currentColor`，圆头圆角；跨端统一描边 1.7（`icon.stroke.default`）。尺寸：导航 20、标签栏 22、字段 20、步进箭头 16、指标 26（`icon.size.*`）。
- 图标从不单独承担含义：导航图标版必须有可访问名称；状态图标配文字。
- 不再使用彩色圆形图标底座（brand.md §1 原则 3）。指标图标只在未迁移的 `MetricSummary appearance="sport"` 里出现。
- 资产与转换方法见 [`../assets/README.md`](../assets/README.md#icons)。

## 8. 图像与插画

- 界面的权威感来自真实数字与地图，**不画插画**；空状态是一句话 + 一个动作。
- 路线缩略图：3.5×2.75rem，底色 `color.map.route-thumbnail`；没有路线时只剩图标。
- 头像/站点图标：服务端统一裁成方形 PNG；客户端只做圆形或圆角方形遮罩。
- 分享海报是品牌基准（`lib/share/*-render.ts`），原生**复用同一版式**（见 components.md「分享海报」），且永不包含精确坐标（隐私规则）。

## 9. 布局与断点

| 令牌 | 值 | Web 用途 | 原生对应 |
| --- | --- | --- | --- |
| `breakpoint.xs` | 480 | 公开页导航只留图标、设置分区两列 | — |
| `breakpoint.sm` | 640 | 页头动作换行、指标纵排、票据纸圆角收紧 | Compact 宽度内的局部判断 |
| `breakpoint.md` | 768 | 数据汇总两栏、日历显示、DatePicker | Medium（600–839dp）开始双栏 |
| `breakpoint.shell` | 800 | ≥800 桌面悬浮顶部条，<800 手机顶部条加菜单 | 原生不按此切换：手机/竖屏平板底部导航，展开宽度用 NavigationRail |
| `breakpoint.lg` | 1024 | 跑步记录双栏、12 栏并排 | Expanded（≥840dp） |
| `breakpoint.nav-labels` | 1360 | 顶部条图标 + 文字 | — |

- 安全区：Web `viewport-fit=cover` + `env(safe-area-inset-*)`；原生用 WindowInsets（systemBars、displayCutout、ime），二者在 Capacitor 壳里只能选其一，原生客户端只用 WindowInsets。
- 底部固定元素（底部操作条、标签栏）避让导航条与键盘：Web `--bottom-chrome`，原生 `WindowInsets.navigationBars.union(ime)`。
