# 力量训练记录 P1a 实施计划

- 日期：2026-12-16
- 设计：`docs/superpowers/specs/2026-12-16-personal-training-agent-design.md` §5
- 范围：后端模块、迁移、API、契约、Web 查看/录入/编辑/删除；Android 录入属于 P1b

## 步骤

1. **后端模块 `app/modules/strength/`**
   - `model.py`：`strength_exercises` / `strength_workouts` / `strength_sets`，子表使用 `(id, user_id)` 复合外键，组 → 动作为 RESTRICT，组 → 训练为 CASCADE。
   - `catalog.py`：内置动作建议（常量，不入库）。
   - `metrics.py`：训练量、Epley 估算 1RM、最佳值与新纪录判定（纯函数）。
   - `schema.py`：`StrictInput` 请求体；重量按 0.01 kg、RPE 按 0.5 量化；单次训练最多 30 个动作、200 组。
   - `service.py`：归属过滤（他人 ID 一律 404）、`lock_owner` 串行化写入、按名称查找或创建动作（已归档的同名动作会恢复）、`Idempotency-Key` 幂等创建、整体替换组。
   - `router.py`：挂在 `/api/v1/me/strength`，注册到 `app/main.py`，模型注册到 `app/models/__init__.py`。
2. **迁移 `0037_strength_training`**：降级时如果有数据就抛出 `RuntimeError`。
3. **测试**
   - 单元测试：`tests/unit/test_strength_metrics.py`。
   - 集成测试：`tests/integration/test_strength.py`。
   - 跨用户 404 测试登记到 `CROSS_USER_TESTS`。
   - 同步 `test_schema.py` 的 head 与表清单。
4. **契约**：`python -m app.contract.typescript` 重新生成 `api.ts`。
5. **前端**
   - `lib/api/strength.ts`：逐字段的运行时校验，以及标签格式化。
   - `lib/components/strength/`：列表、表单、详情三个页面组件和日期格式化工具。
   - 路由：`/activities/strength`（含 `new`、`[id]`、`[id]/edit`）与对应的工作区镜像。
   - 跑步记录页头加“力量训练”入口。
6. **合成 UI**
   - 夹具 `tests/fixtures/ui-strength.mjs`。
   - 用例 `tests/ui/strength.spec.ts`，并加入 `playwright.ui.config.ts`。
   - 专项配置 `playwright.strength.config.ts`。
7. **验收**
   - 后端：Ruff、单元测试、全量集成测试，在临时原生集群的 `_test` 库上运行。
   - 前端：`pnpm check` / `lint:style` / `test` / `build`、专项 Playwright、相关 UI 回归。
   - 视觉：三种视口 × 两种主题的截图；最后运行 `scripts/verify.py`。
8. **文档**：`docs/117-strength-training.md`；在设计稿中记录与原方案的偏差。

## 与设计稿的偏差

- 接口前缀改为 `/api/v1/me/strength`，与其它本人数据保持一致。
- 写入不递增 `activity_data_version`（会触发足迹重建）。
- Web 入口是跑步记录的子页面；动作库管理界面延后。
