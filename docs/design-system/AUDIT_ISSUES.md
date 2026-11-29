# RunNote UI 完成度审计问题索引

审计基线为 `main` 的 `0b20fd735b487dfee7001882e8e5f4cea2400525`，对应 item 195。所有证据均来自本地 Chrome 与合成数据。严重度按影响使用 P0（关键任务与数据风险）、P1（关键流程阻断）、P2（常见流程明显受阻）、P3（局部可用性或呈现偏差）。

## 已验证问题

| ID | 严重度 | 界面 | 复现摘要 |
| --- | --- | --- | --- |
| [RN195-01](#rn195-01) | P3 | 跑步详情地图 | 相邻的地图缩放按钮只有 32×32 CSS px |
| [RN195-02](#rn195-02) | P3 | 跑步详情地图 | 中文页面的缩放按钮使用英文可访问名称 |
| [RN195-03](#rn195-03) | P2 | 路线分享图 | 重绘尚未完成时选择无轨迹样式，仍可保存上一次含轨迹图片 |

P0 0，P1 0，P2 1，P3 2。这些数字只覆盖本轮有复现证据的缺陷。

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

### RN195-03

- **P2 · 跑步记录 · 路线分享图隐私和保存**。Chrome 390×844，站主合成一条有轨迹的记录；使用测试钩子延迟 Canvas `toBlob` 回调，以稳定模拟图片重绘尚未完成的时段。未以该人为延迟推断真机发生频率。
- **复现**。打开 `/activities` 的「生成分享图」，等待含轨迹的「经典足迹」真实预览；通过临时浏览器注入包装 `HTMLCanvasElement.prototype.toBlob`，仅在首次预览完成后暂存后续回调；选择无轨迹的「大字里程」，等待 `toBlob` 回调被暂存，界面已显示不含路线的提示；点击仍启用的「保存 PNG」，再释放暂存回调。
- **实际与预期**。选择状态及隐私提示已变成不含轨迹，但保存的 PNG 与切换前的含轨迹图片 SHA-256 都是 `b0bcad0227bfa6637ae4a669bcca857ac780846974c0ddd290408550acc0a2b8`，其中仍有路线；应在对应新样式完成前阻止保存及分享，完成后仅导出与当前样式及隐私提示一致的图片。测试不调用真实分享服务。
- **证据**。[已选不含轨迹样式、保存仍可用](../assets/2026-11-29-ui-polish-audit/RN195-03-selected-route-free.png)；[实际保存的旧图](../assets/2026-11-29-ui-polish-audit/RN195-03-saved-old-route.png)。通过浏览器断言检查了隐私文案及待处理回调；截图截取当前弹窗视口，文案位于下方。
- **根因**。[`RoutePosterDialog.svelte:73`](../../frontend/src/lib/components/RoutePosterDialog.svelte#L73) 样式切换异步调用 `render`；[`:113-127`](../../frontend/src/lib/components/RoutePosterDialog.svelte#L113-L127) 在新 blob 完成前保留旧 `image` 和 `blob`；[`:249-252`](../../frontend/src/lib/components/RoutePosterDialog.svelte#L249-L252) 的隐私文案立即随新样式变化，但保存/分享未等待重绘或验证当前 blob 所属样式。`renderToken` 防止旧任务覆盖新结果，不阻止等待期间使用旧 blob。
- **最小修正**。追踪当前样式、数据范围与外观对应的渲染代次；新渲染开始即禁止保存及分享，完成且代次仍匹配后才开放，失败时不得开放旧图。同步显示绘制中状态，保证隐私提示与可导出内容一致。
- **验收**。自动化延迟 `toBlob`，从带路线样式切到每个无路线样式；绘制中保存和分享均不可用，提示不能误导，完成后导出的像素不含轨迹。反向切换、快速连续切换、失败、取消及浅深外观也应验证最终导出与最后一次选择一致。

## 待真机验证

[移动端报告](MOBILE_UX_AUDIT.md#需真机验证) 记录 Android、Capacitor WebView 与系统集成的待验项。实测前不计入缺陷数。

## 主观设计建议

本轮无独立立项建议。既有视觉取舍与足迹迁移边界见[视觉报告](UI_POLISH_AUDIT.md)。

## 未覆盖或无法验证

[视觉报告](UI_POLISH_AUDIT.md)、[移动端报告](MOBILE_UX_AUDIT.md)与[交互报告](INTERACTION_AUDIT.md)分别记录各自的证据范围。
