# 108 — Receipt-first 数据汇总页视觉重构（阶段 1）

> 状态：待负责人视觉审阅（非草稿 PR，禁止擅自合并/发布/迁移）。  
> 基准：`origin/main` @ `6b10ccfe18364b48af44fc0cd7d13258a9e745d5`（v2.7.1）。  
> 范围：仅重构数据汇总页（`/dashboard` 与 `/`）及所需共享令牌/票据原语；不迁移其他路由，不改动后端或 API 契约。

## 1. 为什么做这次重构

第 1 轮 Editorial Receipt 仍以常规仪表盘的区块堆叠为主，缺少真实的纸张与桌面层级、撕裂结构以及小票的物理语言。本次以年度回顾分享图中的 **C 款“存根”海报**（`frontend/src/lib/share/recap-render.ts` `drawReceipt()`）为视觉母版，抽取其核心视觉语法，将数据汇总页重构为一张落在灰绿桌面上的连续跑步总账票据，同时保留完整的交互能力、数据准确性与无障碍语义。

## 2. 视觉母版对照与隐藏 Logo 验证

即使隐藏顶部导航中的 RunNote Logo 与品牌文字，页面仍凭借灰绿桌面 / 暖白纸面层级、高饱和品牌黄票头（深色为暖炭黑票头）、等宽章节眉题、双环完成度印章、带桌面半圆缺口的虚线撕裂线、打卡分格柱状图、点线引导账目行、里程条码与锯齿底边，清晰读出与年度回顾海报同源的产品家族。

| 浅色母版对照（含隐藏 Logo 校验） | 深色母版对照（含隐藏 Logo 校验） |
| --- | --- |
| ![浅色海报对照](assets/2026-11-28-receipt-first-dashboard/poster-comparison-light.png) | ![深色海报对照](assets/2026-11-28-receipt-first-dashboard/poster-comparison-dark.png) |

## 3. 核心结构与液态玻璃边界

### 3.1 物理层级（桌面 → 纸张 → 票井）

- **桌面层（`--desk`）**：通过 `.sport-theme.app-shell:has(.receipt-dashboard)` 局部作用于数据汇总页，其他未迁移页面维持原 `--background`。
- **单张连续票据纸（`ReceiptSurface variant="sheet" serrated punched`）**：
  - 顶部整合 `PageHeader` 为品牌黄 / 暖炭黑票头（`ANNUAL RECEIPT · YYYY · 截至 MM.DD` + 墨线年份步进器）。
  - 桌面宽屏（≥1280px）左侧留白印制 5 枚浅装订孔；文档最底端以 SVG `<pattern>` 绘制 18×10px 锯齿撕裂底边（仅在整页边界使用，不贴在每个小模块上）。
  - 主章节间用 `PerforatedDivider` 绘制贯穿纸面的虚线撕裂线，并在左右外沿切出露出桌面的半圆缺口。
- **纸面章节编排**：
  1. `01 · TOTAL MILEAGE · 核销里程`：特大年度里程主数字（`--text-period-hero`）+ 等效全马/单次均距 + 倾斜双环完成度印章 `Stamp variant="seal"`（进行中/完结/无记录/离线缓存均由真实统计状态驱动）+ 3 条点线引导 `LedgerRow` + 下凹 `ALL-TIME` 累计条。
  2. `02 · TARGET LEDGER`：`GoalOverview`（`YTD/MTD/WTD/STRK` 等宽代号、`Stamp variant="badge"` 完成度/达标印章、虚线竖分栏，保留桌面四列等宽与 `<800px` 周目标优先的 DOM/键盘顺序）。
  3. `03A · PUNCH-CARD RHYTHM` + `03B · FOOTPRINT ATLAS`（≥1024px 7:5 并排）：
     - `PunchChart` 取代 `/dashboard` 原有 ECharts 通用柱状图，由服务端 `Trends.buckets` 驱动：月视图每列最多 10 格、周视图 8 格；峰值列高亮品牌黄（浅色加 1px 墨边保对比度）；进行中周期斜纹封顶；空周期虚线基线槽；`配速` 维度切换为倒置 Y 轴折线；顶部悬停/聚焦实时读数条与年度状态印章，底部保留 `<details>` 完整数据表兜底。
     - `ProvinceMap appearance="receipt"`：保留 3D/2D 交互地球与 `[data-glass-overlay]` 地图控件，外框改为下凹地图票井，选中地焦点行改为点线引导账目行。
  4. `04 · ACTIVITY CALENDAR`：`CalendarGrid` 置于下凹票井 `ReceiptSurface variant="well"` 内（`<768px` 按既有规则隐藏），选中日期展开点线引导活动抽屉。
  5. `05 · VERIFIED RECORDS · 全部历史`：`RecordsBannerLoader appearance="receipt"`（印章标签 + 虚线分栏；`/records` 保持原 `'default'` 外观不受影响）。
  6. `06 · ROUTE ARCHIVE`：`ActivityExplorer` 保持懒加载与原有 7 项指标（改为点线引导账目），上/下一条切换箭头锚定到地图容器 `.explorer-route`（保留 `[data-glass-overlay]`），避免遮挡右侧右对齐数值，底部横滑记录条改为迷你票根。
  7. **页尾落款**：`<details>` 统计口径与数据质量 + 由真实月/日数据驱动的 36 条 `mileage-fingerprint` 里程条码 + 锯齿撕裂底边。

### 3.2 液态玻璃边界

- 保留既有全部 Liquid Glass 源码与引擎，不删除任何实现。
- 液态玻璃仅用于交互外壳与浮层：桌面悬浮顶部条、手机底部标签栏、弹层菜单与地图浮层控件（`[data-glass-overlay]`）。票据纸面正文与主图表完全采用纸张/印刷质感，不与玻璃在同一内容层级竞争。

## 4. 新增共享原语与令牌清单

### 新增票据原语（`frontend/src/lib/components/`，同步纳入独立 Showcase `#receipt-primitives`）

| 组件 | 路径 | 职责 |
| --- | --- | --- |
| `ReceiptSurface` | `frontend/src/lib/components/ReceiptSurface.svelte` | 连续票据纸张（`sheet`：装订孔 + SVG 锯齿底边 + `header`/`footer` 插槽）与下凹票井（`well`） |
| `PerforatedDivider` | `frontend/src/lib/components/PerforatedDivider.svelte` | 带桌面半圆缺口（`notched`）或纯虚线（`plain`）的章节撕裂线 |
| `ReceiptSection` | `frontend/src/lib/components/ReceiptSection.svelte` | 双语章节编号眉题、标题、右侧元信息/操作槽与无障碍区域绑定 |
| `Stamp` | `frontend/src/lib/components/Stamp.svelte` | 双环倾斜圆印（`seal`）与方框状态章（`badge`） |
| `LedgerRow` | `frontend/src/lib/components/LedgerRow.svelte` | 三列点线引导账目行（含缺失值 `sr-only` 说明） |
| `PunchChart` | `frontend/src/lib/components/PunchChart.svelte` + `punch-chart.ts` | 打卡分格堆叠柱状图 + 配速倒置折线 + 悬停/键盘读数条 + `<details>` 数据表 |

### 新增共享令牌（`frontend/src/app.css`，详见 `docs/design-system/tokens.md`）

- 纸张与线条：`--receipt-edge`、`--perforation-line`、`--leader-line`、`--receipt-well`、`--shadow-sheet`
- 票头色带：`--receipt-cap-bg`、`--receipt-cap-ink`、`--receipt-cap-accent`、`--receipt-cap-muted`、`--receipt-cap-border`
- 几何尺寸：`--radius-receipt-sheet`、`--radius-well`、`--perforation-notch`、`--receipt-tooth-h`

## 5. 真实浏览器多视口截图对比（合成数据）

全部截图在真实 headless Chrome 下通过合成固定数据采集，**0 控制台错误、0 页面异常、0 页面横向溢出**（320 / 390 / 768 / 1440px 浅/深色 `documentElement.scrollWidth === window.innerWidth`，且确认票据内容无内部裁切）。

### 5.1 改动前后首屏对比（浅色 / 深色）

| 视口 | 改前（Editorial Receipt 第 1 阶段） | 改后（Receipt-first 浅色） | 改后（Receipt-first 深色） |
| --- | --- | --- | --- |
| 1440×900 | ![before-1440-light](assets/2026-11-27-editorial-receipt-phase1/after-dashboard-1440-light.png) | ![after-1440-light](assets/2026-11-28-receipt-first-dashboard/after-dashboard-1440-light.png) | ![after-1440-dark](assets/2026-11-28-receipt-first-dashboard/after-dashboard-1440-dark.png) |
| 768×1024 | ![before-768-light](assets/2026-11-27-editorial-receipt-phase1/after-dashboard-768-light.png) | ![after-768-light](assets/2026-11-28-receipt-first-dashboard/after-dashboard-768-light.png) | ![after-768-dark](assets/2026-11-28-receipt-first-dashboard/after-dashboard-768-dark.png) |
| 390×844 | ![before-390-light](assets/2026-11-27-editorial-receipt-phase1/after-dashboard-390-light.png) | ![after-390-light](assets/2026-11-28-receipt-first-dashboard/after-dashboard-390-light.png) | ![after-390-dark](assets/2026-11-28-receipt-first-dashboard/after-dashboard-390-dark.png) |

### 5.2 完整长页与关键状态

- 完整长页：
  - 1440 浅/深色：[after-dashboard-1440-light-full.png](assets/2026-11-28-receipt-first-dashboard/after-dashboard-1440-light-full.png) · [after-dashboard-1440-dark-full.png](assets/2026-11-28-receipt-first-dashboard/after-dashboard-1440-dark-full.png)
  - 768 浅/深色：[after-dashboard-768-light-full.png](assets/2026-11-28-receipt-first-dashboard/after-dashboard-768-light-full.png) · [after-dashboard-768-dark-full.png](assets/2026-11-28-receipt-first-dashboard/after-dashboard-768-dark-full.png)
  - 390 浅/深色：[after-dashboard-390-light-full.png](assets/2026-11-28-receipt-first-dashboard/after-dashboard-390-light-full.png) · [after-dashboard-390-dark-full.png](assets/2026-11-28-receipt-first-dashboard/after-dashboard-390-dark-full.png)
- 关键状态（1440×900 浅色）：
  - 加载态（保留可见弱化票据骨架、避免下方跳动）：[state-loading-1440-light.png](assets/2026-11-28-receipt-first-dashboard/state-loading-1440-light.png)
  - 空年份态（2025 `OPEN 0 RUNS` 印章）：[state-empty-1440-light.png](assets/2026-11-28-receipt-first-dashboard/state-empty-1440-light.png)
  - 局部错误态（独立重试不阻塞整页）：[state-error-1440-light.png](assets/2026-11-28-receipt-first-dashboard/state-error-1440-light.png)
  - 离线缓存态（`OFFLINE CACHED` 印章 + 同步提示）：[state-cached-1440-light.png](assets/2026-11-28-receipt-first-dashboard/state-cached-1440-light.png)

## 6. 验证记录

| 检查项 | 命令 | 结果 |
| --- | --- | --- |
| 类型检查 | `cd frontend && ./node_modules/.bin/svelte-kit sync && ./node_modules/.bin/svelte-check --tsconfig ./tsconfig.json` | **PASS**（0 errors, 0 warnings） |
| 样式令牌检查 | `cd frontend && ./node_modules/.bin/stylelint "src/**/*.{css,svelte}" "tests/fixtures/**/*.{css,svelte}"` | **PASS**（0 errors） |
| 前端单元测试 | `cd frontend && ./node_modules/.bin/vitest run` | **PASS**（83 files, 545 tests，含新增 `tests/unit/punch-chart.test.ts`） |
| 生产构建 | `cd frontend && ./node_modules/.bin/vite build` | **PASS**（adapter-node 构建完成） |
| Showcase 生产隔离 | `cd frontend && node tests/fixtures/check-showcase-isolation.mjs` | **PASS**（1078 文件零 showcase 泄露） |
| 合成 API 浏览器测试 | `cd frontend && ./node_modules/.bin/playwright test --config playwright.ui.config.ts tests/ui/dashboard.spec.ts tests/ui/dashboard-explorer.spec.ts tests/ui/milestones.spec.ts tests/ui/records-banner.spec.ts tests/ui/mobile-editorial-receipt.spec.ts tests/ui/theme.spec.ts tests/ui/mobile-tabbar.spec.ts tests/ui/liquid-glass.spec.ts tests/ui/top-navigation.spec.ts tests/ui/ui-shell.spec.ts` | **PASS**（183 passed, 0 failed） |
| 真实浏览器视觉巡检 | 合成固定数据脚本采集 22 张 PNG（1440/768/390/320 × light/dark + 状态 + 隐藏 Logo + 海报对照） | **PASS**（0 console errors, 0 page errors, 0 horizontal overflow） |
| Design System 行为检查 | `cd frontend && ./node_modules/.bin/playwright test --config playwright.design-system.config.ts -g "showcase reuses theme controls\|date keyboard\|time picker\|forced colors"` | **PASS**（4 passed, 0 failed） |
| Design System macOS 像素快照 | `playwright.design-system.config.ts` 中 `toHaveScreenshot` 仅维护 `-darwin.png` 基线 | **NOT RUN**（当前 Linux 宿主无 Darwin 像素基线） |
| 后端单测 / 集成 / 真实后端 E2E | 本 PR 未修改任何后端或数据库迁移代码 | **NOT RUN**（无后端变更，生产/开发库均未触碰） |
| 真机 Safari / WebKit | 无真机 Safari 环境 | **NOT RUN** |

## 7. 已知风险、边界与后续建议

1. **视觉方向需负责人审阅确认**：本次为阶段 1（仅 `/dashboard` 与 `/`），未迁移 `/records`、`/activities`、`/footprints`、`/settings` 等其他路由，避免在视觉母版获批前扩散改动面。
2. **双语英文编号密度**：章节眉题（如 `01 · TOTAL MILEAGE · 核销里程`）与 `YTD/MTD/WTD/STRK` 直接承接存根海报语法，且所有辅助代码均设 `aria-hidden="true"` 保持中文读屏语义；若负责人偏好在 Web 日常视图里进一步收敛英文副标，可在审阅后微调。
3. **390px 窄屏的 01 章节眉题折行**：在 390px 窄屏上 `01 · TOTAL MILEAGE · 核销里程` 会折成两行（`里程` 换至第二行），未裁切也未遮挡，若希望单行紧凑显示可将窄屏眉题微调为 `01 · TOTAL MILEAGE`。
4. **后续阶段**：待负责人确认本页视觉方向后，可复用这 6 个票据原语推进记录详情、个人记录与分享预览等场景的统一收口，同时继续保持表单/设置/管理等操作型页面以可用性为先。
