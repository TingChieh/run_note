# RunNote 视觉完成度审计

基线 `main @ 0b20fd735b487dfee7001882e8e5f4cea2400525`，item 195，2026-11-29。已核对 [品牌](brand.md)、[令牌](tokens.md)、[组件](components.md)、[页面模式](patterns.md)及两份[历史 UI](ui-audit.md)和 [Web](web-audit.md) 审计。仅记录当前基线上可复现的缺口。问题及严重度集中在[索引](AUDIT_ISSUES.md)。

## 页面与路由

此前工作留下的浏览器探测日志记录了 49 个 `+page.svelte` 入口，桌面 1440×900 以站主会话各访问一次浅色和深色。额外在 390×844 探测公开入口、重定向入口与 404。这里的“访问”指页面导航及壳层采样，不能证明每个入口的业务成功态或每个交互均已审计；本次续审没有重新逐一人工检查所有入口。下表的 `[]` 为动态参数，实际使用本地合成账户、ID 与令牌。

| 范围 | 已访问入口 | 数据或状态边界 |
| --- | --- | --- |
| 首页与数据汇总 | `/`、`/dashboard`、`/workspace/dashboard`、`/p/[username]/dashboard` | 站主与公开、零记录；周活动和年度切换额外由专项覆盖 |
| 跑步记录与详情 | `/activities`、`/activities/[id]`、`/workspace/activities`、`/workspace/activities/[id]`、`/p/[username]/activities`、`/p/[username]/activities/[id]` | 默认列表空，详情有合成记录。另覆盖单条有轨迹、长标题、45 条分页、导入和重试 |
| 实时记录 | `/activities/record`、`/workspace/activities/record` | 准备开跑；专项覆盖暂停、结束确认与完成 |
| 足迹与城市 | `/footprints`、`/footprints/exploration`、`/workspace/footprints`、`/workspace/footprints/exploration`、`/p/[username]/footprints` | **迁移中，可能随后续 PR 变化**。默认足迹为空或城市接口缺数据；城市专项覆盖非空地图和下钻 |
| 常跑路线 | `/routes`、`/routes/[id]`、`/workspace/routes`、`/workspace/routes/[id]`、`/p/[username]/routes`、`/p/[username]/routes/[id]` | 默认 fixture 展示错误，根路径专项追加非空列表、详情、构建中、空态和错误；工作区与具名变体的成功态未单独复验 |
| 个人记录与回顾 | `/records`、`/workspace/records`、`/p/[username]/records`、`/workspace/records/recap`、`/workspace/records/story` | 回顾有月份与年度合成数据，年度故事有多城、部分年度、无轨迹和空态；分享由专项覆盖 |
| 登录与管理 | `/admin`、`/admin/users`、`/admin/users/[id]/activities`、`/admin/users/[id]/activities/[activityId]` | 匿名登录、站主入口、只读托管用户列表和详情；管理员与成员隔离由专项覆盖 |
| 设置与跑鞋 | `/settings`、`/settings/preferences`、`/settings/shoes`、`/settings/site`、`/workspace/settings`、`/workspace/settings/preferences`、`/workspace/settings/shoes`、`/activities/shoes`、`/workspace/activities/shoes` | 跑鞋旧入口重定向。表单细分组、保存栏、跑鞋弹层和成员重定向另有专项 |
| AI、身心健康与一起跑 | `/ai`、`/workspace/ai`、`/wellbeing`、`/workspace/wellbeing`、`/together` | AI 匿名只读、身心健康表单和报告、一起跑空态 |
| 分享与政策 | `/shared/[token]`、`/public/activities/[id]`、`/privacy` | 合成摘要（无共享轨迹），匿名隐私政策 |
| 重定向与 404 | `/workspace`、`/p/[username]`、`/activities/wall`、`/workspace/activities/wall`、`/p/[username]/activities/wall`；`/login`、`/register`、未知路径 | 入口跳转到各自视图。匿名请求工作区、回顾、实时记录、设置或城市探索到登录。登录旧路径与未知路径返回 404 |

## 响应式证据

此前日志包含 322 组有效去重的路由 × 视口 × 主题探测：桌面 98 组，其他 14 个视口各 16 组；另有 4 次进程中断后重跑成功。探测面为数据汇总、跑步列表和详情、足迹、回顾、年度故事、目标与隐私、身心健康。日志记录无 `pageerror` 或文档级水平溢出，不能据此排除局部裁切或未等待到的异步错误。部分路径在默认夹具展示空态或错误，成功态需看相应专项。续审重新核对了地图控件和长标题的计算样式、几何与截图；其他矩阵截图和日志属于前次工作留下的证据，并非均经续审逐张目视。截图上的「玻璃调节 DEV」来自开发运行方式。

| 视口 | 浅色数据汇总 | 深色数据汇总 |
| --- | --- | --- |
| 1440×900 | [截图](../assets/2026-11-29-ui-polish-audit/dashboard-1440x900-light.png) | [截图](../assets/2026-11-29-ui-polish-audit/dashboard-1440x900-dark.png) |
| 320×568 | [截图](../assets/2026-11-29-ui-polish-audit/dashboard-320x568-light.png) | [截图](../assets/2026-11-29-ui-polish-audit/dashboard-320x568-dark.png) |
| 360×800 | [截图](../assets/2026-11-29-ui-polish-audit/dashboard-360x800-light.png) | [截图](../assets/2026-11-29-ui-polish-audit/dashboard-360x800-dark.png) |
| 375×812 | [截图](../assets/2026-11-29-ui-polish-audit/dashboard-375x812-light.png) | [截图](../assets/2026-11-29-ui-polish-audit/dashboard-375x812-dark.png) |
| 390×844 | [截图](../assets/2026-11-29-ui-polish-audit/dashboard-390x844-light.png) | [截图](../assets/2026-11-29-ui-polish-audit/dashboard-390x844-dark.png) |
| 412×915 | [截图](../assets/2026-11-29-ui-polish-audit/dashboard-412x915-light.png) | [截图](../assets/2026-11-29-ui-polish-audit/dashboard-412x915-dark.png) |
| 430×932 | [截图](../assets/2026-11-29-ui-polish-audit/dashboard-430x932-light.png) | [截图](../assets/2026-11-29-ui-polish-audit/dashboard-430x932-dark.png) |
| 768×1024 | [截图](../assets/2026-11-29-ui-polish-audit/dashboard-768x1024-light.png) | [截图](../assets/2026-11-29-ui-polish-audit/dashboard-768x1024-dark.png) |
| 844×390 | [截图](../assets/2026-11-29-ui-polish-audit/dashboard-844x390-light.png) | [截图](../assets/2026-11-29-ui-polish-audit/dashboard-844x390-dark.png) |
| 799×900 | [截图](../assets/2026-11-29-ui-polish-audit/dashboard-799x900-light.png) | [截图](../assets/2026-11-29-ui-polish-audit/dashboard-799x900-dark.png) |
| 800×900 | [截图](../assets/2026-11-29-ui-polish-audit/dashboard-800x900-light.png) | [截图](../assets/2026-11-29-ui-polish-audit/dashboard-800x900-dark.png) |
| 1023×900 | [截图](../assets/2026-11-29-ui-polish-audit/dashboard-1023x900-light.png) | [截图](../assets/2026-11-29-ui-polish-audit/dashboard-1023x900-dark.png) |
| 1024×900 | [截图](../assets/2026-11-29-ui-polish-audit/dashboard-1024x900-light.png) | [截图](../assets/2026-11-29-ui-polish-audit/dashboard-1024x900-dark.png) |
| 1359×900 | [截图](../assets/2026-11-29-ui-polish-audit/dashboard-1359x900-light.png) | [截图](../assets/2026-11-29-ui-polish-audit/dashboard-1359x900-dark.png) |
| 1360×900 | [截图](../assets/2026-11-29-ui-polish-audit/dashboard-1360x900-light.png) | [截图](../assets/2026-11-29-ui-polish-audit/dashboard-1360x900-dark.png) |

| 重点页面 | 桌面 1440×900 | 平板 768×1024 |
| --- | --- | --- |
| 跑步列表（零记录） | [浅](../assets/2026-11-29-ui-polish-audit/activities-1440x900-light.png) · [深](../assets/2026-11-29-ui-polish-audit/activities-1440x900-dark.png) | [浅](../assets/2026-11-29-ui-polish-audit/activities-768x1024-light.png) · [深](../assets/2026-11-29-ui-polish-audit/activities-768x1024-dark.png) |
| 跑步详情（无轨迹） | [浅](../assets/2026-11-29-ui-polish-audit/activity-detail-1440x900-light.png) · [深](../assets/2026-11-29-ui-polish-audit/activity-detail-1440x900-dark.png) | [浅](../assets/2026-11-29-ui-polish-audit/activity-detail-768x1024-light.png) · [深](../assets/2026-11-29-ui-polish-audit/activity-detail-768x1024-dark.png) |
| 个人足迹（迁移中，可能随后续 PR 变化） | [浅](../assets/2026-11-29-ui-polish-audit/footprints-1440x900-light.png) · [深](../assets/2026-11-29-ui-polish-audit/footprints-1440x900-dark.png) | [浅](../assets/2026-11-29-ui-polish-audit/footprints-768x1024-light.png) · [深](../assets/2026-11-29-ui-polish-audit/footprints-768x1024-dark.png) |
| 目标与隐私 | [浅](../assets/2026-11-29-ui-polish-audit/preferences-1440x900-light.png) · [深](../assets/2026-11-29-ui-polish-audit/preferences-1440x900-dark.png) | [浅](../assets/2026-11-29-ui-polish-audit/preferences-768x1024-light.png) · [深](../assets/2026-11-29-ui-polish-audit/preferences-768x1024-dark.png) |
| 年度回顾 | [浅](../assets/2026-11-29-ui-polish-audit/recap-1440x900-light.png) · [深](../assets/2026-11-29-ui-polish-audit/recap-1440x900-dark.png) | [浅](../assets/2026-11-29-ui-polish-audit/recap-768x1024-light.png) · [深](../assets/2026-11-29-ui-polish-audit/recap-768x1024-dark.png) |
| 年度故事 | [浅](../assets/2026-11-29-ui-polish-audit/story-1440x900-light.png) · [深](../assets/2026-11-29-ui-polish-audit/story-1440x900-dark.png) | [浅](../assets/2026-11-29-ui-polish-audit/story-768x1024-light.png) · [深](../assets/2026-11-29-ui-polish-audit/story-768x1024-dark.png) |
| 身心健康 | [浅](../assets/2026-11-29-ui-polish-audit/wellbeing-1440x900-light.png) · [深](../assets/2026-11-29-ui-polish-audit/wellbeing-1440x900-dark.png) | [浅](../assets/2026-11-29-ui-polish-audit/wellbeing-768x1024-light.png) · [深](../assets/2026-11-29-ui-polish-audit/wellbeing-768x1024-dark.png) |

## 视觉核对

- 数据汇总首屏以距离和周目标建立层级。非空跑步档案有紧凑导入入口，空档案会主动展开导入。当前可重现的是空档案流程；旧 W-08 的非空首屏被导入面板占据未重现。[45 条合成活动](../assets/2026-11-29-ui-polish-audit/activities-many-long-1440-dark.png)。
- 跑步详情在手机先呈现路线、操作，再呈现指标。桌面宽屏使用票据与路线并列；320px 长标题通过换行保留，内容宽度等于容器宽度。见[移动端报告](MOBILE_UX_AUDIT.md)。
- 管理表格在 320px 宽度使用命名的局部滚动区域。常用操作按钮实测为 44px 高。设置表单与保存栏的紧凑布局、宽转窄过程由现有专项复核。
- 年度回顾与故事延续大数字、票据段落、数据注释及分享预览。日历、趋势和地图的可视化与键盘行为由专项复核；证据见[交互报告](INTERACTION_AUDIT.md)。
- 足迹及城市探索为**迁移中，可能随后续 PR 变化**。历史 W-01、W-04 的过渡样式保留在既有记录中，本轮未以迁移前后的样式差异立项。

## 未覆盖或无法验证

49 个入口的访问包含共享模板、重定向和夹具错误态。续审补验了一起跑非空数据及具名与工作区常跑路线成功、空和错误状态，具体覆盖与未覆盖见[路由矩阵](ROUTE_INTERACTION_COVERAGE.md)。遮罩叠层、长数值与长地名的变量组合，以及每页逐一测量所有令牌和控件几何，仍有缺口；真实底图与地图供应商异常未完成。合成模式中的城市、常跑路线、遗留共享接口 404 已按夹具缺口处理。浏览器矩阵首轮本地进程被终止，375px 起用新进程重测；上方计数使用有效记录并按组合去重。

未在生产、真实账号、真实数据库、Safari/Firefox 或移动真机运行。足迹页面当前证据仅适用于所列基线。
