# 113 — 原生 Android「身心健康趋势」（item 272 阶段 3A）

阶段 3A 在原生客户端（`android-native/`）的「健康与身心」每日页之下加入身心健康趋势页（`health/trends`，顶栏标题「趋势」）：支持近 7 / 14 / 30 天账号本地日范围、五张 Compose Canvas 趋势图及逐日数据表，以及按日查看的副作用汇总卡片。阶段 3B 的阶段总结报告与 CSV 导出不在本阶段范围内。

## 1. 使用方式

- **入口与导航**：每日页「用药」卡片下方新增「趋势」卡片（「查看趋势」），不依赖用药功能开关（`DailyHealthSupport.medications == null` 时仍可进入）。推入路由 `health/trends`，顶栏标题为「趋势」，返回键与系统返回回到每日页。
- **范围切换**：分段选择器「近 7 天」「近 14 天」「近 30 天」（默认「近 7 天」）。切换范围时保留当前已加载内容并显示读取状态，旧范围的慢响应不会覆盖新选择。
- **范围摘要**：显示 `start 至 end（timezone）：N 天中有 M 天填写了状态。`，缺记录的天不计入已填写天数也不当成 0。
- **五张趋势图**：每张卡片包含标题、明确方向说明、无障碍结论摘要以及可折叠逐日数据表（缺失值为 `—` 并在读屏中说明「没有记录」），缺失日期保持断线与空白，不跨天连线、不插值、不当 0：
  1. **开心程度** — `0–10，越高越开心（线向上＝更开心）`
  2. **焦虑** — `0–10，越高越严重（线向上＝更焦虑）`
  3. **精力与注意力** — `0–10，越高越好（线向上＝精力或注意力更好）`，双折线（精力实线圆点、注意力虚线菱形）
  4. **日常功能** — `0–10，越高越好（线向上＝日常事务更能应对）`
  5. **睡眠** — `基线以上：睡眠时长（柱）与质量（虚线，0–10）；基线以下：夜间醒来次数，向下越长醒得越多`；已记录 0 次醒来时在基线下方写出 `0`，未记录留空；左侧显示时长刻度与 `4` 次参考线，右侧显示睡眠质量刻度。
- **副作用日历汇总**：展示所选范围内每日是否有副作用（`symptom_count > 0` 加圆环与圆点标记），7 天为单行、14/30 天为周一起头的星期日历；默认选中最后一天，可点击任意一天从现有 `GET /days/{date}` 读取该日去重后的副作用名称；无记录时显示「没有记录副作用」与「没有记录不等于没有症状。」。
- **动态效果与自适应布局**：图表数据表与副作用日切换动效遵循 `LocalReduceMotion`；390×844 与 768×1024 下为单栏，1440×900 下为双栏；图表无需横向滚动即可阅读。

## 2. 接口与隐私

- 全部通过现有的 `WellbeingRemote` / `OkHttpWellbeingApi` / `OwnerJsonClient` 与 `AuthorizedCompanionRepository` 授权链路（Bearer 会话，401 自动刷新一次，每次调用前核对当前账号与服务器），无第二套鉴权或 HTTP 栈。
- 接口（`/api/v1/me/wellbeing/` 下，**后端无改动**）：
  - `GET /trends?days=7|14|30`：发送前拒绝 7/14/30 以外的任何范围；严格校验 `days`、起止日期（`start + days - 1 == end`）、非空 `timezone`、`recorded_days`（0..days）、逐日连续 `series`（各评分 0–10 或 null、`sleep_hours` 0–24 且最多两位小数、`sleep_wakeups` 0–10 或 null、`dose_count`/`symptom_count` ≥ 0、`symptom_max_severity` 0–10 或 null）以及 `symptoms` 列表（`SymptomStat`：名称 1–40 码点单行无控制字符、次数/天数/影响日常 ≥ 0、`avg_severity` 0–10 有限数值或 null、`max_severity` 0–10 或 null）。
  - `GET /days/{date}`：复用现有接口读取所选日期的 `symptoms` 列表。
- 隐私边界（`OwnerHealthBoundaryTest`）：
  - `ui/trends/` 与 `wellbeing/` 不接触 Health Connect、后台任务、`SharedPreferences`/DataStore/Room/文件存储或日志。
  - 趋势与副作用数据仅保存在 `WellbeingTrendsViewModel` 内存中，不进入 `rememberSaveable`、`PrivateHealthLocalStore`、分享、展示页、一起跑或 AI 功能。

## 3. 已知限制

- 阶段 3B 的阶段总结报告与 CSV 导出不在本阶段实现。
- 未在真实 Android 设备或模拟器上运行，真机 TalkBack 实际朗读、系统大字体、IME 与真实后端端到端联调未验证。
- Robolectric 软件渲染图输出到 `android-native/app/build/outputs/compose-screenshots/trends/`，不是真机截图，也不作为入库基线。

## 4. 验证记录

- 本机（2026-12-05）：
  - `python3 design/tokens/tools/build_tokens.py --check` 通过；
  - `python3 design/tokens/tools/build_android_tokens.py --check` 通过；
  - `cd android-native && ./gradlew --no-daemon verifyDesignTokens testDebugUnitTest lintDebug assembleDebug` 通过：单元 + Compose/Robolectric 测试共 706 项全部通过（0 失败、0 跳过；阶段 2B 后为 677 项，本阶段新增 29 项）；`lintDebug` 0 错误、35 条既有警告（本次新增与修改文件无新增警告）；`assembleDebug` 构建成功。
- 新增与扩展测试：
  - `WellbeingTrendsApiTest`（MockWebServer）：`days=7/14/30` 请求格式与 Bearer 认证、非法范围在发包前拒绝、字段边界与连续日期/缺字段/非规范响应严格拒绝、401/404/超时映射；
  - `OwnerHealthAuthTest`：趋势接口 401 仅刷新一次令牌、跨账号或跨服务器请求在发包前拒绝；
  - `WellbeingTrendsViewModelTest`：默认 7 天、切换范围保留旧数据、过期慢响应不覆盖新范围、加载/错误/重试/404 不可用、副作用日去重与空日提示及重试、账号隔离；
  - `WellbeingTrendsScreenUiTest`：五张卡片与方向说明、范围摘要、单卡空态、可折叠逐日数据表与 `—` 缺失朗读、无障碍图表摘要、副作用日选择与选中语义、减少动态效果；
  - `WellbeingTrendsLayoutTest`：390×844 / 768×1024 / 1440×900 浅色与深色（含 7/14/30 天）无横向溢出、无零宽控件、单栏与双栏断言；
  - `DailyHealthScreenUiTest` 与 `RunNoteScaffoldNavigationTest`：每日页入口在用药卡片之后且无用药功能时仍可达、导航至 `health/trends` 顶栏标题「趋势」与返回；
  - `OwnerHealthBoundaryTest`：扩展扫描 `ui/trends/`，禁止日志、存储、后台任务、Health Connect 与公开路由泄漏。
