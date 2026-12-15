# 室内跑步机记录方案设计（Android 原生 + 后端手动活动接口）

- 日期：2026-12-15
- 状态：已获用户确认，进入实施
- 范围：后端 `activities` 手动创建与手动指标编辑接口、前端 OpenAPI 生成契约同步、Android 原生「开跑 → 跑步机」全流程（准备 / 实时计时 / 核对与补录 / 详情可划动里程标尺 / 手动记录编辑）

## 1. 背景与目标

用户开始在健身房使用跑步机跑步。当前 RunNote 的数据库表 `activities` 与统计/年报/AI 逻辑已原生支持 `source = 'manual'`、`temporal_quality = 'manual'` 及无 GPS 轨迹活动，但后端尚未暴露 `POST /api/v1/activities`，Android 原生「开跑」页也仅支持需要精确 GPS 定位的户外录制。

### 目标
1. **单入口覆盖两种健身房习惯**：复用「开跑」入口，通过液态玻璃分段条切换 `户外 GPS` / `跑步机`，提供「开始跑步机计时（跑完按表盘校准距离）」与「跑完了？直接记一笔（3 秒补录）」。
2. **零新增 Android 权限、免定位开跑**：不申请定位、后台定位或额外前台服务权限；不改动 `RecordingDatabase` v1 结构（保留 slice-4 回滚兼容）。
3. **后台与离线安全**：使用单调时钟 + 落盘时间戳持久保存进行中的计时会话（切后台看剧、锁屏、杀进程后准确恢复）；结束或补录后先写入本机按 `(server, account)` 隔离的离线队列，联网后通过 `Idempotency-Key` 幂等上传。
4. **Liquid Glass 交互与安全底线并重**：复用现有 `ui/glass/` AGSL 四级降级引擎与 `RunNoteLiquidControls`（`Dock` / `Lens` / `Loupe` / `MapOverlay`）；数据卡片、户外/室内实时计时安全画面（≥ 15:1）与固定黄色返回条保持实色；滑轨与标尺遵守「静止干净、按下即起水滴放大镜」。
5. **后端零数据库迁移**：复用 `activities` 现有列与 `quality_summary` JSONB；保持 `ActivityView` 响应契约向后兼容。
6. **手动指标可修正、导入指标仍只读**：允许对 `source == 'manual'` 且无轨迹的记录通过 `PATCH` 修正距离、用时、坡度与可选生理指标；GPX / TCX / 小米运动健康记录的指标严格保持只读。

### 非目标
- 不在本期新增 Web 端手动补录表单（Web 端无需改页面即可正常查看与统计已创建的跑步机记录）。
- 不在本期引入基于 Health Connect 自动建记录或同步心率补全（遵循 `docs/108-health-connect-sync.md` 的只读与私有表隔离规范，留作后续独立迭代）。
- 不新增 Alembic 数据库迁移，不新增 Android 系统权限，不改动全局主题令牌源文件 `design/tokens/themes/{light,dark}.json`。

## 2. 后端设计（零迁移）

### 2.1 `POST /api/v1/activities`
- 路由位置：`backend/app/modules/activities/router.py`，依赖 `require_write`（兼容 Web CSRF 会话与移动端 Bearer 会话），同步 `def` 路由，返回 `ApiResponse[ActivityView]`（新建 `201`，幂等重放 `200`）。
- 请求头：可选 `Idempotency-Key`（UUID）。
- 请求体：`ActivityCreate(StrictInput)`：
  - `distance_m`（必填，有限正数，经 `quantize_activity_distance` 保留 3 位小数，`0.001–999999999.999`）
  - `timer_seconds` / `elapsed_seconds`（至少提供一项正数；仅提供 `timer_seconds` 时 `elapsed_seconds` 按 `started_at`/`ended_at` 跨度或 `timer_seconds` 补齐；同时提供时要求 `elapsed_seconds >= timer_seconds`）
  - `title`（可选，1–120 字符；为空时按本地时段与 `mode` 自动生成，如 `午后跑步机` / `手动跑步`）
  - `activity_date`（可选，1900–2100；省略时按 `started_at` 或服务端时钟在目标 `timezone` 下的日期推导）
  - `timezone`（可选，校验 IANA 时区；默认 `user.timezone`）
  - `started_at` / `ended_at`（可选，提供时必须含时区且 `ended_at >= started_at`）
  - `category`（默认空串，trim 后 `<= 30`；Android 跑步机默认提交 `跑步机`）
  - `notes`（默认空串，`<= 5000`）
  - `tags`（默认空列表，最多 10 个，去重，单个 `1–30`）
  - `visibility`（默认 `private`）
  - `shoe_id`（可选 UUID；校验本人归属，不存在返回 `404 RESOURCE_NOT_FOUND`，已退役返回 `409 SHOE_RETIRED`）
  - `calories_kcal`、`steps`、`avg_heart_rate_bpm`、`max_heart_rate_bpm`（可选，校验 `avg <= max` 与范围）
  - `avg_cadence_spm`（可选，`0 < v <= 400`）
  - `mode`：`Literal["treadmill", "manual"] = "manual"`
  - `recording_method`：`Literal["timer", "quick_log"] | None = None`
  - `incline_pct`（可选，`-10.0` 到 `40.0`，保留 1 位小数）
  - `expected_owner_id`（可选 UUID；与当前登录用户不一致返回 `409 ACCOUNT_MISMATCH`）
- 幂等与落库：
  - 在 `lock_owner(db, owner)` 事务锁内执行。
  - 计算 `payload`（排除 `expected_owner_id`）规范化 JSON 的 SHA-256 摘要，与 `idempotency_key` 存入 `quality_summary` 内部字段 `_idempotency_key` / `_idempotency_hash`。
  - 同一 `(owner, source='manual', _idempotency_key)` 命中时：摘要一致返回 `200` 当前视图（不覆盖用户后续编辑，不递增 `activity_data_version`）；摘要不一致返回 `409 IDEMPOTENCY_CONFLICT`。
  - `view()` 与 `sync_item_view()` 在序列化 `ActivityView` 前剥离所有下划线开头的内部键，不向任何客户端暴露。
  - 固定写入：`source = "manual"`、`date_source = "timestamp" if started_at else "manual"`、`temporal_quality = "manual"`、`metrics_version = "manual-v1"`、`allow_shared_route = False`。
  - 配速统一调用 `app.modules.statistics.service.pace_seconds_per_km` 计算。
  - 递增 `user.activity_data_version += 1`（不触发 `wake_footprint_worker`，因无轨迹；不影响足迹缓存）。

### 2.2 `PATCH /api/v1/activities/{identifier}` 扩展
- `ActivityUpdate(StrictInput)` 追加可选字段：`distance_m`、`timer_seconds`、`elapsed_seconds`、`calories_kcal`、`steps`、`avg_heart_rate_bpm`、`max_heart_rate_bpm`、`incline_pct`。
- 若请求体包含上述任一指标字段（`model_fields_set` 判定，严禁 `exclude_none`）：
  - 仅当 `activity.source == "manual"` 且无 `ActivitySegment` 时放行，否则返回 `422 METRICS_READ_ONLY`。
  - 拒绝将 `distance_m` 置为 `None` 或把 `timer_seconds` 与 `elapsed_seconds` 同时清空。
  - 更新后重新校验心率顺序与时长关系，并调用 `pace_seconds_per_km` 重算 `avg_pace_seconds_per_km`；`incline_pct` 为 `None` 时从 `quality_summary` 移除该键。
- 隐私边界：不改变 `showcase`、`sharing`、`together` 与 `ai_assistant` 的字段白名单；`quality_summary` 内部键不外泄。

### 2.3 契约同步
- 运行 `cd backend && .venv/bin/python -m app.contract.typescript` 更新 `frontend/src/lib/api/generated/api.ts`，并验证 `pnpm check`。

## 3. Android 原生设计

### 3.1 状态持久化与离线队列（零旧库改动）
- 新增 `recording/TreadmillModels.kt`、`recording/TreadmillStore.kt`、`recording/TreadmillController.kt`、`recording/TreadmillUploader.kt`、`recording/TreadmillUploadApi.kt`。
- `TreadmillStore` 将状态原子写入（临时文件 + `fsync` + 重命名）`noBackupFilesDir/runnote_treadmill_v1.json`，严格按 `accountKey`（含服务器地址与用户 ID 哈希）隔离，不修改 `RecordingDatabase`（保持 v1）和 `RecordingStateDatabase`：
  - `sessions`：每账号最多 1 条进行中的 `TreadmillSession`（`RECORDING` / `PAUSED` / `RECOVERED`）。
  - `queue`：待上传/上传中/失败/已上传的 `TreadmillUploadItem`（每账号保留最近 10 条已上传记录）。
  - `prefs`：每账号上次使用的 `speedKmh`、`inclinePct`、`shoeId`。
- 计时与分段距离估算：
  - 进程存活期间基于 `SystemClock.elapsedRealtime()` 累计活跃时长；进程重建后基于 `activeSinceWallMs` 与 `nowWallMs`（上限防护 + 倒拨防护）准确恢复为 `RECOVERED` 或直接继续累计活跃时长。
  - 调整速度时先将上一速度区间 `speedKmh * dt` 积分进 `accumulatedEstimatedDistanceM`，再切换新速度；若用户始终未设置速度，估算距离为 `null`（不伪造距离）。
- 上传与容错：
  - `POST /api/v1/activities` 携带 `Authorization: Bearer` 与 `Idempotency-Key`，请求体带 `expected_owner_id`。
  - `404` / `405` 映射为明确提示「当前服务器版本暂不支持跑步机记录保存，请先更新服务端」，记录安全留在队列中，待服务端升级后可一键重试。
  - 复用 `UploadBackoff` 指数退避，在 `RecordingUploadEffects` 中与 GPS 队列一起在前台自动刷新，并在上传成功后触发一次活动列表增量同步。

### 3.2 UI 与 Liquid Glass 交互
- 严格遵守零裸 `.dp` / `.sp` / `Color(0x...)` 约束（`UiTokenPolicyTest`），所有尺寸/颜色均来自 `RunNoteTheme.*` 与 `MaterialTheme.*`。
- **共享组件**（`ui/recording/TreadmillLiquidControls.kt`）：
  - `TreadmillGlassIconButton`：基于 `RunNoteGlassSurface(GlassRecipe.MapOverlay, CircleShape)` 的圆形悬浮玻璃顶栏按钮。
  - `TreadmillLiquidSlider`：沿用 `WellbeingSlider` 物理手感（48dp 触控区、静止干净无多余圆泡、按下瞬间 smoothstep 绽放 `Loupe` 水滴放大镜、垂直滑动让位滚动），支持上方悬浮 `RunNoteGlassReadoutChip`。
  - `TreadmillDistanceRulerDial`：精密水平刻度尺，静止显示干净中心准星，按住左右划动时浮起晶透 `Loupe` 放大镜胶囊实时放大刻度与 `0.01 km` 读数。
  - `TreadmillDetailRulerCard`：详情页等距里程标尺卡片，静止为 `RunNoteLiquidProgressBar` + 等比例公里刻度 + 1dp `RunNoteDivider` 元信息行，按住拖动浮起 `Loupe` 水滴与 `RunNoteGlassReadoutChip`（展示对应公里数的预计用时与配速）。
- **01 开跑准备页（`RecordScreen.PreRunPage`）**：
  - 使用 `RunNoteGlassBackdropHost` 包裹滚动内容与悬浮玻璃底栏；顶栏返回钮为圆形玻璃钮，上方叠放柔和同心跑道弧线底纹。
  - 使用 `RunNoteGlassSegmentBar` 切换 `户外 GPS` / `跑步机`（默认保持 `户外 GPS`，保留全部既有测试标签与标题；若当前存在进行中的跑步机会话则直接进入跑步机计时页）。
  - 跑步机模式展示免定位 Bento 卡片（上次坡度/速度凹槽）、状态信息行与本机待传/最近同步记录；底部以 `RunNoteGlassSurface(GlassRecipe.Dock)` 悬浮胶囊承托「开始跑步机计时」与「跑完了？直接记一笔」。
- **02 跑步机实时计时页（`TreadmillActivePage`）**：
  - 严格复用 `RunNoteTheme.fixed.recordingSurface` / `onRecording`（≥ 15:1，壁纸无关）与 `HoldToConfirmButton`；顶部左侧 `● 跑步机计时`，右侧 `常亮` 开关（通过 `DisposableEffect` 切换 `View.keepScreenOn`）。
  - 正中超大等宽用时，下方为参考配速与估算里程（仅设置速度时展示估算值），再下方为可选 `速度` 与 `坡度` `TreadmillLiquidSlider`（附 `− / +` 微调钮）。
  - 切回其他 Tab 时，`CompanionShell` 复用固定黄色 `recording_return_strip` 展示 `● 跑步机 · MM:SS · 返回`（与户外 GPS 互斥；已有户外录制时不可同时开跑步机，反之亦然）。
- **03 核对距离 / 直接记一笔页（`TreadmillReviewPage`）**：
  - 由计时结束（预填用时、起止时间、坡度、估算距离）与「直接记一笔」（默认今天、上次坡度与跑鞋）共用。
  - 距离卡片：点数字直输、`±0.1 km` 微调、可划动 `TreadmillDistanceRulerDial`、`3 / 5 / 8 / 10 km` 快捷胶囊、实时配速与均速预览凹槽。
  - 用时与日期卡片：`TreadmillLiquidSlider`（1–120 分）、`20 / 30 / 45 / 60 分` 快捷胶囊、精确分/秒编辑弹窗、日期与开始时间选择。
  - 坡度与跑鞋卡片：`RunNoteGlassSegmentBar`（`0% / 1% / 2% / 5%`）+ `±0.5%` 微调、在役跑鞋横向胶囊。
  - 折叠「更多」区：平均/最高心率、热量、步数、标题、分类（默认 `跑步机`）、备注。
  - 底部 `RunNoteGlassSurface(GlassRecipe.Dock)` 悬浮胶囊承托「保存跑步记录」按钮与服务端计算为准小字。
- **04 详情页与手动编辑**：
  - `ActivityDetailScreen` 在 `RouteLoadState.NoRoute` 且 `activity.isTreadmill` 时渲染 `TreadmillDetailRulerCard`（无额外“填错了数字？”冗余提示卡），并保持既有右上角编辑入口。
  - `ActivityEditSupport` / `ActivityDetailOverlays` 对 `activity.metricsVersion == "manual-v1" && !activity.hasRoute` 的记录在编辑 Sheet 中追加距离（km）、用时（分:秒）与坡度（%）输入，提交至 `PATCH /api/v1/activities/{id}`；普通导入记录编辑界面不变。

## 4. 校验与验收
- 后端：`ruff check`、`ruff format --check`、`python -m app.contract.typescript`（并核对 `test_api_contract.py`）、`pytest tests/unit -q`（含新增手动创建/幂等/编辑/只读拒绝单测），并新增集成测试覆盖真实 PostGIS 路径（本机若无 `_test` 库则列入未运行项）。
- 前端：`pnpm check`（确认生成契约与 `api-types.ts` 兼容）。
- Android：`verifyDesignTokens`、`testDebugUnitTest`（含 `UiTokenPolicyTest`、`GlassEngineTest`、`RecordSafetyContractTest`、`Slice8RecordingScreenshotTest`、`RecordingMigrationTest` 及新增 `TreadmillStateMachineTest` / `TreadmillStoreTest` / `TreadmillUploadApiTest` / `TreadmillScreenUiTest`）、`assembleDebug`。
- 真机/模拟器：安装至已运行的 `runnote_api36` 模拟器，实际走通 01 准备 → 02 实时计时 → 03 核对/补录 → 04 详情（含浅色/深色与玻璃效果截图复核）。
