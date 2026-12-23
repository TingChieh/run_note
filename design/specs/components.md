# Components：组件规范（跨端）

每类组件写明：变体、尺寸、状态、令牌、间距与排版、交互、响应式、无障碍、Do / Don't，并附现有 Web 截图（[`../reference/screenshots/`](../reference/screenshots/)，捕获方法见 [manifest](../reference/manifest.md)）。Web 组件 API 与实现细节以 `docs/design-system/components.md` 为准；本文只写跨端需要保持一致的部分。各组件在 Android 上「一致」还是「原生重设计」见 [cross-platform.md](cross-platform.md)。

尺寸单位：px（Web）= dp（Android）= pt（iOS）；Android 触控目标一律 ≥48dp。

---

## 1. 导航

### 1.1 桌面顶部条（Web ≥800px）

![顶部条 浅](../reference/screenshots/components/top-navigation-1440-light.jpg)
![顶部条 深](../reference/screenshots/components/top-navigation-1440-dark.jpg)

| 项 | 规范 |
| --- | --- |
| 结构 | 左：Logo 方块（32、圆角 10）+ 站点名（20/700）；中：一级导航；右：进度环 → 主题切换 → 头像菜单 |
| 尺寸 | 高 `layout.top-navigation-height` 64，距视口 `layout.top-navigation-offset` 14，宽对齐内容最大宽；导航项 40 高（负责人保留的例外） |
| 状态 | docked：实底 `surface.default`；floating（内容滚到条下）：玻璃（`glass.*`，WebKit 磨砂 `blur.frosted-fallback`）；当前项胶囊 `nav.active` + `nav.on-active` 600 |
| 响应式 | ≥1360 图标 + 文字；800–1359 只有图标（每项有 `title` 与 `aria-label`）；<800 不显示 |
| 无障碍 | `aria-current="page"`；图标 `aria-hidden`；可见焦点 |
| Do | 页面名称由页头 h1 呈现，导航只负责到达 |
| Don't | 不在业务页再写第二条顶部栏；不把玻璃换成不透明条 |

### 1.2 手机顶部条与菜单（Web <800px）

| 项 | 规范 |
| --- | --- |
| 结构 | 品牌标 + 站点名、主题切换、登录（仅访客）、导航按钮；菜单依次为「开跑」（登录后）、导航列表、身份与「设置」「退出登录」 |
| 尺寸 | 高 62（`--mobile-bar-height`）；距顶 8 + 安全区；左右 12；控件 ≥44×44 |
| 状态 | 向下滚动收起，向上滚动即出现；内容滚到条下时为玻璃，打开菜单时恢复实底 |
| 隐藏 | 实时记录页不渲染 |
| 无障碍 | 菜单按钮 `aria-expanded`；Escape 关闭并把焦点还给按钮；点外部或导航后关闭 |

### 1.2a 底部导航（仅原生 App；Web 已于 2026-12-24 移除）

![底部标签栏（Web 旧版截图）](../reference/screenshots/components/mobile-tabbar-390-light.jpg)

| 项 | 规范 |
| --- | --- |
| 结构 | `今天 | 记录 | 开跑 | 探索 | 我的`；匿名访客只有今天/记录/探索 |
| 尺寸 | 高 `layout.mobile-tabbar-height` 64；距底 8 + 安全区；左右 12；最宽 `layout.mobile-tabbar-max-width` 544 居中；标签 ≥44×48；图标 22 |
| 状态 | 当前区段 `nav.active` 底 + `nav.on-active` 字；中间「开跑」是动作链接：`brand.primary` 实底 + `brand.on-primary`，从不 `aria-current` |
| 隐藏 | 实时记录页不渲染；软键盘弹出时隐藏；对话框覆盖它 |
| 交互 | 点当前标签回到页顶，不重新加载 |
| 无障碍 | `<nav aria-label="底部导航">`；区段根页 `aria-current="page"`，子页 `true` |
| Don't | 不改成模态抽屉；不加第 6 个入口 |

### 1.3 公开页头（未登录 / 分享页）

![公开页头 登录页](../reference/screenshots/admin-login-390x844-dark.jpg)

悬浮圆角顶栏：Logo + 站点名 + 主题切换 + 导航菜单（手机）。只在未登录 `/admin`、`/shared/[token]`、`/public/activities/[id]` 出现，与私人导航互不替代。

### 1.4 页头 PageHeader 与票头

![页头](../reference/screenshots/components/page-header-1440-light.jpg)
![页头 深](../reference/screenshots/components/page-header-1440-dark.jpg)
![页头 手机](../reference/screenshots/components/page-header-390-light.jpg)

| 项 | 规范 |
| --- | --- |
| 结构 | 左 h1（`typography.role.page-title` 28/700）+ 一行等宽元信息（`meta-mono`，如 `ANNUAL RECEIPT · 2026 · 截至 10.20`）；右侧动作，主操作最多一个 |
| 表面 | Receipt-first 页面：票头色带 `receipt.cap-bg`（浅：品牌黄 #f5c519；深：暖炭黑 #1c1b19），文字 `receipt.cap-ink/muted`，圆角 `radius.header` 16，内边距 clamp(16, 1.6vw, 22)；未迁移页面：`surface.header` |
| 响应式 | <640 动作换行全宽（数据汇总的年份步进器除外） |
| Do | 默认不写副标题/description（「Do not narrate the interface」） |
| Don't | 不重复票头；不把操作按钮放进票据纸正文 |

### 1.5 视图切换（下划线标签）

| 项 | 规范 |
| --- | --- |
| 尺寸 | 每项 ≥44×44（Android ≥48），间距 16，字 14/500 |
| 状态 | 当前项 600 + 2px `border.rule` 下划线 + `text.default`；其余 `text.muted`；悬停 `text.default` |
| 语义 | 按钮组 `role="group"` + `aria-pressed`，或链接组 + `aria-current`；没有 tabpanel 协议时不用 `role=tab` |
| Don't | 不在已迁移页面内容区再用玻璃胶囊分段（`.settings-tabs` 仅保留在未迁移局部控件） |

---

## 2. 按钮

| 变体 | 外观（已迁移页面，`radius.control-editorial` 10） | 用途 |
| --- | --- | --- |
| Primary | `brand.primary` 实底 + 1px 同色边 + `brand.on-primary` 字；悬停 `brand.primary-hover` | 每个视图最多一个主操作 |
| Secondary | 透明底 + 1px `border.control` + `text.default`；悬停 `surface.muted` | 次要操作 |
| Text | 无底无框，`brand.primary` 字；悬停下划线 | 「查看全部 →」「添加备注」类轻链接 |
| Danger | `status.error` 文字（或确认对话框里的危险主按钮） | 放在「更多」菜单或分组末尾，必须二次确认 |
| Compact | 32 高、13 字 | 只用于表格行与分页 |
| Icon | 圆形 44（`AnchoredPanel` 触发器），必须有中文可访问名称 | 分享、菜单 |
| Glass | 顶部条、地图浮层、弹层内的按钮保留 Liquid Glass | 交互层，不在数据内容区 |

| 项 | 规范 |
| --- | --- |
| 尺寸 | 高 44（Android 48），内边距 8×16（Primary）/ 8×14（Secondary），字 14/600，图标与文字间距 8 |
| 状态 | 默认 / 悬停（仅指针设备）/ 按下 / 焦点（2px 环 + 3px 偏移）/ 禁用（`opacity.disabled-button` 45%）/ 忙碌（禁用 + `aria-busy`，文字改为进行时） |
| 阴影 | 无（`elevation.level-0`） |
| Do | 显式 `type`；导航用链接不用按钮；异步动作期间防重复提交 |
| Don't | 不嵌套交互元素；不在一个视图放两个实心主按钮；不用颜色作为唯一的危险提示 |

截图：页头里的 Primary/Secondary 见 [`activities-768x1024-light`](../reference/screenshots/activities-768x1024-light.jpg)；空态里的 Primary 见 [`state-empty-activities-390x844-light`](../reference/screenshots/state-empty-activities-390x844-light.jpg)。

---

## 3. 卡片与票据纸

Editorial Receipt 用「线 + 对齐」代替卡片。卡片只给真实的分组、交互边界或状态。

| 构件 | 规范 | 截图 |
| --- | --- | --- |
| 票据纸 ReceiptSurface `sheet` | `surface.paper` 底、1px `receipt.edge`、`elevation.sheet`、顶部圆角 `radius.receipt-sheet`；可选锯齿底边（18×10）与左侧装订孔（≥1280）；内边距 `spacing.receipt-sheet-pad` | [数据汇总](../reference/screenshots/dashboard-1440x900-light.jpg) |
| 票井 ReceiptSurface `well` | `surface.well` 底、`radius.well`，用于图表槽、地图槽、累计条 | 同上（ALL-TIME 累计条） |
| 章节头 ReceiptSection | 等宽大写双语眉题（`01 · TOTAL MILEAGE · 核销里程`，`eyebrow-mono` + `brand.primary`）+ 中文 h2/h3 + 右侧元信息或动作 | 同上 |
| 撕裂线 PerforatedDivider | 2px 虚线 `receipt.perforation` + 两侧半圆缺口（`--perforation-notch` 24，<640 18，缺口色 = 桌面色） | [跑步记录](../reference/screenshots/activities-768x1024-light.jpg) |
| 点线引导 LedgerRow | 左中文项名 + 中间 2px dotted `receipt.leader` + 右等宽数值与单位；缺失值 `—` + 读屏说明 | [跑步详情](../reference/screenshots/activity-detail-1440x900-light.jpg) |
| 印章 Stamp | `badge` 方框等宽状态章（`64%`、`DONE`、`2026 进行中 · 截至 10.20`）；`seal` 倾斜双环圆印仅分享图 | [趋势图右上](../reference/screenshots/components/punch-chart-1440-light.jpg) |
| 操作页分组 | 2px 节线 + 标题 + 表单；无纸面装饰 | [设置](../reference/screenshots/components/settings-form-1440-light.jpg) |

- Do：主区块（主数字、趋势、地理）用 2px 节线开头，次级分组用 1px 发丝线或留白。
- Don't：卡片套卡片；把一组指标拆成零碎小框；给每个小组件贴锯齿/缺口；在纸面上用玻璃。

---

## 4. 表单

![设置表单](../reference/screenshots/components/settings-form-1440-light.jpg)
![设置表单 手机](../reference/screenshots/components/settings-form-390-light.jpg)

| 控件 | 规范 |
| --- | --- |
| 文本框 | Web `.text-field` 36 高（brand.md §6.3 目标 44；触屏 48、字 16），圆角 `radius.field` 10，1px 描边（已迁移页面 `border.control`），聚焦 `control.accent` 边框 + 3px 光晕，`aria-invalid` 时 `status.error` |
| 文本域 | 最小 88 高，只纵向拉伸 |
| 选择 | 原生 select（触屏保留原生），桌面可增强为玻璃弹出菜单 |
| 日期 / 月份 | DatePicker：原生输入 + 弹出日历（方向键按日/周，PageUp/Down 按月，Esc 回触发器）；月份模式 3×4 |
| 时间 | TimePicker：24 小时文本输入 + 时/分双滚轮弹层（实底，不用玻璃） |
| 开关 | 立即生效的布尔值：`role="switch"` + `aria-checked`；轨道 64×28、滑块 36×24、触控高 44 |
| 复选 / 单选 | 原生控件，强调色 `brand.primary`；单选组用 fieldset/legend |
| 文件选择 | 虚线框 + 标题 + 提示 + 已选文件信息；拖入态；禁用 50% |
| 底部保存条 SaveBar | 只在有未保存修改/保存中/有结果时出现；吸底避让 `--bottom-chrome`；提交按钮 `type="submit"`；状态 `role="status"`，错误 `role="alert"` |

- 标签永远可见（不用占位符代替标签）；帮助与错误通过 `aria-describedby` 关联；失败保留输入。
- 单位用等宽后缀（`km`）。
- Don't：只用红色表示错误；保存失败清空字段；把需要草稿 + 保存的设置做成立即写入的开关。

---

## 5. 弹窗、弹层与抽屉

| 类型 | 规范 | 截图 |
| --- | --- | --- |
| 对话框 dialog | 原生 `<dialog>`，`radius.card` 24，`surface.default`，遮罩 `overlay.scrim`；标题与「关闭」固定，内容区滚动；不超过视口（dvh）；打开锁滚动，关闭焦点回到触发器；进出场 `@starting-style` | [生成分享图](../reference/screenshots/state-poster-dialog-1440x900-light.jpg) |
| 海报对话框 | 宽屏左右两栏各自滚动（选项 / 9:16 预览），保存按钮在选项列底部常驻；<720 或高 ≤500 时堆叠 | [手机深色](../reference/screenshots/state-poster-dialog-390x844-dark.jpg) |
| 锚定弹层 AnchoredPanel | 原生 `popover="auto"`，宽 320（不超视口），玻璃 `rn-glass-menu`，从触发控件展开（`motion.duration.popover-enter` 380 回弹）/收回（220）；空间不够翻到上方 | 顶部条进度环、头像菜单 |
| 下拉菜单 | 选项 `.rn-menu-option` + 跟随指针的玻璃滑块 | — |
| 底部抽屉 | 仅「一起跑步」页手机宽度的 `TogetherRecordSheet`（原生 dialog 贴底，顶部圆角 `radius.receipt-sheet`，最高 78dvh） | — |

- Escape、点外部、关闭按钮都能关；失败保留草稿；删除等危险操作二次确认。
- Don't：靠 z-index 修顶层问题（dialog/popover 在 top layer）；为可在页面内完成的操作开弹窗。

---

## 6. 列表与表格

![时间线](../reference/screenshots/components/activity-timeline-1440-light.jpg)
![预览栏](../reference/screenshots/components/activity-preview-1440-light.jpg)

| 构件 | 规范 |
| --- | --- |
| 账页列表 ActivityTimeline | 列头（日期 / 路线 / 标题 / 距离 / 用时 / 配速，12px muted）→ 按月分组：等宽月份（20/700）+ 右侧月合计 → 行：左日期列（日、星期）、路线缩略图 56×44、标题 16/600 + 副行 12、右侧等宽数字右对齐，单位 `brand.primary` |
| 行 | 高 ≥56（Web）/ ≥64（触屏），发丝线分隔，整行是一个链接；编辑模式下复选框与「编辑/删除」在链接外 |
| 预览栏（≥1024） | 左栏 26rem 列表 + 右栏吸顶预览（标题、日期、地图、指标、操作）；选中项写入 URL `?id=`，上下方向键换选中 |
| 数据表 | 原生 table：caption、列头 scope、缺失值 `—`；横向滚动只在容器内并有 `role="region"` + 中文名 |
| 分页 | `limit/offset/total`；上一页 / 第 n 页 / 下一页；小按钮 32 高 |

- 手机：只有列表，点击进入详情（[390 截图](../reference/screenshots/components/activity-timeline-390-light.jpg)）。
- Don't：卡片整体链接里嵌按钮；「全选」扩展到未加载的数据；旧响应覆盖新筛选。

---

## 7. 图表

![打卡柱状图 浅](../reference/screenshots/components/punch-chart-1440-light.jpg)
![打卡柱状图 深](../reference/screenshots/components/punch-chart-1440-dark.jpg)
![打卡柱状图 手机](../reference/screenshots/components/punch-chart-390-light.jpg)

| 规则 | 规范 |
| --- | --- |
| 柱 | 直角、≤28 宽、`brand.primary`；数值印在柱顶（等宽）；不画网格线与纵轴，保留基线 |
| 打卡分格 PunchChart | 月视图每列最多 10 格、周视图 8 格；峰值列 `chart.peak`（浅色加 1px 墨边）；进行中周期斜纹封顶；无数据虚线基准槽；配速维度切换为倒置折线（越快越高） |
| 读数条与印章 | 顶部「峰值 · 10月 110 km」读数条（聚焦/悬停实时更新）+ 年度状态章 |
| 折线 | 2px 主色；均值参考线 1px 虚线 + 等宽注记；次要量用 `surface.well` 面积 |
| 热力日历 | `chart.calendar-0..4`；选中环 `chart.calendar-ring`；<768 隐藏全年视图 |
| 每公里配速条 | 横向印刷条，`brand.primary`，等宽配速 |
| 进度 | 4px 直条 + 2px 竖刻度（按日期应达到的位置）；**不用环形进度**（顶部条 28px 进度环是唯一例外，装饰性） |
| 无障碍 | 图表容器 `role="img"` + 中文结论 `aria-label`；下方 `<details>` 完整数据表；缺失值 `—` + 说明 |

- 数据只来自服务端聚合；客户端不重算距离/配速。
- Don't：彩色渐变柱；多个峰值标记；只靠颜色区分序列。

目标账目（GoalOverview）：≥1024 四栏（YTD/MTD/WTD/STRK 等宽代号、完成度章、4px 直条 + 应到位置竖线、虚线竖分栏），手机按周 → 连续 → 月 → 年纵排：

![目标](../reference/screenshots/components/goal-overview-1440-light.jpg)
![目标 手机](../reference/screenshots/components/goal-overview-390-light.jpg)

个人记录横幅（RecordsBanner）：5K / 10K / 累计三栏，等宽类别标签、大数字、人话说明、进步轨道：

![个人记录横幅](../reference/screenshots/components/records-banner-1440-light.jpg)

---

## 8. 地图

![跑步详情地图](../reference/screenshots/activity-detail-1440x900-light.jpg)

| 项 | 规范 |
| --- | --- |
| 本地优先 | 先画本地背景（`color.map.local-background`）与轨迹，外部底图（OpenFreeMap positron/dark/liberty）在本地业务层之下按需加载；失败、超时、关闭都**不阻断轨迹**，显示「底图暂不可用，轨迹仍可查看 · 重试底图」 |
| 路线 | `color.map.route`，线宽 4，圆头圆角；点半径 5 |
| 起终点 | 28 圆形标记，2px 白边：起「起」（路线色）、终「终」（#bd4d29）；读屏名「路线起点 / 终点」 |
| 足迹 | 6 色轮换（`color.map.footprint-route-*`），线宽 3、80% 不透明，背后 5px 衬线；选中轨迹加辉光与 9px 衬线；热力 5 档 `color.map.heat-*` |
| 浮层控件 | 底图（图层）、动态回放、缩放、定位：Liquid Glass（`[data-glass-overlay]`），圆形或胶囊 44 |
| 外框 | 地图是主体时不加卡片：4px 圆角细框（`radius.sheet`） |
| 主题 | 切换外观只改 paint 属性，保留相机与选择 |
| 隐私 | 轨迹数据不进入任何第三方请求；分享图与外部地图链接不含坐标 |

样式与配色的机器可读版本见 [`../assets/maps/`](../assets/maps/)。

---

## 9. 运动记录（实时记录流）

![准备开跑 手机](../reference/screenshots/record-390x844-light.jpg)
![准备开跑 桌面](../reference/screenshots/record-1440x900-light.jpg)

| 状态 | 规范 |
| --- | --- |
| 准备开跑 | 页头 + 「PRE-RUN CHECK · 准备开跑」章节：定位精度大字、点线引导（定位方式 / 网络与同步 / 可见性）、提示、单一主操作「开始跑步」（拇指区，满宽） |
| 记录中 | `surface.recording` / `text.recording` 全墨色高对比（15.7 / 16.6:1）；主距离 `typography.size.rec-hero`（≤136），用时/配速 52；状态一行纯文字（● 记录中 · GPS ±6 m · 离线）；**不显示地图**、不显示底部标签栏；单一 76 主按钮「暂停」 |
| 暂停 | 「继续」+「结束」；结束需长按 + 单击确认兜底 |
| 待上传 | 「已保存在本机，联网后自动上传一次」状态条；本机预览数字注明以服务端计算为准 |

- 颜色不承担含义（户外强光）；所有数字等宽。
- Web/Capacitor 版本是浏览器前台定位；后台持续记录由原生 Android 客户端负责（页面里已有提示）。

---

## 10. 分享海报

![生成分享图](../reference/screenshots/state-poster-dialog-1440x900-light.jpg)

| 项 | 规范 |
| --- | --- |
| 画布 | 9:16（1080×1920），像素坐标排版；字重仍只用 400/500/600/700 |
| 版式 | 带足迹：经典足迹（黄色页头 + 规整网格）、极简画廊；不含轨迹：大字里程、跑步票根（存根 + 条码）、半马勋章。年度回顾的 C 款存根是品牌母版（`lib/share/recap-render.ts`） |
| 外观 | 跟随网站 / 日间 / 夜间；海报用固定主题令牌（`[data-poster-theme]`），不跟随页面切换 |
| 票据元素 | 全部允许（黄票头、打孔、点线、锯齿、印章、英文编号眉题） |
| 隐私 | 不含精确坐标与起终点；身心健康数据永不出现 |
| 输出 | PNG 下载 + 可选系统分享 |

- Do：原生端复用同一版式与令牌，生成结果应与 Web 同一数据的海报视觉一致。
- Don't：为每端重新设计海报；在海报里加入未来的私人字段。

---

## 11. 空、加载、错误与成功

![空状态](../reference/screenshots/state-empty-activities-1440x900-light.jpg)
![错误](../reference/screenshots/components/feedback-error-1440-light.jpg)
![加载](../reference/screenshots/state-loading-dashboard-1440x900-light.jpg)

| 状态 | 规范 |
| --- | --- |
| 初次加载 | 页面骨架 PageSkeleton（`aria-busy`）；区块内保留节线 + 灰条，主数字位 `—`；预留高度，数据到达不跳动；减少动态效果时停止呼吸动画 |
| 刷新 | 保留旧内容（可降到 60% 不透明度），不再用骨架覆盖 |
| 空 | 区块内一句话 + 一个动作（「还没有可显示的足迹」+「导入 GPX 或查看运动记录」）；不画插画；有效零值写 0，未知写 `—` |
| 错误 | 只影响该区块：FeedbackState `error`（`role="alert"`）+ 原因 + 「重试」（只重试安全的读取）；其他区块保持已加载内容；401 清空私人状态并跳转登录 |
| 成功 | `role="status"` 文字，6 秒后由调用方清除 |
| 状态条 | 3px 左边线（`border.status-strip`）+ soft 底 + 图标 + 一句可操作文字（离线缓存、待上传） |

FeedbackState 外观：16 内边距、1px `border.default`、圆角 10、`surface.muted` 底，图标 20（`✓ / ! / –` 或转圈），标题 500；错误态用 `status.error*`。

---

## 12. Toast / Snackbar

**Web 现状没有 Toast 组件**（`docs/design-system/components.md`「B/C/D」：无当前必需用例，不为齐名单实现）。临时反馈用就地的 `role="status"` 文字（SaveBar 的保存结果）或区块级 FeedbackState。

跨端约定：

- 只有「操作已完成、无需用户处理、离开当前位置仍需告知」的反馈才用 Snackbar/Toast（如「已导出视频」「已复制链接」）；最多一个动作（「撤销」「查看」）。
- 错误、需要处理的问题、表单校验 **不用** Toast，留在出问题的位置。
- 样式：`surface.default`（深色 #33312f）+ `text.default`，圆角 `radius.control-editorial`，动作用 `brand.primary` 文字；位于底部导航之上并避让键盘。
- Android 用 Material 3 `Snackbar`（见 cross-platform.md）；Web 如需新增，先在 `docs/design-system` 走组件流程。
