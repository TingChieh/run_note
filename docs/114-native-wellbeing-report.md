# 114 — 原生 Android 身心记录总结与 CSV 导出（Phase 3B）

本文记录 Run Note 原生 Android 客户端（`android-native/`）item 272 phase 3B 的实现：仅站主可用的**身心记录总结**页面（`health/report`）与三种 **CSV 导出分享**（`entries` / `doses` / `symptoms`）。本次工作不改动后端、数据库、Web、Health Connect、AI 助手或应用版本号。

---

## 1. 范围与入口

- **路由**：从“健康与身心”每日页（`DailyHealthScreen`）的“总结”操作按钮，或“趋势”页（`WellbeingTrendsScreen`）范围选择器下方的 tonal 正文按钮（“查看总结与导出 CSV”，`trends_open_report`）进入二级推送页 `health/report`，顶栏标题为“总结”，支持返回导航。
- **权限边界**：仅站主账号可用。请求发起前均校验已绑定账号与规范化后的同源服务器配置（`AuthorizedCompanionRepository.forAccount`）；账号或服务器不一致时直接拒绝请求，不发往网络；登出后所有状态仅存在于内存，退出页面后自动销毁。

---

## 2. 接口契约与严格解析

1. **总结接口**：`GET /api/v1/me/wellbeing/report?from=YYYY-MM-DD&to=YYYY-MM-DD`
   - 后端路由 `backend/app/modules/wellbeing/router.py` 定义的查询参数名为 `from` 与 `to`（返回体字段为 `start` 与 `end`），原生客户端严格发送 `from` / `to` 以与现有后端及 OpenAPI 契约保持一致。
   - 客户端按账号时区（`session.user.timezone`，缺失或非法时回退至设备时区）计算初始日期，并在首次成功加载总结后改以服务端 `generated_on` 作为当前 `today`；在发起请求前阻止 `from > to`、自定义结束日期晚于 `today` 或跨度超过 `366` 天的查询。
   - 严格解析全部使用字段：`start`、`end`、`timezone`、`generated_on`、`coverage`、`series`、`ratings`、`weekly`、`sleep`、`medications`、`doses`、`symptoms`、`symptom_events`、`notes`。
   - 校验要点：响应 `start`/`end` 必须与请求范围完全一致；范围不得超过 366 天；`series` 日期必须覆盖 `[start, end]` 且严格按日连续递增；拒绝缺字段、非法空值、非法评分键名、越界评分、非有限数值、负的 `minutes_before`、不合法的时间字符串等；绝不把缺失值强转为 `0`。
   - 与 Web 行为对齐，同时请求紧邻前一段等长日期范围的数据用于对比差值。若当前范围成功但前一段请求失败，仍正常展示当前总结并隐藏对比涨跌。
   - 401 经 `AuthorizedCompanionRepository.forAccount` 仅刷新令牌一次；404 / 422 / 超时与网络故障映射为可读中文状态。

2. **CSV 导出接口**：`GET /api/v1/me/wellbeing/report.csv?from=YYYY-MM-DD&to=YYYY-MM-DD&kind=entries|doses|symptoms`
   - 仅发送 `Accept`、`Cache-Control` 与 `Authorization`（Bearer 鉴权）请求头，不携带 Cookie 或 CSRF 头；遇到 401 时同样经 `AuthorizedCompanionRepository.forAccount` 刷新令牌一次。
   - 要求状态码为 `200` 且 `Content-Type` 媒体类型为 `text/csv`（支持 `; charset=utf-8`）；强制单次请求超时（`15s`）与字节上限（`10 MiB`）。
   - 响应体在内存写入应用私有缓存下的唯一不可变子目录 `cacheDir/wellbeing-exports/<timestamp>-<uuid>/`（内含清洗后的规范文件名 `wellbeing-<kind>-<start>_<end>.csv`，校验父目录一致并以 `CREATE_NEW` 独占创建，避免同范围再次导出覆盖旧文件导致已分享的 `FileProvider` URI 读到新内容），写入前按 mtime 清理过期导出子目录及兼容的旧平铺文件（不误删未过期或当前导出目录）；随后通过 `FileProvider`（`exported="false"`、`grantUriPermissions="true"`）与 `ACTION_SEND`（`text/csv`）调起系统分享面板，**不记录 CSV 内容到日志、不上传外部目录、不静默后台发送**；登出、会话失效、切换账号及切换服务器时同步清除 `wellbeing-exports/`。

---

## 3. 界面、无障碍与隐私保护

- **范围控制**：提供 `近 7 天`（默认）、`近 14 天`、`近 30 天` 与 `自定义` 分段切换，以及显式“重新生成”按钮；自定义输入实时并提交校验 `YYYY-MM-DD` 格式、起止顺序、不晚于今天及不超过 366 天。
- **并发与防覆盖**：`WellbeingReportViewModel` 使用单调请求序号，旧请求的迟到结果绝不会覆盖较新的范围选择；加载新范围失败时保留上一份已成功的总结并展示显式错误与重试入口，同时标注当前展示的起止日期。
- **信息分层与克制**：
  - 范围摘要与数据覆盖提示（明确“没有记录不代表情况好或不好”“服药后出现不能等同因果关系”“总结仅整理个人记录，不构成医疗诊断或调药建议”）。
  - 概览指标卡（记录天数、服药次数、副作用条数与天数）。
  - 五项评分汇总（开心程度、焦虑、精力、注意力、日常功能），展示均值 / 最低 / 最高 / 首日 / 末日、有效天数、方向标签（“越高越严重” / “越高越好”）与前段对比；睡眠质量展示于睡眠卡内，与平均/最短/最长睡眠时长、平均醒来次数及有效夜晚数一并呈现，并附按日可折叠数据表。
  - 药物与剂量调整时间线、症状统计与前序服药关联（若存在）、以及支持长文本展开/收起的备注列表。
  - 三项 CSV 导出操作在任一项导出进行中互斥禁用，避免重复点击，并通过无障碍状态提示与重试入口反馈结果。
- **响应式与主题**：沿用 `RunNoteTheme`、固定语义色值与组件；支持 390×844 与 768×1024（单列居中）以及 1440×900（双列）明暗双主题无溢出展示。
- **隐私存储边界**：受 `OwnerHealthBoundaryTest` 静态扫描守护，`ui/report` 与相关调用路径禁止使用 `HealthConnectClient`、`WorkManager`、`SharedPreferences`、`FileOutputStream`、`openFileOutput`、`Log`、`println` 与 `rememberSaveable`。

---

## 4. 验证与已知限制

- **验证范围**：通过设计令牌生成一致性校验、`./gradlew --no-daemon verifyDesignTokens testDebugUnitTest lintDebug assembleDebug`，涵盖 `WellbeingReportApiTest`（严格解析、401 单次刷新、异常状态、CSV 请求与 MIME 校验）、`WellbeingReportViewModelTest`（范围切换、自定义校验、前段失败降级、并发防覆盖、失败保留旧报告与重试、CSV 导出互斥/失败恢复）、`WellbeingCsvShareTest`（Robolectric 下唯一不可变导出子目录、`CREATE_NEW` 不覆盖旧文件、旧 `FileProvider` URI 内容保持不变、文件名清洗、过期子目录/平铺文件清理与 `excludeDir` 保护、全量清理）、`WellbeingReportScreenUiTest`（区段完整展示、长备注展开、范围切换与导出交互）、`WellbeingReportLayoutTest`（390×844 与 768×1024 单列居中、1440×900 双列明暗模式无溢出渲染），以及 `UiTokenPolicyTest` 与 `OwnerHealthBoundaryTest`。
- **已知限制**：
  1. 本阶段不包含打印或 PDF 导出（该能力保留在 Web 端）。
  2. 所有 Android 测试均在 JVM / Robolectric 与本地 MockWebServer 上运行，**未在真机或 Android 模拟器、真实 TalkBack 语音读屏器、系统分享面板目标应用或真实后端服务器环境下执行端到端联调**。
  3. 仅依赖 `FileProvider` 将 CSV 交由用户选择分享或保存；过期导出目录会在下次进入总结页或导出时按 mtime 清理，并在登出、会话失效、切换账号或切换服务器时立即全量清除。
