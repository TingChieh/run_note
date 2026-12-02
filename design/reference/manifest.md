# 参考截图清单

由 [`capture/capture.mjs`](capture/capture.mjs) 生成、[`capture/manifest.py`](capture/manifest.py) 渲染；不要手改，重新捕获后重新生成。

| 项 | 值 |
| --- | --- |
| 捕获时 commit | 见每张图的 `commit` 列：`b049420` × 122；`c1c31a2` × 7。各 commit 的 `frontend/src` 树哈希相同（`6da6b9b9b1cc`），即应用代码完全一致；捕获脚本的未提交改动只涉及 `design/` |
| 浏览器 | Google Chrome 158.0.8127.88 (Playwright, headless) |
| 服务 | frontend/build (adapter-node) + tests/fixtures/ui-api.mjs；端口 8391（API）/ 5391（Web） |
| 浏览器时间 | 固定 `2026-10-20T02:00:00.000Z`（Asia/Shanghai 10:00），`context.clock.setFixedTime`；时区 Asia/Shanghai，语言 zh-CN |
| 动效 | `reducedMotion: reduce`（与设计系统视觉基线一致） |
| 像素比 | 1（CSS 像素 = 图片像素） |
| 网络 | 只允许 127.0.0.1；底图（OpenFreeMap）等外部请求一律 `abort()` → 地图显示本地背景与「底图暂不可用」 |
| 数据 | 合成：`tests/fixtures/ui-api.mjs` + `tests/fixtures/activities.ts` 的 `installActivities`（2 条活动：有轨迹的「河畔晨跑」与无时间的长标题记录）+ capture.mjs 中的数据汇总补丁（汇总、日历、连续记录、目标 20/80/1000 km、趋势） |
| 身份 | `owner` = 合成站主 runner@example.com（合成密码，非真实账户）；`anon` = 未登录 |
| 格式 | JPEG（页面 q80、组件 q85），只截首屏视口（非整页） |
| dev-only overlay | 使用生产构建（adapter-node），**没有**「玻璃调节 DEV」按钮；每张图捕获时检查 `玻璃调节` 文本数量，全部为 0 |

## 已知限制

- 合成 API 的 `statistics/streaks` 用服务器真实日期计算「今天」；数据汇总页面已用固定数据覆盖，其他页面若显示「今天」以浏览器固定时间为准。
- 足迹、常跑路线、一起跑步使用合成 API 默认数据（空集合），因此显示的是空状态。
- 只覆盖 Chrome（Blink）渲染；WebKit 的磨砂玻璃回退、Firefox、Android WebView 未截。
- 首屏截图不包含页面下方内容；页面下方的关键组件另有组件裁剪图（见下）。

## 页面

| 文件 | 路由 | 视口 | 主题 | 身份 | 数据 / 状态 | 说明 | HTTP | pageerror | commit |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| [dashboard-1440x900-light.jpg](screenshots/dashboard-1440x900-light.jpg) | `/` | 1440×900 | light | owner | 合成数据（2 条活动 + 日历/目标/趋势/个人记录） | Receipt-first 数据汇总 | 200 | 0 | `b049420` |
| [dashboard-1440x900-dark.jpg](screenshots/dashboard-1440x900-dark.jpg) | `/` | 1440×900 | dark | owner | 合成数据（2 条活动 + 日历/目标/趋势/个人记录） | Receipt-first 数据汇总 | 200 | 0 | `b049420` |
| [dashboard-768x1024-light.jpg](screenshots/dashboard-768x1024-light.jpg) | `/` | 768×1024 | light | owner | 合成数据（2 条活动 + 日历/目标/趋势/个人记录） | Receipt-first 数据汇总 | 200 | 0 | `b049420` |
| [dashboard-768x1024-dark.jpg](screenshots/dashboard-768x1024-dark.jpg) | `/` | 768×1024 | dark | owner | 合成数据（2 条活动 + 日历/目标/趋势/个人记录） | Receipt-first 数据汇总 | 200 | 0 | `b049420` |
| [dashboard-390x844-light.jpg](screenshots/dashboard-390x844-light.jpg) | `/` | 390×844 | light | owner | 合成数据（2 条活动 + 日历/目标/趋势/个人记录） | Receipt-first 数据汇总 | 200 | 0 | `b049420` |
| [dashboard-390x844-dark.jpg](screenshots/dashboard-390x844-dark.jpg) | `/` | 390×844 | dark | owner | 合成数据（2 条活动 + 日历/目标/趋势/个人记录） | Receipt-first 数据汇总 | 200 | 0 | `b049420` |
| [dashboard-320x568-light.jpg](screenshots/dashboard-320x568-light.jpg) | `/` | 320×568 | light | owner | 合成数据（2 条活动 + 日历/目标/趋势/个人记录） | Receipt-first 数据汇总 | 200 | 0 | `b049420` |
| [activities-1440x900-light.jpg](screenshots/activities-1440x900-light.jpg) | `/activities` | 1440×900 | light | owner | 2 条合成活动（有/无轨迹） | 跑步记录：时间线 + ≥1024 预览栏 | 200 | 0 | `b049420` |
| [activities-1440x900-dark.jpg](screenshots/activities-1440x900-dark.jpg) | `/activities` | 1440×900 | dark | owner | 2 条合成活动（有/无轨迹） | 跑步记录：时间线 + ≥1024 预览栏 | 200 | 0 | `b049420` |
| [activities-768x1024-light.jpg](screenshots/activities-768x1024-light.jpg) | `/activities` | 768×1024 | light | owner | 2 条合成活动（有/无轨迹） | 跑步记录：时间线 + ≥1024 预览栏 | 200 | 0 | `b049420` |
| [activities-768x1024-dark.jpg](screenshots/activities-768x1024-dark.jpg) | `/activities` | 768×1024 | dark | owner | 2 条合成活动（有/无轨迹） | 跑步记录：时间线 + ≥1024 预览栏 | 200 | 0 | `b049420` |
| [activities-390x844-light.jpg](screenshots/activities-390x844-light.jpg) | `/activities` | 390×844 | light | owner | 2 条合成活动（有/无轨迹） | 跑步记录：时间线 + ≥1024 预览栏 | 200 | 0 | `b049420` |
| [activities-390x844-dark.jpg](screenshots/activities-390x844-dark.jpg) | `/activities` | 390×844 | dark | owner | 2 条合成活动（有/无轨迹） | 跑步记录：时间线 + ≥1024 预览栏 | 200 | 0 | `b049420` |
| [activities-320x568-light.jpg](screenshots/activities-320x568-light.jpg) | `/activities` | 320×568 | light | owner | 2 条合成活动（有/无轨迹） | 跑步记录：时间线 + ≥1024 预览栏 | 200 | 0 | `b049420` |
| [activity-detail-1440x900-light.jpg](screenshots/activity-detail-1440x900-light.jpg) | `/activities/11111111-1111-4111-8111-111111111111` | 1440×900 | light | owner | 有轨迹的合成活动；底图被拦截→本地背景 | 跑步详情（票据页）+ RouteMap | 200 | 0 | `b049420` |
| [activity-detail-1440x900-dark.jpg](screenshots/activity-detail-1440x900-dark.jpg) | `/activities/11111111-1111-4111-8111-111111111111` | 1440×900 | dark | owner | 有轨迹的合成活动；底图被拦截→本地背景 | 跑步详情（票据页）+ RouteMap | 200 | 0 | `b049420` |
| [activity-detail-768x1024-light.jpg](screenshots/activity-detail-768x1024-light.jpg) | `/activities/11111111-1111-4111-8111-111111111111` | 768×1024 | light | owner | 有轨迹的合成活动；底图被拦截→本地背景 | 跑步详情（票据页）+ RouteMap | 200 | 0 | `b049420` |
| [activity-detail-768x1024-dark.jpg](screenshots/activity-detail-768x1024-dark.jpg) | `/activities/11111111-1111-4111-8111-111111111111` | 768×1024 | dark | owner | 有轨迹的合成活动；底图被拦截→本地背景 | 跑步详情（票据页）+ RouteMap | 200 | 0 | `b049420` |
| [activity-detail-390x844-light.jpg](screenshots/activity-detail-390x844-light.jpg) | `/activities/11111111-1111-4111-8111-111111111111` | 390×844 | light | owner | 有轨迹的合成活动；底图被拦截→本地背景 | 跑步详情（票据页）+ RouteMap | 200 | 0 | `b049420` |
| [activity-detail-390x844-dark.jpg](screenshots/activity-detail-390x844-dark.jpg) | `/activities/11111111-1111-4111-8111-111111111111` | 390×844 | dark | owner | 有轨迹的合成活动；底图被拦截→本地背景 | 跑步详情（票据页）+ RouteMap | 200 | 0 | `b049420` |
| [activity-detail-320x568-light.jpg](screenshots/activity-detail-320x568-light.jpg) | `/activities/11111111-1111-4111-8111-111111111111` | 320×568 | light | owner | 有轨迹的合成活动；底图被拦截→本地背景 | 跑步详情（票据页）+ RouteMap | 200 | 0 | `b049420` |
| [footprints-1440x900-light.jpg](screenshots/footprints-1440x900-light.jpg) | `/footprints` | 1440×900 | light | owner | 空足迹（合成 API 默认）；底图被拦截 | 个人足迹地图 | 200 | 0 | `b049420` |
| [footprints-1440x900-dark.jpg](screenshots/footprints-1440x900-dark.jpg) | `/footprints` | 1440×900 | dark | owner | 空足迹（合成 API 默认）；底图被拦截 | 个人足迹地图 | 200 | 0 | `b049420` |
| [footprints-768x1024-light.jpg](screenshots/footprints-768x1024-light.jpg) | `/footprints` | 768×1024 | light | owner | 空足迹（合成 API 默认）；底图被拦截 | 个人足迹地图 | 200 | 0 | `b049420` |
| [footprints-768x1024-dark.jpg](screenshots/footprints-768x1024-dark.jpg) | `/footprints` | 768×1024 | dark | owner | 空足迹（合成 API 默认）；底图被拦截 | 个人足迹地图 | 200 | 0 | `b049420` |
| [footprints-390x844-light.jpg](screenshots/footprints-390x844-light.jpg) | `/footprints` | 390×844 | light | owner | 空足迹（合成 API 默认）；底图被拦截 | 个人足迹地图 | 200 | 0 | `b049420` |
| [footprints-390x844-dark.jpg](screenshots/footprints-390x844-dark.jpg) | `/footprints` | 390×844 | dark | owner | 空足迹（合成 API 默认）；底图被拦截 | 个人足迹地图 | 200 | 0 | `b049420` |
| [records-1440x900-light.jpg](screenshots/records-1440x900-light.jpg) | `/records` | 1440×900 | light | owner | 合成个人记录（22 个月） | 个人记录（RecordsBanner hero + 图表） | 200 | 0 | `b049420` |
| [records-1440x900-dark.jpg](screenshots/records-1440x900-dark.jpg) | `/records` | 1440×900 | dark | owner | 合成个人记录（22 个月） | 个人记录（RecordsBanner hero + 图表） | 200 | 0 | `b049420` |
| [records-768x1024-light.jpg](screenshots/records-768x1024-light.jpg) | `/records` | 768×1024 | light | owner | 合成个人记录（22 个月） | 个人记录（RecordsBanner hero + 图表） | 200 | 0 | `b049420` |
| [records-768x1024-dark.jpg](screenshots/records-768x1024-dark.jpg) | `/records` | 768×1024 | dark | owner | 合成个人记录（22 个月） | 个人记录（RecordsBanner hero + 图表） | 200 | 0 | `b049420` |
| [records-390x844-light.jpg](screenshots/records-390x844-light.jpg) | `/records` | 390×844 | light | owner | 合成个人记录（22 个月） | 个人记录（RecordsBanner hero + 图表） | 200 | 0 | `b049420` |
| [records-390x844-dark.jpg](screenshots/records-390x844-dark.jpg) | `/records` | 390×844 | dark | owner | 合成个人记录（22 个月） | 个人记录（RecordsBanner hero + 图表） | 200 | 0 | `b049420` |
| [recap-1440x900-light.jpg](screenshots/recap-1440x900-light.jpg) | `/workspace/records/recap?period=year&year=2025` | 1440×900 | light | owner | 合成 2025 年度报告 | 年度回顾（票据页） | 200 | 0 | `b049420` |
| [recap-1440x900-dark.jpg](screenshots/recap-1440x900-dark.jpg) | `/workspace/records/recap?period=year&year=2025` | 1440×900 | dark | owner | 合成 2025 年度报告 | 年度回顾（票据页） | 200 | 0 | `b049420` |
| [recap-768x1024-light.jpg](screenshots/recap-768x1024-light.jpg) | `/workspace/records/recap?period=year&year=2025` | 768×1024 | light | owner | 合成 2025 年度报告 | 年度回顾（票据页） | 200 | 0 | `b049420` |
| [recap-768x1024-dark.jpg](screenshots/recap-768x1024-dark.jpg) | `/workspace/records/recap?period=year&year=2025` | 768×1024 | dark | owner | 合成 2025 年度报告 | 年度回顾（票据页） | 200 | 0 | `b049420` |
| [recap-390x844-light.jpg](screenshots/recap-390x844-light.jpg) | `/workspace/records/recap?period=year&year=2025` | 390×844 | light | owner | 合成 2025 年度报告 | 年度回顾（票据页） | 200 | 0 | `b049420` |
| [recap-390x844-dark.jpg](screenshots/recap-390x844-dark.jpg) | `/workspace/records/recap?period=year&year=2025` | 390×844 | dark | owner | 合成 2025 年度报告 | 年度回顾（票据页） | 200 | 0 | `b049420` |
| [settings-1440x900-light.jpg](screenshots/settings-1440x900-light.jpg) | `/settings` | 1440×900 | light | owner | 合成站主账户 | 设置 · 账户总览（操作页） | 200 | 0 | `b049420` |
| [settings-1440x900-dark.jpg](screenshots/settings-1440x900-dark.jpg) | `/settings` | 1440×900 | dark | owner | 合成站主账户 | 设置 · 账户总览（操作页） | 200 | 0 | `b049420` |
| [settings-768x1024-light.jpg](screenshots/settings-768x1024-light.jpg) | `/settings` | 768×1024 | light | owner | 合成站主账户 | 设置 · 账户总览（操作页） | 200 | 0 | `b049420` |
| [settings-768x1024-dark.jpg](screenshots/settings-768x1024-dark.jpg) | `/settings` | 768×1024 | dark | owner | 合成站主账户 | 设置 · 账户总览（操作页） | 200 | 0 | `b049420` |
| [settings-390x844-light.jpg](screenshots/settings-390x844-light.jpg) | `/settings` | 390×844 | light | owner | 合成站主账户 | 设置 · 账户总览（操作页） | 200 | 0 | `b049420` |
| [settings-390x844-dark.jpg](screenshots/settings-390x844-dark.jpg) | `/settings` | 390×844 | dark | owner | 合成站主账户 | 设置 · 账户总览（操作页） | 200 | 0 | `b049420` |
| [admin-login-1440x900-light.jpg](screenshots/admin-login-1440x900-light.jpg) | `/admin` | 1440×900 | light | anon | 匿名 | 公开页头 + 登录表单 | 200 | 0 | `b049420` |
| [admin-login-1440x900-dark.jpg](screenshots/admin-login-1440x900-dark.jpg) | `/admin` | 1440×900 | dark | anon | 匿名 | 公开页头 + 登录表单 | 200 | 0 | `b049420` |
| [admin-login-768x1024-light.jpg](screenshots/admin-login-768x1024-light.jpg) | `/admin` | 768×1024 | light | anon | 匿名 | 公开页头 + 登录表单 | 200 | 0 | `b049420` |
| [admin-login-768x1024-dark.jpg](screenshots/admin-login-768x1024-dark.jpg) | `/admin` | 768×1024 | dark | anon | 匿名 | 公开页头 + 登录表单 | 200 | 0 | `b049420` |
| [admin-login-390x844-light.jpg](screenshots/admin-login-390x844-light.jpg) | `/admin` | 390×844 | light | anon | 匿名 | 公开页头 + 登录表单 | 200 | 0 | `b049420` |
| [admin-login-390x844-dark.jpg](screenshots/admin-login-390x844-dark.jpg) | `/admin` | 390×844 | dark | anon | 匿名 | 公开页头 + 登录表单 | 200 | 0 | `b049420` |
| [record-1440x900-light.jpg](screenshots/record-1440x900-light.jpg) | `/activities/record` | 1440×900 | light | owner | 准备开跑（无定位权限） | 沉浸式记录页（无底部标签栏） | 200 | 0 | `b049420` |
| [record-1440x900-dark.jpg](screenshots/record-1440x900-dark.jpg) | `/activities/record` | 1440×900 | dark | owner | 准备开跑（无定位权限） | 沉浸式记录页（无底部标签栏） | 200 | 0 | `b049420` |
| [record-390x844-light.jpg](screenshots/record-390x844-light.jpg) | `/activities/record` | 390×844 | light | owner | 准备开跑（无定位权限） | 沉浸式记录页（无底部标签栏） | 200 | 0 | `b049420` |
| [record-390x844-dark.jpg](screenshots/record-390x844-dark.jpg) | `/activities/record` | 390×844 | dark | owner | 准备开跑（无定位权限） | 沉浸式记录页（无底部标签栏） | 200 | 0 | `b049420` |
| [record-320x568-light.jpg](screenshots/record-320x568-light.jpg) | `/activities/record` | 320×568 | light | owner | 准备开跑（无定位权限） | 沉浸式记录页（无底部标签栏） | 200 | 0 | `b049420` |
| [routes-1440x900-light.jpg](screenshots/routes-1440x900-light.jpg) | `/routes` | 1440×900 | light | owner | 合成 API 默认数据 | 常跑路线 | 200 | 0 | `b049420` |
| [routes-1440x900-dark.jpg](screenshots/routes-1440x900-dark.jpg) | `/routes` | 1440×900 | dark | owner | 合成 API 默认数据 | 常跑路线 | 200 | 0 | `b049420` |
| [routes-390x844-light.jpg](screenshots/routes-390x844-light.jpg) | `/routes` | 390×844 | light | owner | 合成 API 默认数据 | 常跑路线 | 200 | 0 | `b049420` |
| [routes-390x844-dark.jpg](screenshots/routes-390x844-dark.jpg) | `/routes` | 390×844 | dark | owner | 合成 API 默认数据 | 常跑路线 | 200 | 0 | `b049420` |
| [preferences-1440x900-light.jpg](screenshots/preferences-1440x900-light.jpg) | `/settings/preferences` | 1440×900 | light | owner | 目标为空 | 目标与隐私（开关、SaveBar） | 200 | 0 | `b049420` |
| [preferences-1440x900-dark.jpg](screenshots/preferences-1440x900-dark.jpg) | `/settings/preferences` | 1440×900 | dark | owner | 目标为空 | 目标与隐私（开关、SaveBar） | 200 | 0 | `b049420` |
| [preferences-390x844-light.jpg](screenshots/preferences-390x844-light.jpg) | `/settings/preferences` | 390×844 | light | owner | 目标为空 | 目标与隐私（开关、SaveBar） | 200 | 0 | `b049420` |
| [preferences-390x844-dark.jpg](screenshots/preferences-390x844-dark.jpg) | `/settings/preferences` | 390×844 | dark | owner | 目标为空 | 目标与隐私（开关、SaveBar） | 200 | 0 | `b049420` |
| [admin-users-1440x900-light.jpg](screenshots/admin-users-1440x900-light.jpg) | `/admin/users` | 1440×900 | light | owner | 1 个合成账户 | 用户管理（表格/工具栏） | 200 | 0 | `b049420` |
| [admin-users-1440x900-dark.jpg](screenshots/admin-users-1440x900-dark.jpg) | `/admin/users` | 1440×900 | dark | owner | 1 个合成账户 | 用户管理（表格/工具栏） | 200 | 0 | `b049420` |
| [admin-users-390x844-light.jpg](screenshots/admin-users-390x844-light.jpg) | `/admin/users` | 390×844 | light | owner | 1 个合成账户 | 用户管理（表格/工具栏） | 200 | 0 | `b049420` |
| [admin-users-390x844-dark.jpg](screenshots/admin-users-390x844-dark.jpg) | `/admin/users` | 390×844 | dark | owner | 1 个合成账户 | 用户管理（表格/工具栏） | 200 | 0 | `b049420` |
| [ai-1440x900-light.jpg](screenshots/ai-1440x900-light.jpg) | `/ai` | 1440×900 | light | owner | 合成 AI 工作台（无供应商） | AI 助手 | 200 | 0 | `b049420` |
| [ai-1440x900-dark.jpg](screenshots/ai-1440x900-dark.jpg) | `/ai` | 1440×900 | dark | owner | 合成 AI 工作台（无供应商） | AI 助手 | 200 | 0 | `b049420` |
| [ai-390x844-light.jpg](screenshots/ai-390x844-light.jpg) | `/ai` | 390×844 | light | owner | 合成 AI 工作台（无供应商） | AI 助手 | 200 | 0 | `b049420` |
| [ai-390x844-dark.jpg](screenshots/ai-390x844-dark.jpg) | `/ai` | 390×844 | dark | owner | 合成 AI 工作台（无供应商） | AI 助手 | 200 | 0 | `b049420` |
| [together-1440x900-light.jpg](screenshots/together-1440x900-light.jpg) | `/together` | 1440×900 | light | owner | 无参与者 | 一起跑步（空） | 200 | 0 | `b049420` |
| [together-1440x900-dark.jpg](screenshots/together-1440x900-dark.jpg) | `/together` | 1440×900 | dark | owner | 无参与者 | 一起跑步（空） | 200 | 0 | `b049420` |
| [together-390x844-light.jpg](screenshots/together-390x844-light.jpg) | `/together` | 390×844 | light | owner | 无参与者 | 一起跑步（空） | 200 | 0 | `b049420` |
| [together-390x844-dark.jpg](screenshots/together-390x844-dark.jpg) | `/together` | 390×844 | dark | owner | 无参与者 | 一起跑步（空） | 200 | 0 | `b049420` |
| [privacy-1440x900-light.jpg](screenshots/privacy-1440x900-light.jpg) | `/privacy` | 1440×900 | light | anon | 匿名 | 隐私政策（长文） | 200 | 0 | `b049420` |
| [privacy-1440x900-dark.jpg](screenshots/privacy-1440x900-dark.jpg) | `/privacy` | 1440×900 | dark | anon | 匿名 | 隐私政策（长文） | 200 | 0 | `b049420` |
| [privacy-390x844-light.jpg](screenshots/privacy-390x844-light.jpg) | `/privacy` | 390×844 | light | anon | 匿名 | 隐私政策（长文） | 200 | 0 | `b049420` |
| [privacy-390x844-dark.jpg](screenshots/privacy-390x844-dark.jpg) | `/privacy` | 390×844 | dark | anon | 匿名 | 隐私政策（长文） | 200 | 0 | `b049420` |
| [shared-1440x900-light.jpg](screenshots/shared-1440x900-light.jpg) | `/shared/synthetic-token` | 1440×900 | light | anon | 合成摘要分享 | 公开分享页（公开页头） | 200 | 0 | `b049420` |
| [shared-1440x900-dark.jpg](screenshots/shared-1440x900-dark.jpg) | `/shared/synthetic-token` | 1440×900 | dark | anon | 合成摘要分享 | 公开分享页（公开页头） | 200 | 0 | `b049420` |
| [shared-390x844-light.jpg](screenshots/shared-390x844-light.jpg) | `/shared/synthetic-token` | 390×844 | light | anon | 合成摘要分享 | 公开分享页（公开页头） | 200 | 0 | `b049420` |
| [shared-390x844-dark.jpg](screenshots/shared-390x844-dark.jpg) | `/shared/synthetic-token` | 390×844 | dark | anon | 合成摘要分享 | 公开分享页（公开页头） | 200 | 0 | `b049420` |
| [state-empty-activities-1440x900-light.jpg](screenshots/state-empty-activities-1440x900-light.jpg) | `/activities` | 1440×900 | light | owner | 空：合成 API 返回 0 条活动 | 空状态 | 200 | 0 | `b049420` |
| [state-empty-activities-1440x900-dark.jpg](screenshots/state-empty-activities-1440x900-dark.jpg) | `/activities` | 1440×900 | dark | owner | 空：合成 API 返回 0 条活动 | 空状态 | 200 | 0 | `b049420` |
| [state-empty-activities-390x844-light.jpg](screenshots/state-empty-activities-390x844-light.jpg) | `/activities` | 390×844 | light | owner | 空：合成 API 返回 0 条活动 | 空状态 | 200 | 0 | `b049420` |
| [state-empty-activities-390x844-dark.jpg](screenshots/state-empty-activities-390x844-dark.jpg) | `/activities` | 390×844 | dark | owner | 空：合成 API 返回 0 条活动 | 空状态 | 200 | 0 | `b049420` |
| [state-error-activities-1440x900-light.jpg](screenshots/state-error-activities-1440x900-light.jpg) | `/activities` | 1440×900 | light | owner | 错误：活动列表 503 | 错误状态 + 重试 | 200 | 0 | `c1c31a2` |
| [state-error-activities-1440x900-dark.jpg](screenshots/state-error-activities-1440x900-dark.jpg) | `/activities` | 1440×900 | dark | owner | 错误：活动列表 503 | 错误状态 + 重试 | 200 | 0 | `c1c31a2` |
| [state-error-activities-390x844-light.jpg](screenshots/state-error-activities-390x844-light.jpg) | `/activities` | 390×844 | light | owner | 错误：活动列表 503 | 错误状态 + 重试 | 200 | 0 | `c1c31a2` |
| [state-error-activities-390x844-dark.jpg](screenshots/state-error-activities-390x844-dark.jpg) | `/activities` | 390×844 | dark | owner | 错误：活动列表 503 | 错误状态 + 重试 | 200 | 0 | `c1c31a2` |
| [state-loading-dashboard-1440x900-light.jpg](screenshots/state-loading-dashboard-1440x900-light.jpg) | `/` | 1440×900 | light | owner | 加载：统计接口挂起不返回 | 区块加载占位 | 200 | 0 | `b049420` |
| [state-loading-dashboard-1440x900-dark.jpg](screenshots/state-loading-dashboard-1440x900-dark.jpg) | `/` | 1440×900 | dark | owner | 加载：统计接口挂起不返回 | 区块加载占位 | 200 | 0 | `b049420` |
| [state-loading-dashboard-390x844-light.jpg](screenshots/state-loading-dashboard-390x844-light.jpg) | `/` | 390×844 | light | owner | 加载：统计接口挂起不返回 | 区块加载占位 | 200 | 0 | `b049420` |
| [state-loading-dashboard-390x844-dark.jpg](screenshots/state-loading-dashboard-390x844-dark.jpg) | `/` | 390×844 | dark | owner | 加载：统计接口挂起不返回 | 区块加载占位 | 200 | 0 | `b049420` |
| [state-poster-dialog-1440x900-light.jpg](screenshots/state-poster-dialog-1440x900-light.jpg) | `/activities` | 1440×900 | light | owner | 弹窗：RoutePosterDialog 打开（合成样例/本人数据） | 弹窗 + 分享海报预览 | 200 | 0 | `b049420` |
| [state-poster-dialog-1440x900-dark.jpg](screenshots/state-poster-dialog-1440x900-dark.jpg) | `/activities` | 1440×900 | dark | owner | 弹窗：RoutePosterDialog 打开（合成样例/本人数据） | 弹窗 + 分享海报预览 | 200 | 0 | `b049420` |
| [state-poster-dialog-390x844-light.jpg](screenshots/state-poster-dialog-390x844-light.jpg) | `/activities` | 390×844 | light | owner | 弹窗：RoutePosterDialog 打开（合成样例/本人数据） | 弹窗 + 分享海报预览 | 200 | 0 | `b049420` |
| [state-poster-dialog-390x844-dark.jpg](screenshots/state-poster-dialog-390x844-dark.jpg) | `/activities` | 390×844 | dark | owner | 弹窗：RoutePosterDialog 打开（合成样例/本人数据） | 弹窗 + 分享海报预览 | 200 | 0 | `b049420` |

## 组件裁剪

| 文件 | 路由 | 选择器 | 视口 | 主题 | commit |
| --- | --- | --- | --- | --- | --- |
| [components/top-navigation-1440-light.jpg](screenshots/components/top-navigation-1440-light.jpg) | `/` | `#app-navigation` | 1440×900 | light | `b049420` |
| [components/top-navigation-1440-dark.jpg](screenshots/components/top-navigation-1440-dark.jpg) | `/` | `#app-navigation` | 1440×900 | dark | `b049420` |
| [components/mobile-tabbar-390-light.jpg](screenshots/components/mobile-tabbar-390-light.jpg) | `/` | `[data-testid="mobile-tabbar"]` | 390×844 | light | `b049420` |
| [components/page-header-1440-light.jpg](screenshots/components/page-header-1440-light.jpg) | `/activities` | `.page-header` | 1440×900 | light | `b049420` |
| [components/page-header-1440-dark.jpg](screenshots/components/page-header-1440-dark.jpg) | `/activities` | `.page-header` | 1440×900 | dark | `b049420` |
| [components/page-header-390-light.jpg](screenshots/components/page-header-390-light.jpg) | `/activities` | `.page-header` | 390×844 | light | `b049420` |
| [components/goal-overview-1440-light.jpg](screenshots/components/goal-overview-1440-light.jpg) | `/` | `section.goal-overview` | 1440×900 | light | `b049420` |
| [components/goal-overview-1440-dark.jpg](screenshots/components/goal-overview-1440-dark.jpg) | `/` | `section.goal-overview` | 1440×900 | dark | `b049420` |
| [components/goal-overview-390-light.jpg](screenshots/components/goal-overview-390-light.jpg) | `/` | `section.goal-overview` | 390×844 | light | `b049420` |
| [components/punch-chart-1440-light.jpg](screenshots/components/punch-chart-1440-light.jpg) | `/` | `[data-testid="punch-chart"]` | 1440×900 | light | `b049420` |
| [components/punch-chart-1440-dark.jpg](screenshots/components/punch-chart-1440-dark.jpg) | `/` | `[data-testid="punch-chart"]` | 1440×900 | dark | `b049420` |
| [components/punch-chart-390-light.jpg](screenshots/components/punch-chart-390-light.jpg) | `/` | `[data-testid="punch-chart"]` | 390×844 | light | `b049420` |
| [components/records-banner-1440-light.jpg](screenshots/components/records-banner-1440-light.jpg) | `/` | `[data-testid="records-banner"]` | 1440×900 | light | `b049420` |
| [components/records-banner-1440-dark.jpg](screenshots/components/records-banner-1440-dark.jpg) | `/` | `[data-testid="records-banner"]` | 1440×900 | dark | `b049420` |
| [components/records-banner-390-light.jpg](screenshots/components/records-banner-390-light.jpg) | `/` | `[data-testid="records-banner"]` | 390×844 | light | `b049420` |
| [components/activity-timeline-1440-light.jpg](screenshots/components/activity-timeline-1440-light.jpg) | `/activities` | `.activity-timeline, [aria-label="跑步记录列表"], ol.timeline` | 1440×900 | light | `b049420` |
| [components/activity-timeline-1440-dark.jpg](screenshots/components/activity-timeline-1440-dark.jpg) | `/activities` | `.activity-timeline, [aria-label="跑步记录列表"], ol.timeline` | 1440×900 | dark | `b049420` |
| [components/activity-timeline-390-light.jpg](screenshots/components/activity-timeline-390-light.jpg) | `/activities` | `.activity-timeline, [aria-label="跑步记录列表"], ol.timeline` | 390×844 | light | `b049420` |
| [components/activity-preview-1440-light.jpg](screenshots/components/activity-preview-1440-light.jpg) | `/activities` | `[data-testid="activity-preview"]` | 1440×900 | light | `b049420` |
| [components/activity-preview-1440-dark.jpg](screenshots/components/activity-preview-1440-dark.jpg) | `/activities` | `[data-testid="activity-preview"]` | 1440×900 | dark | `b049420` |
| [components/sport-hero-1440-light.jpg](screenshots/components/sport-hero-1440-light.jpg) | `/activities/11111111-1111-4111-8111-111111111111` | `[data-testid="sport-hero"]` | 1440×900 | light | `b049420` |
| [components/sport-hero-1440-dark.jpg](screenshots/components/sport-hero-1440-dark.jpg) | `/activities/11111111-1111-4111-8111-111111111111` | `[data-testid="sport-hero"]` | 1440×900 | dark | `b049420` |
| [components/sport-hero-390-light.jpg](screenshots/components/sport-hero-390-light.jpg) | `/activities/11111111-1111-4111-8111-111111111111` | `[data-testid="sport-hero"]` | 390×844 | light | `b049420` |
| [components/feedback-error-1440-light.jpg](screenshots/components/feedback-error-1440-light.jpg) | `/activities` | `.feedback` | 1440×900 | light | `c1c31a2` |
| [components/feedback-error-1440-dark.jpg](screenshots/components/feedback-error-1440-dark.jpg) | `/activities` | `.feedback` | 1440×900 | dark | `c1c31a2` |
| [components/feedback-error-390-light.jpg](screenshots/components/feedback-error-390-light.jpg) | `/activities` | `.feedback` | 390×844 | light | `c1c31a2` |
| [components/settings-form-1440-light.jpg](screenshots/components/settings-form-1440-light.jpg) | `/settings` | `.settings-editorial-group` | 1440×900 | light | `b049420` |
| [components/settings-form-1440-dark.jpg](screenshots/components/settings-form-1440-dark.jpg) | `/settings` | `.settings-editorial-group` | 1440×900 | dark | `b049420` |
| [components/settings-form-390-light.jpg](screenshots/components/settings-form-390-light.jpg) | `/settings` | `.settings-editorial-group` | 390×844 | light | `b049420` |

## 汇总

- 页面截图 100 张（20 个场景），组件裁剪 29 张，失败 0 张。
- 有 pageerror 的截图：0 张；含 DEV 调节器的截图：0 张。
