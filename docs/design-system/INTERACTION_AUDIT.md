# RunNote 交互、状态与可访问性审计（item 195，2026-12-01）

基线 `main @ eb909e6f1ddd42c8aa92a4098de0e5bf11407019`，取代旧草稿 PR #185。环境与数据见 [UI_POLISH_AUDIT §1](UI_POLISH_AUDIT.md#1-方法与环境)，问题编号见 [AUDIT_ISSUES](AUDIT_ISSUES.md)。下文「已验证」都是本轮在 Chrome 158 中由审计脚本实际执行的结果；读源码得出的结论单独标为「源码」。

## 1. 弹窗、抽屉、菜单（交互探索器）

**做法**：对每个页面先列出所有可见、可用的 `button` / `[role=button]`，逐个重新加载页面后用**键盘**（focus + Enter）激活。若出现新的 `dialog[open]`、`:popover-open`、`[role=dialog|menu|listbox]`，依次检查：初始焦点位置；立即 Esc 能否关闭、焦点是否回到触发按钮；再用键盘打开，第一个 Tab 是否进入浮层；连按 12 次 Tab 焦点是否离开（模态框应为 0）；在浮层外点击能否关闭；浮层内控件尺寸。按钮如果导致跳转或只切换 `aria-expanded`，分别记为「导航」和「展开」。退出登录、下载、系统分享、外观切换不点。

**范围**：1440×900 浅色，站主 20 个页面（`/`、`/activities`、两种详情、`/routes`、`/routes/[id]`、`/records`、`/footprints`、`/footprints/exploration`、`/ai`、`/wellbeing`、`/together`、`/settings`、`/settings/preferences`、`/settings/shoes`、`/settings/site`、`/admin/users`、`/workspace/records/recap`、`/workspace/records/story`、`/activities/record`），共 112 条按钮记录（70 个浮层、29 个展开、10 个导航）。390×844 浅色（站主 15 页、匿名 3 页）的结果见 §1.2。

### 1.1 结果（按浮层去重）

| 页面 | 触发 → 浮层 | 类型 | Esc 关闭 | 焦点回到触发器 | 首个 Tab 进入 | 模态焦点限制 | 外部点击关闭 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 全站顶栏（桌面） | 跑量目标 → 跑量目标面板 | popover | ✓ | ✓ | ✓ | 非模态 | ✓ |
| 全站顶栏（桌面） | 账户菜单 → 账户 | popover | ✓ | ✓ | ✓ | 非模态 | ✓ |
| `/activities` | 生成分享图 → 生成分享图 | 模态 | ✓ | ✓ | ✓（初始在「关闭」） | ✓ 0 次离开 | ✗（模态框，靠「关闭」/Esc，设计如此） |
| `/activities` | 编辑记录 → 编辑跑步记录 | 模态 | ✓ | ✓ | ✓（初始在首个输入） | ✓ | ✗（同上） |
| `/activities` | 本次分享图 → 生成分享图 | 模态 | ✓ | ✓ | ✓ | ✓ | ✗ |
| `/activities` | 删除记录 → 删除 1 条跑步记录？ | 模态 | ✓ | ✓ | ✓（初始在「取消」） | ✓ | ✗ |
| `/activities`、详情 | 切换底图 → 底图样式 | popover | ✓ | ✓ | ✓ | 非模态 | ✓ |
| 详情 | 分享 → 分享这次跑步 | popover | ✓ | ✓ | ✓ | 非模态 | ✓ |
| 详情 | 更多 → 更多操作 | popover | ✓ | ✓ | ✓ | 非模态 | ✓ |
| 详情 | 动态回放 → 动态回放 | 模态 | ✓ | ✓ | ✓（初始在「关闭」） | ✓ | ✗ |
| `/records` | 选择月份 → 月份选择器 | popover | ✓ | ✓ | 初始焦点已在面板内的当前月 | 非模态 | ✓ |
| `/ai` | 隐私与同意 → 隐私与数据使用同意 | 模态 | ✓ | ✓ | ✓ | ✓ | ✗ |
| `/wellbeing` | 添加服药 → 添加服药记录 | 模态 | ✓ | ✓ | ✓ | ✓ | ✗ |
| `/settings/shoes` | 添加跑鞋 / 编辑 / 退役跑鞋 / 删除跑鞋 | 模态 ×4 | ✓ | ✓ | ✓ | ✓ | ✗ |
| `/admin/users` | 新增用户 / 编辑 晨跑者 | 模态 ×2 | ✓ | ✓ | ✓ | ✓ | ✗ |
| `/workspace/records/recap` | 生成分享图 → 分享图预览 | 模态 | ✓ | ✓ | ✓ | ✓ | ✗ |
| `/workspace/records/story` | 生成海报 / 预览并保存海报 → 年度故事海报 | 模态 | ✓ | ✓ | ✓ | ✓ | ✗ |
| `/workspace/records/story` | 缩略图「打开年度故事海报高清预览」→ 同一弹窗 | 模态 | ✓ | 回到相邻的「预览并保存海报」 | ✓ | ✓ | ✗ |
| `/`、详情、`/settings`、回顾 | 自定义选择框「展开选项」→ 选项列表 | listbox | ✓ | 回到关联的 `<select>` | 选项通过方向键操作 | 非模态 | ✓ |

**结论**：没有发现 Esc 关不掉、焦点丢失或模态框焦点泄漏。年度故事缩略图的焦点回到相邻按钮，是 `StoryShareDialog.svelte:235` 的 `open(dockOpenBtn)` 有意为之，不立项。模态框不响应外部点击，与各弹窗都有「关闭」按钮的现有模式一致。浮层内的小控件只有回放弹窗的分段按钮（[RN195-05](AUDIT_ISSUES.md#rn195-05)）和地图缩放（[RN195-01](AUDIT_ISSUES.md#rn195-01)）；分享图弹窗里 13×13 的 radio 在更大的 label 内，合规。

浮层截图总览：[1440 浮层](../assets/2026-12-01-ui-polish-audit/overlays-1440-light.jpg) · [390 浮层](../assets/2026-12-01-ui-polish-audit/overlays-390-light.jpg)。

### 1.2 手机 390×844

范围：站主 15 个页面（`/activities/[id]`、`/activities`、`/`、`/routes/[id]`、`/records`、`/ai`、`/wellbeing`、`/settings/shoes`、`/settings/preferences`、`/admin/users`、`/workspace/records/recap`、`/workspace/records/story`、`/together`、`/settings/site`、`/activities/record`），匿名 3 个页面（`/admin`、`/`、`/privacy`）；34 条按钮记录（19 个浮层、9 个展开、6 个导航），1104 个 Tab 停靠点。

- 所有浮层的行为与 1440 一致：Esc 关闭；焦点回到触发器（年度故事缩略图同 1440，回到相邻按钮）；模态框焦点限制为 0 次离开；popover 首个 Tab 进入。
- 手机独有的浮层：AI「会话列表」变成模态抽屉（`历史会话`），可以 Esc 关闭，焦点回到「会话列表」。
- 弹窗在 390 下都没有横向溢出（右边距 ≥19px）。「添加服药」「添加跑鞋」「新增用户」弹窗内容超出一屏时可以内部滚动。
- 小控件：回放倍速与镜头切换（32px），AI 抽屉和同意弹窗的「关闭」（58×33），见 [RN195-05](AUDIT_ISSUES.md#rn195-05)。身心健康服药弹窗的选项按钮高 40px。
- Tab 遍历：没有真实遮挡。读到的遮挡（数据汇总「下一条运动记录」被画布挡角、身心健康拨盘中心被 `span.grip` 挡）经点击复核都是误报，见 §2。

## 2. 键盘与焦点顺序

**Tab 遍历**：每页从文档开头最多按 70 次 Tab，记录名称、焦点指示（`outline` 或 `box-shadow` 非空）和是否被遮挡（焦点元素中心和两角做 `elementFromPoint`，至少两点命中其他元素即判为遮挡）。1440 共 1299 个焦点停靠点，390 共 1104 个。

- **跳过链接**：在 `/`、`/admin`、`/privacy`（以及 Tab 遍历过的全部页面）上，第一个 Tab 都是「跳转到主要内容」。600ms 后测量位于 (16,16)、144×50，命中自身；Enter 后焦点进入 `main`，URL 变为 `#main`（390/1440，站主/匿名，`/`、`/admin`、`/privacy`）。见 [截图](../assets/2026-12-01-ui-polish-audit/a11y-skip-link-390.png)。
- **顺序**：详情页（390）依次是 地图画布 → 缩放 → 图层 → 动态回放 → 回到路线 → 重试底图 → 地图与隐私说明 → 返回 → 分享 → 编辑记录 → 更多 → 备注 → 分段数据表 → 跑鞋 → 数据质量说明 → 相关记录 → 页脚 → 底部标签栏，与视觉顺序一致。桌面 `/` 依次是 跳过链接 → 品牌 → 8 个导航 → 外观切换 → 跑量目标 → 账户菜单 → 正文；手机标签栏位于正文和页脚之后。两者都符合 DOM 顺序。
- **焦点指示**：1440 只有 15 个停靠点没有在自身上画出指示，复核后都是用其他元素画指示：常跑路线卡片链接（用 `.route-card:has(a:focus-visible)` 画在卡片上）、回顾分布图的 12 根月柱（`.hit-col:focus-visible .col-focus`）。没有真正缺失焦点指示的控件。强制颜色下焦点轮廓为系统色 2px 实线（`rgba(5,0,73,.8)` / `rgba(0,230,255,.8)`）。
- **遮挡**：复核后没有真实遮挡。数据汇总的「下一条运动记录」是 44×44 圆形按钮叠在地图上，两角露出画布，中心命中自身，点击生效；身心健康拨盘的「直接输入」中心命中自身，点击能进入输入。开发模式下页脚链接曾被「玻璃调节 DEV」遮挡，生产构建中不存在。
- **hover / pressed / disabled**：只读源码确认共享控件有对应状态（例如 `.mobile-tab:active` 缩放、`(hover: hover)` 下的悬停底色、`button:disabled`），并在 reduced-motion 下关闭缩放。浏览器里没有逐个控件测量 hover 色差，属于 `未覆盖`。

## 3. 状态矩阵

| 状态 | 路由 | 视口 / 主题 | 结果 | 证据 |
| --- | --- | --- | --- | --- |
| loading | `/activities` | 390 | 拦截列表请求 1.5s 后，页面已显示首屏数据（SSR 预读，见既有 `first-read-preload.spec.ts`）。客户端骨架屏没能截到，属于 `未覆盖` | — |
| empty（0 条） | `/activities`、`/routes`、`/`、`/records` | 320/1440 × 浅深 | 有空态文案和下一步入口（导入、查看跑步记录）；没有溢出 | [320 深色](../assets/2026-12-01-ui-polish-audit/state-activities-empty-320-dark.png) |
| 1 条 / 2 条 | 列表、详情、常跑路线 | 全部视口 | 正常；无轨迹记录显示「此活动没有路线」 | 矩阵截图 |
| 多条（45）+ 长标题 | `/activities` | 320/1440 × 浅深 | 分页正常，文档不溢出；长标题单行省略 | [45 条 320](../assets/2026-12-01-ui-polish-audit/state-activities-45-long-title-320-light.png) |
| error → retry | `/activities` | 320/1440 × 浅深 | 503 时显示「暂时无法读取，请重试」，有 `role=alert`，「重新读取活动」恢复成功 | [错误态](../assets/2026-12-01-ui-polish-audit/state-activities-error-320-light.png) |
| 客户端 404 | `/activities/[id]` | 390 | 显示为可重试的错误，没有 h1 | **[RN195-08](AUDIT_ISSUES.md#rn195-08)** |
| 服务端 404 / 403 | `/activities/[404]`、`/public/activities/[404]`、`/p/nobody/*`、成员访问 `/admin/users` | 全部 | h1「页面不存在」/「无权访问」，有返回入口 | 矩阵 |
| 破坏性确认 | 详情删除（320）；列表批量删除、退役/删除跑鞋（1440，只验证了打开 / Esc / 焦点） | 320/1440 | 都是模态确认，初始焦点在安全选项，Esc 取消并把焦点还给触发按钮。只有详情删除验证了失败和成功路径：失败时留在弹窗并提示，成功后跳转，数据减少 | [确认](../assets/2026-12-01-ui-polish-audit/state-delete-confirm-320.png) · [失败](../assets/2026-12-01-ui-polish-audit/state-delete-confirm-fail-320.png) |
| 表单校验 | `/admin` 登录、`/settings/preferences` 目标 | 390 | 见 [MOBILE_UX_AUDIT §4](MOBILE_UX_AUDIT.md#4-手机上的关键流程合成环境390844--320568)；目标错误有 `aria-invalid` 和 `aria-describedby` | [登录错误](../assets/2026-12-01-ui-polish-audit/state-admin-login-error-390.png) · [目标](../assets/2026-12-01-ui-polish-audit/state-goal-invalid-390.png) |
| toast / 状态播报 | 删除、表单错误 | 390 | 表单错误用 `role=alert`；删除成功后没有 toast，依赖页面跳转（主观看建议）。设置保存成功的反馈本轮没有单独验证（`未覆盖`） | `states.delete` |
| 会话过期（导航） | `/settings/preferences`→`/wellbeing` 等 3 组 | 390 | 跳到 `/admin?next=…`，显示「请登录后继续。会话可能已过期或身份已发生变化。」 | [截图](../assets/2026-12-01-ui-polish-audit/RN195-04-expired-navigation-390.png) |
| 会话过期（写操作） | 目标、身心健康、活动编辑 | 390 | 未保存输入丢失，部分入口不带 `next`、没有说明 | **[RN195-04](AUDIT_ISSUES.md#rn195-04)** |
| 深链 / 返回 | 详情 | 390 | 深链后页内「返回」进入列表；浏览器返回回到列表顶部 | `states.deeplink` |
| 分享图重绘中 | `/activities` 分享图 | 1440 | 旧图仍可保存 | **[RN195-03](AUDIT_ISSUES.md#rn195-03)** |
| 强制颜色 | `/`、`/activities`、详情、目标、身心健康 | 390 × 浅深 | 内容、边框、焦点可见；当前导航项不可辨 | [仪表盘](../assets/2026-12-01-ui-polish-audit/mode-forced-colors-dashboard-390-light.png) · [身心健康深色](../assets/2026-12-01-ui-polish-audit/mode-forced-colors-wellbeing-390-dark.png) · **[RN195-06](AUDIT_ISSUES.md#rn195-06)** |
| reduced-motion | 同上 | 390 × 浅深 | `document.getAnimations()` 为 0，没有超过 10ms 的过渡（同样页面在非 reduced 模式下有 `page-reveal 180ms`、`motion-enter 320ms`） | [仪表盘深色](../assets/2026-12-01-ui-polish-audit/mode-reduced-motion-dashboard-390-dark.png) |

## 4. 可访问性静态结构

- **地标与标题**：884 次扫描访问（704 + 180）中每页恰好 1 个 `main`、1 个可见 `h1`（RN195-08 的客户端 404 除外）。没有标题跳级，没有重复 `id`，没有无 `alt` 的可见图片。`<html lang="zh-CN">`。
- **名称**：没有无名称控件。英文名称只有 [RN195-02](AUDIT_ISSUES.md#rn195-02) 的地图控件。图标按钮（更多、添加、关闭）都有中文 `aria-label`。
- **ARIA 状态**：popover 触发器正确切换 `aria-expanded`，分段控件用 `aria-pressed`，导航用 `aria-current`，表单错误用 `aria-invalid` + `aria-describedby`，错误反馈有 `role=alert`。
- **屏幕阅读器**：只检查了静态结构和 `ariaSnapshot()`，**没有**用 TalkBack、VoiceOver 或 NVDA 实际朗读，不声称通过。

## 5. 复现脚本摘要

脚本放在未提交的 `frontend/tests/ui/_audit195/`，不进 PR。复现方式：先启动合成 API 和前端（`UI_API_PORT=18199 node tests/fixtures/ui-api.mjs`，以及 `vite build` 后 `INTERNAL_API_BASE_URL=http://127.0.0.1:18199 HOST=127.0.0.1 PORT=15199 node scripts/start-node-local.mjs`），再运行 `node node_modules/@playwright/test/cli.js test --config tests/ui/_audit195/audit.config.ts <sweep|interact|states|verify>`。

- `sweep`：路由 × 身份 × 视口 × 主题的结构探测与截图（环境变量 `SWEEP_ROLES`、`SWEEP_VPS`、`SWEEP_THEMES`、`SWEEP_PATHS`）。
- `interact`：§1 和 §2 的浮层探索与 Tab 遍历。
- `states`：地图控件、列表状态、会话过期、深链、表单、删除、强制颜色 / reduced-motion、对比度、分享图竞态（用 `toBlob` 延迟钩子）。
- `verify*`：针对单条结论的复核（会话过期、删除焦点、菜单焦点、跳过链接、客户端 404、身心健康草稿、强制颜色导航、遮挡误报）。

分享图竞态的钩子：在页面初始化时注入，暂存 `toBlob` 回调，`window.auditHold = true` 时排队，置回 `false` 后再逐个调用。只推迟编码结果的交付，不修改业务代码，也不改变生成的图像。

```js
const original = HTMLCanvasElement.prototype.toBlob;
window.auditHold = false; window.auditPending = [];
HTMLCanvasElement.prototype.toBlob = function (cb, ...args) {
  return original.call(this, (blob) => (window.auditHold ? window.auditPending.push(() => cb(blob)) : cb(blob)), ...args);
};
```

## 6. 既有测试的复跑

| 命令 | 环境 | 结果 |
| --- | --- | --- |
| `playwright.route-poster.config.ts --repeat-each 3`（整份 34 个用例 × 3） | 与 4 个审计浏览器并行，高负载 | 93 passed，9 failed（`:303` 3/3，`:95`、`:263`、`:372` 各 2/3），都是 5s 内预览 URL 没变 |
| 同一配置，只跑 `:303 :95 :263 :372`，`--repeat-each 3` | 负载约 2 / 14 核 | 8 passed，4 failed（`:303` 3/3，`:95` 1/3） |
| 带计时的 `:303` 副本（审计脚本，build 产物） | 同上 | 慢的切换中 `toBlob` 用 6706–6731 ms；reduced-motion 下 4/4 都慢。详见 [RN195-10](AUDIT_ISSUES.md#rn195-10) |

CI 在 `eb909e6` 的 `Checks` 运行 46682053165 全部通过，但它只跑 `playwright.ui.config.ts`（4 个分片）和 `playwright.ui-extended.config.ts`，不包含 `route-poster.spec.ts`。本轮**没有**运行 `scripts/verify.py`、`pnpm check`、`pnpm test`、`pnpm lint:style`：没有改业务代码，这些检查与审计结论无关。

## 7. 未覆盖

- 深色模式下的交互探索器；768 / 1440 以外的桌面宽度下的交互。
- 每个控件的 hover / pressed 视觉测量。
- loading 骨架屏（首屏被 SSR 预读覆盖）。
- 城市探索、足迹、一起跑的非空地图交互（合成夹具为空，依赖既有专项，本轮没有重跑）。
- `/admin/users/[id]/activities*` 只读管理页。
- WebKit、Firefox、真机、WebView、真实后端、真实屏幕阅读器、print。
