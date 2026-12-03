# RunNote 设计资产

Logo、图标与地图样式的跨端源文件。全部由 [`tools/build_assets.py`](tools/build_assets.py) 从仓库现有实现**原样提取**（Android 矢量、Svelte 内联 SVG、MapLibre 代码），每个资产都记录来源 `file:line`。不要手改生成物；改源实现后重新生成：

```bash
python3 design/assets/tools/build_assets.py           # 写出 logo/、icons/、maps/（37 个文件）
python3 design/assets/tools/build_assets.py --check   # 源码与生成物不一致时退出 1
```

**许可**：MIT，与仓库相同（根目录 `LICENSE`）。全部是本仓库原创图形，没有第三方图标字体或图标库。地图样式只引用 OpenFreeMap 底图 URL，不包含其数据；OpenFreeMap 底图与 OpenStreetMap 数据的署名要求在运行时由 MapLibre 归属控件显示，原生客户端必须保留。

## Logo

| 文件 | 用途 |
| --- | --- |
| [`logo/runnote-mark-light.svg`](logo/runnote-mark-light.svg) | 浅色背景：品牌绿方块 `color.brand.logo` #218538 + 白色 R（`on-logo` #ffffff） |
| [`logo/runnote-mark-dark.svg`](logo/runnote-mark-dark.svg) | 深色背景：中性浅灰方块 #f2f0ee + 近黑 R #1d1c1a（深色外观的 Logo 不是绿色） |
| [`logo/runnote-mark-mono.svg`](logo/runnote-mark-mono.svg) | 单色：`currentColor` 方块，R 镂空（evenodd），用于单色印刷、通知小图标、主题图标 |
| [`logo/runnote-glyph.svg`](logo/runnote-glyph.svg) | 只有 R 字形（108 视口，来自自适应图标前景），用于 Android 自适应图标前景与 themed icon |
| [`logo/runnote-clearspace.svg`](logo/runnote-clearspace.svg) | 安全区示意 |
| [`logo/runnote-misuse.svg`](logo/runnote-misuse.svg) | 错误用法示例 |

- **几何来源**：方块与 R 路径原样取自 `capacitor/native/app/src/main/res/drawable/ic_splash_logo.xml`（视口裁到 `84 84 120 120`），字形取自 `ic_launcher_foreground.xml`；颜色取自 `--sport-brand` / `--brand-foreground`（`frontend/src/app.css`）。
- **安全区（建议，待负责人签收）**：四周至少 0.25 × 方块边长，不放文字、图形或边缘。现有实现没有书面规定。
- **最小尺寸（建议，待负责人签收）**：16px / 16dp；低于 24 时不加站点名。现有实现没有书面规定。
- **组合**：方块 + 站点名「RunNote」（20/700，`text.default`），间距 = 0.25 × 方块边长；Web 顶部条为 32px 方块 + 10px 间距。
- **错误用法**：拉伸变形、改色（含渐变）、旋转、加阴影/描边、放在同色背景上、把深色版放到浅色背景上。

**现状差异**：

1. Web `.brand-mark`（`frontend/src/app.css:426`）不是矢量 Logo，而是站点标题首字母的斜体文字，放在 32px、10px 圆角（31%）的方块里；站点可在设置里上传自定义 Logo 图片替换它（`img.brand-logo`）。Android 启动图方块圆角是 24/120（20%）。本目录暂取 Android 矢量；Web 文字标还是矢量、圆角 31% 还是 20%，**待负责人签收**。
2. `frontend/static/favicon.ico` **不是** RunNote 标志（遗留图片），来源与许可未知，本 PR 不收录、不修改；建议后续用 `runnote-mark-light.svg` 重新生成并确认许可。

## Icons

28 个 SVG，在 [`icons/svg/`](icons/svg/)，元数据在 [`icons/icons.json`](icons/icons.json)（每个图标的用途、来源 `file:line`、Web 原始尺寸与描边）。

| 组 | 图标 |
| --- | --- |
| navigation | home、bar-chart、calendar-list、together、map、route、sparkle、heart-pulse、home-outline、sliders、user、play |
| metric | metric-distance、metric-duration、metric-elapsed、metric-pace、metric-heart、metric-calories、metric-steps、metric-count、metric-days |
| control | calendar、clock、chevron-left、chevron-right、sun、moon、layers |

规范化规则：`viewBox="0 0 24 24"`、`stroke-width="1.7"`、`stroke-linecap/linejoin="round"`、`fill="none"`、颜色 `currentColor`；路径数据不变。**例外**：`play.svg`（底部标签栏「开跑」）在 Web 就是填充三角形，保持 `fill="currentColor"`、无描边（`icons.json` 中 `paint: "fill"`）。Web 原始描边（1.6 / 1.7 / 1.8 / 2.4）记录在 `icons.json` 的 `web` 字段，供对照（见 tokens README「现状差异」）。

新图标：先在 Web 落地（线性、24 网格、圆头），再在 `build_assets.py` 的 `ICONS` 表加一行（名称、组、来源文件、路径、Web 尺寸、描边、用途），重新生成。

## Maps

| 文件 | 内容 |
| --- | --- |
| [`maps/runnote-local-style.light.json`](maps/runnote-local-style.light.json) | MapLibre Style Spec v8：本地背景 + 路线（casing + line）+ 路线点；`metadata` 里有起终点标记、足迹 6 色、回放色与全部来源行 |
| [`maps/runnote-local-style.dark.json`](maps/runnote-local-style.dark.json) | 深色版本 |

- 仅作参考：Web 在代码里构建样式（`createRouteMapStyle`，`frontend/src/lib/api/map-style.ts`）并在运行时加图层；外部底图（OpenFreeMap positron / dark / liberty）由 `basemap-controller.ts` 插到这些图层**之下**，失败不阻断轨迹。原生客户端用 MapLibre Native 加载同一样式 JSON，再把 GeoJSON 数据源替换为真实轨迹。
- 颜色与令牌一一对应：`color.map.*`（见 [`../tokens/tokens.json`](../tokens/tokens.json)）。
- 控件：底图（图层）、回放、缩放、定位；Web 是玻璃浮层，原生用平台控件（见 [`../specs/cross-platform.md`](../specs/cross-platform.md)）。
- 归属信息必须显示（OpenFreeMap / © OpenStreetMap contributors）。

## 转换为 Android / iOS 资源

**VectorDrawable（XML）**：

```bash
# Android Studio：File → New → Vector Asset → Local file，选择 SVG（会把 stroke 保留为 strokeWidth）
# 命令行（第三方工具，本 PR 未实际运行，使用前自行评估）：
npx svg2vectordrawable -i design/assets/icons/svg -o app/src/main/res/drawable   # s2v
```

- `currentColor` 在 VectorDrawable 中无效：转换后把 `strokeColor` 设为 `@android:color/white` 并在使用处用 `tint`，或用 `?attr/colorOnSurface`。
- `stroke-linecap="round"` → `android:strokeLineCap="round"`，`stroke-linejoin` → `strokeLineJoin`。
- evenodd 镂空（mono Logo）→ `android:fillType="evenOdd"`。

**Compose ImageVector**：

- 直接用 `painterResource(R.drawable.ic_xxx)`（VectorDrawable），或用 Valkyrie / svg-to-compose 生成 `ImageVector` 代码（`path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.7f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) { … }`），使用时 `Icon(imageVector, contentDescription, tint = …)`。
- 尺寸：导航 20dp、底部导航 22–24dp（M3 `NavigationBarItem` 图标默认 24dp，允许）、字段 20dp、指标 26dp。

**自适应图标**：前景 `runnote-glyph.svg`（108dp 画布，安全区 66dp 内），背景纯色 `color.brand.logo`；单色层（themed icon，Android 13+）用同一字形。现有 `capacitor/native` 的启动图标资源已存在，本 PR 不改动。

**iOS**：SVG 直接放进 Asset Catalog（Preserve Vector Data、Render As Template）；Logo 用 light/dark 两个外观。
