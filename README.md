<div align="center">

<img src="docs/assets/hero.png" alt="RunNote" width="100%">

# RunNote

**跑步数据管理与可视化分析系统**
把 GPX / TCX / 小米运动健康的跑步记录，变成日历、趋势、足迹地图和可分享的海报。

[![CI](https://github.com/TingChieh/run_note/actions/workflows/ci.yml/badge.svg)](https://github.com/TingChieh/run_note/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE)
![Python](https://img.shields.io/badge/Python-3.14-3776AB?logo=python&logoColor=white)
![SvelteKit](https://img.shields.io/badge/SvelteKit-3-FF3E00?logo=svelte&logoColor=white)
![PostGIS](https://img.shields.io/badge/PostgreSQL-18%20%2B%20PostGIS-336791?logo=postgresql&logoColor=white)

**简体中文** · [English](README.en.md) · [在线站点](https://run.aisaka.cc)

</div>

## 功能

- **多源导入**：GPX、TCX、小米运动健康，支持批量导入；文件哈希与指纹去重，质量问题会给出提示。
- **服务端权威指标**：距离、用时、配速全部由后端计算与聚合，前端只负责呈现，数据口径始终一致。
- **数据汇总与个人记录**：查看年度日历、周/月趋势、连续跑步记录、个人最佳成绩和历年数据。登录后可从个人记录打开月度或年度跑步回顾，导出分享图，也可查看包含跑步里程碑和足迹动画的年度故事。[跑步回顾](docs/92-running-recap.md) · [年度故事](docs/93-annual-running-story.md)
- **票据化 Web 界面**：Web 端采用与年度回顾存根海报同源的 Receipt-first 设计语言，用票据纸张、虚线撕裂线、点线账目行、方框状态章与打卡分格柱状图呈现里程、记录和趋势。数据汇总页最先改版，随后推广到跑步记录与详情、足迹、个人记录与回顾、设置、常跑路线、实时记录、同跑地图、AI 助手、身心健康、管理与隐私政策页；保留深浅色、响应式与无障碍数据表。[数据汇总设计](docs/108-receipt-first-dashboard-phase1.md) · [其余页面](docs/107-editorial-receipt-remaining-web.md)
- **Health Connect 与本地对齐（Android）**：读取 12 项 Health Connect 只读指标（含睡眠分期、HRV、SpO2、VO2 max、体重、体脂），在设备本地匹配 RunNote 活动并按需预览回填缺失的距离、消耗、步数和心率；不覆盖已有值或 GPS 距离，也不自动新建活动。每日汇总上传默认关闭，开启后仅上传白名单聚合值，可随时删除或关闭。[Health Connect 同步](docs/108-health-connect-sync.md)
- **跑步日记**：在自己的跑步详情记录心情、主观疲劳（RPE）、天气和备注，每篇可添加最多六张私人照片。[跑步日记](docs/94-running-diary.md)
- **足迹地图与城市探索**：叠加全部轨迹，查看热力图和点亮的地区，通过城市图鉴与探索详情回看跑过的地方。OpenFreeMap 底图加载失败时自动降级为本地背景。
- **常跑路线与足迹墙**：自动归并重复路线；足迹墙以卡片展示每一次跑步。
- **分享海报**：单次跑步与路线墙可生成路线大图、运动海报、跑步票根、大字里程等样式，导出 PNG。
- **自动命名**：按轨迹附近的湖、河、海、公园、操场，把默认标题改成“湖边跑步”等（地物数据取自 OpenStreetMap，全程在本机 PostGIS 内计算）。
- **AI 跑步助手**：登录并同意数据使用后，可用快捷问题开启多轮对话，接收流式回复，并回看已保存的会话。服务端工具仅针对当前账号执行预定义的只读查询，可查看本人的跑步统计、活动指标、个人记录、目标和足迹。工具不支持任意 SQL 或数据写入。[助手设计](docs/engineering/runnote-ai-assistant-design.md)
- **跑鞋、目标与设置**：为跑步绑定跑鞋，累计每双鞋的里程，在接近或达到设定的替换里程时显示提醒。在「目标与隐私」设置周、月、年跑量目标。设置还包含「账户总览」和「跑鞋」，站主另有「站点设置」和「用户管理」。
- **站主展示 + 受管账号**：访客无需登录即可浏览站主内容；管理员可为其他用户开启 `/p/{username}` 个人展示，注册关闭。
- **深浅色与响应式**：跟随系统，可手动切换；桌面与手机布局一致，Chromium 上启用液态玻璃折射效果。

## 截图

<table>
  <tr>
    <td width="50%"><img src="docs/assets/2026-11-28-receipt-first-dashboard/after-dashboard-1440-light.png" alt="数据汇总（票据化，浅色）"></td>
    <td width="50%"><img src="docs/assets/2026-11-28-receipt-first-dashboard/after-dashboard-1440-dark.png" alt="数据汇总（票据化，深色）"></td>
  </tr>
  <tr>
    <td align="center">数据汇总（票据化）</td>
    <td align="center">深色模式</td>
  </tr>
  <tr>
    <td><img src="docs/assets/activity-light.png" alt="跑步详情"></td>
    <td><img src="docs/assets/activities-light.png" alt="跑步记录列表"></td>
  </tr>
  <tr>
    <td align="center">跑步详情与路线</td>
    <td align="center">跑步记录</td>
  </tr>
  <tr>
    <td><img src="docs/assets/footprints-light.png" alt="足迹"></td>
    <td><img src="docs/assets/footprints-dark.png" alt="足迹 dark"></td>
  </tr>
  <tr>
    <td align="center">个人足迹</td>
    <td align="center">深色足迹</td>
  </tr>
</table>

<p align="center">
  <img src="docs/assets/poster-sport.png" alt="运动海报" height="380">
  &nbsp;
  <img src="docs/assets/poster-ticket.png" alt="跑步票根" height="380">
  &nbsp;
  <img src="docs/assets/wall-classic.png" alt="足迹墙 · 经典足迹" height="380">
  &nbsp;
  <img src="docs/assets/wall-sport.png" alt="足迹墙 · 运动海报" height="380">
  &nbsp;
  <img src="docs/assets/phone-activity.png" alt="手机端" height="380">
</p>

> 截图使用合成数据生成，不包含真实轨迹或个人信息。

## 在线站点

**<https://run.aisaka.cc>** 是站主的公开展示站点，访客无需登录即可浏览数据汇总、跑步记录与足迹。

## Android 客户端（Companion）

Web 端仍是 RunNote 的主要支持体验。Android 客户端自 `2.7.4` 起改为原生 Kotlin / Jetpack Compose 实现（`android-native/`），发布的 APK 由它构建，沿用 `com.tingchieh.runnote` 应用 ID 与同一发布签名，可原地升级（原生客户端使用独立登录，升级后需重新登录）。基于 Capacitor 8 的历史工程已移到 `capacitor/` 并冻结，不再作为发布产物。

- **当前版本**：App `2.8.0`（`versionCode 20800999`，2026-12-05），签名 APK 已在 GitHub Releases 发布（仅侧载，未上架应用商店）。`main` 上 `2.8.0` 之后合入的移动端改版尚未发布。
- **原生客户端能力**：
  - **登录与只读 Companion**：移动端 Bearer 登录，数据汇总、跑步记录、活动详情地图与足迹。
  - **Health Connect、离线缓存与增量同步**：12 项只读 Health Connect 指标（无写入、后台读取、运动轨迹、血压或体温权限），按账号隔离的离线缓存与增量同步，退出或切换账号时清理。[Health Connect 同步](docs/108-health-connect-sync.md)
  - **原生 GPS 记录**：位置前台服务（不声明 `ACCESS_BACKGROUND_LOCATION`）、锁屏脱敏通知、暂停/继续、进程恢复，以及复用 `POST /api/v1/gpx-imports`（`Idempotency-Key`）的离线幂等上传。
  - **自托管服务器地址**：在应用内填写并校验自托管 RunNote 地址（普通主机强制 HTTPS，HTTP 仅限调试版回环地址），切换前检查 `/api/v1/health/ready` 并确认；切换会清除本机会话凭据与离线缓存并要求重新登录。不提供自签名证书绕过。[自托管服务器地址](docs/109-self-hosted-server-url.md)
  - **健康与身心（仅站主）**：按日查看 Health Connect 睡眠与恢复摘要并填写身心记录；用药与库存、服药副作用、7/14/30 天趋势图，以及身心记录总结与 CSV 导出。写入仅在线进行，Health Connect 读数不自动填入表单，云端每日汇总默认关闭。[每日页](docs/110-native-health-wellbeing-daily.md) · [用药](docs/111-native-medications.md) · [副作用](docs/112-native-symptoms.md) · [趋势](docs/113-native-wellbeing-trends.md) · [总结与导出](docs/114-native-wellbeing-report.md)
- **移动端专属 UI（进行中）**：已完成设计基础（Android 令牌拆分、品牌/Material You 主题、自适应导航外壳、Material 3 基础组件与截图基线）。正在按切片改版界面：一级导航调整为「今天 / 记录 / 健康 / 我的」，足迹改为从「今天」与「记录」进入。切片 0–3（导航结构，登录、服务器设置与「我的」，今天，记录列表）已合入 `main`，切片 4（活动详情、编辑、删除与跑鞋绑定）在 PR 审查中，目标与跑鞋等后续切片尚未开始。
- **正式发布前仍需完成**：
  - 覆盖登录、Health Connect（授权/拒绝/撤销/无数据）、离线记录与恢复的完整真机验收，以及主流国产 ROM 后台保活/杀进程实测；
  - Google Play 前台位置服务政策、Data Safety 声明与商店审查；
  - 全量真实后端 E2E 回归验证。
- **历史记录**：Capacitor 阶段 [Phase 0](docs/95-android-capacitor-phase0.md) · [Phase 1](docs/97-android-capacitor-phase1.md) · [Phase 2](docs/98-android-capacitor-phase2.md) · [Phase 3](docs/99-android-capacitor-phase3.md)

## 技术栈与架构

```text
浏览器 ──► Caddy (HTTPS) ─┬─ /api/*  ──► FastAPI (Uvicorn)  ──► PostgreSQL 18 + PostGIS 3.7
                          └─ 其他    ──► SvelteKit (Node)   ──► 同源 /api 代理 ──┘
```

| 层 | 技术 |
| --- | --- |
| 前端 | SvelteKit 3、Svelte 5（runes）、TypeScript、Tailwind 4、MapLibre GL、ECharts |
| 后端 | Python 3.14、FastAPI、Pydantic 2、SQLAlchemy 2（同步）、Alembic、GeoAlchemy2、gpxpy |
| 数据库 | PostgreSQL 18 + PostGIS 3.7，唯一持久化中心 |
| 部署 | 原生安装（systemd + Caddy），**不使用 Docker**；脚本化发布、迁移、备份与恢复演练 |

后端是模块化单体，功能模块（activities、footprints、statistics、ai_assistant、sharing、showcase 等）按 `router / service / schema / model` 组织。JSON API 使用 `{data, error, meta.request_id}` 响应信封，助手的实时回复使用服务端发送事件（SSE）。

## 快速开始

环境：macOS 或 Linux、PostgreSQL 18 + PostGIS 3.7、Python 3.14、Node.js 24。pnpm 版本见 [`frontend/package.json`](frontend/package.json) 的 `packageManager`。

```bash
# 1. 配置（编辑 .env，填入数据库连接串等）
test -e .env || cp .env.example .env

# 2. 数据库：创建库并启用 PostGIS，然后迁移
cd backend
python3.14 -m venv .venv
.venv/bin/python -m pip install --require-hashes -r requirements.lock
.venv/bin/alembic upgrade head
cd ..

# 3. 初始化站主账号并启动后端（默认 8000）
backend/.venv/bin/python scripts/site-owner.py create   # 离线创建站主账号（SITE_OWNER_EMAIL）
backend/.venv/bin/python scripts/local-auth.py init
backend/.venv/bin/python scripts/local-auth.py serve

# 4. 启动前端（另一终端）
cd frontend
pnpm install --frozen-lockfile
pnpm dev
```

打开 <http://127.0.0.1:5173>，管理入口为 `/admin`。完整的本地环境、测试库、生产部署与运维说明见 [`docs/`](docs/)，其中生产部署见 [66 生产部署](docs/66-production-deployment.md)，站主与受管账号见 [55](docs/55-single-owner-showcase.md) / [56](docs/56-admin-users-personal-showcase.md)，早期的详细环境说明保留在 [旧版 README](docs/00-legacy-readme.md)。

## 配置与运维

- **可选 AI 助手**。在后端环境配置 `AI_BASE_URL`、`AI_MODEL` 和 `AI_API_KEY` 后才可发送新问题。设 `AI_ASSISTANT_ENABLED=false` 可停用新提问，已保存的会话仍可查看。密钥仅放在服务端环境（本地使用 Git 忽略的根目录 `.env`），严禁放入 `PUBLIC_*` 变量或提交到仓库。[配置示例](.env.example) · [助手设计](docs/engineering/runnote-ai-assistant-design.md)
- **数据库升级**。使用新界面前，目标数据库需升到发布版本的 Alembic head，其中包含 `0032_running_diary`、`0033_ai_assistant`、`0034_drop_ai_reports`、`0035_mobile_sessions` 和 `0036_health_daily_summaries`（`0034_drop_ai_reports` 会删除旧版 `ai_reports` 表且不可逆；`0036_health_daily_summaries` 新建隔离的私有健康偏好与每日汇总表）。已有数据库在生产迁移前须备份并演练恢复。这些迁移均带有降级保护（表含数据或已删除不可逆表时会拒绝降级）。跨迁移回退需要前向修复，或按部署文档恢复迁移前备份，后者会丢失备份后的写入。[生产部署](docs/66-production-deployment.md)
- **版本与发布**。Web（前端、后端与服务端发布包）与 Android App 使用独立版本号，分别记录在 [`versions/web`](versions/web) 与 [`versions/app`](versions/app)，由 `scripts/version.py --target web|app` 同步各自清单。正式发布只在维护者推送 `web-v*` 或 `app-v*` 标签时进行，合并到 `main` 不会自动发布。[发布流程](docs/102-release-pipeline.md)
- **流式代理**。反向代理需要即时转发 `text/event-stream`，避免缓冲或压缩缓冲。项目 Caddy 配置为助手消息端点设置了 `flush_interval -1` 和 60 秒响应头超时，后端先发 SSE 响应头再等待模型。SvelteKit 代理为此端点留出 195 秒，覆盖后端单轮流式截止时间（默认 90 秒，最多 180 秒）。[Caddy 配置](infra/native/Caddyfile) · [助手设计](docs/engineering/runnote-ai-assistant-design.md)

## 测试

```bash
# 后端
(cd backend && .venv/bin/pytest tests/unit -q && .venv/bin/ruff check app migrations tests)

# 前端
(cd frontend && pnpm test && pnpm check && pnpm build)
```

后端集成测试和 e2e 需要独立的 `_test` PostGIS 测试库，不会触碰开发库；未配置时会被跳过。

## 隐私

- 邮箱、文件名、备注、原始 GPX/TCX 不会出现在公开响应中。
- 地图在浏览器中渲染轨迹 GeoJSON，底图服务只收到公开样式、字体、图标和当前视口瓦片请求。
- AI 助手经用户同意后，向配置的模型服务发送包含日期和时区的系统提示、当前提问、同一会话近期对话、可用工具定义，以及查询所需的白名单结果。结果可包含运动统计、活动 UUID 和日期等单次运动指标、省市级等粗粒度地名及足迹计数、常跑路线组摘要。工具结果排除活动标题、标签、备注、精确坐标、原始导入文件及文件名、照片、账号资料和他人数据。用户自行输入的聊天内容会随提问发送，可在助手中撤回同意。[助手设计](docs/engineering/runnote-ai-assistant-design.md)
- Health Connect 数据默认只留在设备本地。只有用户开启“每日汇总上传”后，才按天上传白名单聚合值（步数、距离、活动消耗、心率、睡眠分期、HRV、SpO2、VO2 max、体重、体脂）；不上传原始采样、GPS 轨迹或锻炼会话明细。用户可一键删除服务器数据并关闭上传。活动回填只在预览确认后写入缺失字段，且不覆盖已有值。[Health Connect 同步](docs/108-health-connect-sync.md)
- 跑步日记及照片仅本人可访问，不进入公开展示、分享海报或 AI 上下文。上传照片转为无元数据 PNG，原始文件不保留，处理后的图片存入 PostgreSQL 并随数据库备份。独立的身心健康日记同样只供本人查看，也不进入 AI 上下文。[跑步日记](docs/94-running-diary.md)

## 文档

设计、验收与运维记录在 [`docs/`](docs/)；UI 规范在 [`docs/design-system/`](docs/design-system/README.md)；给 AI 编码 Agent 的工作指南在 [`AGENTS.md`](AGENTS.md)。

## 许可证

[MIT](LICENSE) © 2026 TingChieh
