# 力量训练记录（P1a 后端与 Web · P1b Android）

个人训练 agent 路线的第一步：在跑步之外，结构化记录健身房的力量训练（动作、组、次数、重量）。设计见 `docs/superpowers/specs/2026-12-16-personal-training-agent-design.md` §5，实施计划见 `docs/superpowers/plans/2026-12-16-strength-training-p1a.md`。

## 1. 使用方式

- 登录后打开“跑步记录”，点页头的 **力量训练**，进入 `/activities/strength`。普通启用用户进入 `/workspace/activities/strength`。未登录访问时会跳转到登录页。
- **列表**：页头显示本月的训练次数、正式组数和训练量。下方按日期倒序列出每次训练的标题、动作名、组数和训练量，分页加载。
- **记录训练**（`/activities/strength/new`），Web 2.10.0 起是“选模板 → 逐组打卡”：
  - 页面最上方是本人的训练模板。点一个模板，就按它列出动作和每组的目标重量 × 次数，标题自动取模板名；此时每组都还没打勾。
  - 每组最后一列是 ✓：做完一组点一下，没打勾的组不保存，没有一组打勾的动作也不保存。打勾前可以改这组的数值。
  - 不选模板时就是空白记录：自己加动作和组，做完一组同样点 ✓。
  - 日期用全站通用的 `DatePicker`；标题可留空，留空时按时段自动命名，如“晚间力量训练”。
  - 动作名会从本人动作库和内置常用动作中给出补全建议。已知动作按其计量方式显示输入框：负重 × 次数、次数、时长（秒）。新动作需要选择计量方式和部位。
  - 动作库里的动作，名称下会写上次的成绩；组还是空的时可点“照上次”一次填入，填入的组同样逐组打勾。
  - 重量、次数、时长可以直接输入，也可以在数字上按住上下拖动来加减（触屏按住停顿约 200ms 进入拖动，避免影响正常滚屏）：重量每档 2.5 kg，次数 1，时长 5 秒，拖动时相邻的数值像一叠卡片显示在上下；键盘 ↑/↓ 同样加减一档。
  - “加一组”复制上一组的数值（新建时未打勾，编辑旧训练时默认打勾），“减一组”删掉最后一组；点组号可标记热身组。
  - 主观强度是带 − / + 的玻璃滑块（1–10，每档附文字，如 7 = 很吃力），拖动或点按前为“未填写”，不保存；备注可选。
- **训练模板**：在训练详情页点“存为模板”，按这次训练的动作和每组数值存成模板（RPE 不进模板）。名称已存在时会先提示，再点“覆盖模板”才替换。列表页底部列出全部模板，点模板可直接套用开始记录，也可删除；删除模板不影响已记录的训练。
- **详情**（`/activities/strength/{id}`）：
  - 按动作分节列出每一组，正式组附估算 1RM。
  - 打破此前纪录的动作会标出“新纪录”印章。
  - 可以编辑；删除前会弹出确认框。

## 2. 接口与隐私

全部接口挂在 `/api/v1/me/strength` 下，只读写本人数据。写操作需要 CSRF 校验（移动端用 Bearer）。

| 方法与路径 | 说明 |
| --- | --- |
| `GET /workouts?from&to&exercise_id&limit&offset` | 列表 `{items,total,limit,offset}` |
| `POST /workouts` | 一次请求创建整次训练（含所有组）。支持 `Idempotency-Key`：同一个键重放返回 200，键相同但内容不同返回 409 `IDEMPOTENCY_CONFLICT` |
| `GET` / `PATCH` / `DELETE /workouts/{id}` | 详情、修改元数据、删除 |
| `PUT /workouts/{id}/sets` | 整体替换这次训练的所有组 |
| `GET /exercises?status&q` / `POST /exercises` | 动作库 |
| `GET` / `PATCH` / `DELETE /exercises/{id}` | 动作详情、改名、归档、删除。被训练记录或模板使用过的动作只能归档（409 `EXERCISE_IN_USE`），也不能再改计量方式（409 `EXERCISE_MEASURE_LOCKED`） |
| `GET /exercises/{id}/history?limit` | 最近 N 次训练和历史最佳 |
| `GET /exercises/suggestions?q` | 本人动作在前，其后是尚未用过的内置动作 |
| `GET /summary?from&to` | 1–366 天区间，按周、部位、动作汇总 |
| `GET /templates?limit&offset` / `POST /templates` | 训练模板列表（按名称排序）与新建。每个账号最多 50 个（409 `STRENGTH_TEMPLATE_LIMIT`），名称不分大小写唯一（409 `STRENGTH_TEMPLATE_NAME_TAKEN`）。组与训练的组同样校验计量方式，但不接受 RPE |
| `GET` / `PUT` / `DELETE /templates/{id}` | 模板详情、整体替换（名称与全部计划组）、删除 |

**指标口径**（服务端计算，前端只负责格式化）：
- 训练量只计正式组，等于重量 × 次数；徒手动作计 0。
- 估算 1RM 用 Epley 公式，只对 1–12 次的负重组计算。
- 新纪录与这次之前的全部训练比较（先按日期，再按创建时间）。首次练习的动作不标记新纪录。

**隐私**：
- 力量训练是纯私人数据：不进入公开展示、分享、海报或 showcase，也没有新增任何公开接口。
- 他人的训练或动作 ID 统一返回 404，绝不返回 403。
- 账号删除时，训练、组、模板和动作随账号级联删除。

**与跑步数据的关系**：
- 力量训练使用独立的五张表（动作库、训练、组、模板、模板组），不写入 `activities`。跑步统计、连续天数、跑量目标、足迹和年报都不受影响。
- 写入不递增 `activity_data_version`，因此不会触发足迹重建。

**数据库**：迁移 `0037_strength_training`；训练模板是 `0039_strength_templates`（`strength_templates`、`strength_template_sets` 两张表，同样以 `(id, user_id)` 复合外键约束归属，动作外键为 RESTRICT）。升级后需要在目标库执行 `alembic upgrade head`，否则健康检查会返回 503。降级时如果库里已有力量训练数据（或模板），会拒绝执行。

**尚未包含**：动作库管理界面（改名、归档）；在 Web 上直接新建或逐项编辑模板（目前只能从一次训练存为模板、同名覆盖）；Android 端的模板与打卡。AI 读取力量训练见 `docs/118-ai-agent-memory.md`。

## 3. Android 快速录入（P1b）

### 使用方式

- 入口在“我的 › 训练 › 力量训练”。这一行的副标题会显示最近一次训练，有待上传的训练时改为显示待上传次数。
- **列表页**：
  - 顶部是“记录训练”按钮。
  - 有未上传成功的训练时，显示“待上传”分组。离线时提示连网后自动上传。服务器拒绝的训练会显示原因，可以重试或放弃。
  - 下方是“最近训练”，列出最近 20 次的标题、动作、组数和训练量。离线时只显示提示，不报错。
- **记录训练页**：
  - 日期用左右箭头切换，不能晚于今天。
  - 动作名输入时，下方按输入内容给出建议。建议来自本人动作库和内置常用动作，联网时刷新一次，并按账号缓存在本机，离线也能用。
  - 已知动作会锁定计量方式（负重×次数、次数、时长），只显示对应的输入框，避免提交后被服务器拒绝。新动作可以在三种计量方式中选择。
  - “加一组”复制上一组的数值。整行留空的组会被忽略；所有问题一次性标在对应的输入框下。
  - 保存后先写入本机队列，再上传，然后返回列表。
- **窄屏与大字号**：一行放不下或字号放大到 1.3 倍及以上时，每组改为“第 N 组”标题加上下排列的输入框。

### 接口、离线与隐私

- 复用 P1a 的接口：
  - 创建训练：`POST /api/v1/me/strength/workouts`。
  - 最近训练：`GET /workouts?limit=20`。
  - 动作库：`GET /exercises?status=active&limit=100` 加 `GET /exercises/suggestions`。
- 每次请求都用 Bearer 会话，会先核对当前会话的账号，请求体中带 `expected_owner_id`。账号不一致时服务器返回 409 `ACCOUNT_MISMATCH`，训练留在队列中，不会记到别的账号下。
- **离线队列**：
  - 训练保存在 `noBackupFilesDir/runnote_strength_v1.json`，按“服务器 + 账号”隔离，写入方式是原子替换。
  - 每次训练有一个固定的 `Idempotency-Key`，重试时沿用，所以丢失响应后重发不会产生重复记录。
  - 失败后按 5 秒到 5 分钟逐级退避，并遵守 `Retry-After`。
  - 进程被杀时正在上传的条目，下次会重新排队。
  - 已上传的只保留最近 5 条。
- **重传时机**：只在前台重传：App 回到前台、网络恢复、打开列表页时各触发一次，与身心健康日记的补传方式相同。
- **不发送的内容**：手机端不发送标题和备注，由服务器按时段命名。没有新增系统权限。

### 与设计稿的差异

- 入口放在“我的”，开跑入口没有加“力量”分段。
- 重量和次数用数字键盘输入，没有做步进器。
- 暂不支持 RPE、热身组和“整次复制上一次训练”。
- 手机上不能查看单次训练详情，详情和编辑仍在 Web 上。

## 4. 验证记录

2026-12-16 在本机运行。数据库是临时 PostgreSQL 18 集群中的 `runnote_strength_test`，已升级到 `0038_ai_agent_memory`。没有连接开发库，也没有修改 `.env`。

| 检查 | 结果 |
| --- | --- |
| 后端 `ruff check`、`ruff format --check`、契约是否最新 | 通过 |
| 后端 `pytest`（单元 + 集成，真实 PostGIS） | 1184 passed，1 skipped |
| `test_strength.py` | 10 passed。新增 `test_android_quick_entry_payload_over_bearer`：用移动端 Bearer 发送与 Android 客户端完全相同的请求体，验证重放返回同一 ID，以及 `ACCOUNT_MISMATCH` |
| 前端 `pnpm test`、`pnpm check`、`pnpm lint:style`、`pnpm build` | 589 passed；0 错误 0 警告；通过；构建成功 |
| `playwright.strength.config.ts` | 4 passed |
| Android：Gradle `verifyDesignTokens testDebugUnitTest assembleDebug`（与 CI 相同） | BUILD SUCCESSFUL；121 个测试类、1179 个测试，0 失败；debug APK 已生成 |
| 其中力量训练相关测试 | `StrengthEditorTest` 13、`StrengthApiTest` 7（MockWebServer）、`StrengthUploaderTest` 9（含两个上传器共享进程级上传门时不重复上传、已放弃的训练不会被复活）、`StrengthScreensTest` 9（Robolectric，以真实 ViewModel 走完录入、校验、入队和上传） |

**合并前审计**：另做了一轮代码审计，修复后上表为实际运行结果。主要修复：
- 动作列表与建议原本按名称倒序，改为按最近使用排序；无输入时返回全部内置动作，客户端离线词库不再缺动作；
- `1e30`、`-0.001`、`\x00`、跨年 `started_at` 等输入不再导致 500；0 次的组不再刷新最大重量；估算 1RM 的 `.x5` 舍入；
- Web 编辑时保留负重计时动作的重量，先校验日期再保存；`/activities/strength` 与 `/ai/memory` 加入受保护路由与 noindex；
- Android 上传器改为进程级共享，屏幕旋转后不再出现两个上传器重复上传；按退避时间自动重试；旧服务器 404 提示升级；固定偏移时区改用账号时区；退出登录前计入待上传训练；“放弃”需要二次确认。

**视觉验收**：
- **Web 力量训练页**：1440 / 768 / 390 宽，浅色与深色，截图在 `tmp/preview/strength-p1a/`。
- **Android**：Robolectric 软件渲染，截图在 `tmp/preview/strength-android/`。覆盖：
  - 列表与录入页，浅色与深色；
  - 离线状态；
  - 动作建议；
  - 320dp 宽、200% 字号。
- 窄屏大字号下，每组改为上下排列，“待上传”的操作按钮移到状态说明下方。这两处是看截图后修正的。
- 截图前已遵循 `UiTokenPolicyTest`（不写原始 dp）和 `OwnerHealthBoundaryTest`（力量训练代码不引用身心健康模块）两条架构约束。

**发现的问题与处理**：
- 第一次运行 `verify.py --full --test-db <库名>` 时，后端测试和 e2e 连到了 `.env` 里的主机。原因是 `--test-db` 会读取 `.env` 的 `DATABASE_URL`，只替换库名。那台主机的 5432 端口拒绝了连接，`conftest` 的身份核对也拒绝了它，所以没有任何数据写入开发库。之后改为只通过进程环境变量指定临时测试集群，这两步在上表中按重跑结果记录。
- 合成 UI 的 13 个失败在干净的 `HEAD` worktree 上同样失败：
  - 11 个在 `HEAD` 上必定失败：活动海报、年度回顾、足迹地图、身心健康设备摘要。原因多为本机 Chrome 的画布哈希不同，以及本机支持 Web Share。
  - 另外 2 个路线海报重绘用例在 `HEAD` 上重复 6 次失败 5 次。
  - 这些失败与本次改动无关，没有修改相应断言。
- 真实后端 e2e 的 2 个失败是既有问题：`period-report` 期望显示 `5 km`，组件显示 `5.0 km`；`tcx-import` 缺少时区标签。
- 运维单元测试的 37 个失败都在 `test_install_cjk_fonts`，这组测试依赖 Linux 的 `setsid` 和 `/proc`，只能在 CI 上运行。
- 合成 UI 中 `ai-assistant.spec.ts` 的“停止生成”用例是既有的不稳定用例：在 `HEAD` 上重复 12 次失败 3 次。

**未运行**：
- 没有在真机或模拟器上安装 APK 走一遍录入流程。
- 开发库没有执行 0037 / 0038 迁移。
- 开发服务没有重启。

