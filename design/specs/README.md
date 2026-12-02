# RunNote 跨端设计规范

`design/` 是 RunNote **跨平台设计语言的单一事实来源**：Web、Android（Kotlin + Jetpack Compose）、未来 iOS 共享这里的设计语言、tokens 与资产；不共享 Web 组件实现。数值以 Web 现有实现为准，由脚本生成并标注 `file:line`。

| 文档 | 内容 |
| --- | --- |
| [foundations.md](foundations.md) | 品牌命题与场景分级、颜色、对比度、字体字阶、间距与网格、圆角/线/阴影、深浅主题、动效与减少动态效果、图标、图像、断点与安全区 |
| [components.md](components.md) | 导航、按钮、卡片与票据纸、表单、弹窗/抽屉、列表与表格、图表、地图、运动记录、分享海报、空/加载/错误、Toast；含现有截图 |
| [cross-platform.md](cross-platform.md) | 跨端一致项 vs Android 原生重设计、Material You 动态取色建议、Web → Compose 映射表、iOS 备注 |
| [android-acceptance.md](android-acceptance.md) | Android 视觉一致性验收：tokens、视口、系统栏、可访问性、逐屏清单、允许的原生差异、视觉回归流程、未验证事项 |

相关目录：[`../tokens/`](../tokens/README.md)（令牌与生成器）、[`../assets/`](../assets/README.md)（Logo、图标、地图样式）、[`../reference/`](../reference/README.md)（Web 参考截图与清单）。

## 与 `docs/design-system/` 的关系

- `docs/design-system/`（brand.md、tokens.md、components.md、patterns.md）继续是 **Web 实现规范**：组件 API、迁移进度、负责人决定、Agent 流程。
- `design/` 是**跨端**层：Web 现有值的机器可读导出 + 原生客户端需要的规范。两者冲突时以代码（`frontend/src/app.css` 等）为准，`design/tokens` 由脚本从代码重新生成；文档里的过期值记录在各文件的「现状差异」中。
- 本目录不进入 Web 构建，不改变任何现有页面。

## 修改流程

1. 视觉语言的变化先在 Web 落地（遵循 `docs/design-system/README.md` 的 Agent 流程与负责人确认）。
2. 运行 `python3 design/tokens/tools/build_tokens.py` 与 `python3 design/assets/tools/build_assets.py`，提交生成物。
3. 更新受影响的规范与参考截图（`design/reference/capture/capture.mjs --only <场景>`）。
4. 涉及原生客户端的变化，按 [android-acceptance.md](android-acceptance.md) 更新基线并签收。
