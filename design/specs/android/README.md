# RunNote Android 原生设计规范

本目录是 `android-native/`（Kotlin + Jetpack Compose + Material 3）的**规范性设计依据**，自 Phase B 起替代 `design/specs/cross-platform.md` 与 `design/specs/android-acceptance.md` 中“Web 页面布局一致 / 禁止动态取色”的旧口径。

**核心原则**：RunNote Android 是一个原生跑步应用，与 Web 共享品牌原色、数据语义、资产与隐私边界，不共享 Web 页面结构或 Receipt 页面骨架。判断 Android 界面是否正确，以原生任务效率、数字可读性、无障碍与平台一致性为准，而不是与 Web 逐屏对齐。

## 文档索引

| 文档 | 范围 |
| --- | --- |
| [design-system.md](design-system.md) | 品牌与固定颜色角色、字阶、间距与尺寸、形状与高度、导航与核心组件、动效、系统栏、自适应布局、无障碍与触控 |
| [material-you.md](material-you.md) | Android 12+ 系统动态取色（默认开启、本地关闭、品牌回退、运行时对比度校验、固定数据/记录/安全色边界、外观偏好与测试夹具） |
| [`../android-acceptance.md`](../android-acceptance.md) | Android 令牌、主题与视觉回归验收标准（无 Web 逐屏/像素对照） |
| [`../cross-platform.md`](../cross-platform.md) | 跨端共享层与各平台原生交互边界 |
| [`../../tokens/README.md`](../../tokens/README.md) | 共享令牌与 `design/tokens/android/` Android 分层令牌说明 |

## 1. 共享层 vs Android 独有层

### 1.1 与 Web 共享（共享层，须保持一致）

| 项 | 共享边界 |
| --- | --- |
| 品牌与语义原色 | 品牌墨绿（`#17745c` / `#77d4ac`）、票据黄（`#f5c519` / `#e0ab00`）、状态色（错误/警告/成功）、地图路线与足迹 6 色、热力 5 档、图表与日历色阶、身心健康指标色的含义与原色值来自 `design/tokens/themes/{light,dark}.json` |
| Logo 与地图资产 | `design/assets/logo`、`design/assets/maps` 本地样式（Logo 最终方案仍待负责人签收，签收前以现有矢量为准） |
| 图标语言 | 24 viewBox 线性圆头统一描边；实心 `play` 仅用于开跑 |
| 单位与格式 | `km`、`/km`、`h:mm:ss`、`5'13"`、中文日期、缺失值 `—`、tabular 数字；距离固定 1 位小数（`8.0 km`，记录中实时 2 位），目标值按输入显示 |
| 数据权威与隐私 | 距离/用时/配速以服务端为准（记录中本机预览须注明）；健康数据纯本机只读，不进入分享/海报/Widget/通知；分享图不含坐标 |
| 无障碍与语气 | WCAG AA 对比度、颜色不是唯一信息、缺失值有朗读说明、图表有结论描述与数据表兜底；文案遵循“Do not narrate the interface”与统一产品术语 |

### 1.2 Android 独有层（由本目录规范）

- 页面结构、信息架构与导航（`TopAppBar`、`NavigationBar` / `NavigationRail`、FAB、系统返回与预测性返回、`BottomSheet`）。
- Material 3 字阶 + 指标专用 tabular 样式、4dp 间距网格、Android 组件与布局尺寸、M3 形状阶梯与 tonal 表面层级。
- 品牌深色方案使用更深的 OLED 基底 `#1c1b19` 与明度单调递增的 `surfaceContainer*` 层级。
- Material You 系统取色（API 31+ 默认开启，可本机关闭，仅驱动 M3 界面角色）。
- 动效、触觉反馈、edge-to-edge Insets、Compact / Medium / Expanded 自适应布局。
- Receipt 视觉母题不再作为常规页面骨架（首页、记录、足迹、健康、设置不使用黄票头、打孔线、点线引导或 2dp 墨色节线）。

## 2. 负责人已确认决定（Phase B 生效）

1. **Material You 默认开启**：Android 12+（API 31+）默认启用系统动态取色，用户可在“我的 › 外观”中关闭并切回 RunNote 品牌色；Android 11 及以下固定使用品牌色。
2. **数据色与峰值黄固定**：图表主序列、地图路线、足迹、热力、健康指标保持 RunNote 品牌与共享语义色；峰值高亮保持固定黄色，不跟随壁纸。
3. **“记录中”胶囊固定黄色**：在品牌方案与任意动态方案下，“记录中”状态胶囊与状态点均使用固定票据黄（`recordingPill` / `onRecordingPill`），确保与开跑 FAB 明显区分。
4. **动态色边界**：Material You 只驱动 M3 界面角色；固定数据色、记录安全画面与状态色绝不跟随壁纸。
5. **Web 不受影响**：本规范仅约束 `android-native/`，不静默改写 Web UI（`frontend/` 与 `docs/design-system/` 保持既有规则）。

## 3. 尚未在 Phase B 基础层冻结的 Phase A / C 决策

以下产品决策留待 Phase B 后续切片或 Phase C 实施前由负责人最终拍板，本基础切片（B0–B2）不提前改写页面结构：

- **Q1**：一级目的地采用方案 A（首页 / 记录 / 足迹 / 健康 + 头像进“我的”）或方案 B（保留“我的”Tab）。
- **Q2**：首页默认周期是否切换为“本周”，以及 7 日条采用客户端展示汇总或省略。
- **Q3**：Receipt 母题是否仅保留在分享图，完成摘要采用原生样式。
- **Q8**：活动详情页地图交互采用静态主视觉 + 全屏交互地图，或保留页内平移。
- 其他后续项（健康 7 日趋势 Q5、分段接口 Q6、列表路线缩略图 Q7、记录中常亮/锁屏 Q10、诊断入口 Q11、Compose BOM/adaptive 升级 Q12、首页健康摘要 Q14）均不在 B0–B2 范围内。
