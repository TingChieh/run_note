# RunNote Design Tokens

框架无关的设计令牌，给未来的 Kotlin + Jetpack Compose（Android）与 SwiftUI（iOS）客户端使用，也作为 Web 设计语言的跨端索引。**共享的是设计语言与数值，不是 Web 组件实现。**

- 版本 `1.0.0`，基线 `main @ 4f4892c33bfbd5706c5ef56fe3e1316e0779b323`（v2.7.2；与 b049420 相比只改了版本号，`frontend/src` 未变）。
- 数值全部由 [`tools/build_tokens.py`](tools/build_tokens.py) 从 Web 实现读取（`frontend/src/app.css` 为主，地图/图标/玻璃参数读对应 TS/Svelte 源码），每个令牌带 `source: file:line`。**不要手改 JSON**：改 Web 源码后重新生成；Web 侧以 `app.css` 为准的规则不变（见 `docs/design-system/tokens.md`）。

## 文件

| 文件 | 内容 |
| --- | --- |
| [`tokens.json`](tokens.json) | 全部令牌：`primitive.color`（原色板）+ 语义层（`color`、`typography`、`spacing`、`radius`、`border`、`elevation`、`opacity`、`blur`、`z-index`、`motion`、`breakpoint`、`layout`、`icon`、`touch-target`）。`$extensions.runnote` 里有计数、对比度表与「现状差异」 |
| [`themes/light.json`](themes/light.json) / [`themes/dark.json`](themes/dark.json) | 每个语义颜色在该主题下的原色引用、解析后的十六进制值与来源行 |
| [`tokens.schema.json`](tokens.schema.json) | JSON Schema（draft 2020-12），校验树结构、颜色格式、引用格式，且每个令牌必须带 `$extensions.runnote.source`（`file:line`） |
| [`tokens.css`](tokens.css) | **仅 Web 参考映射**：`--rn-color-*` → 现有 Web 变量（带解析值兜底）。应用没有、也不得引入它 |
| [`tools/build_tokens.py`](tools/build_tokens.py) | 生成与漂移检查（仅标准库，Python ≥ 3.11） |

```bash
python3 design/tokens/tools/build_tokens.py           # 重新生成 tokens.json、themes/*.json、tokens.css
python3 design/tokens/tools/build_tokens.py --check   # Web 源码改了而 tokens 没更新时退出 1
```

本 PR 未把 `--check` 接入 CI（不改 CI 定义）；建议在第一个 Android PR 里把它加进 `scripts/verify.py` 的前端区域。

## 数量（v1.0.0）

| 组 | 数量 | 组 | 数量 |
| --- | --- | --- | --- |
| primitive.color | 217 | elevation | 5 |
| color（语义，每个含 light/dark） | 158 | opacity | 5 |
| typography（字族/字号/字重/行高/字距/组合角色） | 53 | blur | 3 |
| spacing | 10 | z-index | 5 |
| radius | 10 | motion | 16 |
| border | 7 | breakpoint | 7 |
| layout | 15 | icon | 11 |
| touch-target | 6 | **合计** | **528** |

计数写在 `tokens.json` 的 `$extensions.runnote.counts`，以那里为准。

## 结构与命名

```text
primitive.color.<family>.<lightness>      #17745c → green.499
color.<role>.<name>                        color.brand.primary → {color.green.499}（light）/ {color.green.199}（dark）
typography.size.<step> / typography.role.<name>
spacing.<n> radius.<name> motion.duration.<name> …
```

- **原色（primitive）**：只按色相族与明度命名，不带语义。族由 OKLCH 色相/彩度决定（`neutral`、`stone` 暖灰、`sage` 绿灰、`red`…`pink`）；数字是 `round((1 − OKLCH L) × 1000)`，越大越深。同族同明度但值不同的追加 `-2`。半透明色在 `alpha.*`（如 `alpha.white-a44`、`alpha.black-a50`）。名字由脚本算出，**不要按名字猜颜色**，看 `$value`。
- **语义层**：`color.<角色>.<名字>`，角色为 `brand / surface / text / border / control / nav / status / receipt / chart / map / overlay / glass / recap / decorative / wellbeing / swatch`。`$value` 是浅色引用，`$extensions.runnote.modes` 给出 light/dark 两个引用，`css` 是对应的 Web 变量。
- 跨端代码里用语义名，**不要直接用原色**（例外：地图、图表色板这种本来就是数据色的）。
- 新增令牌：先在 Web（`app.css`）落地，再在 `build_tokens.py` 的语义表加一行名字映射，然后重新生成。语义名用小写短横线，避免平台词（不写 `md3`、`compose`）。

## 单位与换算

| Web | Android（Compose） | iOS（SwiftUI） | 规则 |
| --- | --- | --- | --- |
| `1rem` = 16px | 16.dp | 16pt | 根字号 16px；`$extensions.runnote.px` 已换算 |
| 尺寸 px | `dp`（1px → 1dp） | `pt`（1px → 1pt） | CSS px 与 dp/pt 都是参考像素 |
| 字号 px/rem | `sp`（1px → 1sp） | `pt` + Dynamic Type | 字号必须用 sp，随系统字体缩放 |
| `em` 字距 | `TextUnit.Em`（`(-0.03).em`） | `tracking = em × fontSize` | `letter-spacing: 0` → `0.sp` |
| `clamp(min, vw, max)` | 按 WindowSizeClass 取 min / 中间 / max | 按 size class | 不逐像素插值，见 `$extensions.runnote.compose` |
| `min(max, vw)` | 按可用宽度比例计算并封顶 | 同左 | 只用于实时记录大数字 |
| `cqi`（容器查询） | `BoxWithConstraints` 内按宽度比例 | `GeometryReader` | 只用于卡片内流式字号 |
| 毫秒、cubic-bezier | `tween(ms, CubicBezierEasing(…))` | `Animation.timingCurve` | 弹簧类（玻璃引擎）不在 tokens 里 |
| 触控 44px | **48dp 起** | 44pt 起 | Android 一律上调到 48dp：`touch-target.min-android` 的 `$value` 直接写作 `48dp`：这是平台单位例外（DTCG dimension 只定义 px/rem），只给 Android 用，Web 不消费；iOS 对应 44pt |

## 各端如何消费

**Web**：继续直接用 `app.css` 的变量与 Tailwind 映射。本目录不进入构建；`tokens.css` 只是对照表。

**Android（Compose）**：建议在客户端仓库加一个 Gradle 任务读取 `tokens.json` / `themes/*.json`，生成：

```kotlin
// 生成物示意（不在本 PR）
object RunNoteColors {
    val Light = RunNoteColorScheme(brandPrimary = Color(0xFF17745C), surfaceBackground = Color(0xFFF6F7F4), /* … */)
    val Dark  = RunNoteColorScheme(brandPrimary = Color(0xFF77D4AC), surfaceBackground = Color(0xFF292725), /* … */)
}
// Material 3 只做映射：primary=brand.primary, onPrimary=brand.on-primary, background=surface.background,
// surface=surface.default, onSurface=text.default, onSurfaceVariant=text.muted, outline=border.control,
// outlineVariant=border.default, error=status.error, errorContainer=status.error-soft
```

不启用 Material You 动态取色（`dynamicColor = false`），理由见 [`../specs/cross-platform.md`](../specs/cross-platform.md#2-material-you-动态取色)。

**iOS（SwiftUI）**：同一份 JSON 生成 Asset Catalog 颜色集（Any/Dark 两个外观）与 `Font`/`CGFloat` 常量；字号走 `Font.system(size:weight:design:)` + `relativeTo:` 以支持 Dynamic Type，等宽数字用 `.monospacedDigit()`。

## 版本与变更规则

- SemVer，与应用版本（根目录 `VERSION`）**分开**：令牌值变化 → patch；新增令牌 → minor；改名/删除/语义改变 → major，并在 PR 里列出受影响的客户端。
- 每次变更：改 Web 源码 → `build_tokens.py` → 提交生成物 → 更新本文件计数与 [`../specs/foundations.md`](../specs/foundations.md) 中受影响的表 → Android 视觉回归按 [`../specs/android-acceptance.md`](../specs/android-acceptance.md) 重签。
- 品牌色、字阶、圆角、阴影语言的改变需要负责人确认（与 Web 相同的流程，见 `docs/design-system/README.md`）。

## 现状差异（记录，不在本 PR 修改 Web）

完整内容（现状、tokens 取值、全部来源 `file:line`）在 `tokens.json` → `$extensions.runnote.differences`，与下表一一对应；`build_tokens.py` 在两者 id 不一致时报错。

| id | 项 | 现状 | tokens 的取值 |
| --- | --- | --- | --- |
| `root-vs-shell` | 根元素 vs 运动壳层颜色 | `--foreground`、`--muted-foreground`、`--muted`、`--border`、`--primary-soft` 在 `:root`（app.css:49–56）与 `.sport-theme`（app.css:1537–1543）取值不同 | 取运动壳层：所有应用页面都包在 `.sport-theme` 里（`routes/+layout.svelte:645`） |
| `glass-root-overridden` | 浅色玻璃底 | `:root` 写 `--glass-surface` #ffffff70 / `--glass-surface-hover` #ffffffa3（app.css:220–221），但 `.sport-theme` 用 `color-mix(--glass-fill-base × --glass-opacity)` 覆盖（liquid-glass.css:3–8），实际 #ffffff1f / #ffffff3d | 取实际生效值 #ffffff1f / #ffffff3d（与 Chromium 计算样式一致） |
| `root-scoped-var` | 只在 `:root` 声明的派生变量 | `--scrollbar-thumb`（app.css:58）在 `:root` 解析 `--muted-foreground` 后继承，壳层内实际 #596b636b | 取实际继承值 #596b636b |
| `android-colors-xml` | Android 现有颜色资源 | `capacitor/native/app/src/main/res/values/colors.xml:9–10` 用根元素值（`#1E302B`、`#596B63`） | Compose 改用 tokens（`#202d23` / `#5c695e`）；本 PR 不改 Android |
| `tokens-md-drift` | `docs/design-system/tokens.md` 文档值 | `--ring` 深色写 #9ce4c3（代码 #d9d5cf，app.css:1976）；`--receipt-edge`、`--perforation-line`、`--leader-line`、`--receipt-cap-border`、`--receipt-cap-accent`、`--shadow-sheet` 浅/深色与代码不同（tokens.md:29、93–99） | 一律取代码值 |
| `map-route-color` | 地图路线色 | `map-style.ts`、`RouteMap.svelte:165` 用 `#14785b`，不是 `--primary` #17745c | `color.map.route` 单列 |
| `map-local-background` | 本地地图背景 | 代码 `#edf3ef` / `#302e2c`（map-style.ts:117）；brand.md:77 写 `#eef0e8`（含网格、水色，代码中没有） | 取代码值 |
| `route-markers` | 起终点标记 | brand.md:150 写「起点实心圆、终点实心方块」；代码两者都是 28px 圆（RouteMap.svelte:177–178），终点 `#bd4d29` 未令牌化 | 记录在 `assets/maps` 样式元数据 |
| `icon-stroke` | 图标描边 | 顶部条 1.6、标签栏/字段/主题 1.7、指标 1.8、日期步进箭头 2.4 | 跨端统一 1.7（`icon.stroke.default`） |
| `disabled-opacity` | 禁用透明度 | 原生控件 0.55（app.css:333）；已迁移内容按钮与玻璃菜单项 0.45（app.css:3063、liquid-glass-controls.css:69）；文件选择、滑块 0.5；年份步进、时间滚轮 0.4；身心健康日期格 0.35；海报选项组 0.65。未找到 0.7 的禁用态（app.css:2544 的 0.7 是占位符） | 按钮 0.45（`opacity.disabled-button`）；`opacity.disabled` 记原生控件全局默认 0.55 |
| `control-radius` | 控件圆角 | 全局 `--radius-control` 12px（app.css:128），已迁移页面 `.editorial-page` 10px（app.css:2826） | 跨端以 10px（`radius.control-editorial`）为准，12px 保留作对照 |
| `logo-mark` | Logo（**待负责人签收**） | Web `.brand-mark`（app.css:426）是站点标题首字母斜体文字，10px / 32px（31%）圆角；Android 启动图矢量 24/120（20%） | `assets/logo` 暂取 Android 矢量；统一方式与圆角待负责人签收，见 [`../assets/README.md`](../assets/README.md#logo) |
| `favicon` | favicon | `frontend/static/favicon.ico` 不是 RunNote 标志，来源与许可未知 | 不收录、不修改 |
