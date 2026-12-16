# P2 实施计划：AI 助手长期记忆与训练/健康工具

- 设计：`docs/superpowers/specs/2026-12-16-personal-training-agent-design.md` §6
- 前置：P1a（`docs/117-strength-training.md`）
- 结果：`docs/118-ai-agent-memory.md`

## 步骤

1. **数据**：
   - 迁移 `0038_ai_agent_memory`，新建 `ai_agent_documents` 与 `ai_agent_document_revisions`。
   - 模型注册到 `app/models/__init__.py`。
   - 降级时如果已有文档，拒绝执行。
2. **文档服务**（`ai_assistant/documents.py`）：
   - 内置默认模板。
   - 保存时锁定本人 users 行，检查 `base_revision` 是否冲突，并校验长度上限。
   - 写入修订，只保留最近 50 个。
   - 恢复历史版本时生成一个新版本。
   - `edit_memory` 支持 append、replace 和 remove。
3. **接口**：`/api/v1/ai-assistant/documents/{kind}` 的 GET 与 PUT，修订列表、单个版本、恢复。他人数据的隔离测试登记到 `CROSS_USER_TESTS`。
4. **工具**：
   - `training_tools.py`：力量训练汇总、动作历史、训练检索。
   - `health_tools.py`：每日健康数据。
   - `wellbeing_tools.py`：身心健康日记。
   - 每个工具都在 `privacy.TRAINING_REBUILDERS` 中按字段白名单重建。身心健康字段只对 `get_wellbeing` 放行，架构测试中的两条隔离规则各加一个例外。
5. **编排**：
   - 重写系统提示，顺序为规则、soul、memory、日期。
   - `update_memory` 在独立短事务中提交，并发出 SSE `memory_updated`。
   - `CONSENT_VERSION` 与 `PROMPT_VERSION` 改为 v2。
6. **前端**：
   - 契约重新生成。
   - `lib/api/ai-assistant.ts` 增加文档接口与 `memory_updated` 事件的解析。
   - 新增记忆页 `/ai/memory` 和对应的 workspace 页面。
   - 对话中显示“已更新记忆 · 查看 · 撤销”。
   - 同意卡片改为 v2 文案。
7. **测试**：
   - 后端单元测试：记忆编辑、提示词顺序、预算守护、身心健康字段的放行边界。
   - 集成测试：`test_ai_agent_memory.py`。
   - 前端：Vitest 解析器测试；合成 UI 测试 `ai-memory.spec.ts`，在 `ui-ai-assistant.mjs` 中补齐文档接口。
8. **验收**：
   - `scripts/verify.py --test-db`。
   - 三种视口，明暗两套主题。
   - 文档记录与设计稿的差异。
