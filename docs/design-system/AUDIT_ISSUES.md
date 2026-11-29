# RunNote UI 完成度审计问题索引

审计基线为 `main` 的 `0b20fd735b487dfee7001882e8e5f4cea2400525`，对应 item 195。所有证据均来自本地 Chrome 与合成数据。严重度按影响使用 P0（关键任务与数据风险）、P1（关键流程阻断）、P2（常见流程明显受阻）、P3（局部可用性或呈现偏差）。

## 已验证问题

| ID | 严重度 | 界面 | 复现摘要 |
| --- | --- | --- | --- |
| [RN195-01](#rn195-01) | P3 | 跑步详情地图 | 相邻的地图缩放按钮只有 32×32 CSS px |
| [RN195-02](#rn195-02) | P3 | 跑步详情地图 | 中文页面的缩放按钮使用英文可访问名称 |

P0 0，P1 0，P2 0，P3 2。这些数字只覆盖本轮有复现证据的缺陷。

### RN195-01

- **P3 · 跑步详情 · 地图缩放**。Chrome 触屏模拟 320×568 浅色，地图加载成功，外部底图被拦截，本地路线仍可用。
- **复现**。打开有轨迹的合成记录 `/activities/11111111-1111-4111-8111-111111111111`，等待 `route-map-ready`。在右上角查看相邻的 + / −，检查两按钮的边界与可点击区域。
- **实际与预期**。两按钮连续排列，计算宽高均为 32px，放大按钮启用且中心命中自身。常用触控目标预期至少 44×44 CSS px，两个命中区应各自独立。放大、缩小仍可操作，因此记为局部问题。
- **证据**。[320×568 地图与键盘焦点截图](../assets/2026-11-29-ui-polish-audit/RN195-01-route-zoom-320.png)。
- **根因**。[`RouteMap.svelte:127`](../../frontend/src/lib/components/RouteMap.svelte#L125-L127) 直接挂载 MapLibre `NavigationControl`，使用 [MapLibre CSS](../../frontend/src/lib/map/maplibre.ts#L3-L7) 的按钮尺寸。
- **最小修正**。给触屏详情地图的 `NavigationControl` 按钮设置 44px 最小宽高，通过现有浮层布局留出空间。
- **验收**。320、390 与横屏分别测量两个按钮，均 ≥44×44 CSS px。两按钮都能独立操作，焦点完整可见，与「图层」「动态回放」及地图署名无重叠。

### RN195-02

- **P3 · 跑步详情 · 地图缩放的可访问名称**。Chrome 触屏模拟 320×568 浅色及 844×390 深色。
- **复现**。打开 RN195-01 的有轨迹详情。用键盘聚焦缩放按钮，并通过浏览器可访问性快照读取按钮名称。
- **实际与预期**。快照返回 `button "Zoom in"`、`button "Zoom out"`。中文页面的按钮预期为「放大地图」「缩小地图」，与现有中文地图控件一致。
- **证据**。[缩放按钮截图](../assets/2026-11-29-ui-polish-audit/RN195-01-route-zoom-320.png)。名称来自浏览器可访问性快照。
- **根因**。[`RouteMap.svelte:114`](../../frontend/src/lib/components/RouteMap.svelte#L114-L127) 创建 MapLibre 地图时未提供 `locale`。[`ExplorationMap.svelte:497`](../../frontend/src/lib/components/ExplorationMap.svelte#L497-L498) 已有对应翻译。
- **最小修正**。沿用现有 MapLibre `locale` 键提供中文缩放名称。
- **验收**。活动详情浅色、深色的可访问性快照均显示中文名称，Tab 依次到达两个按钮，Enter/Space 触发对应缩放。

## 待真机验证

[移动端报告](MOBILE_UX_AUDIT.md#需真机验证) 记录 Android、Capacitor WebView 与系统集成的待验项。实测前不计入缺陷数。

## 主观设计建议

本轮无独立立项建议。既有视觉取舍与足迹迁移边界见[视觉报告](UI_POLISH_AUDIT.md)。

## 未覆盖或无法验证

[视觉报告](UI_POLISH_AUDIT.md)、[移动端报告](MOBILE_UX_AUDIT.md)与[交互报告](INTERACTION_AUDIT.md)分别记录各自的证据范围。
