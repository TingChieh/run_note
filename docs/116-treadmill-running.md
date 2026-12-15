# 室内跑步机记录方案（Android 原生 + 后端手动活动接口）

## 1. 使用方式

在 Android 原生 App 中点击顶部「开跑」胶囊进入记录准备页，通过顶部液态玻璃分段条在 **户外 GPS** 与 **跑步机** 之间切换：

1. **实时计时 + 跑完校准（推荐）**：
   - 在「跑步机」模式点击 **开始跑步机计时**，无需定位权限、不开启 GPS。
   - 计时界面沿用 ≥ 15:1 高对比实色安全画面，居中大号展示 **已用时**，右上角可切换 **常亮开/关**。
   - 跑步途中可按需滑动或点按 `− / +` 调整 **当前速度（km/h）** 与 **当前坡度（%）**（静止为干净厚实液态滑轨，按住拖动浮起 `Loupe` 水滴放大镜与玻璃读数胶囊），按所选速度分段估算参考配速与距离；未设速度时不虚构距离。
   - 切回其他 Tab 或锁屏时，顶部显示固定黄色 `● 跑步机 · MM:SS · 返回` 胶囊，回来后基于单调时钟与落盘时间戳准确恢复用时。
   - 暂停后长按 **长按结束并校准** 进入核对页，自动预填用时、起止时间、坡度与估算距离；核对跑步机屏幕距离后点击 **保存跑步记录**。
2. **跑完了？直接记一笔**：
   - 在「跑步机」准备页点击 **跑完了？直接记一笔**，直接进入核对页。
   - 距离支持点数字直输、`±0.1 km` 微调、精密刻度尺左右划动（按住浮起 `Loupe` 放大镜）与 `3 / 5 / 8 / 10 km` 快捷胶囊；用时支持液态滑轨、`20 / 30 / 45 / 60 分` 快捷胶囊及精确分/秒输入；支持选择日期与开始时间、坡度（`0% / 1.0% / 2.0% / 5.0%` 玻璃分段器）和在役跑鞋；心率、热量、步数、标题、分类（默认 `跑步机`）与备注收纳在「更多」折叠区。
3. **详情里程标尺与后续修改**：
   - 跑步机记录在详情页将无轨迹区域升级为 **室内里程标尺**，静止为等比例刻度 + 液态渐变条，按住标尺左右拖动可浮起 `Loupe` 水滴与玻璃读数胶囊查看各公里预计用时与配速。
   - 手动记录支持通过详情页右上角「编辑」修正距离、用时与坡度，服务端自动重算平均配速；GPX / TCX / 小米运动健康导入记录的原始指标严格保持只读。

## 2. 接口、离线队列与隐私边界

### 2.1 后端接口（零数据库迁移）

复用既有 `activities` 表（`source = 'manual'`、`temporal_quality = 'manual'`、`metrics_version = 'manual-v1'`）与 `quality_summary` JSONB：

- `POST /api/v1/activities`（`require_write`，新建返回 `201`，同载荷 `Idempotency-Key` 重放返回 `200` 当前持久化视图）：
  - 请求体 `ActivityCreate(StrictInput)` 拒绝未知字段；`distance_m` 与 `timer_seconds` / `elapsed_seconds` 经 `Decimal` 量化校验，配速统一调用服务端 `pace_seconds_per_km` 计算。
  - `expected_owner_id` 与当前登录用户不一致时返回 `409 ACCOUNT_MISMATCH`。
  - `Idempotency-Key` 命中且载荷摘要不同时返回 `409 IDEMPOTENCY_CONFLICT`；内部键 `_idempotency_key` 与 `_idempotency_hash` 在 `ActivityView` / `ActivitySyncItem` 序列化时剥离，不向任何客户端暴露。
  - 传入 `shoe_id` 时校验本人归属（他人跑鞋返回 `404 RESOURCE_NOT_FOUND`，退役跑鞋返回 `409 SHOE_RETIRED`）。
- `PATCH /api/v1/activities/{identifier}`：
  - 扩展 `ActivityUpdate(StrictInput)` 支持可选 `distance_m`、`timer_seconds`、`elapsed_seconds`、`calories_kcal`、`steps`、`avg_heart_rate_bpm`、`max_heart_rate_bpm`、`incline_pct`。
  - 仅对 `source == 'manual'` 且无轨迹段的活动开放修改并重算配速；对导入记录（GPX / TCX / 小米运动健康）一律返回 `422 METRICS_READ_ONLY` 且不修改数据或递增版本号。
- 已运行 `cd backend && .venv/bin/python -m app.contract.typescript` 同步 `frontend/src/lib/api/generated/api.ts`。

### 2.2 Android 离线存储与安全边界

- 独立存储于 `noBackupFilesDir/runnote_treadmill_v1.json`（临时文件 + `fsync` + 原子重命名），严格按 `(server, account)` 哈希 `accountKey` 隔离；不改动 `RecordingDatabase` v1 schema（完整保留 slice-4 回滚兼容性）。
- **零新增 Android 权限**：不申请定位、后台定位或额外前台服务权限。
- 地下健身房离线保存的记录进入本机队列，联网后在前台通过 `Idempotency-Key` 自动上传并触发活动增量同步；若连接的自托管服务端尚未升级导致 `404/405`，队列保留该记录并提示先更新服务端。
- 不生成伪造 GPS 坐标，不污染足迹地图；不读写 `wellbeing` 或 `activity_health_fills` 私有数据。

## 3. 验证记录

### 已执行的真实检查
- 后端风格、契约与单元测试（`cd backend && .venv/bin/ruff format --check app migrations tests && .venv/bin/ruff check app migrations tests && .venv/bin/python -m app.contract.typescript --check && .venv/bin/pytest tests/unit -q`）：**PASS（674 passed，含 20 个新增手动/跑步机活动测试与全部架构守护规则）**。
- 设计令牌与版本号校验（`python3 design/tokens/tools/build_tokens.py --check && python3 design/tokens/tools/build_android_tokens.py --check && python3 scripts/version.py check`）：**PASS**。
- 前端类型、单测、样式与生产构建（Node 24，`cd frontend && pnpm check && pnpm test && pnpm lint:style && pnpm build`）：**PASS（`svelte-check` 0 errors / 0 warnings，Vitest 87 files / 576 tests passed，Stylelint 与 `adapter-node` 构建均通过）**。
- Android 设计令牌、全量单元/UI/快照测试与 Debug 构建（`cd android-native && ./gradlew --no-daemon verifyDesignTokens testDebugUnitTest assembleDebug`）：**PASS（117 suites / 1139 tests / 0 failures / 0 errors / 0 skipped，含 `UiTokenPolicyTest`、`GlassEngineTest`、`RecordSafetyContractTest`、`Slice8RecordingScreenshotTest`、`RecordingMigrationTest`、`B3ShellBaselineTest`、`B4ComponentsBaselineTest` 与新增 `TreadmillDomainTest`、`TreadmillScreenUiTest`）**。
- 运维脚本单元测试（`backend/.venv/bin/python -m unittest infra/native/tests/test_release_tooling.py infra/native/tests/test_ci_changes.py infra/native/tests/test_verify_script.py`）：**PASS（43 tests OK）**。
- 隐私扫描（变更与新增文件扫描本机家目录路径、服务器别名与私人邮箱）：**CLEAN**。
- Android API 36 硬件 GPU 模拟器（`runnote_api36`）实机交互与截图验收：**PASS**（覆盖开跑模式切换、免定位准备页、实时计时与速坡调节、暂停/继续无缝变形、固定黄色返回条、长按 1.5s 结束校准、核对与直接记一笔页及悬浮 Liquid Glass 底栏折射，以及后续全站三层圆角统一、记录列表移除质量警告标与按压圆角裁剪、吸顶月份栏、顶栏扁平暖石胶囊、筛选面板 AGSL 月份分段条、带真实次数高亮的月份选择器、活动详情页语义图标与精简底部、足迹页无跳动转场与异步加载）。

### 未运行项
- 后端 PostGIS 集成测试（`backend/tests/integration/test_manual_activities.py` 及既有集成测试）：本机未配置独立 `_test` 数据库环境变量，未在本地执行（已补齐用例，待合入 PR 时由 CI 真实 PostGIS 跑通）。
- 前端合成 UI / 真实后端 Playwright E2E 与物理真机验证：本次未改动 Web 页面组件，未在本地执行。
- Linux 专属 `infra/native/tests/test_install_cjk_fonts.py`：依赖 Linux `/usr/bin/setsid`，macOS 本地未执行。
