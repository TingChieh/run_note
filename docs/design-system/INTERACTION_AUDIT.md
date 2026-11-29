# 交互与状态审计

基线 `main @ 0b20fd735b487dfee7001882e8e5f4cea2400525`，item 195。范围是 Chrome 与合成 API，不连接真实用户数据。前次中断留下的运行日志和截图经核对；续审补跑交互与数据边界，49 个入口逐项状态及证据见[覆盖矩阵](ROUTE_INTERACTION_COVERAGE.md)。测试通过表示其断言覆盖的场景通过，不代表所有页面及状态均已人工验收。

## 核心流程和已检查的状态

| 流程 | 合成环境中检查的状态 | 证据与界限 |
| --- | --- | --- |
| 导入与跑步列表 | 上传失败保留输入、重试、忙碌、成功及警告；列表错误重试、空态、分页 | 续审重跑 `activities.spec.ts`；[列表空态](../assets/2026-11-29-ui-polish-audit/activities-390x844-light.png)。真实文件及后端未测 |
| 跑步详情与回放 | 路线优先、键盘展开；分享对话框 Escape 焦点恢复；回放对话框手机布局、键盘与加载失败重试 | 续审重跑 `activities.spec.ts`、`activity-replay.spec.ts`；[有轨迹详情及聚焦](../assets/2026-11-29-ui-polish-audit/RN195-01-route-zoom-320.png)。控件问题见 [RN195-01/02](AUDIT_ISSUES.md#rn195-01) |
| 壳层与设置 | 文本字段聚焦隐藏底栏；强制颜色下导入及编辑按钮的焦点、悬停和指针离开状态 | 续审重跑 `mobile-tabbar.spec.ts` 与 `activities.spec.ts`。仅覆盖测试指定控件，不等同完整无障碍验收 |
| 回顾与年度故事 | 数据、空态、错误恢复、401、部分年度、无轨迹；分享预览、焦点恢复、隐私切换与渲染失败；浅深主题、部分 reduced-motion | 前次日志 `annual-story.spec.ts`、`recap.spec.ts` 等共 66 passed、1 skipped；[回顾浅色](../assets/2026-11-29-ui-polish-audit/recap-390x844-light.png)、[故事深色](../assets/2026-11-29-ui-polish-audit/story-320x568-dark.png)。跳过的设置视觉测试另在前次单独运行通过 |
| 实时记录 | 开始、暂停、结束确认、失败重试与完成 | 前次 `mobile-editorial-receipt.spec.ts` 使用合成定位；真实定位、后台、锁屏与恢复待真机验证 |
| 地图、足迹、常跑路线 | 本地路线在底图超时下保留及重试；城市下钻、加载、空态和错误；路线列表成功、构建中、空态和错误 | 前次 `basemaps.spec.ts`、`city-exploration.spec.ts`、`route-groups.spec.ts`；续审以独立合成响应验证工作区及 `/p/runner` 的非空列表与详情、空态、错误及恢复，2 passed。**足迹迁移中，可能随后续 PR 变化**。真实供应商和触摸手势未验 |
| 设置、跑鞋、身心健康 | 部分保存失败、目标校验、删除跑鞋后焦点、草稿离开确认、保存与编辑 | 前次 `settings-hub.spec.ts`、`wellbeing.spec.ts` 选定用例；真实持久化未验 |
| 分享图 | 生成、布局、下载、失败重试、取消、焦点恢复、隐私设置 | 前次 `route-poster.spec.ts` 33 passed、1 failed；续审发现延迟重绘时可能保存旧图，见 [RN195-03](AUDIT_ISSUES.md#rn195-03)。真实系统分享与 WebView 下载未验 |
| 管理与访问边界 | 站主只读管理视图、成员受限与具名展示 | 前次 `admin-readonly-activities.spec.ts`、`admin-users.spec.ts` 选定用例；不代表真实账号授权审计 |

续审命令：`UI_API_PORT=18391 UI_WEB_PORT=15391 node node_modules/@playwright/test/cli.js test --config playwright.ui.config.ts activities.spec.ts activity-replay.spec.ts mobile-tabbar.spec.ts --grep 'upload preserves|list error retry|poster dialogs sit|forced colors|replay dialog|replay load failure|keyboard|safe area' --output /tmp/rn195-recheck`，结果 **8 passed**。另用独立合成服务和触屏模拟测得 320×568、844×390 下路线地图缩放控件均为 32×32，访问名称为 `Zoom in` / `Zoom out`；320px 长标题 `clientWidth` 与 `scrollWidth` 均为 256px。模拟 reduced-motion 与强制颜色的截图见[长标题](../assets/2026-11-29-ui-polish-audit/detail-long-320-light.png)及[强制颜色](../assets/2026-11-29-ui-polish-audit/detail-long-320-forced-colors.png)。

## 续审验证与海报测试调查

本轮合成 Chrome 另运行：`activity-management.spec.ts` 3 passed（编辑、删除确认/Escape、失败重试与重复写保护）；`together.spec.ts` 选定 6 passed（空、单人、多参与者、地图、动态及分页重试）；`p2.spec.ts` 选定 4 passed（公开/共享非空、撤销与 404 等）；AI、底栏、跑鞋、管理员选定 9 passed；身心健康选定 5 passed；活动单图海报选定 2 passed；临时路线变体 2 passed；临时公开与共享页的合成 503 后重试各 1 passed。模拟服务访问均限定本地，合成拦截不证明后端持久化。该矩阵还列出未覆盖的独立路由状态。

前次 `route-poster.spec.ts:303` 失败两次，原断言要求切换选项后 5 秒内预览 URL 改变。本轮保持原测试操作顺序，仅在每次断言前后记录 radio 和 blob URL，连续执行三次得到 **1 passed、2 failed**：两次失败分别为 `gallery → classic` 和 `classic → gallery`，radio 均确实改变，URL 在五秒断言结束时仍未变，因此此次重现并非对已选选项的无操作断言。另一次计时测量中切换回 `classic` 的 URL 约第 7 秒才变化；一次键盘从 `classic` 切到 `gallery` 后 PNG 哈希从 `b0bcad…` 变为 `b2867f…`。证据说明原测试的 5 秒等待可能不足，且重绘期间存在旧预览；单次失败是否最终完成以及旧的两次日志是否同因仍无法追溯。不把超时本身另计为产品缺陷，独立确认的错误导出竞态见下文。

另外，通过临时包装 Canvas `toBlob` 暂停回调，确定了独立产品问题：选择不含轨迹的「大字里程」后，隐私文案已变化但保存按钮仍启用，保存的 PNG 哈希与之前的含轨迹样式相同；释放回调后才更新。该受控延迟是确定竞态的手段，并非真实设备延迟测量，详情及复现见 [RN195-03](AUDIT_ISSUES.md#rn195-03)。临时测试不提交。

在 `route-poster.spec.ts` 的单条轨迹 fixture 上，可在页面初始化时注入下列临时钩子：首张真实预览完成后将 `window.auditHold` 设为 `true`，选择「大字里程」，等待 `window.auditPending.length > 0` 后保存；最后设回 `false` 并调用队列中的回调。此钩子只延迟编码结果的交付，不更改业务代码或生成的图像。

```js
const original = HTMLCanvasElement.prototype.toBlob;
window.auditHold = false;
window.auditPending = [];
HTMLCanvasElement.prototype.toBlob = function (callback, ...args) {
  return original.call(this, (blob) => {
    if (window.auditHold) window.auditPending.push(() => callback(blob));
    else callback(blob);
  }, ...args);
};
```

## 待真机验证、主观建议及未覆盖

Android 返回键、系统分享、权限、软键盘、系统字号、前后台、弱网、触摸冲突与 WebView 见[移动端报告](MOBILE_UX_AUDIT.md#需真机验证)。无独立主观设计建议。尚未逐一走完所有弹窗、抽屉、菜单及其开关和焦点恢复；零/一/多记录、长地名、极端值、加载/成功/失败状态未覆盖每个页面的组合。未验证真实数据库、服务商、Safari/Firefox、屏幕阅读器、移动真机及真实 Android 返回/生命周期；这是一份有明确缺口的阶段性审计，不能视为全平台通过。
