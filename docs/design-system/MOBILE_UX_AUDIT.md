# RunNote 移动端 UX 审计（item 195，2026-12-01）

基线 `main @ eb909e6f1ddd42c8aa92a4098de0e5bf11407019`，取代旧草稿 PR #185。**所有手机结论都来自 Chrome 158 的移动视口模拟**（`isMobile: true`、`hasTouch: true`、DPR 1），不是真机。真机、WebView、系统级行为统一放在 §5「需真机」，没有当作已通过。问题编号见 [AUDIT_ISSUES](AUDIT_ISSUES.md)。

## 1. 视口与覆盖

| 视口 | 主题 | 路由数 × 身份 | 文档水平溢出 | 备注 |
| --- | --- | --- | --- | --- |
| 320×568 | 浅、深 | 41 站主 + 22 成员 + 25 匿名 | 0 | 最窄；RN195-07 只在这里出现 |
| 390×844 | 浅、深 | 同上 | 0 | 交互探索器与状态矩阵的主视口 |
| 768×1024 | 浅、深 | 同上 | 0 | <800px，仍使用底部标签栏 |
| 360×800、375×812、412×915、430×932 | 浅、深 | 18 个重点路由（站主，build） | 0 | |
| 844×390 横屏 | 浅、深 | 18 个重点路由（站主，build） | 0 | 底部标签栏、地图与回放弹窗在低高度下可用 |

重点路由：`/`、`/activities`、`/activities/[id]`、`/activities/record`、`/routes`、`/routes/[id]`、`/records`、`/footprints`、`/ai`、`/wellbeing`、`/settings`、`/settings/preferences`、`/settings/shoes`、`/admin/users`、`/privacy`、`/workspace/records/recap`、`/workspace/records/story`、`/together`。

## 2. 触控目标（≥44×44 CSS px）

每次访问都测量了所有可见的 `button`、`a[href]`、`[role=button|tab|switch|menuitem|option|radio|checkbox]`、`input`、`select`、`textarea`、`summary`。段落内的行内文字链接和视觉隐藏的原生输入（由外层 label 承担点击）除外。下表是去重并人工复核后的结果。

| 控件 | 实测 | 结论 |
| --- | --- | --- |
| 地图缩放 + / −（详情、路线、数据汇总足迹图、回放弹窗） | 32×32，上下相邻 | **[RN195-01](AUDIT_ISSUES.md#rn195-01)** |
| 回放弹窗倍速 1x/2x/5x/10x、全局视角/镜头跟随 | 44–84 × **32** | **[RN195-05](AUDIT_ISSUES.md#rn195-05)** |
| AI「会话列表」抽屉与「隐私与同意」弹窗的「关闭」 | 58×**33** | **[RN195-05](AUDIT_ISSUES.md#rn195-05)** |
| 身心健康「添加服药」弹窗的选项按钮 | 96–153 × 40 | 接近 44，记在 RN195-05 验收里 |
| 页脚「隐私政策」「GitHub」 | 48×20、64×20 | [RN195-09](AUDIT_ISSUES.md#rn195-09)（主观看建议） |
| 说明性 `summary`（统计口径、地图与隐私、展示与隐私等） | 全宽 × 23 | [RN195-09](AUDIT_ISSUES.md#rn195-09) |
| 公开页头品牌链接；年度故事拖动条 | 128×32；全宽 × 32 | [RN195-09](AUDIT_ISSUES.md#rn195-09) |
| 目标与隐私页内的「隐私政策」「账号与数据删除申请」 | 56×23、126×23 | 位于说明文字中，WCAG 行内例外；不立项 |
| 数据汇总月份打卡柱 | 23×188，柱间距 4px（中心距约 27px） | 密集图表，满足 WCAG 2.5.8 间距例外；patterns.md 允许密集日历按间距评估；不立项 |
| 身心健康「添加服药」 | 36×36，`::after` 扩到 44×44 | 合规 |
| 常跑路线卡片标题链接 | 135×29，`::after` 铺满整张卡片 | 合规 |
| AI 同意复选框 | 18×18，外层 label 326×95 | 合规 |
| 底部标签栏 5 项、页头 44px 圆形按钮、详情页「返回/分享/编辑记录/更多」、删除确认「取消/确认删除」 | ≥44 | 合规 |

## 3. 壳层、底部标签栏与安全区

- **底部标签栏**（<800px）：5 项「今天 / 记录 / 开跑 / 探索 / 我的」，每项 ≥44px。各路由的当前项正确（例如设置子页为「我的」，足迹、路线、记录、一起跑为「探索」）。标签栏不遮挡页面最后的可聚焦元素：390×844 下 Tab 走到页脚链接时没有被标签栏覆盖（`elementFromPoint` 命中自身）。
- **强制颜色**：当前项没有可见区分，见 **[RN195-06](AUDIT_ISSUES.md#rn195-06)**。
- **sticky / 安全区**：`app.css:149-155` 把 `env(safe-area-inset-*)` 与 Capacitor 注入的 `--safe-area-inset-*` 合成 `--safe-top/right/bottom/left`；底部标签栏用 `--safe-bottom/left/right` 定位（`app.css:1181-1182`），公开页头用 `--safe-top`（`app.css:1060`）。Chrome 模拟的 inset 恒为 0，所以只验证了布局没有重叠，真实刘海和手势条属于 `需真机`。
- **横屏 844×390**：18 个重点路由的页面在 390px 高度下都没有文档溢出，标签栏和页头没有重叠（结构扫描与截图）。横屏下没有打开弹窗或运行交互探索器，属于 `未覆盖`。
- **公开壳层**（匿名、`/privacy`、`/shared/*`）：顶部胶囊页头加菜单按钮；320 下品牌名截断，见 **[RN195-07](AUDIT_ISSUES.md#rn195-07)**。

## 4. 手机上的关键流程（合成环境，390×844 / 320×568）

| 流程 | 结果 | 证据 |
| --- | --- | --- |
| 列表 → 详情 → 浏览器返回 | 回到 `/activities`。返回前 `scrollY = 99`，返回后为 0，列表滚动位置没有恢复（`主观看建议`：页面数据在 `onMount` 重新读取，先回到顶部可以接受） | `states.deeplink` |
| 深链打开详情 → 页内「返回」 | 进入 `/activities`（没有历史时不会离开站点） | 同上 |
| 删除记录（320） | 「更多」→「删除记录」打开模态框，初始焦点在「取消」；Esc 关闭后焦点回到「更多」；后端 503 时弹窗内显示「暂时无法删除」且不关闭；成功后回到 `/activities`，记录数从 2 变成 1 | [确认框](../assets/2026-12-01-ui-polish-audit/state-delete-confirm-320.png) · [失败](../assets/2026-12-01-ui-polish-audit/state-delete-confirm-fail-320.png) |
| 动态回放（320） | 弹窗打开即聚焦「关闭」，焦点被限制在弹窗内，Esc 关闭并回到「动态回放」；倍速与镜头按钮偏小 | [RN195-05](AUDIT_ISSUES.md#rn195-05) |
| 分享、更多、底图菜单 | 键盘打开后第一个 Tab 进入菜单；Esc 关闭，焦点回到触发按钮；点击外部关闭 | `verify.menus` |
| 会话过期后保存 | 未保存输入丢失，部分入口不带 `next` | **[RN195-04](AUDIT_ISSUES.md#rn195-04)** |
| 管理员登录表单校验 | 空提交触发原生 `required`，焦点到邮箱；错误密码显示「邮箱或密码不正确」（`role=alert`）。`autocomplete` 为 `email` / `current-password` | [错误态](../assets/2026-12-01-ui-polish-audit/state-admin-login-error-390.png) |
| 目标输入校验 | `-5` → `aria-invalid="true"`，`aria-describedby="pref-goals-error"`，提示「每周目标请输入大于 0、最多 1 位小数的公里数（上限 100000）。」；`inputmode="decimal"` | [校验](../assets/2026-12-01-ui-polish-audit/state-goal-invalid-390.png) |

## 5. 需真机（不能由 Chrome 模拟证明，本轮未运行）

- **软键盘**：输入时底部标签栏让位（既有 `mobile-tabbar.spec.ts` 用 `focusin` 模拟覆盖，本轮没有重跑）、视觉视口缩小后滚到字段、键盘遮挡保存栏、收起键盘后焦点与布局恢复。Gboard 等输入法与中文输入组合态没有覆盖。
- **安全区**：真实刘海、手势条、三键导航下的 `env(safe-area-inset-*)`，包括录制页、保存栏、分享弹窗与标签栏的叠放。
- **Android 返回键 / Capacitor WebView**：弹窗、菜单、回放、录制中的返回优先级；WebView 中的 PNG 下载与系统分享；文件选择器。
- **触摸手势**：地图拖动和双指缩放是否抢占页面滚动；回放拖动条；身心健康拨盘拖动。
- **性能**：分享图 `toBlob` 在真机上的耗时（与 [RN195-10](AUDIT_ISSUES.md#rn195-10) 和 [RN195-03](AUDIT_ISSUES.md#rn195-03) 的时间窗口有关）、轨迹回放帧率、玻璃材质降级。
- **系统设置**：系统字号放大、显示大小、深色和高对比度（Windows 强制颜色只在 Chrome 中模拟过）、TalkBack / VoiceOver 朗读。
- **录制**：真实定位权限、弱网、前后台、锁屏恢复（`/activities/record` 只验证了「浏览器前台定位就绪」的静态呈现）。

## 6. 未覆盖

- 只在 390 上运行了交互探索器（15 个站主页面、3 个匿名页面）；320 只做了结构扫描和定点脚本（地图、回放、删除）。
- 深色模式下的交互探索器没有运行（深色只做结构扫描和截图）。
- 平板 768 横屏（1024×768）没有运行。
