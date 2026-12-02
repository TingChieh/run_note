# Web 参考截图

现有 Web 实现的视觉基线，给 Android/iOS 实现人工对照用（不做跨引擎像素比对，见 [`../specs/android-acceptance.md`](../specs/android-acceptance.md#6-视觉回归)）。完整清单（路由、视口、主题、数据、状态、commit、方法）见 [manifest.md](manifest.md)。

- 视口（实际覆盖，以 [manifest.md](manifest.md) 为准）：
  - 1440×900 与 390×844：全部 20 个页面/状态场景，浅色 + 深色。
  - 768×1024：8 个场景（数据汇总、跑步记录、跑步详情、个人足迹、个人记录、年度回顾、设置、登录），浅色 + 深色；其余场景没有平板图。
  - 320×568：4 个场景（数据汇总、跑步记录、跑步详情、准备开跑），仅浅色。
- 关键状态：空、错误（503）、加载（统计请求挂起）、分享图对话框。
- 组件裁剪：`screenshots/components/`（顶部条、底部标签栏、页头、目标、打卡柱状图、个人记录横幅、时间线、预览栏、详情 hero、错误、设置表单）。
- 数据全部合成，无真实用户数据、无真实坐标；生产构建，无 DEV 调节器。

## 重现

在仓库根目录（需要 Node 24、已安装的 `frontend/node_modules`、本机 Chrome）：

```bash
cd frontend && node node_modules/vite/bin/vite.js build && cd ..   # 生产构建（adapter-node）
node design/reference/capture/capture.mjs                           # 全部 129 张
node design/reference/capture/capture.mjs --only dashboard          # 只重拍一个场景，结果合并进 manifest.json
python3 design/reference/capture/manifest.py                        # 重新生成 manifest.md
```

`capture.mjs` 会：

1. 启动合成 API `frontend/tests/fixtures/ui-api.mjs`（端口 8391）与生产服务 `frontend/scripts/start-node-local.mjs`（端口 5391）。
2. 用 Playwright（`@playwright/test`，Chrome 渠道）新建上下文：像素比 1、`reducedMotion: reduce`、zh-CN、Asia/Shanghai、浏览器时间固定 `2026-10-20T02:00:00Z`；只放行 127.0.0.1，外部请求（底图）全部拦截。
3. 每个场景先 `POST /__ui/reset`，需要时以合成站主登录，挂上 `tests/fixtures/activities.ts` 的活动数据与本脚本里的数据汇总补丁，导航、等待网络空闲与字体加载，截首屏 JPEG。
4. 检查页面错误、HTTP 状态和 DEV 调节器文本，写入 `screenshots/manifest.json`。

更新基线：只在 Web 视觉有意变化后重拍，并在 PR 里说明；不要为了「刷新时间」重拍（时间是固定的）。

**未覆盖**：WebKit / Firefox / Capacitor WebView；整页长截图；记录中、暂停状态（需要定位权限与真实 GPS 流，合成环境只到「准备开跑」）；足迹/常跑路线有数据的状态（合成 API 默认为空）。
