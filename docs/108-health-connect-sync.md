# Health Connect 扩展、本地对齐、自动填入与可选每日汇总上传

基于 `v2.7.1`（`6b10ccfe18364b48af44fc0cd7d13258a9e745d5`）实施，覆盖三项只读健康能力升级：12 项 Health Connect 只读指标扩展与睡眠分期解析、本地跑步活动对齐与预览确认式缺失项补全、以及默认关闭的前台每日汇总上传与云端删除。

## 1. Health Connect 12 项只读权限与严格边界

| 统一指标 ID | 展示名称 | Android Health Connect 权限（只读） | 用途 |
| --- | --- | --- | --- |
| `steps` | 步数 | `android.permission.health.READ_STEPS` | 汇总参考、活动缺失项补全、可选每日汇总 |
| `distance` | 距离 | `android.permission.health.READ_DISTANCE` | 汇总参考、无路线且距离为 0 时补全、可选每日汇总 |
| `active_calories` | 活动热量 | `android.permission.health.READ_ACTIVE_CALORIES_BURNED` | 汇总参考、活动缺失项补全、可选每日汇总 |
| `heart_rate` | 心率 | `android.permission.health.READ_HEART_RATE` | 汇总参考、活动平均/最高心率补全、可选每日汇总 |
| `resting_heart_rate` | 静息心率 | `android.permission.health.READ_RESTING_HEART_RATE` | 恢复指标参考、可选每日汇总（非活动字段） |
| `sleep` | 睡眠时长与分期 | `android.permission.health.READ_SLEEP` | 入睡/醒来时间、总时长、睡眠效率、清醒/卧床清醒/浅睡/深睡/REM 分期明细 |
| `exercise_sessions` | 运动记录 | `android.permission.health.READ_EXERCISE` | 本地按日期/时间匹配 RunNote 跑步记录（不读 GPS 路线） |
| `heart_rate_variability` | 心率变异性 (HRV) | `android.permission.health.READ_HEART_RATE_VARIABILITY` | 恢复指标参考、可选每日汇总（非活动字段） |
| `oxygen_saturation` | 血氧饱和度 | `android.permission.health.READ_OXYGEN_SATURATION` | 恢复指标参考、可选每日汇总（非活动字段） |
| `vo2_max` | 最大摄氧量 (VO2max) | `android.permission.health.READ_VO2_MAX` | 恢复指标参考、可选每日汇总（非活动字段） |
| `weight` | 体重 | `android.permission.health.READ_WEIGHT` | 身体指标参考、可选每日汇总（非活动字段） |
| `body_fat` | 体脂率 | `android.permission.health.READ_BODY_FAT` | 身体指标参考、可选每日汇总（非活动字段） |

**明确禁止（由 `HealthConnectPolicyTest`、`AndroidManifest.xml` 审计与 `audit-apk-permissions.py` 三重门禁强制）**：
- 零 `WRITE_*` 写入权限；
- 零 `READ_HEALTH_DATA_IN_BACKGROUND` 后台读取；
- 零 `READ_EXERCISE_ROUTE` / `READ_EXERCISE_ROUTES` 运动 GPS 轨迹读取；
- 零血压、体温（`READ_BLOOD_PRESSURE`、`READ_BODY_TEMPERATURE`、`READ_BASAL_BODY_TEMPERATURE`、`READ_SKIN_TEMPERATURE`）及其他未批准权限。

## 2. 本地对齐容差、歧义消解与缺失项补全

实现位于 `frontend/src/lib/health-activity-align.ts` 与 `frontend/src/lib/components/ActivityHealthFillPreview.svelte`，集成于活动编辑表单（`ActivityEditor.svelte`）及实时记录上传完成小票（`RecordingWorkspace.svelte`）：

- **匹配规则与容差**：
  1. **运动会话优先**：当活动包含 `started_at` 时，要求候选 `ExerciseSessionRecord` 满足开始时间差 `<= 30 分钟`，或区间重叠比例 `>= 50%` 且开始时间差 `<= 45 分钟`；若双方均有有效用时，要求时长差 `<= 35%` 或 `<= 10 分钟`。优先选择 `running` / `running_treadmill` 类型，排除游泳、力量等无关运动类型。
  2. **歧义显式消解**：当多条候选记录得分差 `< 0.15`，或活动仅有 `activity_date`（无精确时间戳）且同日存在多条运动记录时，标记 `ambiguous = true` 且 `selected = null`；预览区默认不选中任何候选且禁用「确认填入预览值」按钮，直至用户主动单选其中一条候选记录。
  3. **重叠样本兜底**：仅在无匹配运动会话且活动同时具备有效 `started_at` / `ended_at`（跨度 `<= 12 小时`）时，才按活动精确起止时段聚合步数、热量、心率与距离。
- **缺失项补全边界与隐私隔离（前后端双重强制）**：
  - 仅允许补全 `distance_m`（仅当 `has_route == false` 且 `distance_m <= 0`，按 `Numeric(12, 3)` 舍入校验合法范围 `0.001–999999999.999` 米）、`calories_kcal`、`steps`、`avg_heart_rate_bpm`、`max_heart_rate_bpm`；
  - **严格来源隔离（`activity_health_fills` 私有表）**：Health Connect 补填值保存在独立的 `activity_health_fills` 表中，不写入 `activities` 公开/派生列；仅认证本人读取 `GET /api/v1/activities*`、`PATCH /api/v1/activities/{id}` 与 `/api/v1/activities/sync` 时叠加展示；匿名 `showcase`、公开分享（`/api/v1/public/*`、`/api/v1/shared/{token}`）、`together` 广场以及 `ai_assistant` 工具上下文与设备统计绝不读取或暴露任何 Health Connect 来源值（无论每日汇总上传开启或关闭）；
  - 永不覆盖已有字段（尤其是 RunNote GPS 轨迹距离），并在预览面板中明确列出受保护字段；
  - 永不依据 Health Connect 创建重复跑步记录（仅通过 `PATCH /api/v1/activities/{id}` 的 `fill_missing_metrics` 字段写入已存在活动）；
  - 必须经用户点击「确认填入预览值」才会进入待保存/提交状态；点击「放弃预览」不发生任何写入；
  - 睡眠、静息心率、HRV、血氧、VO2max、体重、体脂率严格作为恢复/参考指标展示，不进入活动字段。
- **多源睡眠去重与局部重叠保留**：`HealthConnectPolicy.deduplicateSleepSessions` 结合来源包名（`metadata.dataOrigin.packageName`，仅内存去重、不落盘不上传）与实质性重叠阈值（被已保留会话覆盖 `>= 50%`，或跨来源重叠达较短会话 `>= 50%` 且长度比 `<= 1.25x`）去重同一次睡眠；对于轻微边界相交（如 8 小时夜睡与 61 分钟后续睡眠仅重叠 1 分钟），扣除重叠区间并保留 `>= 60 秒` 的独有非重叠区间及其裁剪后的睡眠分期，同时保留独立午睡与按醒来本地日期跨午夜归日规则。

## 3. 可选每日健康汇总上传（默认关闭）

- **数据库迁移**：`0036_health_daily_summaries`（新增 `health_sync_preferences`、`health_daily_summaries` 与 `activity_health_fills` 三张私有隔离表，含数值范围与心率顺序 `CHECK` 约束、`UNIQUE(user_id, summary_date)` 与防御性 `downgrade()`）。
- **私有接口**（`/api/v1/me/health-sync/*`，纯账号本人鉴权 + CSRF 防护，与 `showcase` / `sharing` / `together` / `ai_assistant` 完全隔离，由 `test_architecture.py` 强制守护）：
  - `GET /api/v1/me/health-sync/settings`：读取开关状态（默认 `enabled: false`）与云端已存天数；
  - `PATCH /api/v1/me/health-sync/settings`：开启或关闭上传（关闭后任何上传请求返回 `409 HEALTH_SYNC_DISABLED`）；
  - `GET /api/v1/me/health-sync/days`：按日期区间与 `limit/offset` 查询本人每日汇总；
  - `PUT /api/v1/me/health-sync/days`：仅接受严格白名单每日聚合字段（`StrictInput` 拒绝原始采样点、GPS、路线与未知键），按数据库列精度执行 `Decimal` 舍入并校验舍入后上下界（越界或舍入归零返回 `422` 而非 `500`）；按 `(user_id, summary_date)` 幂等 upsert，同日同时区部分授权上传保留既有非空字段；
  - **跨时区合并策略（显式拒绝）**：每个 `(user_id, summary_date)` 行绑定其 IANA `timezone` 所定义的本地日窗口（含夏令时 23h/25h 日）。若某日已以时区 A 保存，后续以不同时区 B 提交同日汇总将返回 `409 HEALTH_SYNC_TIMEZONE_CONFLICT` 并拒绝混拼两个不等价的日窗口；旅行或修改时区后如需按新时区重算历史日，先删除对应旧日记录再重新上传；
  - **并发串行化**：设置变更、上传 upsert、按日/全量删除共用按用户事务级建议锁（`pg_advisory_xact_lock`）+ 偏好冲突安全 upsert，彻底消除并发首次建行/首次建偏好的 `23505` 错误以及「删除并关闭」与在途上传之间的竞态；
  - `DELETE /api/v1/me/health-sync/days/{day}` 与 `DELETE /api/v1/me/health-sync/days?disable=true`：支持按日删除或一键删除全部云端健康汇总（可选同时关闭开关）。
- **前台执行与切后台取消**：仅在用户手动开启开关、拥有对应只读授权且于前台点击上传时触发，无后台读取；进入后台时立即递增同步令牌并中止 `AbortController`，在原生读取与 CSRF / `PUT` 之间再次检查前台状态，确保切后台后绝不发出 `PUT`，回到前台后可重新手动上传。

## 4. 验证记录

- 后端风格、契约与单元测试：`cd backend && .venv/bin/ruff format --check app migrations tests && .venv/bin/ruff check app migrations tests && .venv/bin/python -m app.contract.typescript --check && .venv/bin/pytest tests/unit -q` — **PASS（648 passed）**。
- 后端隔离 PostgreSQL 18.3 + PostGIS 集成测试（临时端口 `15442`，执行后即销毁，未触碰开发/生产库）：`alembic upgrade head`（升至 `0036_health_daily_summaries`）+ `pytest tests/integration/test_health_sync.py tests/integration/test_cross_user_access.py tests/integration/test_migrations.py -v` — **PASS（39 passed, 1 skipped）**。
- 前端单测、类型、样式与构建：`cd frontend && pnpm test && pnpm check && pnpm lint:style && pnpm build` — **PASS（84 files / 552 tests passed，0 errors / 0 warnings）**。
- Playwright 合成 UI 测试与多视口/明暗主题无溢出校验：
  - `pnpm exec playwright test --config playwright.companion-phase2.config.ts --reporter=list` — **PASS（8 passed）**；
  - `pnpm exec playwright test --config playwright.ui.config.ts tests/ui/privacy.spec.ts --reporter=list` — **PASS（3 passed）**。
- Android 构建、JUnit 与 APK 权限审计：`pnpm --dir frontend build:mobile && pnpm --dir android sync && (cd android/native && ./gradlew --no-daemon testDebugUnitTest assembleDebug) && python3 android/scripts/audit-apk-permissions.py android/native/app/build/outputs/apk/debug/app-debug.apk` — **PASS（20 declared permissions，含精确 12 项只读 Health Connect 权限，0 项禁止权限）**。
- 运维脚本单元测试：`backend/.venv/bin/python -m unittest discover -s infra/native/tests -q` — **PASS（164 tests OK）**。
- **未执行项**：真机 PKT110（Android 17）安装与真实 Health Connect Provider / Better Mi Fitness Sync（状态码 70016 需机主重新登录）联调未执行；生产服务器与生产数据库完全未触碰。
