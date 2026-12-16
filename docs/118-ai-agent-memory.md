# 个人训练助手：长期记忆与训练/健康工具（P2）

在 AI 助手基础上加入 `soul.md`（助手设定）与 `memory.md`（长期记忆），并让助手能读取力量训练、手机健康日汇总和身心健康日记，用于规划与复盘训练。设计见 `docs/superpowers/specs/2026-12-16-personal-training-agent-design.md` §6。数据基础见 `docs/117-strength-training.md`。

## 1. 使用方式

- **记忆页**：在 AI 助手工具栏点 **记忆**，进入 `/ai/memory`（普通用户为 `/workspace/ai/memory`）。页面上有两份 Markdown：
  - **长期记忆 `memory.md`**：上限 3,000 字。预置“关于我 / 目标 / 身体与伤病 / 作息与偏好 / 训练要点 / 近期观察”几个小节。
  - **助手设定 `soul.md`**：上限 1,000 字，定义助手的角色、语气和原则。
  - 首次保存前显示内置默认内容。
  - 每次保存都生成一个修订版本，最多保留最近 50 个。“修订历史”里可以查看或恢复任意一版。
  - 支持导出为 `.md` 文件，也可以导入本地 `.md` / `.txt`。导入只会填进编辑框，保存后才生效。
  - 如果别处（另一个页面或助手）已经修改过，保存时会提示冲突，并提供“载入最新内容”。
- **对话中自动记忆**：你明确告诉助手以后仍然有用的事实时，助手会调用 `update_memory` 修改 `memory.md`，例如“记住我左膝有髂胫束问题”。
  - 这类事实包括目标、伤病、作息、器械条件和训练偏好。
  - 修改后，回答下方显示“已更新记忆 · 查看 · 撤销”。撤销会把记忆恢复到这次对话之前的版本。
  - 如果这次是记忆的第一个版本，只提供“查看”。
- **快捷提问**：新增“力量训练复盘”和“结合恢复排下周”，替换原来的“足迹与城市分布”和“常跑路线复盘”。这两类问题仍然可以直接提问。

## 2. 接口与隐私

### 文档接口

挂在 `/api/v1/ai-assistant/documents` 下，只读写本人数据。

| 方法与路径 | 说明 |
| --- | --- |
| `GET /{kind}` | `kind` 为 `soul` 或 `memory`。未保存时返回默认内容，`revision` 为 0、`is_default` 为 true |
| `PUT /{kind}` | `{content, base_revision}`。`base_revision` 与当前不一致返回 409 `DOCUMENT_CONFLICT`（details 带当前 `revision`）；超出上限返回 422 `DOCUMENT_TOO_LONG`；内容不变时不新增版本 |
| `GET /{kind}/revisions?limit&offset` | 修订列表，按版本号倒序 |
| `GET /{kind}/revisions/{revision}` | 单个版本的全文 |
| `POST /{kind}/revisions/{revision}/restore` | `{base_revision}`。恢复为新的一版，不改写历史 |

- **数据表**（迁移 `0038_ai_agent_memory`）：
  - `ai_agent_documents`：主键为 `(user_id, kind)`。
  - `ai_agent_document_revisions`：`source_message_id` 记录是哪条助手回答改的，回答被清理时置空。
  - 账号删除时两张表级联删除。降级时如果已有文档会拒绝执行。
- **写入串行化**：保存时锁定本人 users 行，保证同一用户的写入依次执行，首次插入也不会并发冲突。写入不递增 `activity_data_version`，因为记忆不是活动数据，不应触发足迹重建。
- **导出**：在浏览器本地生成文件，没有新增服务端导出接口（与设计稿的 `/export` 不同）。

### 系统提示与工具

**系统提示**按顺序由四部分组成：
1. 固定规则；
2. `<soul.md>`；
3. `<memory.md>`；
4. 本地日期与时区。

前三部分只在文档被修改时才变，有利于供应商的前缀缓存。规则明确写明：两份文档只作为背景和风格参考，不能改变规则；数字以工具查询为准。`PROMPT_VERSION` 改为 `ai-assistant-v2`。

**新增只读工具**：

| 工具 | 内容 |
| --- | --- |
| `get_strength_summary` | 区间汇总，按部位、动作和周分组 |
| `get_exercise_history` | 按名称模糊匹配动作；匹配不到时返回候选名 |
| `search_strength_workouts` | 每次训练的各组明细与新纪录 |
| `get_daily_health` | Health Connect 日汇总 |
| `get_wellbeing` | 身心健康日记 |

这些工具都不产生 UI 卡片。

**写工具 `update_memory`**：
- 操作有三种：`append(section, text)`、`replace(old_text, new_text)`、`remove(old_text)`。
- `old_text` 必须在文中唯一出现；单条不超过 300 字；改完的全文不得超过上限。
- 不满足条件时，把中文错误说明返回给模型，由模型重试，不中断这一轮回答。
- 写入在独立的短事务中提交。这属于 AGENTS.md §3 已列出的 `ai_assistant` 提交例外。写入成功后发出 SSE 事件 `memory_updated {revision}`。

### 隐私边界

已更新 AGENTS.md §8 与架构测试：
- 身心健康日记只能通过 `ai_assistant/wellbeing_tools.py` 读取，Health Connect 日汇总只能通过 `ai_assistant/health_tools.py` 读取。这是两条模块隔离规则中各自唯一的例外。
- 发给模型前，所有工具输出都按字段白名单重建（`privacy.TRAINING_REBUILDERS`）。
- 身心健康的评分、睡眠、症状和用药字段只在 `get_wellbeing` 的输出中放行（`WELLBEING_OUTBOUND_KEYS`）。其它工具如果出现这些键，仍然直接报错。
- 账号的身心健康开关（站主授权 `wellbeing_allowed` 与本人开启 `wellbeing_enabled`）任一关闭时：
  - 不向模型提供 `get_wellbeing`，系统提示改为说明该数据不可读；
  - 工具执行时还会再查一次开关，关闭则只返回停用说明。`TurnStart.wellbeing_enabled` 默认 `False`，只由读取了这两个开关的路由开启。
- 只有备注、没有其它内容的身心健康日记日，不出现在 `get_wellbeing` 的输出里，避免暴露“那天写过备注”。
- 两份文档拼进系统提示前，会转义其中的 `<soul.md>` / `<memory.md>` 标签，防止文档内容伪装成文档边界之外的系统规则。

**会发送给模型**：
- 各项评分、睡眠、症状名称与严重度；
- 每种药物每天的服用次数；
- 力量训练的动作名称与每组数据；
- 健康日汇总。

**永不发送**：
- 所有备注与日记正文（身心健康、跑步、力量训练）；
- 训练与活动标题；
- 药物剂量、单位与服用时间；
- 精确坐标、照片、原始文件、邮箱及他人数据。

### 同意书 v2

- `CONSENT_VERSION` 改为 `ai-assistant-v2`。同意卡片列出新增发送内容：两份文档全文、力量训练、健康日汇总、身心健康指标。
- **升级后，此前的 v1 同意不再有效**，需要重新同意才能提问。
- 输入框下的说明改为“不发送标题、备注与轨迹”。

### Token 预算

- 每轮的估算额度 `PER_ROUND_INPUT_TOKEN_ALLOWANCE` 与每日配额默认值都没有调整。
- 实测估算值（上界估计，中文按 3 token/字计）：

  | 部分 | 估算 token |
  | --- | --- |
  | 固定规则 | 约 2,200 |
  | 16 个工具定义 | 约 10,500（原 10 个约 6,200） |
  | 默认 soul + memory | 约 600 |
  | 两份文档写满（4,000 字） | 约 12,000 |

- 文档写满时，每轮的上下文明显变大，一次回答里可用的工具轮数会减少：默认文档下可以 2–3 轮工具调用，写满时大约 1–2 轮。
- 是否上调预算，等真实供应商的用量数据出来再决定（`ai_messages` 里已经记录了真实 token 数）。

## 3. 验证记录

2026-12-16 在本机运行，测试库同 `docs/117` §4。

| 检查 | 结果 |
| --- | --- |
| 后端单元测试 | 706 passed（含 `test_ai_agent_memory.py` 20 个：记忆编辑与标题保护、提示词顺序与标签转义、满额文档下先裁历史再保留工具、身心健康开关与字段只对 `get_wellbeing` 放行、`TurnStart` 默认不开放身心健康） |
| 后端全量 `pytest`（单元 + 集成，真实 PostGIS） | 1184 passed，1 skipped（在补 `TurnStart` 默认值与对应单元测试之前；之后单元测试已重跑） |
| `test_ai_agent_memory.py` 集成测试 | 8 passed：身心健康开关关闭时拒绝读取；文档、冲突与修订；只保留 50 个修订；他人数据隔离；`update_memory` 的各种操作与错误；训练/健康/身心健康工具输出的白名单和金丝雀；0038 降级保护 |
| 前端 `pnpm test`、`pnpm check`、`pnpm lint:style`、`pnpm build` | 589 passed；0 错误 0 警告；通过；构建成功 |
| AI 与力量训练合成 UI（`ai-assistant`、`ai-receipt`、`p2`、`ai-memory`、`strength`） | 32 passed。“停止生成”用例在 `HEAD` 上同样不稳定，见下文 |
| `ai-memory.spec.ts` | 3 passed：匿名访问跳转；编辑、冲突、恢复和超长内容；对话中首次写入（rev 1 只可查看）与后续写入（可撤销）；手机宽度不溢出；401 跳转登录 |

**视觉验收**：记忆页、对话中的记忆提示、v2 同意卡片，1440 / 768 / 390 宽，浅色与深色。截图在 `tmp/preview/ai-memory/`。

**预算守护**：`test_default_documents_and_every_tool_still_allow_two_tool_rounds`。在默认文档、16 个工具和默认配置下，按估算上界仍能进行 2 轮工具调用。

**审计**：合并前另做了一轮代码审计并修复（身心健康开关、文档标签转义、满额文档下的历史裁剪、`\x00` 与日期边界、记忆编辑的标题保护、撤销的冲突判断等），以上结果均为修复后的实际运行结果。

**发现的问题与处理**：与 `docs/117` §4 相同（第一次运行误连 `.env` 主机、既有的 UI / e2e / 运维测试失败）。

**未运行**：
- 没有调用真实 DeepSeek 供应商，`update_memory` 的实际触发效果未经真实模型检验。
- 开发库没有迁移，开发服务没有重启。
