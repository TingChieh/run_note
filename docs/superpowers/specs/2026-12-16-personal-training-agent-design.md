# 个人训练 Agent 与多类型训练记录设计

- 日期：2026-12-16
- 状态：已获用户确认（2026-12-16）；P1a 与 P1b 已实施（`docs/117-strength-training.md`），P2 已实施（`docs/118-ai-agent-memory.md`）。与本稿的差异分别记录在两份文档中；P3 未开始
- 范围：力量训练记录（后端、Web、Android）；AI 助手升级为带长期记忆（`soul.md` / `memory.md`）的个人训练 agent；AI 读取身心健康数据的规则变更；训练计划与每周复盘

## 1. 背景与目标

现有 AI 助手（`backend/app/modules/ai_assistant/`）是**无状态的只读问答器**：
- 每次对话从零开始，`ai_conversations` / `ai_messages` 只保存聊天记录，没有跨对话的长期事实；
- 10 个工具全部只读跑步数据（`get_running_summary`、`search_activities` 等），不能记录、不能规划；
- 不会主动输出，用户必须提问才有回答。

用户真正需要的是一个**了解自己的私人教练**：记得目标、伤病、作息与偏好，能结合跑步、力量训练、睡眠和身心状态来规划与复盘训练。同时，记录范围要从跑步扩展到健身房训练，比如“跑步机 5 km + 坐姿划船 3×12 45 kg”。

### 目标
1. **力量训练可记录**：按动作、组、次数、重量、RPE 结构化记录；服务端计算训练量、估算 1RM 和动作 PR；在健身房用 Android 端快速录入（“同上一组”“复制上次”）。
2. **长期记忆本地自建**：每个用户有两份 Markdown 文档：
   - `soul.md`：教练人设与原则，由用户编写；
   - `memory.md`：关于用户的长期事实，agent 和用户都能写。

   两份文档都存在自建的 PostgreSQL 中，跟随现有备份，可查看、编辑、查看历史、回滚，也可导出为 `.md` 文件或从 `.md` 导入。
3. **agent 看得全**：在本人同意的前提下，可读取跑步、力量训练、Health Connect 日汇总和身心健康日记。
4. **agent 能做事**：可以更新记忆；可以从自然语言生成训练记录和训练计划，**由用户确认后才写入**；每周自动复盘。

### 非目标
- 不引入向量库或 embedding。单用户场景下，“记忆文档 + 摘要 + 按需调用工具查询”足以覆盖。等记忆和历史明显超出上下文时再评估 pgvector。
- 本期不扩展骑行、游泳等其他有氧运动（见 §3 决策 2 的后续路径）。
- 不改变公开展示、分享、海报的数据边界：力量训练与身心健康数据一律不公开。
- 不提供医疗诊断，也不提供激进训练处方。

## 2. 已确认的用户决策（2026-12-16）

| 决策 | 结论 |
| --- | --- |
| AI 是否可读身心健康（wellbeing） | **可以**（本人、需同意）。公开、分享、海报、日志仍然禁止。 |
| 记忆形态 | 本地自建 `memory.md`、`soul.md` |
| 实施顺序 | 先做训练记录的数据基础，再做 agent |

## 3. 关键设计决策

### 决策 1：力量训练用独立表，不往 `activities` 加 `sport` 字段

上一轮讨论原本倾向于在 `activities` 上加 `sport`。核对代码后改为独立表，原因如下：
- `activities` 之外有 81 处引用 `Activity` 或 activities 模块，覆盖统计、连续记录、个人记录、年报、足迹、路线分组、Together、分享、展示、鞋里程、AI 工具等。`distance_m` 为 `NOT NULL`，多条 CHECK 约束都围绕距离和配速。如果力量训练进入这张表，**每个聚合都必须显式排除它**。漏掉一处，跑步次数、连续天数、跑量目标就会被悄悄污染，而且很难用架构测试兜底。
- 力量训练的核心数据是“动作 × 组”，和距离、轨迹、配速是两种形状。
- 一次健身房训练 = 已有的跑步机 activity + 一条力量训练记录，在时间线和 AI 视角里按日期合并展示即可。

后续若要加骑行、步行等**有距离的有氧运动**，再给 `activities` 加 `sport` 字段，默认 `run`，并在同一期审查全部聚合。那是另一份设计。

### 决策 2：`soul.md` / `memory.md` 存数据库，形态是 Markdown 文档

项目约定 PostgreSQL 是唯一的持久化中心，所以“本地自建”指数据留在自己的服务器和数据库里，而不是写成服务器文件系统上的文件。这样带来几点好处：
- 文档随现有备份和恢复流程一起走，权限隔离沿用 `user_id`；
- 修订历史可以回滚，可以应对 agent 写错记忆或被注入污染的情况；
- 支持导出和导入 `.md`，得到的就是真正的 `memory.md` / `soul.md` 文件，方便用编辑器维护或放进自己的笔记库。

### 决策 3：agent 写记忆直接生效，写业务数据必须确认

- **记忆**：agent 通过工具直接修改 `memory.md`。聊天里显示“已更新记忆”的变更提示，可以一键撤销。每次修改都留修订记录。如果每条记忆都要确认，体验会退化成填表。
- **soul.md**：agent 只能在回答中提出建议，不能直接改，以免人设被逐步漂移或被注入改写。
- **训练记录和计划**：agent 生成“待确认动作”，以卡片形式展示，用户点确认后由对应领域的 service 写入。agent 永远不静默写业务数据。

## 4. 分期

| 阶段 | 内容 | 依赖 |
| --- | --- | --- |
| **P1a** | 力量训练后端（模型、迁移、API、指标）+ 契约 + Web 查看、录入与编辑 | — |
| **P1b** | Android 健身房快速录入 + 离线幂等上传 | P1a |
| **P2** | agent 核心：soul / memory 文档、记忆工具、读取身心健康 / 健康日汇总 / 力量训练的工具、同意书 v2、规则变更 | P1a |
| **P3** | 待确认写操作（自然语言记训练）、训练计划、每周自动复盘 | P2 |

每个阶段单独开 PR、单独验证；需要上线的阶段按 SemVer 升 minor。

## 5. P1：力量训练记录

### 5.1 数据模型（新模块 `backend/app/modules/strength/`，1 个迁移）

**`strength_exercises`**：用户自己的动作库
- `id`、`user_id`（FK users，CASCADE）、`created_at`、`archived_at`；
- `name String(60)`：同一用户内按规范化名称唯一，即部分唯一索引 `(user_id, lower(name)) WHERE archived_at IS NULL`；
- `muscle_group String(20)`：CHECK 取值 `chest/back/shoulders/arms/legs/glutes/core/full_body/cardio/other`；
- `equipment String(20)`：CHECK 取值 `barbell/dumbbell/machine/cable/bodyweight/kettlebell/band/other`；
- `measure String(16)`：CHECK 取值 `weight_reps/reps/duration`，分别对应负重×次数、徒手次数、计时（平板支撑）。

预置动作**不建全局表，也不在迁移里写种子数据**，而是在 `strength/catalog.py` 中以常量提供约 40 个常用动作（名称、肌群、器械、计量方式），只用于输入建议。用户第一次用某个名称记录时，service 才在其动作库中创建这一行。

**`strength_workouts`**：一次力量训练
- `id`、`user_id`、`workout_date Date`、`timezone String(64)`；
- `started_at` / `ended_at`：可空，`DateTime(timezone=True)`，CHECK 起止时间顺序；
- `title String(120)`：为空时按时段自动生成，如“晚间力量训练”；
- `notes Text`：不超过 5000 字；
- `perceived_effort SmallInteger`：1–10，可空；
- `quality_summary JSONB`：沿用跑步机方案的 `_idempotency_key` / `_idempotency_hash` 内部键，序列化时剥离；
- `created_at` / `updated_at`。
- 唯一约束 `(id, user_id)`，供子表复合外键使用。

**`strength_sets`**：组
- `id`、`user_id`、`workout_id`：复合 FK `(workout_id, user_id)`，CASCADE；
- `exercise_id`：复合 FK `(exercise_id, user_id)`，RESTRICT，已被使用的动作只能归档不能删除；
- `exercise_order SmallInteger`：动作在本次训练中的顺序；`set_index SmallInteger`：组序号；
- `reps SmallInteger`：0–1000；`weight_kg Numeric(6,2)`：0–1000；`duration_seconds Integer`：0–86400；三者均可空；
- `rpe Numeric(3,1)`：1–10，可空；`is_warmup Boolean`：默认 false。
- 唯一约束 `(workout_id, exercise_order, set_index)`。
- 计量方式的一致性无法靠跨表 CHECK 保证，由 service 校验：`weight_reps` 需要 reps，weight 可选，徒手动作 weight 可为 0；`reps` 需要 reps；`duration` 需要 duration_seconds。

所有写操作都在 `lock_owner(db, owner)` 内执行，**不递增** `activity_data_version`。实施时发现这个计数器同时驱动足迹快照的重建（`footprints/worker.py`），而力量训练与足迹无关，递增它会让足迹白白重算。AI 回答“过时”标记对力量训练的覆盖留到 P2，届时单独设计。

### 5.2 服务端权威指标（`strength/metrics.py`）
- **训练量** = Σ(reps × weight_kg)，排除热身组。按训练、动作、肌群、周聚合。
- **估算 1RM**：Epley 公式 `w × (1 + reps/30)`，只对 1–12 次的组计算，超出范围返回空并说明原因。
- **动作 PR**：最大重量、最佳估算 1RM、单组最大训练量、最多次数（徒手）、最长时长（计时）。
- 前端只负责格式化，与“距离、用时、配速以服务端为准”保持一致。

### 5.3 API（`/api/v1/me/strength`，全部为本人数据，需登录）

实施时沿用本人数据的 `/api/v1/me/...` 前缀（与跑鞋、身心健康一致）。

| 方法与路径 | 说明 |
| --- | --- |
| `GET /workouts?from&to&exercise_id&limit&offset` | 列表 `{items,total,limit,offset}`，每项含动作数、组数、训练量摘要 |
| `POST /workouts` | 整次训练连同组一起创建；支持可选 `Idempotency-Key`，规则同跑步机：重放返回 200，摘要不一致返回 409 |
| `GET /workouts/{id}` | 详情：动作 → 组，附本次指标与“本次打破的 PR” |
| `PATCH /workouts/{id}` | 修改元数据（`exclude_unset`，至少提交一个字段） |
| `PUT /workouts/{id}/sets` | 整体替换本次的组，避免逐组 CRUD 的竞态 |
| `DELETE /workouts/{id}` | 删除 |
| `GET /exercises` / `POST /exercises` / `PATCH /exercises/{id}` | 动作库（归档代替删除） |
| `GET /exercises/{id}/history?limit` | 最近 N 次训练的组明细与 PR，用于“复制上次” |
| `GET /exercises/suggestions?q` | 本人动作库 + 预置目录的合并建议 |
| `GET /summary?from&to` | 按周、肌群、动作汇总训练量、训练次数和 PR |

- 请求体继承 `StrictInput`，响应用 `envelope` 并声明 `response_model`。
- 按 ID 访问的路由（workouts 和 exercises 各自的 `{id}`）都要写“他人 ID 返回 404 且数据不变”的集成测试，并登记到 `CROSS_USER_TESTS`。
- 新模型注册到 `app/models/__init__.py`，router 注册到 `app/main.py`，然后重新生成 `api.ts`。
- 公开展示、分享、showcase **不新增任何力量训练接口**。

### 5.4 Web（P1a）
- 入口（实施后）：`/activities/strength` 作为“跑步记录”的子页面，由跑步记录页头的“力量训练”按钮进入，导航仍高亮“跑步记录”，不新增一级导航；工作区对应 `/workspace/activities/strength`。动作库管理（改名、归档）的 Web 界面不在 P1a，接口已就绪。
- 列表页用账簿式排版：日期 / 动作 / 组 × 次 × 重量。
- 录入和编辑页属于操作型界面，以可用性为先：原生控件、键盘可完成、动作名称自动补全。
- 合成 API（`tests/fixtures/ui-api.mjs`）同步补齐新接口。

### 5.5 Android（P1b）
- 在“开跑”入口的分段条中加“力量”模式，或放在记录页的同级入口；具体以 `design/specs/android/` 为准。
- 录入流程：选动作（最近使用的排前面，支持搜索）→ 用步进器调重量和次数 →“同上一组”一键复制 → 可选 RPE → 下一个动作；也可以从“上次这组训练”整体复制。
- 复用跑步机方案的离线队列与 `Idempotency-Key` 上传模式（按 `(server, account)` 隔离）。
- 不新增系统权限。

> **实施情况（2026-12-16）**：入口放在“我的 › 训练 › 力量训练”，开跑分段条未改动。重量和次数用数字键盘输入，没有做步进器。“加一组”会复制上一组；RPE 和“整次复制上一次训练”暂未实现。离线队列与幂等上传已按本节实现。详见 `docs/117-strength-training.md` §3。

## 6. P2：个人 agent 核心

### 6.1 记忆文档

**`ai_agent_documents`**
- 主键 `(user_id, kind)`，`kind` CHECK 取值 `soul/memory`；
- `content Text`：`soul` 不超过 2,000 字符，`memory` 不超过 6,000 字符（实施时按 token 预算降为 1,000 / 3,000，见 `docs/118` §2）；
- `revision Integer`；`updated_by String(16)`：CHECK 取值 `user/assistant`；`updated_at`。

**`ai_agent_document_revisions`**
- `id`、`user_id`、`kind`、`revision`、`content`、`updated_by`；
- `source_message_id`：可空，指向触发本次修改的 AI 消息；
- `created_at`；
- 每份文档保留最近 50 个修订，超出部分在写入时裁剪。

**默认内容**：尚未编辑时使用代码内置模板，首次保存时才落库。
- `soul.md`：私人训练教练的角色、语气（直接、具体、简体中文）、原则（以数据为准、保守安全、不做医疗诊断、承认不确定性）。
- `memory.md`：预置空的分节骨架：`## 关于我`、`## 目标`、`## 身体与伤病`、`## 作息与偏好`、`## 训练要点`、`## 近期观察`。

**接口**（挂在 `/api/v1/ai-assistant/documents` 下）

| 方法与路径 | 说明 |
| --- | --- |
| `GET /{kind}` | 内容与 revision |
| `PUT /{kind}` | 请求体 `{content, base_revision}`，revision 不一致时返回 409 `DOCUMENT_CONFLICT` |
| `GET /{kind}/revisions` | 修订列表，`POST /{kind}/revisions/{revision}/restore` 回滚 |
| `GET /{kind}/export` | 以 `text/markdown` 附件下载 `soul.md` / `memory.md` |

导入走 `PUT`：前端读取本地 `.md` 文件后提交，不新增文件上传入口。

### 6.2 上下文组装
- 系统提示由三部分组成：固定的安全与数据规则 → `soul.md` → `memory.md` → 本地日期与时区。
- `soul.md` 和 `memory.md` 放在系统提示前部并保持稳定，以利用供应商的前缀缓存（现有消息表已记录 `cached_input_tokens`）。
- 预算调整：现有 `PER_ROUND_INPUT_TOKEN_ALLOWANCE = 10_000`，而保守估算按 3 token/中文字计算，满额的 soul + memory 约 2.4 万 token，原有余量不够。改为按“固定部分 + 文档实际长度”动态计算每轮预算，并同步上调 `ai_daily_token_budget` 的默认值。具体数字在实施时用估算函数实测后确定。

### 6.3 工具

**新增只读工具**
- `get_strength_summary(from, to)`：按周、肌群、动作汇总训练量和 PR。
- `get_exercise_history(name 或 id, limit)`：某个动作最近的组明细与估算 1RM 趋势。
- `search_strength_workouts(from, to, exercise)`。
- `get_daily_health(from, to)`：Health Connect 日汇总，包括睡眠分期、静息心率、HRV、体重。
- `get_wellbeing(from, to)`：身心健康日记，包括评分（情绪、焦虑、精力、专注、功能）、睡眠、症状名称与严重度、服药依从性摘要。**自由文本备注默认不包含**，见 §9 待确认 1。
- `get_training_overview(from, to)`：按日期合并跑步、力量训练、健康、身心状态的一张总表，供复盘使用。

**新增写工具**
- `update_memory`：操作包括 `append(section, text)`、`replace(old_text, new_text)`、`remove(text)`。`old_text` 必须唯一匹配，否则把错误返回给模型重试。
  - 在独立的短写事务中执行：锁住文档行，校验长度上限，写入修订记录。
  - SSE 事件 `memory_updated` 携带修订号，前端据此显示提示和撤销入口。

**执行方式**：现有工具在独立会话中执行并回滚（`_run_tool_in_isolated_session`）。写工具另走一条“独立会话 + 提交”的路径，属于 AGENTS.md §3 已列出的 `ai_assistant` 提交例外。

### 6.4 身心健康开放与规则变更

| 位置 | 变更 |
| --- | --- |
| AGENTS.md §8“私人数据边界” | 改为：wellbeing 仍是私人数据，**仅本人的 AI 助手**在用户同意后可通过专用工具读取；展示、分享、海报、公开主页、日志仍然禁止；不新增公开接口，写入路径不调用 `lock_owner` |
| `test_architecture.py::test_private_wellbeing_module_is_not_imported_elsewhere` | 白名单只增加一个文件 `app/modules/ai_assistant/wellbeing_tools.py`。这是该测试例外清单中唯一一次扩大，需在 PR 中说明依据 |
| `privacy.py` | 移出 `FORBIDDEN_OUTBOUND_KEYS` 中的 wellbeing 字段，改为 wellbeing 工具专用的字段白名单重建；其它工具仍沿用原有白名单 |
| 系统提示规则 6 | 改为说明可读取的范围和仍然不可读取的范围（照片、精确坐标、他人数据） |
| 同意书 | `CONSENT_VERSION` 升级为 `ai-assistant-v2`。同意页列明会发送给 AI 供应商的内容：soul / memory 全文、身心健康指标、健康日汇总、训练数据。旧同意不再有效，需要重新同意 |
| 日志 | 任何日志都不得输出 soul / memory 内容或身心健康字段（现有 provider 已不记录请求体和模型文本，补充测试守护） |

### 6.5 前端
- 在 AI 页增加“记忆”面板：查看和编辑 `soul.md` / `memory.md`，查看修订、回滚、导出与导入。编辑器用原生 `textarea`，配合 Markdown 预览。
- 聊天中的 `memory_updated` 提示显示为一行“已更新记忆 · 撤销”。
- 合成 API 补齐文档接口与新的 SSE 事件。

> **P2 实施情况（2026-12-16）**，与上文的差异如下：
> - 文档上限降为 1,000 / 3,000 字，每轮预算和每日配额均未调整；预算没有改成动态计算，等有真实用量后再定。
> - 没有做 `/export` 接口，导出在浏览器本地完成。
> - `get_training_overview` 暂未实现。
> - 身心健康备注不发送，所以没有做备注开关。
>
> 详见 `docs/118-ai-agent-memory.md`。

## 7. P3：写操作、训练计划、每周复盘

### 7.1 待确认动作（`ai_pending_actions`）
- 字段：`id`、`user_id`、`message_id`；`kind`：CHECK 取值 `log_strength_workout/log_manual_activity/create_plan/update_plan`；`payload JSONB`；`status`：`proposed/applied/discarded/expired`；`expires_at`（24 小时）；`applied_ref UUID`。
- agent 通过 `propose_*` 工具生成动作，`payload` 必须通过与目标接口相同的 Pydantic schema 校验。前端用 `ui_blocks` 渲染为确认卡片，用户可以先编辑再确认。
- `POST /api/v1/ai-assistant/actions/{id}/apply`：调用领域 service，例如 `strength.service.create_workout` 或 `activities.service.create_manual`，不复制业务逻辑。同一动作只能应用一次。
- `POST /actions/{id}/discard`：放弃该动作。

### 7.2 训练计划
- `training_plans`：`id`、`user_id`、`title`、`goal`、`start_date`、`end_date`、`status`（`active/archived`），同一用户同一时间只能有一个 active 计划。
- `planned_sessions`：`plan_id`、`date`；`kind`：`run/strength/rest/other`；`target JSONB`，即结构化目标：跑步填距离、配速区间、时长，力量训练填动作列表；`status`：`planned/done/skipped`；`matched_activity_id` / `matched_workout_id` 可空。
- 同一天出现实际训练时，服务端按规则自动匹配，可手动修正。
- agent 只能通过待确认动作创建或修改计划。

### 7.3 每周复盘
- 后台任务用 `session_factory` 自建会话，沿用 footprints 的模式。每周一按用户时区，为“已同意且开启复盘”的用户生成上周复盘：数据总结、计划完成度、身心状态关联、下周建议，并可能附带记忆更新。
- 复盘写入固定的“每周复盘”会话，受个人和站点的 token 预算约束；预算不足时跳过并记录原因。
- Android 推送提醒留到后续，本期只在 App 和 Web 中显示未读标记。

## 8. 验证计划
- **P1a**
  - 单元测试：指标计算（训练量、1RM 边界、PR）、计量方式一致性校验。
  - 集成测试：CRUD、幂等重放与冲突、跨用户 404、`activity_data_version` 递增、整体替换组的原子性。
  - 架构测试全绿；重新生成契约后 `pnpm check`、`pnpm lint:style`、`pnpm test`、`pnpm build` 通过，并跑新增的 Playwright 合成 UI 配置。
  - 按 AGENTS.md §9 做三种视口 × 明暗主题的视觉验收。
- **P1b**：Android 单元测试覆盖离线队列和幂等；在真机或模拟器上走完录入流程。
- **P2**
  - 文档修订和冲突的集成测试；`update_memory` 的唯一匹配和长度上限测试。
  - privacy 测试：wellbeing 字段只出现在 wellbeing 工具的输出中，其它工具仍会拦截；日志中没有记忆内容。
  - 同意书 v2：旧同意被拒绝。
  - token 预算估算测试。
- **P3**：待确认动作的单次应用、过期、校验失败；计划自动匹配；复盘任务的预算跳过。
- 每个阶段提交前运行 `python3 scripts/verify.py`。涉及数据库时加 `--test-db`，结果以 PR 上的 CI 为准。

## 9. 已确认事项（2026-12-16，用户同意按建议执行）
1. **自由文本是否发给 AI**：P2 先不发送身心健康日记备注、活动备注、跑步日记正文，加一个“允许 AI 读取我的备注”开关，默认关闭。
2. **AI 供应商**：目前接的是 DeepSeek（OpenAI 兼容接口），是否更换留到 P2 实测后再定，本设计不绑定供应商。
3. **命名**：AI 页是否改名为“教练”，P2 时再定。
