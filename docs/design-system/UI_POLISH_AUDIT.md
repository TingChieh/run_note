# RunNote 视觉完成度审计（item 195，2026-12-01）

基线 `main @ eb909e6f1ddd42c8aa92a4098de0e5bf11407019`，取代旧草稿 PR #185。问题和严重度集中在 [AUDIT_ISSUES](AUDIT_ISSUES.md)，移动端见 [MOBILE_UX_AUDIT](MOBILE_UX_AUDIT.md)，交互与状态见 [INTERACTION_AUDIT](INTERACTION_AUDIT.md)。对照的规范是 [README](README.md)、[brand](brand.md)、[tokens](tokens.md)、[components](components.md)、[patterns](patterns.md)。

## 1. 方法与环境

| 项 | 实际情况 |
| --- | --- |
| 浏览器 | 本机 Google Chrome 158（Playwright 1.65 `channel: 'chrome'`，headless）。**没有运行** WebKit/Safari、Firefox、Android/iOS 真机或 WebView |
| 前端 | 矩阵扫描：`vite dev`，截图右下角会出现开发专用的「玻璃调节 DEV」按钮，生产没有。交互、状态和专项检查：`vite build` 后 `scripts/start-node-local.mjs` 的 adapter-node 产物 |
| 数据 | `frontend/tests/fixtures/ui-api.mjs` 合成 API，加审计脚本里的 `page.route()`：2 条活动（有/无轨迹）、1 条常跑路线、0/1/2/45 条记录和长标题变体；合成站主、成员 `member_one`、匿名三种身份。外部网络全部 `abort()`，底图失败后降级为本地背景 |
| 不碰 | 真实后端、PostGIS、开发库、生产环境、真实 AI 供应商 |
| 审计脚本 | 只放在未提交的 `frontend/tests/ui/_audit195/`（sweep / interact / states / verify*），不进 PR。摘要见 [INTERACTION_AUDIT §5](INTERACTION_AUDIT.md#5-复现脚本摘要) |

每次访问记录：最终 URL 与状态码、`h1`、`main` 数量、文档水平溢出（`scrollWidth - innerWidth`）、伸出视口且没有被滚动容器裁切的元素、交互控件尺寸（<44px）、无名称控件、英文可访问名称、重复 `id`、缺少 `alt` 的图片、标题层级跳跃、控制台与 `pageerror`。

## 2. 路由清单（按 `src/routes/**/+page.svelte` 与 `+page.server.ts` 枚举）

49 个 `+page.svelte`，另有 4 个只有重定向的入口（`/activities/wall`、`/workspace`、`/workspace/activities/wall`、`/p/[username]/activities/wall`），以及旧 `/login`、`/register` 和未知路径。动态参数使用合成 ID。

| 身份 | 访问的入口（每个入口 × 4 视口 × 浅/深 = 8 次） | 结果 |
| --- | --- | --- |
| 站主（41） | `/`、`/dashboard`→`/`、`/activities`、`/activities/[有轨迹]`、`/activities/[无轨迹]`、`/activities/[服务端404]`、`/activities/record`、`/activities/shoes`→`/settings/shoes`、`/activities/wall`→`/activities`、`/footprints`、`/footprints/exploration`、`/routes`、`/routes/[id]`、`/records`、`/ai`、`/wellbeing`、`/together`、`/settings`、`/settings/preferences`、`/settings/shoes`、`/settings/site`、`/admin`、`/admin/users`、`/privacy`、`/shared/[token]`、`/public/activities/[id]`（含 404）、`/workspace`→`/workspace/dashboard`、`/workspace/dashboard`、`/p/runner`→`/p/runner/dashboard`、`/p/runner/{dashboard,activities,activities/[id],footprints,records,routes,routes/[id]}`、`/p/runner/activities/wall`→列表、`/login` 404、`/register` 404、未知路径 404 | 328 次访问，0 次失败 |
| 成员（22） | `/workspace/*` 全部 19 个入口（含 `records/recap`、`records/story`、`routes/[id]`、`settings/*`、`activities/shoes`、`activities/wall` 重定向），`/settings/site` 403、`/admin/users` 403、`/p/member_one/dashboard` | 176 次，0 次失败；无权页面显示 h1「无权访问」 |
| 匿名（25） | 公开展示页、私人页（`/activities/record`、`/footprints/exploration`、`/wellbeing`、`/settings*`、`/admin/users`、`/workspace/*` 重定向到 `/admin`）、`/p/runner/*`、`/p/member_one/dashboard`、`/p/nobody/dashboard` 404 | 200 次，0 次失败 |

另有 `/admin/users/[id]/activities` 与 `/admin/users/[id]/activities/[activityId]`：本轮矩阵没有访问（需要 `readonly_*` 合成账号），由既有 `admin-readonly-activities.spec.ts` 覆盖，本轮没有重跑，属于 `未覆盖`。

## 3. 响应式与主题矩阵

| 扫描 | 视口 | 主题 | 访问次数 | 文档水平溢出 | 伸出视口元素 | `pageerror` / 非资源类控制台错误 | 每页恰好 1 个 `h1` 与 1 个 `main` | 无名称控件 / 重复 id / 无 alt / 标题跳级 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 核心（dev） | 1440×900、768×1024、390×844、320×568 | 浅、深 | 704 | 0 | 0 | 0 | 是 | 0 / 0 / 0 / 0 |
| 补充（build） | 360×800、375×812、412×915、430×932、844×390 | 浅、深 | 180（18 个重点路由） | 0 | 0 | 0 | 是 | 0 / 0 / 0 / 0 |

控制台只有两类资源错误，都是预期内的：外部底图请求被拦截（`net::ERR_FAILED`），以及 404 页面本身的 404 响应。

**矩阵截图（每张缩略图下方是 `身份_路由-视口-主题`）**

| 视口 | 浅色 | 深色 |
| --- | --- | --- |
| 1440×900 | [站主](../assets/2026-12-01-ui-polish-audit/matrix-owner-1440x900-light.jpg) · [成员](../assets/2026-12-01-ui-polish-audit/matrix-member-1440x900-light.jpg) · [匿名](../assets/2026-12-01-ui-polish-audit/matrix-anon-1440x900-light.jpg) | [站主](../assets/2026-12-01-ui-polish-audit/matrix-owner-1440x900-dark.jpg) |
| 768×1024 | [站主](../assets/2026-12-01-ui-polish-audit/matrix-owner-768x1024-light.jpg) | [站主](../assets/2026-12-01-ui-polish-audit/matrix-owner-768x1024-dark.jpg) |
| 390×844 | [站主](../assets/2026-12-01-ui-polish-audit/matrix-owner-390x844-light.jpg) · [成员](../assets/2026-12-01-ui-polish-audit/matrix-member-390x844-light.jpg) · [匿名](../assets/2026-12-01-ui-polish-audit/matrix-anon-390x844-light.jpg) | [站主](../assets/2026-12-01-ui-polish-audit/matrix-owner-390x844-dark.jpg) |
| 320×568 | [站主](../assets/2026-12-01-ui-polish-audit/matrix-owner-320x568-light.jpg) | [站主](../assets/2026-12-01-ui-polish-audit/matrix-owner-320x568-dark.jpg) |
| 360 / 375 / 412 / 430 / 844×390（浅深合并） | [360](../assets/2026-12-01-ui-polish-audit/matrix-owner-360x800-light-dark.jpg) · [375](../assets/2026-12-01-ui-polish-audit/matrix-owner-375x812-light-dark.jpg) · [412](../assets/2026-12-01-ui-polish-audit/matrix-owner-412x915-light-dark.jpg) · [430](../assets/2026-12-01-ui-polish-audit/matrix-owner-430x932-light-dark.jpg) · [横屏](../assets/2026-12-01-ui-polish-audit/matrix-owner-844x390-light-dark.jpg) | 同左 |

逐张目视检查过的是：站主 320 浅色、390 深色、768 深色三张总览图的全部页面，以及若干 1440 单页（数据汇总深色、站点设置浅色、分享图弹窗）。其余总览图只做了缩略图级浏览，结构结论以上面的自动测量为准。

## 4. 视觉核对结论

**Receipt-first 一致性（已验证（浏览器））**

- 全部私人与展示页都使用黄色页头、票据纸面、虚线分隔、等宽英文小标（`ANNUAL RECEIPT`、`RUN SUMMARY`、`ROUTE LEDGER`、`VERIFIED RECORDS`）和大数字层级。新合并的 `/privacy`、`/admin`、`/ai`、`/wellbeing` 与旧页面一致。
- 空态（`我的活动（0）`、`还没有跑过两次以上的路线`、`还没有可显示的足迹`、`还没有人加入一起跑步`）、错误态（红色反馈卡加重试）和 404（`页面不存在` + `返回数据汇总 / 返回上一页`）在浅深色、各视口下层级一致。见 [空态 320 深色](../assets/2026-12-01-ui-polish-audit/state-activities-empty-320-dark.png)、[错误态 320 浅色](../assets/2026-12-01-ui-polish-audit/state-activities-error-320-light.png)、[路线空态 1440](../assets/2026-12-01-ui-polish-audit/state-routes-empty-1440-light.png)。
- 操作型页面（设置、站点设置、用户管理、导入）以表单可用性为先，没有过度票据化。

**深色模式（已验证（浏览器））**：浅深色 704 + 180 次访问的结构结果一致。深色总览里文字、分隔线、按钮边界都清楚，没有找到只在深色出现的裁切或丢失元素。

**文字对比度（已验证（浏览器），抽样）**：1440 浅深色各 10 个路由（`/`、`/activities`、详情、`/records`、`/settings/preferences`、`/wellbeing`、`/admin/users`、`/privacy`、`/routes`、`/ai`），对每个有直接文本的可见元素，用最近的不透明祖先背景算 WCAG 对比度。没有正文低于 AA。唯一读数 4.47 来自 `<progress>` 的后备文字（不渲染），属误报。玻璃和渐变背景无法这样计算，已跳过，属于 `未覆盖`。

**长文本与溢出（已验证（浏览器））**

- 无轨迹详情（`/activities/2222…`）的 24 字标题「缺少时间的长标题记录，用于检查手机布局和质量提示」在 320/390 下换成 3 行，没有溢出（各视口 `docOverflow = 0`）。旧草稿里 84 字标题的结论本轮没有复测。
- 45 条记录的列表中，第一条长标题在列表行内单行省略：320px 下可见宽度 136px，`scrollWidth` 624px，`text-overflow: ellipsis`。完整标题在详情页。见 [45 条 + 长标题 320](../assets/2026-12-01-ui-polish-audit/state-activities-45-long-title-320-light.png)。是否改为两行截断属于 `主观看建议`（未立项）。
- 用户管理在 390px 下把长邮箱 `runner.with.a.long.email.address@example.com` 按字符断成 3 行，可读；表格在窄屏使用有名称的局部横滑区域。

**已立项的视觉问题**：[RN195-06](AUDIT_ISSUES.md#rn195-06)（强制颜色下当前导航项）、[RN195-07](AUDIT_ISSUES.md#rn195-07)（320 公开页头品牌截断）、[RN195-09](AUDIT_ISSUES.md#rn195-09)（次要控件高度）。

**令牌与样式核对（只读源码）**：触控与尺寸问题的根因都落在既有共享样式（`liquid-glass.css` 的地图控件、`app.css` 的 `.compact-switch`、`.public-header`、`.mobile-tab`），没有发现页面里硬编码颜色导致的视觉偏差。本轮没有逐个令牌比对所有页面，属于 `未覆盖`。

## 5. 主观看建议（不计入缺陷数）

- 列表长标题单行省略，可考虑两行截断（见上）。
- `/settings/site` 等页头保留了一句说明（「管理站点名称、标语、默认外观和图标。」）。按 AGENTS.md「Do not narrate the interface」可以再评估，但这属于已有文案，本轮不立项。
- 删除活动成功后回到列表，没有额外的成功提示；SvelteKit 的路由播报会读出新页面标题。是否加 toast 属于产品取舍。

## 6. 未覆盖或无法验证

- WebKit/Safari、Firefox、Android/iOS 真机、Capacitor WebView、print 样式：未运行。
- 真实后端与 PostGIS 数据下的视觉（真实轨迹密度、城市探索、足迹热力图、一起跑非空地图）：只看了合成空态和错误态；非空态依赖既有专项，本轮没有重跑。
- 真实外部底图（OpenFreeMap）加载后的视觉：外部网络被拦截，本轮只看了降级背景。
- 浏览器缩放 200%、系统字号放大：未运行。
- `/admin/users/[id]/activities*`：本轮未访问（见 §2）。
