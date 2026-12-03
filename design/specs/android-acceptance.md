# Android 视觉与设计系统验收标准

适用于 `android-native/`（Kotlin + Jetpack Compose + Material 3）的每个 UI PR 与发版。规范正文见 [`android/README.md`](android/README.md)、[`android/design-system.md`](android/design-system.md) 与 [`android/material-you.md`](android/material-you.md)。

**核心口径**：Android 客户端以自身原生规范与截图基线验收，**不要求与 Web 截图逐屏布局一致或像素对齐**。共享层（品牌与语义数据色、资产、单位格式、隐私与无障碍底线）漂移视为回归；Android 原生层按 `design/specs/android/` 验收。

## 1. 令牌与主题一致性

| 检查 | 方法 | 通过标准 |
| --- | --- | --- |
| 共享原色与语义色 | `DesignTokensTest` 核对 `design/tokens/themes/{light,dark}.json` | 共享语义色组（`brand`、`status`、`map`、`chart`、`wellbeing` 等）与 Web 源值完全相等 |
| Android 角色与固定色快照 | `DesignTokensTest` 核对 `design/tokens/android/android.tokens.json` | `RunNoteBrandScheme`、`RunNoteFixedColors`、字阶、间距、尺寸、形状与动效与 `android.tokens.json` 完全相等 |
| 固定色纯引用约束 | `build_android_tokens.py --check` + `DesignTokensTest` | `color.fixed.*` 只引用共享语义色，不引入脱离共享色板的硬编码色值 |
| 容器明度单调性 | `build_android_tokens.py --check` + `DesignTokensTest` | `surfaceContainerLowest..Highest` 浅色严格递减、深色严格递增 |
| 对比度门槛 | `build_android_tokens.py --check` + `DesignTokensTest` | 品牌方案关键前景/背景 ≥ 4.5:1、`outline/surface` ≥ 3:1；固定状态色与图形色对动态中性表面区间（浅 T87–T100 / 深 T4–T24）满足对应门槛；`dataHighlight` 浅色标注 `graphicOnly` 并配文字与 1dp `onSurface` 描边 |
| 禁止硬编码与隔离守护 | `UiTokenPolicyTest` | `ui/` 内禁止硬编码 `Color(0x...)` 与原始 `.dp`/`.sp`；`dynamicLight/DarkColorScheme` 只允许出现在 `ui/theme/RunNoteTheme.kt`；地图与图表绘制不依赖动态 `MaterialTheme.colorScheme` |
| 生成物新鲜度 | `python3 design/tokens/tools/build_tokens.py --check` 与 `python3 design/tokens/tools/build_android_tokens.py --check` | 两者各自独立且全部通过；修改 Android 令牌不得影响 Web 输出 |

## 2. Material You 与外观偏好验证

| 场景 | 通过标准 |
| --- | --- |
| API ≤ 30（Android 11 及以下） | 忽略系统取色开关，始终使用 `RunNoteBrandScheme` |
| API ≥ 31 且默认/开启 | 使用动态 `ColorScheme`（测试注入 [`dynamic-fixtures.json`](../tokens/android/dynamic-fixtures.json)），强制 `surfaceTint = Transparent` |
| API ≥ 31 且本地关闭 | 立即切回 `RunNoteBrandScheme` |
| 动态方案不合规 | 任一运行时对比度校验不通过时，整套回退到 `RunNoteBrandScheme` |
| 固定层不变性 | 品牌方案与任意动态方案下 `RunNoteTheme.fixed`（Logo、图表、路线、足迹、热力、健康、状态、记录画面与固定黄「记录中」胶囊）完全一致 |
| 外观偏好存储 | 默认 `ThemeMode.SYSTEM` + `useSystemColor = true`；持久化在设备级偏好，退出登录保留，不写入账户缓存目录或数据库 |
| 系统栏与减少动态效果 | 状态栏/导航栏图标深浅跟随解析后的 App 明暗主题；`LocalReduceMotion` 反映系统 `ANIMATOR_DURATION_SCALE == 0f` |

## 3. 视口、字体缩放与系统 UI 矩阵

Android 视觉回归与页面切片验收覆盖以下矩阵（B5 建立完整壳层基线，C1–C3 按切片补充页面）：

| 维度 | 覆盖范围 |
| --- | --- |
| 手机宽度 | **320dp**（显示大小最大档下限）、**390dp**（标准手机）、**431dp**（大屏手机）；加导航壳层（Compact） |
| 平板 / 折叠屏（自适应切片） | **600dp**（Medium，`NavigationRail`）、**840dp**（Expanded，双栏/列表-详情）；横屏手机（记录页） |
| 主题 | 浅色 / 深色 |
| 字体缩放 | **100%** 与 **200%**（关键页正文不截断、指标网格允许降列/换行） |
| 配色方案 | 品牌色 + 确定性动态夹具（`dynamic-fixtures.json`：蓝 / 紫 / 橙 `TonalSpot` 与灰 `Monochrome`） |

系统 UI 要求：
- 全页 edge-to-edge，顶部栏/底部导航/浮动地图控件按 `WindowInsets` 避让状态栏、挖孔与手势条。
- 三键导航与手势导航在真机走查均无遮挡；软键盘弹出时输入框可见且底部导航隐藏。

## 4. 无障碍验收

| 项 | 标准 |
| --- | --- |
| 触控目标 | 所有可点击元素 ≥ 48×48dp，相邻控件间距 ≥ 8dp |
| 颜色不是唯一信息 | 峰值有文字标签与描边、选中有勾选图标或字重差、状态有图标与文字 |
| TalkBack | 顶部栏标题为首个 heading，图标按钮有中文 `contentDescription`，图表提供结论描述与数据表，缺失值读作「缺失或无法可靠计算」，记录页长按结束提供自定义结束动作与确认框 |
| 减少动态效果 | 系统移除动画开启时过渡直达终态；长按结束以真实时间戳计时，不因动画缩放为 0 瞬间触发 |
| 记录安全画面不变性 | 记录中、暂停、进程恢复三态在品牌方案与任意动态方案下保持完全一致的固定高对比配色 |

## 5. 视觉回归流程

- **数据**：全部使用合成固定数据，不含真实轨迹或个人数据。
- **不与 Web 做像素/布局比对**：Web 参考截图（`design/reference/screenshots/`）仅作 Web 侧资产留档，不作为 Android 回归判定依据。
- **基线更新**：有意的 Android 视觉变化须在 PR 中附前后截图与对应规范/令牌变更，经负责人审阅后更新基线；禁止为通过测试弱化断言或无说明覆盖基线。

## 6. 当前未验证事项（Phase B0–B2）

本基础切片聚焦规范、令牌与主题基础设施，以下项目尚未在真机/完整页面切片中验证，必须在后续 Phase B5 / C / D 补齐：

- 真机硬件渲染与真实壁纸 / OEM（Pixel、One UI、国产 ROM）动态调色板表现。
- 切换壁纸触发 Activity 重建时，正在进行的 GPS 记录 UI 恢复表现。
- 真机 TalkBack 线性朗读、系统字体 200% 缩放与显示大小最大档、手势导航与三键导航。
- 日光下记录页可读性与户外实跑验证。
- 完整页面与导航壳层重设计（属于 B3 / B4 / B5 与 Phase C1–C3）。
