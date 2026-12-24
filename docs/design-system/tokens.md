# Design Tokens

唯一来源：[app.css](../../frontend/src/app.css)。Editorial Receipt 第 1 阶段已加入的令牌见下文“Editorial Receipt”一节；仍待各页迁移的调整（`--text-rec-*`、内容区停用 `--radius-card` 等）见 [brand.md §3](brand.md#3-design-tokens)。材质几何在 [liquid-glass.css](../../frontend/src/lib/styles/liquid-glass.css) 与 [controls](../../frontend/src/lib/styles/liquid-glass-controls.css)，引擎参数在 [settings](../../frontend/src/lib/styles/liquid-glass-settings.ts)。不建立 `--ds-*` 平行色板。

## 主题与层叠

读取顺序：`:root` 基础 → `.sport-theme` 运动壳层 → `:root[data-theme="dark"]` 同时覆盖根与运动壳层。颜色应在实际元素上解析，不能只读根元素。Tailwind 通过 `@theme inline` 映射：`bg-background`、`bg-surface`、`bg-card`、`text-foreground`、`text-muted-foreground`、`bg-primary`、`text-primary-foreground`、`border-border`、`ring-ring`、`text-destructive`、`text-warning`、`bg-warning-soft`。

`--color-surface: var(--surface)` 为本批新增兼容映射；`--color-card` 保留，两个名称同源。其余颜色值和主题选择器不改。不要重排 layer、删掉材质 `!important` 或只改类名而丢失增强 selector。

## Colors

下表是实际运动壳层的 light/dark；没有覆盖时继承 root。完整原始值仍以源文件为准。

| Token | light | dark | 用途 |
| --- | --- | --- | --- |
| `--background` | #f6f7f4 | #292725 | 页面底色 |
| `--surface` | #ffffff | #33312f | 卡片、字段、浮层基础 |
| `--foreground` | #202d23 | #f2f0ee | 正文 |
| `--muted-foreground` | #5c695e | #b1aca6 | 次级文字 |
| `--muted` | #eff2e9 | #3e3b39 | 次级区域 |
| `--border` | #e0e6da | #46433f | 分界与边框 |
| `--primary` | #17745c | #77d4ac | 主操作、选择 |
| `--primary-hover` | #105d49 | #9ce4c3 | hover |
| `--primary-soft` | #e8f6df | #2c3a32 | 轻选择表面 |
| `--swatch-light-bg` / `--swatch-light-fg` | #f6f7f4 / #202d23 | 同左（不随主题变化） | 站点设置“默认外观”卡片里的浅色迷你预览 |
| `--swatch-dark-bg` / `--swatch-dark-fg` | #292725 / #f2f0ee | 同左（不随主题变化） | 同上，深色迷你预览 |
| `--primary-foreground` | #ffffff | #10251b | 主操作文字 |
| `--ring` | #17745c | #9ce4c3 | 可见焦点 |
| `--control-hover-border` | #91aca0 | #8b8680 | 字段 hover |
| `--scrollbar-thumb` / `--scrollbar-thumb-hover` | `--muted-foreground` 42% / 70% 透明混合 | `--muted-foreground` 46% / 75% 透明混合 | 全站统一的细滚动条滑块；`app.css` 的 `@layer base` 用 `scrollbar-width: thin; scrollbar-color: var(--scrollbar-thumb) transparent` 作用于所有元素（含页面根），hover 色只用于不支持标准属性的旧 WebKit 后备（`@supports not (scrollbar-width: thin)` 下的 `::-webkit-scrollbar`，8px、圆角滑块、透明轨道）。不要在组件里另写滚动条颜色 |
| `--sport-sidebar` | #218538 | #34322f | 目前没有样式读取（原绿色侧栏与站点设置预览都已改走 `--surface` / `--border` / `--sport-brand` / `--foreground`）；令牌保留 |
| `--sport-brand` / `--brand-foreground` | #218538 / #ffffff | #f2f0ee / #1d1c1a | Logo 方块底色与字母色（桌面顶部条、公开页顶部导航、站点设置预览；手机私人页面没有顶部条）；浅色是品牌绿，深色是中性浅灰 |
| `--sport-nav-hover` | #0000000a | #ffffff12 | 导航 hover |
| `--sport-nav-active` / `--sport-nav-active-ink` | #e3f3d9 / #14532d | #4d4644 / #f2f0ee | 当前导航胶囊（也用于头像底）及其文字；浅色淡绿，深色中性灰 |
| `--action` / `--action-hover` | #218538 / #176a2c | #8a847d / #a39d95 | 玻璃主操作按钮（`button.bg-primary`、`.button-primary` 等）的染色，按 `--glass-tint-opacity` 混合 |
| `--segment-lens` / `--segment-lens-ink` / `--segment-track` | #cfeacd / #14532d / #ecebe7 | #5a5552 / #f2f0ee / #3e3b39 | 分段控件（`.settings-tabs`、`.compact-switch`、选择框展开态）的选中滑块、其文字与轨道；浅色淡绿滑块，深色中性灰 |
| `--header-tint` / `--header-ink` / `--header-ink-muted` / `--header-tab-track` / `--header-pad` | #fbf0bd / #2a2a12 / #5a5628 / #ffffff99 / `clamp(1.25rem, 3vw, 2rem)` | #3a3735 / #f2f0ee / #b1aca6 / `--background` / `clamp(1.25rem, 3vw, 2rem)` | 页头（`.page-header`）：浅色是淡奶油黄的圆角卡片，深色是中性深灰的同尺寸圆角卡片（内边距与浅色一致，切换外观时页面不位移）；`--header-tab-track` 是页头里 `.settings-tabs` 的轨道 |
| `--hero-bg` / `--hero-border` | #fbf0bd / 透明 | `--surface` / `--border` | 活动详情 hero（`.sport-hero`）与登录说明（`.auth-intro`）的底与边：浅色同页头，深色是卡片 |
| `--control-accent` / `--control-accent-soft` | `--primary` / `--primary-soft` | #d9d5cf / #46433f | 表单控件的强调色：输入框与日期/时间字段的聚焦边框和外圈、字段里的日历/时钟图标、步进器 +/−、日历与时间选择里的箭头、文字按钮和悬停底。深色里不再用薄荷绿；选中的月份/日期/时间、链接、数字、进度、开关开启和数据颜色仍用 `--primary` |
| `--sport-yellow` | #f5c519 | #54451d | 只剩海报标题块与分享预览读取，页面里不再读它 |
| `--sport-heading-ink` | #20332b | #ffe9a5 | 同上，仅海报标题文字 |
| `--sport-detail-ink` | #263120 | #ffe9a5 | 详情文字 |
| `--sport-heading-border` | #b5a43d | #9c884f | 业务标题边界 |

深色外观是中性偏暖的炭灰（背景 #292725、卡片 #33312f，越悬浮越浅），薄荷绿与黄色只用于强调；表面、边框、文字、玻璃、`--calendar-0`、`--calendar-ring/label`、`--route-thumbnail`、`--province-unvisited/sea` 随之换成暖灰。**深色里的数据色不变**：日历色阶 `--calendar-1..4`、`--chart-series`、轨迹区分色、`--well-*` 与状态色前景/边框保持原值。深色令牌块同时服务 `[data-poster-theme="dark"]`，路线海报的深色主题随之换色；本地路线地图的深色背景（`lib/api/map-style.ts`）取 #302e2c，路线线条仍是 #77d4ac。

非运动根元素的正文 #1e302b、次级文字 #596b63、muted #eef2f0、border #dbe4df、primary-soft #e7f3ed；不要把根值误写为所有页面现值。

| 状态组（foreground / soft / border） | light | dark |
| --- | --- | --- |
| `--error / --error-soft / --error-border` | #a52b32 / #fff1f1 / #efc9cc | #ffadb1 / #40252a / #91525c |
| `--success / --success-soft / --success-border` | #176448 / #ecf7ef / #bcdcca | #9fe1b6 / #24392d / #4c8362 |
| `--warning / --warning-soft / --warning-border` | #805412 / #fff8e9 / #ead7b3 | #f5d391 / #3a3020 / #806b41 |

装饰色 `--sport-green` #86a912、`--sport-blue` #4bb6df、`--sport-coral` #f06373、`--sport-yellow-accent` #f5c519、`--sport-ink` #20332b 保持稳定；不是状态色，也不是深色页头色。

身心健康小组件色 `--well-mood/anxiety/energy/focus/function/sleep/sleep-quality/effects/note/dose`（浅 #7a6bd6/#d9692f/#c99700/#2b8cc4/#2e9e63/#178f93/#4a67d8/#c2485a/#b8508c/#6f8f1c，深 #b3a8ff/#ffab80/#ffd75e/#7cc7f2/#7fdba5/#6fe0dc/#9db1ff/#ff9aa8/#f2a1c8/#c3e66b）：每个小组件一种色，用作拨盘、图标圆盘与强调，仅 `WellbeingTile` 系列使用，不是状态色。

数据颜色：`--calendar-0..4`（浅 #edf0ed/#8dcc9c/#4ca76a/#227b49/#105332，深 #3e3b39/#347247/#60aa72/#90cc96/#c7edb5）、`--calendar-ring/label/active-label/strong-label`、`--chart-series`（#27815c/#77d4ac）、`--route-thumbnail`（深 #2c3a31）、`--province-unvisited/sea`（深 #45423e/#6f7a74）、`--comparison-down`。计数色阶、轨迹区分色、未知区域颜色各有含义，不能统一替换为主色；当前地图专项色板见 `src/lib/map/footprint-colors.ts`。

回顾页与 9:16 分享图局部令牌：`--recap-forest` / `--recap-forest-deep` / `--recap-forest-ink` / `--recap-forest-muted` / `--recap-hero-num`（浅 #124e3d/#0b3529/#f6f7f4/#b7d7cb/#ffffff，深 #1e2421/#151917/#f2f0ee/#a9b6ae/#77d4ac）、`--recap-gold`（浅 #f5c519，深 #f5d36c）、`--recap-paper` / `--recap-desk` / `--recap-well` / `--recap-dock-tint`（浅 #fcfcf7/#eaece4/#f2f4ec/#fbf0bd，深 #312f2c/#201e1c/#272523/#37332e）。配套展示字号令牌 `--text-recap-hero`（`clamp(2.75rem, 7.6vw, 6rem)`）、`--text-recap-unit`、`--text-recap-ledger`、`--line-height-hero`、`--tracking-tight` 与 `--font-mono` 仅用于 `/workspace/records/recap` 及其分享图探针。

## Editorial Receipt（第 1 阶段）

规则与用法见 [brand.md](brand.md)。别名在 `:root, .sport-theme, [data-poster-theme]` 上声明：引用另一个变量的自定义属性在声明处解析，运动壳层重定义了 `--foreground`，只在根上声明会拿到根的值。

| Token | light | dark | 用途 |
| --- | --- | --- | --- |
| `--rule` | = `--foreground` | = `--foreground` | 当前标签的下划线、今天与选中项的描边、目标的应到刻度；不用作分隔线 |
| `--control-border` | #7c8e82 | #827d77 | 已迁移页面的输入框、次级按钮描边（对纸色 ≥3:1）；`--border` 只作结构发丝线 |
| `--paper` / `--desk` / `--receipt` | = `--recap-paper` / `--recap-desk` / `--recap-gold` | 同左（随主题） | 票据纸面、票据背后的桌面、黄票头 |
| `--receipt-ink` | #1e2c22 | #1c1b19 | 黄票头文字；深色票头底色（文字用 `--primary`） |
| `--receipt-mark` | #e0ab00 | #f5c519 | 纸面上的黄标记：图表峰值、今天、最快一公里。浅色对纸仅约 2:1，必须配加粗标签与数值，图表峰值另加 1px 墨色描边 |
| `--text-figure` | clamp(4rem, 6.2vw, 5.5rem) | 同左 | 单次跑步主数字（64→88px） |
| `--text-period-hero` | clamp(3.5rem, 8.9vw, 8rem) | 同左 | 档案页周期主数字（数据汇总年度距离，56→128px） |
| `--rec-bg` / `--rec-ink` | #fcfcf7 / #10251b | #161514 / #f6f4f1 | 移动端户外实时记录高对比表面与全墨色文字（对比度 15.7:1 / 16.6:1） |
| `--text-rec-hero` / `--text-rec-hero-long` / `--text-rec-hero-xlong` | min(8.5rem, 31vw) / min(6rem, 21vw) / min(5rem, 18vw) | 同左 | 实时记录主距离及 ≥100 km / ≥1000 km 自适应降档 |
| `--text-rec-sub` / `--text-rec-sub-narrow` | 3.25rem / clamp(2rem, 11vw, 2.5rem) | 同左 | 实时记录双列用时与平均配速（390px+ 为 52px，极窄屏/超 1 小时自动收紧） |
| `--text-rec-unit` / `--text-rec-action` | 1.5rem / 1.375rem | 同左 | 实时记录距离单位与 76px 主操作按钮字号 |
| `--line-height-rec` / `--tracking-rec` / `--tracking-rec-sub` | 0.9 / -0.04em / -0.02em | 同左 | 户外大号实时数字行高与紧字距 |

`.editorial-page`（页面根元素）让该页内容区按钮不挂 Liquid Glass。圆角不随页面变化，全站只有下文“圆角”一套。

### Receipt-first 票据结构令牌（数据汇总重构）

延续年度回顾分享海报（`recap-render.ts` 的 C 款“存根”）的物理层级，在 `:root, .sport-theme, [data-poster-theme]` 上新增以下结构令牌，供 `ReceiptSurface`、`PerforatedDivider`、`LedgerRow`、`Stamp`、`PunchChart` 与数据汇总页消费。桌面底色通过 `.sport-theme.app-shell:has(.receipt-dashboard)` / `.sport-theme.public-shell:has(.receipt-dashboard)` 局部切换到 `--desk`，不影响其他尚未迁移的页面。

| Token | light | dark | 用途 |
| --- | --- | --- | --- |
| `--receipt-edge` | #d6dccf | #3f3c38 | 票据纸张外边线、装订孔描边与底部锯齿轮廓 |
| `--perforation-line` | #b8c2b3 | #55504a | 大区块之间的撕裂线，以及图表的空槽 |
| `--leader-line` | #c7cec0 | #55504a | 点线引导行（`LedgerRow`、足迹摘要、日历抽屉、路线指标） |
| `--receipt-well` | = `--recap-well` (#f2f4ec) | = `--recap-well` (#272523) | 纸面内的下凹票井（`ReceiptSurface variant="well"`、图表槽、地图槽、累计条） |
| `--receipt-cap-bg` / `--receipt-cap-border` | #f5c519 / #e1b617 | #1c1b19 / #3f3c38 | 票据顶头色带背景与底边线（浅色品牌黄，深色暖炭黑） |
| `--receipt-cap-ink` / `--receipt-cap-muted` / `--receipt-cap-accent` | #1e2c22 / #383d14 / #17745c | #f2f0ee / #a9b6ae / #f5c519 | 票据顶头标题、元信息与强调色（浅/深色均满足正文 ≥4.5:1） |
| `--shadow-sheet` | `0 1px 2px #10251b0d, 0 10px 28px -14px #10251b1a` | `0 1px 2px #00000033, 0 12px 32px -12px #00000055` | 票据纸张落在桌面上的轻薄纸影 |
| `--perforation-notch` / `--receipt-tooth-h` | 1.5rem（<640px 为 1.125rem）/ .625rem | 同左 | 撕裂线两侧半圆缺口直径与底部锯齿高度 |

## Typography

字体栈不变：`--font-body` 为 system-ui / Apple / Segoe UI / PingFang SC / Microsoft YaHei / sans-serif。组件里的 `font-size`、`font-weight`、`letter-spacing`、`line-height` 只引用下表 token；Tailwind 的 `text-xs`…`text-4xl` 与 `font-normal|medium|semibold|bold` 在 `@theme` 里对齐同一阶梯。禁止 550/650/750：苹方没有这些档，macOS 上数字会比中文更粗。

| Token | 值 | 角色 |
| --- | --- | --- |
| `--text-caption` | .75rem / 12px | 眉题、日期、角标、图例 |
| `--text-small` | .875rem / 14px | 次要说明、按钮、表单标签 |
| `--text-body` | 1rem / 16px | 正文；足迹墙卡片标题（唯一允许比 18 更小的卡片标题） |
| `--text-card` | 1.125rem / 18px | 卡片标题，字重 semibold |
| `--text-section` | 1.25rem / 20px | 区块 h2、行内数字 |
| `--text-stat` / `--text-sport-title` | 1.75rem / 28px | 页面 h1（运动壳层 `.page-header h1`）、卡片与表格大数字 |
| `--text-title` | 2.5rem / 40px | 主数字旁的 KPI |
| `--text-display` | 3rem / 48px | 特大展示数字 |

| Token | 值 | 角色 |
| --- | --- | --- |
| `--weight-regular` | 400 | 正文、输入内容 |
| `--weight-medium` | 500 | 标签、未选中导航 |
| `--weight-semibold` | 600 | 标题、按钮、当前导航 |
| `--weight-bold` | 700 | h1 与大数字 |
| `--weight-title` / `--weight-sport-title` | 引用 bold | 页面 h1 |

行高只有五档：`--line-height-solid: 1`（图标与单行居中）、`--line-height-tight: 1.15`（大数字）、`--line-height-title: 1.25`（h1）、`--line-height-heading: 1.4`（h2/h3 与控件）、`--line-height-body: 1.65`（正文）。中文标题字距为 0（`--tracking-title` / `--tracking-heading`）。仅全大写拉丁短标用 `--tracking-caps: .12em`。大数字加 `tabular-nums`。

同类元素：页面 h1 为 28/700；所有区块 h2 为 20/600；卡片标题为 18/600，足迹墙为 16/600；大数字按 hero 40、卡片 28、行内 20，一律 700（已迁移的档案页主数字用 `--text-period-hero`）。日历月份小标题保持 14，它是格内标签而不是卡片标题。海报画布用像素坐标排版，字重仍只能是 400/500/600/700。

## Spacing、Radius 与布局

| 既有 Token | 值 | 典型用途 |
| --- | --- | --- |
| `--space-1/2/3/4/6/8/12` | .25/.5/.75/1/1.5/2/3rem | 内边距、字段、模块与页面留白 |
| `--radius-*` | 见下文“圆角” | — |
| `--radius-glass-control/panel` | 引用 pill/card | 材质 CSS 中的最终几何 |
| `--sidebar-width` | 15rem | 旧侧栏宽度。顶部条（≥800px）与手机布局（<800px）都已覆盖它，不再生效；`app.css` 里的基础规则仍引用，后续可连同旧侧栏规则一起清理，新代码不要使用 |
| `--top-navigation-offset` | 14px | 桌面顶部条距视口顶部与左右的间距（`.app-sidebar` 的 `inset`） |
| `--top-navigation-height` | 4rem | 桌面顶部条高度；内容区 `padding-top: 5rem` 为它留位 |
| `--content-width` | 86rem | 内容最大宽度 |

常用控件最小高度 2.75rem（44px）；页面水平 padding 为 clamp(1rem,3vw,3rem)。`.aux-panel` 的 padding 为 clamp(1rem,3vw,1.5rem)。不为 .7rem、1.4rem 等业务光学值自动取整。

## Surfaces 与 Shadows

内容块：surface 或 `--receipt-well` + border + `--radius-well`；浮层在此基础上加阴影。`--surface-backdrop: rgb(0 0 0 / .5)` 与 `--shadow-popover: 0 12px 40px var(--shadow-popover-color)` 为本批语义角色；颜色 `--shadow-popover-color:#1e302b26` 保留 DatePicker 原值，本批不更改深色阴影强度。既有 dialog 尚未迁移至 backdrop 角色。

玻璃（深色：`--glass-fill-base` #474544、`--glass-surface` #47454466、`--glass-surface-hover` #47454499、`--glass-action-foreground` #f2f0ee）：`--glass-surface/hover`、`--glass-edge/sheen/reflection/rim/shadow`、`--glass-fill-base`、`--glass-action-tint-factor/foreground`、`--glass-danger-foreground/ink` 均已有浅深色定义。运动壳层还通过 color-mix 组合实际材质，不能只看 root 的半透明静态值。完整阴影几何保持在材质 CSS，不为“一致”合并不同层。

`--glass-opacity` 默认 .12。默认玻璃参数取 macOS“Clear”的观感，由 `DEFAULT_GLASS_SETTINGS`（`liquid-glass-settings.ts`）管理：透明度 88、弯折带宽（bezel）.3、模糊 2、折射 14、高光 .7、高光宽度 2；曲率 3、折射率 1.5、色散 .12、光照角 -120 不变。顶部条悬浮态的淡底色取 `--glass-opacity` 的 75%（默认约 9%），与折射、亮边共同成形。普通卡片不使用折射；reduced-transparency/forced-colors 回退沿用现有 CSS/action。


### 圆角

按元素的角色取值，不按页面取值。Stylelint 只接受 `0`、`50%`、`inherit` 和下表的令牌；`architecture.test.ts` 禁止在页面或组件里重新定义它们。

| Token | 值 | 用在 |
| --- | --- | --- |
| `--radius-mark` | 2px | 图表柱、日历热力格、图例色块 |
| `--radius-tag` | 4px | 静态标签、印章、行内代码、导出图的预览 |
| `--radius-control` | 10px | 能点、能输入的：按钮、字段、日期格、缩略图、Logo |
| `--radius-well` | 12px | 内容块：票井、地图、卡片、图表底、提示框 |
| `--radius-receipt-sheet` | 16px（<640px 为 12px） | 整张票据纸与页头、足迹卡片、分享侧栏 |
| `--radius-card` | 24px | 浮层：对话框、弹层、菜单 |
| `--radius-pill` | 9999px | 顶部条、地图浮层按钮、开关、滑块、可点的筛选胶囊 |

`--radius-glass-control` / `--radius-glass-panel` 是材质 CSS 对 pill / card 的引用。带侧边色条的提示条（`.status-strip` 等）一律直角，否则色条会弯。圆形（`50%`）只给头像、单选点、日历里的日子和药物行里的小图标按钮。

## Motion

| Token / 实现 | 值 | 状态 |
| --- | --- | --- |
| `--transition-control` | 150ms ease | 已有，控件颜色/边框 |
| `--motion-reveal` | 180ms ease-out | 新增，原淡入等值引用 |
| `--ease-standard` | cubic-bezier(.22,.61,.36,1) | 位移、展开、绘出的默认减速曲线；组件不再写裸的 cubic-bezier |
| `--ease-spring` | cubic-bezier(.34,1.56,.64,1) | 只用于小控件确认选择时的轻微回弹 |
| `--motion-page-enter` | 320ms `--ease-standard` | 页面进入，淡入加位移 |
| `--motion-fold` | 320ms `--ease-standard` | 区块按高度展开与收起、箭头旋转 |
| `--motion-draw` | 720ms `--ease-standard` | 图表线条、柱、进度条首次绘出，全站同一时长 |
| `--motion-popover-enter-duration/ease` | 380ms / cubic-bezier(.2,1.22,.32,1) | 菜单、日期从触发控件展开，轻微回弹 |
| `--motion-popover-exit-duration/ease` | 220ms / cubic-bezier(.4,0,.7,1) | 收回触发控件，保留原生 top layer 退场 |
| `--motion-enter` | 320ms `--ease-standard` | 反馈条、工具栏、认证卡、`.stagger` 子项进场（淡入加上移） |
| `--motion-stagger` | 45ms | `.stagger` 子项错峰间隔，最多 12 档 |
| `--motion-hover` | 200ms `--ease-standard` | 卡片抬升、日期格等悬停过渡 |
| 其他 Svelte transition | 按源码 easing | 保留，不强制并轨 |
| 引擎 spring | JS 物理参数 | 保留，不复制为 CSS duration |

全局 `prefers-reduced-motion: reduce` 禁用动画、过渡与平滑滚动；JS 动效也须遵循。不得为了快照取消生产中的偏好处理。

## Breakpoints 与 Z-index

断点是源码常量，不用 `var()` 写普通媒体查询：

| 边界 | 现有用途 |
| --- | --- |
| 479px 以下 | 公开页手机顶栏的“导航”按钮收起文字，只留图标（`app.css` 的 `.public-header .nav-toggle`） |
| 480px | 骨架与局部密度 |
| 640px | 表单/页头动作换行、指标纵排、公开导航收敛 |
| 768px | DatePicker 全宽及局部布局 |
| 800px | 壳层断点 B：≥800px 为私人悬浮顶部条，<800px 为手机顶部条加菜单（2026-12-24 起）（见 [top-navigation 设计文档](../superpowers/specs/2026-10-30-top-navigation-design.md)；`app.css`、`liquid-glass-controls.css`、`enhanceNavigation` 与 `AppNavigation.svelte` 的 `matchMedia` 各写一份，注释互相指向，要改一起改）；`.site-layout` 等页面内布局仍以 1024px 为界 |
| 1200px | 指标图标横排恢复 |
| 1360px | 顶部条图标加文字的下限：800–1359px 只有图标，≥1360px 带文字；普通账户 9 个入口（含末尾最长的“本人工作区”）使用紧凑内边距，避免压到账户区 |

足迹墙采用自己的容器查询；不以 viewport 断点替代。验证边界两侧，不只验证一台手机。

本批全局角色：`--z-top-navigation:30`（桌面顶部条）、`--z-navigation-progress:40`、`--z-dev-tools:50`、`--z-skip-link:100`；后三者与原值相同。前两种导航/跳转层已在 app.css 等值使用；dev-tools 用于既有 tuner。玻璃内部 -1/1/2/3/4/5 是局部层叠，不参加全局排序。原生 dialog/popover 属 top layer，不能通过增大 z-index 修复其焦点或覆盖问题。

## 可访问性与变更规则

保留 2px 可见焦点和 3px offset；顶部导航条、密集日历和地图有专用焦点规则。新文字与表面组合目标 ≥4.5:1，关键图形/焦点按适用标准核对；玻璃需检查实际背景合成，不能只计算主色值。审计记录的部分不透明色对通过不代表全站认证。没有授权不更改现有品牌颜色来“修复”未定位的问题。
