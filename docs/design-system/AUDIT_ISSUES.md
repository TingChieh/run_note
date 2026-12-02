# RunNote UI 审计问题清单（item 195，2026-12-01）

- **基线**：`main @ eb909e6f1ddd42c8aa92a4098de0e5bf11407019`（Receipt-first 全站切片已合并，含 `/privacy`）。
- **取代**：旧草稿 PR #185（基线 `0b20fd73`）。旧结论只作线索，下表每一条都在 `eb909e6` 上重新复现；旧草稿的根因写错的地方已更正（见 RN195-01）。
- **环境**：本机 Chrome 158（Playwright 1.65，headless），合成 API `tests/fixtures/ui-api.mjs` 加审计脚本内的 `page.route()` 合成数据，外部网络全部拦截。矩阵截图来自 `vite dev`，交互、状态和专项检查来自 `vite build` 后的 adapter-node 产物。方法和覆盖范围见 [UI_POLISH_AUDIT](UI_POLISH_AUDIT.md)、[MOBILE_UX_AUDIT](MOBILE_UX_AUDIT.md)、[INTERACTION_AUDIT](INTERACTION_AUDIT.md)。
- **严重度**：P0 数据丢失、安全或全站阻断；P1 关键流程阻断或已保存数据受损；P2 常见流程明显受阻，或导出内容与界面说明不一致；P3 局部可用性、可访问性或呈现偏差。
- **状态标注**：`已验证（浏览器）`＝本轮在 Chrome 中实际复现；`需真机`＝Chrome 模拟不能证明；`主观看建议`＝设计取舍，非缺陷；`未覆盖`＝本轮没有运行。

## 汇总

**P0 0 · P1 0 · P2 2 · P3 8**（共 10 条；只计有复现证据的问题）。没有发现 P0/P1。最接近 P1 的是 RN195-04（会话过期时丢弃未保存输入），判为 P2 的理由见该条。

| ID | 严重度 | 状态 | 路由 | 摘要 |
| --- | --- | --- | --- | --- |
| [RN195-03](#rn195-03) | P2 | 已验证（浏览器） | `/activities` → 生成分享图 | 切换到「不含轨迹」样式后、重绘完成前，「保存 PNG」仍导出上一张**含路线**的图片 |
| [RN195-04](#rn195-04) | P2 | 已验证（浏览器） | 设置、活动编辑、身心健康等写操作 | 会话过期后保存会整页跳转登录：未保存输入丢失；21 处跳转不带 `next`，登录页对 `reason=expired` 不给任何说明 |
| [RN195-01](#rn195-01) | P3 | 已验证（浏览器） | 所有 MapLibre 地图（详情、路线、数据汇总足迹、回放） | 缩放按钮 32×32 CSS px，低于 44px |
| [RN195-02](#rn195-02) | P3 | 已验证（浏览器） | `/activities/[id]`、`/routes/[id]`、`/p/*/routes/[id]`、回放弹窗 | 缩放按钮名为 `Zoom in` / `Zoom out`，地图画布名为 `Map`（英文） |
| [RN195-05](#rn195-05) | P3 | 已验证（浏览器） | 动态回放弹窗、AI 历史会话抽屉与同意弹窗 | 手机弹窗内的紧凑按钮高 32–33px：回放倍速、镜头切换，AI 弹窗的「关闭」 |
| [RN195-06](#rn195-06) | P3 | 已验证（浏览器） | 全站导航（强制颜色模式） | 强制颜色下底部标签栏看不出当前项；顶部导航只剩 500→600 的字重差 |
| [RN195-07](#rn195-07) | P3 | 已验证（浏览器） | 公开页头（`/privacy`、`/shared/*`、`/public/*`、匿名 `/admin`） | 320px 下品牌名被截成「Run…」 |
| [RN195-08](#rn195-08) | P3 | 已验证（浏览器，合成 404） | `/activities/[id]` | 客户端读取返回 404 时显示「读取失败 + 重新读取」，页面没有 h1 |
| [RN195-09](#rn195-09) | P3 | 已验证（浏览器）／主观看建议 | 全站页脚、说明性 `<details>`、公开页头、年度故事 | 次要控件触控高度 20–32px |
| [RN195-10](#rn195-10) | P3 | 已验证（浏览器） | 测试：`route-poster.spec.ts:303` | 本机 headless Chrome 下 3/3 稳定失败（旧报告「未解释失败」）；该 spec 不在任何 CI 配置中 |

旧草稿 RN195-01、02、03 均仍存在；编号沿用，新问题从 04 起。

---

## P2

### RN195-03

**分享图：切换到不含轨迹样式后，重绘完成前仍可保存上一张含路线的图片**

- **优先级 / 状态**：P2 · 已验证（浏览器）。导出的图片与界面上的隐私提示不一致，涉及路线形状外泄，所以列为 P2。只在重绘期间出现。本机这段时间通常是几十到几百毫秒，最长约 6.7 秒（见 RN195-10）；真机上有多长属于 `需真机`。
- **路由 / 视口 / 主题 / 状态**：`/activities`（站主），1440×900 浅色；3 条合成记录，已读取本人数据，已显示「经典足迹」预览。
- **复现**：
  1. 打开 `/activities`，点「生成分享图」，等「跑步足迹分享图预览」出现，点「保存 PNG」，记下文件哈希。
  2. 推迟 `HTMLCanvasElement.prototype.toBlob` 的回调（审计脚本里加了一个 init script，回调先放进队列），以便稳定复现重绘窗口。
  3. 选「大字里程」（不含轨迹）。界面立即显示「当前样式不含轨迹」和「图片只包含统计数字，不含路线形状」。
  4. 此时「保存 PNG」仍可点，下载的文件与第 1 步哈希相同（`97b557d2…`）；放行回调后再保存，哈希变成 `3dd2e951…`。
- **截图**：[已选不含轨迹样式，预览仍含路线，保存可用](../assets/2026-12-01-ui-polish-audit/RN195-03-route-free-selected-save-enabled-1440.png)。
- **证据**：`saveEnabledDuringRender: true`，`hashDuringRender === hashRouted`，`privacyText` 已是不含路线的文案。源码：
  - [`RoutePosterDialog.svelte:73`](../../frontend/src/lib/components/RoutePosterDialog.svelte#L73)：`selectionChanged()` 发起异步 `render()`。
  - [`:113-127`](../../frontend/src/lib/components/RoutePosterDialog.svelte#L113-L127)：新 blob 完成前一直保留旧的 `image` / `blob`，只在完成后 `release()`。
  - [`:249`](../../frontend/src/lib/components/RoutePosterDialog.svelte#L249)：隐私文案跟着 `routed`（当前样式）立即变化。
  - [`:251-252`](../../frontend/src/lib/components/RoutePosterDialog.svelte#L251-L252)：「保存 PNG」只看 `!image || sampleShown || sharing`，「分享图片」只看 `sharing`。两者都不检查当前 blob 属于哪个样式。
- **根因**：`renderToken` 能防止旧任务覆盖新结果，但没有阻止等待期间使用旧 blob。按钮的可用状态与「当前 blob 对应的样式和范围」没有关联。
- **最小修复**：记一个 `renderedFor`（样式、范围、外观、数据版本），或在 `render()` 开始时置 `rendering = true`。保存和分享要求 `!rendering && renderedFor === 当前选择`；绘制失败时不能回落到旧 blob。绘制期间可沿用现有 `progress` 文案。
- **验收**：在自动化里推迟 `toBlob`，从每个带路线样式切到每个不含轨迹样式：绘制中保存和分享都不可用；完成后导出的 PNG 不含路线（哈希与旧图不同）。反向切换、连续快速切换、绘制失败、关闭再打开、浅深外观各验证一次，最终导出都与最后一次选择一致。

### RN195-04

**会话过期：写操作整页跳转登录，未保存输入丢失，多数入口不带 `next`，登录页也不说明原因**

- **优先级 / 状态**：P2 · 已验证（浏览器）。会丢失用户刚输入、尚未保存的内容（身心健康备注、活动编辑、目标）。已保存的数据不受影响，也只在会话失效时触发（过期、在别处改密码、被站主停用），所以没有判为 P1。真实会话时长与滑动续期没有核对，属于 `未覆盖`。
- **路由 / 视口 / 状态**：`/settings/preferences`、`/wellbeing`、`/activities/[id]` 编辑，390×844 浅色；站主已登录，页面打开后会话失效（审计脚本 `context.clearCookies()`，之后合成 API 对私人接口返回 401）。
- **复现**：
  1. 打开 `/wellbeing`，在备注里输入约 70 字。清掉会话 cookie，点保存：整页跳到 `/admin?reason=expired&next=%2Fwellbeing`。重新登录回到 `/wellbeing`，备注为空（`restoredNoteLength: 0`）。
  2. 打开 `/settings/preferences`，把每周目标改成 30。清掉 cookie，点保存：跳到 `/admin?reason=expired`，**不带 `next`**。登录页没有任何过期说明，登录后也回不到原页。
  3. 对照：站内链接跳到私人页时会跳到 `/admin?next=…`，并显示「请登录后继续。会话可能已过期或身份已发生变化。」
- **截图**：[目标保存后跳到无说明的登录页](../assets/2026-12-01-ui-polish-audit/RN195-04-expired-save-preferences-390.png) · [身心健康保存后](../assets/2026-12-01-ui-polish-audit/RN195-04-expired-wellbeing-save-390.png) · [对照：导航过期有说明](../assets/2026-12-01-ui-polish-audit/RN195-04-expired-navigation-390.png)。
- **证据**：
  - [`AuthForm.svelte:63-67`](../../frontend/src/lib/components/AuthForm.svelte#L63-L67) 只对 `next`、`reason=changed`、`reason=logout` 显示提示，`reason=expired` 没有分支。
  - `grep -rn "window.location.replace('/admin?reason=expired')" frontend/src` 有 21 处不带 `next`，例如 [`settings/preferences/+page.svelte:72`](../../frontend/src/routes/settings/preferences/+page.svelte#L72)、[`ActivityEditor.svelte:128`](../../frontend/src/lib/components/ActivityEditor.svelte#L128)、[`:169`](../../frontend/src/lib/components/ActivityEditor.svelte#L169)、[`ActivityActions.svelte:64`](../../frontend/src/lib/components/ActivityActions.svelte#L64)、[`shoes/ShoesPage.svelte:115`](../../frontend/src/lib/components/shoes/ShoesPage.svelte#L115)、[`RecordingWorkspace.svelte:3277`](../../frontend/src/lib/components/RecordingWorkspace.svelte#L3277)。
  - [`WellbeingDayEditor.svelte:74`](../../frontend/src/lib/components/WellbeingDayEditor.svelte#L74) 的 `fail401()` 带 `next`，但仍是 `location.replace`，草稿不保留。
- **根因**：各组件各自用 `location.replace` 处理 401，没有共享的「过期 → 保留草稿 → 带回跳地址登录」逻辑。登录页也没有处理 `reason=expired`。
- **最小修复**：
  1. 抽一个共享的 `redirectToLogin(reason, next = location.pathname + location.search)`，替换上述调用，统一带 `next`。
  2. `AuthForm` 对 `reason=expired` 显示现有的过期提示。
  3. 有草稿的表单（身心健康、活动编辑、备注、目标）在跳转前写入 `sessionStorage`，回来后恢复并提示。不能含密码；身心健康内容只留在本机，不进任何接口或日志。
- **验收**：Playwright 在三类表单中输入内容后清 cookie 再保存：跳转地址都带 `next`；登录页显示过期说明；登录后回到原页，草稿恢复，可以再次保存；不跨账号恢复（登录成其他账号时草稿丢弃）。

---

## P3

### RN195-01

**地图缩放按钮 32×32 CSS px，低于 44px 触控目标**

- **状态**：已验证（浏览器）。触屏模拟 320/360/375/390/412/430/844×390，以及 1440 桌面。
- **路由**：`/activities/[id]`、`/routes/[id]`、`/p/[username]/routes/[id]`、`/workspace/routes/[id]`；数据汇总足迹图（`/`、`/p/*/dashboard`、`/workspace/dashboard`）；动态回放弹窗。旧草稿只写了详情页，实际影响所有 MapLibre `NavigationControl`。
- **复现**：打开有轨迹的 `/activities/11111111-1111-4111-8111-111111111111`，等地图就绪，测量右上角 + / − 两个按钮的 `getBoundingClientRect()`。
- **截图**：[320 详情地图（放大按钮已聚焦）](../assets/2026-12-01-ui-polish-audit/RN195-01-detail-zoom-320.png) · [回放弹窗](../assets/2026-12-01-ui-polish-audit/RN195-05-replay-dialog-320.png)。
- **证据**：全部视口实测 `w: 32, h: 32`，两按钮上下相邻，中间没有间距。
- **根因（更正旧草稿）**：尺寸不是 MapLibre 默认 CSS（默认 29px），而是项目的玻璃样式 [`liquid-glass.css:117-120`](../../frontend/src/lib/styles/liquid-glass.css#L117-L120)（容器 `width: calc(2rem + 2px)`）和 [`:139-145`](../../frontend/src/lib/styles/liquid-glass.css#L139-L145)（按钮 `flex: 0 0 2rem; height: 2rem`）。
- **最小修复**：在 `(pointer: coarse)` 下把这两处的 `2rem` 改为 `2.75rem`（容器宽度相应改为 `calc(2.75rem + 2px)`），桌面保持紧凑。再检查与「图层」「动态回放」「定位」浮层的间距。
- **验收**：320、390、844×390 触屏下两个按钮都 ≥44×44，与其他浮层和署名不重叠；聚焦环完整；浅深色截图无回归。

### RN195-02

**中文页面的缩放按钮和地图画布使用英文可访问名称**

- **状态**：已验证（浏览器）。
- **路由**：`/activities/[id]`、`/routes/[id]`、`/p/*/routes/[id]`、`/workspace/routes/[id]`、动态回放弹窗。数据汇总足迹图和城市探索已经是中文（「放大地图」「缩小地图」）。
- **复现**：打开有轨迹的详情页，Tab 到地图。依次读到画布 `Map`、按钮 `Zoom in`、`Zoom out`（`aria-label` 与 `title` 都是英文，悬停提示也是英文）。
- **证据**：探测结果 `{cls: 'maplibregl-canvas', name: 'Map'}`、`{name: 'Zoom in', title: 'Zoom in'}`。[`RouteMap.svelte:114-122`](../../frontend/src/lib/components/RouteMap.svelte#L114-L122) 与 [`ReplayPlayer.svelte:96-103`](../../frontend/src/lib/components/ReplayPlayer.svelte#L96-L103) 创建 `Map` 时没有传 `locale`；[`ExplorationMap.svelte:496-503`](../../frontend/src/lib/components/ExplorationMap.svelte#L496-L503)、[`FootprintMap.svelte:651-653`](../../frontend/src/lib/components/FootprintMap.svelte#L651-L653) 已经传了。
- **最小修复**：把现有 `locale` 对象（`NavigationControl.ZoomIn/ZoomOut`、`Map.Title`）提到 `lib/map/` 共用，`RouteMap` 和 `ReplayPlayer` 也传入。`Map.Title` 用「跑步路线地图」「回放地图」。
- **验收**：`ariaSnapshot()` 显示中文名称；浅深色下 Tab 依次到达画布和两个按钮，Enter/Space 能缩放。

### RN195-05

**手机弹窗内的紧凑按钮高 32–33px（回放倍速和镜头切换、AI 弹窗「关闭」）**

- **状态**：已验证（浏览器），320×568 与 390×844 触屏。
- **路由 / 状态**：`/activities/[id]` → 「动态回放」弹窗打开、轨迹已加载；`/ai` → 「会话列表」抽屉、「隐私与同意」弹窗（390×844）。
- **证据**：`1x 44×32`、`2x 44×32`、`5x 44×32`、`10x 52×32`、`全局视角 84×32`、`镜头跟随 84×32`；同一弹窗里的「播放」「重新播放」「导出视频」「关闭」都是 44px 高。[`ReplayPlayer.svelte:246-256`](../../frontend/src/lib/components/ReplayPlayer.svelte#L246-L256) 使用 `.mode-switch.compact-switch`，[`app.css:2770-2772`](../../frontend/src/app.css#L2770-L2772) 定义 `min-height: 2rem`。AI 弹窗「关闭」实测 58×33：[`AssistantWorkbench.svelte:1313`](../../frontend/src/lib/components/ai/AssistantWorkbench.svelte#L1313) 用 `.button-secondary.button-compact`。[`app.css:3329-3331`](../../frontend/src/app.css#L3329-L3331) 在 editorial 页面把它提到 44px，但用 `:where(:not([data-glass-overlay] *))` 排除了弹窗，所以弹窗里回落到 [`app.css:2737-2741`](../../frontend/src/app.css#L2737-L2741) 的 `2rem`。
- **截图**：[回放弹窗 320](../assets/2026-12-01-ui-polish-audit/RN195-05-replay-dialog-320.png)。
- **根因**：`.compact-switch` 和 `.button-compact` 是为桌面工具栏设计的紧凑尺寸（见 components.md「玻璃分段」）。44px 的手机提升规则没有覆盖弹窗。
- **最小修复**：在 `(pointer: coarse)` 下让弹窗内的 `.compact-switch > button` 与 `.button-compact` 也使用 `min-height: 2.75rem`（例如去掉 `app.css:3329` 对 `[data-glass-overlay]` 的排除，或在弹窗作用域补一条规则），不改桌面工具栏。
- **验收**：320/390 下回放的 6 个按钮和 AI 两个弹窗的「关闭」都 ≥44px 高；弹窗不出现纵向滚动以外的溢出；玻璃滑块对齐。另外，身心健康「添加服药」弹窗里的选项按钮（常规用药/按需用药、症状标签）高 40px，可以一并检查。

### RN195-06

**强制颜色模式下看不出当前导航项**

- **状态**：已验证（浏览器）。Chrome `forcedColors: 'active'`，浅色和深色。Windows 高对比度真机属于 `需真机`。
- **路由**：所有带壳层的页面。手机底部标签栏（<800px）、桌面顶部导航（≥800px）。
- **复现**：390×844 打开 `/settings/preferences`（当前项应为「我的」），或 1440×900 打开 `/activities`（当前项应为「跑步记录」），开启强制颜色。
- **截图**：[底部标签栏：强制颜色浅色 / 深色 / 正常对照](../assets/2026-12-01-ui-polish-audit/RN195-06-forced-colors-tabbar-390.png) · [顶部导航](../assets/2026-12-01-ui-polish-audit/RN195-06-forced-colors-topnav-1440.png)。
- **证据（computed style）**：底部标签栏当前项与其他项只差 `background-color`（Canvas 对透明，而底色本身就是 Canvas），颜色、边框、字重、轮廓完全相同。顶部导航当前项只是 `font-weight 600` 对 `500`。[`app.css:1251-1254`](../../frontend/src/app.css#L1251-L1254) 只用背景表示当前项；强制颜色块 [`app.css:1278`](../../frontend/src/app.css#L1278) 与 [`app.css:3195`](../../frontend/src/app.css#L3195) 处理了 `.underline-tabs` 和页头按钮，没有处理 `.mobile-tab[aria-current]` 和 `.nav-link[aria-current]`（[`app.css:1592`](../../frontend/src/app.css#L1592)、[`liquid-glass-controls.css:6`](../../frontend/src/lib/styles/liquid-glass-controls.css#L6)）。`aria-current` 仍然存在，屏幕阅读器不受影响。
- **最小修复**：在现有 `@media (forced-colors: active)` 块里给 `.mobile-tab[aria-current]` 和 `.nav-link[aria-current='page']` 加 `outline: 2px solid Highlight`，或改用 `forced-color-adjust: none` 加 `Highlight` / `HighlightText` 填充，与 `.underline-tabs` 的处理一致。
- **验收**：强制颜色浅深色下，手机和桌面截图都能一眼看出当前项；非强制颜色截图无变化。

### RN195-07

**公开页头在 320px 把品牌名截成「Run…」**

- **状态**：已验证（浏览器）。320×568 截断；360 及以上完整。
- **路由**：`/privacy`、`/shared/[token]`、`/public/activities/[id]`，以及匿名访问 `/admin`、`/activities/record` 等落到公开壳层的页面。
- **截图**：[320 浅色（截断）与 390 深色（完整）](../assets/2026-12-01-ui-polish-audit/RN195-07-public-header-320-vs-390.png)。
- **证据**：可访问名称仍是 `link "RunNote"`（字标 `aria-hidden`），只是视觉截断。[`app.css:1068-1089`](../../frontend/src/app.css#L1068-L1089)：`.public-header` 的 `gap: var(--space-4)` 加左右 padding，再加三个 44px 按钮和 `--space-2` 间距，留给品牌的宽度约 108px；字标 32px、间距 10px 加七个字母约需 122px，`.brand-name` 用 ellipsis 截断。
- **最小修复**：在 `max-width: 359px` 下把 `.public-header` 的 `gap` 降到 `var(--space-2)`，`.public-navigation` 的 `gap` 降到 `var(--space-1)`（约多出 12px）。也可以在这个宽度下把外观切换收进菜单。不要缩小 44px 按钮。
- **验收**：320 浅深色下显示完整「RunNote」；按钮仍为 44×44；与站点自定义标题（更长的 `site.title`）一起检查截断仍然合理。

### RN195-08

**活动详情：客户端读取 404 时显示「读取失败」并提供重试，页面没有 h1**

- **状态**：已验证（浏览器，合成 404）。真实场景是 SSR 检查通过后、客户端读取前记录被删除（例如另一标签页删除，或回到已删除记录的旧页面）。
- **路由 / 视口**：`/activities/[id]`，390×844。
- **复现**：SSR 返回存在，客户端 `GET /api/v1/activities/{id}` 返回 404 `ACTIVITY_NOT_FOUND`。
- **截图**：[客户端 404](../assets/2026-12-01-ui-polish-audit/RN195-08-detail-client-404-390.png)。
- **证据**：页面文本「返回 / 读取失败 / 活动不存在 / 重新读取活动详情」，`h1` 数量为 0。服务端 404（`/activities/00000000-…-000000000404`）会正确显示 h1「页面不存在」。[`activities/[id]/+page.svelte:470-486`](../../frontend/src/routes/activities/%5Bid%5D/+page.svelte#L470-L486) 对所有错误一律显示错误卡和重试按钮。
- **最小修复**：`ActivityError.status === 404` 时显示与服务端 404 一致的「记录不存在或已删除」空态（有 h1，提供「返回跑步记录」），不显示重试；其他错误保持现状。
- **验收**：合成 404 下有 h1、没有重试按钮、有返回入口；503 下仍显示重试，并能恢复。

### RN195-09

**次要控件触控高度不足 44px**

- **状态**：已验证（浏览器，尺寸实测）；是否修改属于 `主观看建议`。这些控件在 WCAG 2.5.8（24px，或满足间距例外）下基本合规，但低于设计规范「常用控件最小高度 2.75rem」（[tokens.md](tokens.md)）的建议值。
- **证据**（手机各视口一致）：
  - 页脚「隐私政策」48×20、「GitHub」64×20：[`app.css:722-728`](../../frontend/src/app.css#L722-L728)，全站约 40 个路由。
  - 说明性 `<details><summary>` 高 23px：「统计口径与数据质量」（[`dashboard/+page.svelte:716`](../../frontend/src/routes/dashboard/+page.svelte#L716)）、「地图与隐私说明」、「展示与隐私说明」「隐私与数据最小化说明」「缓存安全与隔离说明」（`/settings/preferences`），以及 `/workspace/dashboard` 的「查看每月数据」。
  - 公开页头品牌链接 128×32；年度故事拖动条 `年度足迹进度` 高 32px（[`workspace/records/story/+page.svelte:1012`](../../frontend/src/routes/workspace/records/story/+page.svelte#L1012)）。
- **截图**：[详情页「地图与隐私说明」与页脚](../assets/2026-12-01-ui-polish-audit/RN195-09-detail-summary-footer-390.png)。
- **最小修复（建议）**：`summary` 和 `.app-footer-link` 在 `(pointer: coarse)` 下加 `min-height: 2.75rem` 和 `display: flex; align-items: center`，不改视觉字号。品牌链接与拖动条可接受现状。
- **验收**：320/390 下这些控件 ≥44px 高，页脚与说明区块的排版仍符合 Receipt 层级。

### RN195-10

**`route-poster.spec.ts:303` 在本机 headless Chrome 下稳定失败，且不在任何 CI 配置中**

- **状态**：已验证（浏览器）。这是旧草稿里「未解释的 1 个失败」，现已找到原因。
- **证据**：
  - 安静机器上（load ≈2/14 核）`--repeat-each 3`：`:303` **3/3 失败**，`:95` 1/3 失败，`:263`、`:372` 3/3 通过。高负载下整份 spec ×3 为 93 通过 9 失败。
  - 失败点都在 [`route-poster.spec.ts:316`](../../frontend/tests/ui/route-poster.spec.ts#L316)：切换版式后，5 秒内预览 `src` 没有变化。
  - 审计时给 `toBlob`、`fetch`、`requestAnimationFrame` 加了计时：慢的切换中 `canvas.toBlob` 本身用了 6706–6731 ms，快的只用 17–113 ms；期间没有任何 rAF 回调。开启 `reducedMotion: 'reduce'` 后四次切换**全部**变慢（约 6.7 s）。
  - 旁证：在慢切换等待到第 5 秒时截一次图（截图会强制出一帧），这次切换立刻完成（总计 5190 ms），之后两次切换也都只要约 170 ms。[第 5 秒截图：已选「极简画廊」，「保存 PNG」可用；预览在可视区下方，此刻 `src` 仍是旧 blob](../assets/2026-12-01-ui-polish-audit/RN195-10-poster-5s-320.png)。
  - 约 6.7 s 与 Chrome 异步 PNG 编码器的「空闲任务启动 1 s + 完成 5 s」两段超时之和吻合：页面没有在出帧时，headless Chrome 没有给出空闲时段，编码只能等超时后才强制完成。这一机制是推断，没有读 Chromium 源码确认。
  - [`playwright.ui.config.ts`](../../frontend/playwright.ui.config.ts) 与 [`playwright.ui-extended.config.ts`](../../frontend/playwright.ui-extended.config.ts)（CI 只跑这两份）的 `testMatch` 都不包含 `route-poster.spec.ts`。另外 `activity-management`、`activity-poster`、`site-settings`、`tcx`、`username`、`mifitness`、`activity-library`、`activity-cards`、`activity-metrics`、`ai-datepicker`、`popover-motion` 也都只能手动运行（AGENTS.md §9 的「特性配置」）。
- **根因**：测试用固定的 5 s 等「预览 URL 改变」。产品端缺少「绘制中」状态（与 RN195-03 同源），测试没有可等待的信号；而 `toBlob` 在无出帧时会退化到约 6.7 s。
- **最小修复**：修 RN195-03 时加 `data-rendering` / `aria-busy`，测试改为等它结束（或给该断言单独设 15 s 超时）。把 `route-poster.spec.ts` 等纯合成的特性 spec 纳入 `ui-extended` 或单独的 CI job。
- **验收**：本机安静与高负载下 `:303` 连续 5 次通过；CI 中能看到该 spec 的结果。
- **产品影响**：真机上 `toBlob` 是否也会延迟到约 7 s（尤其低端 Android WebView）属于 `需真机`。如果会，RN195-03 的窗口也会相应变长。

---

## 已复查、未立项（防止误报）

| 候选 | 结论 | 依据 |
| --- | --- | --- |
| 跳过链接被页头或侧栏遮挡 | 不成立 | 首次 Tab 后 600ms 再测，`elementFromPoint` 命中链接自身，Enter 后焦点到 `main`、`#main`（390/1440，站主/匿名，`/`、`/admin`、`/privacy`）。早先的遮挡读数是 `top` 过渡未结束时测的 |
| 常跑路线卡片链接无焦点环、高 29px | 不成立 | 链接用 `::after` 铺满整张卡（[`RouteGroupCard.svelte:104-121`](../../frontend/src/lib/components/RouteGroupCard.svelte#L104-L121)），焦点环画在卡片上 |
| 身心健康「添加服药」36×36 | 不成立 | `::after { inset: -.25rem }` 把命中区扩到 44×44（`WellbeingDayEditor.svelte:473-475`） |
| AI 同意复选框 18×18 | 不成立 | 外层 `<label>` 326×95 可点 |
| 公开品牌链接名为「R RunNote」 | 不成立 | `ariaSnapshot` 为 `link "RunNote"`，字标 `aria-hidden` |
| 跑量目标面板内 3×4 的「保存」 | 不成立 | 未编辑时 `disabled`，不在 Tab 序列里，是裁切容器内的提交按钮 |
| 删除活动失败返回「无效响应」 | 合成夹具缺口 | `installActivities` 没有实现活动 DELETE；改用正确响应后删除成功、跳回 `/activities`、记录减 1 |
| `/footprints/exploration`、`/together`、`/footprints` 非空态 | 合成夹具缺口 | 默认夹具为空或 404，本轮只看到空态和错误态；非空态由既有专项覆盖，本轮未重跑 |
| 文本对比度 | 未发现低于 AA 的正文 | 浅深色 × 10 个路由 1440 采样；只有 `<progress>` 的后备文字（不渲染）得 4.47，属误报。渐变和玻璃背景跳过，属 `未覆盖` |
