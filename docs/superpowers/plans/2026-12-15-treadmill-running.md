# 室内跑步机记录实施计划

对应设计：`docs/superpowers/specs/2026-12-15-treadmill-running-design.md`

## 阶段一：后端手动活动接口与契约同步
1. `backend/app/modules/activities/schema.py`
   - 新增 `quantize_activity_seconds`、`quantize_incline_pct` 与 `ActivityCreate(StrictInput)`。
   - 扩展 `ActivityUpdate(StrictInput)`：增加 `distance_m`、`timer_seconds`、`elapsed_seconds`、`calories_kcal`、`steps`、`avg_heart_rate_bpm`、`max_heart_rate_bpm`、`incline_pct`（全部可选，不改变既有字段）。
2. `backend/app/modules/activities/service.py`
   - 在 `view()` / `sync_item_view()` 中过滤 `quality_summary` 下划线前缀内部键。
   - 新增 `create_activity(db, owner, payload, now, *, idempotency_key=None)`：含 `expected_owner_id` 校验、`lock_owner`、`Idempotency-Key` 重放与冲突检测、跑鞋归属与退役校验、默认标题推导、服务端配速计算（复用 `statistics.service.pace_seconds_per_km`）与 `activity_data_version += 1`。
   - 扩展 `update_activity(...)`：检测到任一指标字段时校验 `source == "manual"` 且无 `ActivitySegment`（否则 `422 METRICS_READ_ONLY`），更新指标、`incline_pct` 并重算配速。
3. `backend/app/modules/activities/router.py`
   - 新增 `POST /api/v1/activities`（`status_code=201`，幂等重放时改 `response.status_code = 200`）。
4. 契约与测试
   - 运行 `cd backend && .venv/bin/python -m app.contract.typescript`。
   - 新增 `backend/tests/unit/test_manual_activities.py`（schema 校验、边界值、默认值、内部键剥离、service 逻辑与只读拦截）。
   - 在 `backend/tests/integration/test_activity_management.py`（或新建 `test_manual_activities.py`）补充真实 PostGIS 用例（创建、幂等重放、冲突 409、跨账号 `expected_owner_id` 409、跨账号 `shoe_id` 404、退役跑鞋 409、手动 PATCH 重算配速、GPX PATCH 拒绝 422）。
   - 校验 `ruff check`、`ruff format --check`、`pytest tests/unit -q` 与 `frontend` `pnpm check`。

## 阶段二：Android 跑步机状态、持久化与上传
1. 新增 `recording/TreadmillModels.kt`（会话、分段速度估算纯函数、默认标题、偏置偏好、上传项）。
2. 新增 `recording/TreadmillStore.kt`（`noBackupFilesDir/runnote_treadmill_v1.json` 原子读写，按 `accountKey` 隔离，保留 `RecordingDatabase` v1 不变）。
3. 新增 `recording/TreadmillController.kt`（互斥安全、开始/暂停/继续/调速/调坡/结束/放弃/保存/进程恢复）。
4. 新增 `recording/TreadmillUploadApi.kt` 与 `recording/TreadmillUploader.kt`（`POST /api/v1/activities`，`Idempotency-Key`，`expected_owner_id`，404/405 服务端未升级提示，复用 `UploadBackoff`）。
5. 扩展 `AuthorizedCompanionRepository.kt`、`RecordingUploadSource`（或独立 `TreadmillUploadSource`）、`RunNoteApplication.kt`、`MainActivity.kt`、`RecordUiState.kt`（`RecordingSupport` 追加可选 `treadmill` 字段，默认 `null` 不破坏旧测试）、`CompanionShell.kt`（黄色返回条支持跑步机 + `RecordingUploadEffects` 自动刷新）。
6. 扩展 `CompanionModels.kt`、`CompanionApiClient.kt`、`CompanionFormatters.kt`：解析 `isManualEditable`（`metricsVersion == "manual-v1" && !hasRoute`）、`isTreadmill`、`inclinePct`、`recordingMethod`；扩展 `ActivityUpdatePayload` 支持手动指标 PATCH。
7. 补充单元测试：`TreadmillModelsTest`、`TreadmillStoreTest`、`TreadmillUploadApiTest`。

## 阶段三：Android Liquid Glass 跑步机 UI 与详情升级
1. 新增 `ui/recording/TreadmillLiquidControls.kt`（`TreadmillGlassIconButton`、`TreadmillLiquidSlider`、`TreadmillDistanceRulerDial`、`TreadmillDetailRulerCard`、`TreadmillIcon` 矢量绘制）。
2. 新增 `ui/recording/TreadmillScreens.kt`（`TreadmillPreRunContent`、`TreadmillActivePage`、`TreadmillReviewPage` 及精确时长/距离/日期时间编辑弹窗）。
3. 更新 `ui/recording/RecordScreen.kt` 与 `ui/recording/RecordRoute.kt`：
   - `PreRunPage` 包裹 `RunNoteGlassBackdropHost`，接入 `RunNoteGlassSegmentBar`（`户外 GPS` / `跑步机`）、圆形玻璃返回钮与悬浮 `Dock` 底栏，保留全部既有 `record_*` 标签与标题。
   - 路由支持跑步机准备、实时计时（含 `keepScreenOn`）、核对/补录与本地队列展示；上传成功后触发同步回调。
4. 更新 `ui/screens/ActivityDetailScreen.kt`、`ui/activity/ActivityEditSupport.kt`、`ui/activity/ActivityDetailOverlays.kt`：
   - 详情页 `NoRoute` 且 `isTreadmill` 时显示可划动 `TreadmillDetailRulerCard`。
   - 编辑 Sheet 对手动记录追加距离、用时与坡度输入并下发 `PATCH`。
   - `DEFAULT_CATEGORY_SUGGESTIONS` 补充 `"跑步机"`。
5. 补充 UI 测试 `TreadmillScreenUiTest.kt`（模式切换、免定位开跑、计时/暂停/调速、快捷胶囊、核对校验、详情标尺、高对比与 320dp/200% 字号）。

## 阶段四：文档更新、验证与模拟器实测
1. 更新 `design/specs/android/design-system.md`（记录跑步机悬浮 `Dock` 与滑轨/标尺按住 `Loupe` 边界）与 `docs/116-treadmill-running.md`。
2. 执行完整本地验证：后端 lint/format/unit、前端 `pnpm check`、Android `verifyDesignTokens testDebugUnitTest assembleDebug`、隐私扫描。
3. 编译安装至 `runnote_api36` 模拟器，逐页截取并肉眼检查 01–04（含深浅色）。
