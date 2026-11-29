# 路由交互与状态覆盖矩阵

基线 `0b20fd735b487dfee7001882e8e5f4cea2400525`。状态的「已验证」只指该单元格列出的场景在合成 Chrome 测试中实际断言通过；不意味着该路由全部弹层或组合均通过。「未覆盖」是尚未逐项测试，「需设备」是 Chrome 模拟不能证明的系统行为，「不适用」指该入口本身为重定向或无对应交互。所有足迹入口 **迁移中，可能随后续 PR 变化**。非空、空态、错误的分项分别写明，不以默认壳层代替成功态。

证据缩写：A = `activities.spec.ts` / `activity-management.spec.ts`（导入、编辑、删除）；P = `activity-poster.spec.ts` / `activity-replay.spec.ts`；R = 路线专项与本轮 workspace/named 合成拦截；T = `together.spec.ts`；S = `settings-hub.spec.ts` / `shoes.spec.ts`；W = `wellbeing.spec.ts`；I = `ai-assistant.spec.ts`；U = `admin-users.spec.ts` / `admin-readonly-activities.spec.ts`；H = `p2.spec.ts` 公开摘要；N = `mobile-tabbar.spec.ts`；Y = `recap.spec.ts` / `annual-story.spec.ts`；C = `city-exploration.spec.ts`。仅引用具体已执行测试中的场景；其他以未覆盖标记。组合执行结果及限制见[交互报告](INTERACTION_AUDIT.md)。

| 入口 | 弹窗、抽屉、菜单 | 数据与状态 | 限制 |
| --- | --- | --- | --- |
| `/` | 已验证：移动底栏导航 N | 已验证：零记录壳层；周/年切换专项 | 需设备：安全区、前后台 |
| `/dashboard` | 不适用：重定向到首页 | 已验证：入口跳转 | 未覆盖：该入口独立状态 |
| `/workspace/dashboard` | 未覆盖：每个浮层 | 已验证：桌面壳层；成功/空/错误组合未逐项验 | 需设备：安全区 |
| `/p/[username]/dashboard` | 未覆盖：每个浮层 | 已验证：具名只读壳层 U；空/错误未逐项验 | 需设备：安全区 |
| `/activities` | 已验证：导入失败/重试、分享对话框、Escape 焦点 A；路线海报见交互报告 | 已验证：零/一/多、错误重试及分页 A | 需设备：文件选择、系统分享 |
| `/activities/[id]` | 已验证：更多菜单、删除确认/Escape/失败重试 A；分享图与回放 P | 已验证：有/无轨迹、回放失败重试；[删除截图](../assets/2026-11-29-ui-polish-audit/activity-delete-320.png) | 需设备：地图触摸、视频导出 |
| `/activities/record` | 已验证：结束确认、暂停、完成及失败恢复 | 已验证：合成位置记录 | 需设备：定位、后台、锁屏、返回键 |
| `/activities/shoes` | 不适用：旧入口重定向 | 已验证：跳转设置 S | 未覆盖：各错误组合 |
| `/workspace/activities` | 已验证：本人路线海报读取本人数据 | 已验证：入口壳层；非空/空/错误未逐项组合 | 需设备：文件选择 |
| `/workspace/activities/[id]` | 未覆盖：独立删除、分享、回放 | 已验证：入口壳层；成功/空/错误未逐项验 | 需设备：地图触摸 |
| `/workspace/activities/record` | 未覆盖：独立结束确认 | 已验证：入口壳层；真实记录未验 | 需设备：定位和生命周期 |
| `/workspace/activities/shoes` | 不适用：旧入口重定向 | 已验证：跳转 S | 未覆盖：错误组合 |
| `/p/[username]/activities` | 已验证：只读权限 U | 已验证：两名具名用户各有一条记录 U；空/错误未逐项验 | 需设备：系统分享 |
| `/p/[username]/activities/[id]` | 已验证：他人视图无管理及分享区 U | 已验证：具名有轨迹详情 U；空/错误未逐项验 | 需设备：地图触摸 |
| `/footprints` | 未覆盖：各图层菜单 | 已验证：空态壳层；非空状态未完整复验 | 需设备：地图手势 |
| `/footprints/exploration` | 已验证：城市下钻 C | 已验证：加载、重试、空、非空 C | 需设备：地图手势 |
| `/workspace/footprints` | 未覆盖：各图层菜单 | 已验证：空态壳层；非空/错误未逐项验 | 需设备：地图手势 |
| `/workspace/footprints/exploration` | 未覆盖：独立下钻及菜单 | 已验证：入口壳层；成功/空/错误未逐项验 | 需设备：地图手势 |
| `/p/[username]/footprints` | 未覆盖：各图层菜单 | 已验证：具名壳层 U；非空/错误未逐项验 | 需设备：地图手势 |
| `/routes` | 已验证：排序与进入详情 R | 已验证：非空、空、构建、错误/重试入口 R | 需设备：地图触摸 |
| `/routes/[id]` | 未覆盖：所有地图浮层 | 已验证：非空详情和两行记录 R；错误未验 | 需设备：地图触摸 |
| `/workspace/routes` | 已验证：错误重试 R；独立排序未覆盖 | 已验证：非空、空、错误和恢复 R；[截图](../assets/2026-11-29-ui-polish-audit/workspace-routes-success-390.png) | 需设备：地图触摸 |
| `/workspace/routes/[id]` | 未覆盖：所有地图浮层 | 已验证：非空详情和两行记录 R；错误未验 | 需设备：地图触摸 |
| `/p/[username]/routes` | 已验证：错误重试 R | 已验证：`runner` 具名非空、空、错误和恢复 R；[截图](../assets/2026-11-29-ui-polish-audit/named-routes-success-390.png) | 需设备：地图触摸 |
| `/p/[username]/routes/[id]` | 未覆盖：所有地图浮层 | 已验证：`runner` 非空详情和两行记录 R；错误未验 | 需设备：地图触摸 |
| `/records` | 未覆盖：全部筛选与弹层 | 已验证：壳层；成功/空/错误组合未逐项验 | 需设备：图表触摸 |
| `/workspace/records` | 未覆盖：全部筛选与弹层 | 已验证：壳层与回顾入口；状态组合未逐项验 | 需设备：图表触摸 |
| `/p/[username]/records` | 未覆盖：全部筛选与弹层 | 已验证：壳层；状态组合未逐项验 | 需设备：图表触摸 |
| `/workspace/records/recap` | 已验证：分享预览、弹层、保存 Y | 已验证：年度数据、局部/空数据、图表 Y | 需设备：系统分享 |
| `/workspace/records/story` | 已验证：分享隐私选项、关闭焦点 Y | 已验证：非空、空、错误恢复、401、无轨迹 Y | 需设备：系统分享 |
| `/admin` | 已验证：登录失败/重试、密码可见性 H | 已验证：匿名登录、成功跳转 H | 需设备：输入法 |
| `/admin/users` | 已验证：新增冲突保留草稿、Escape、窄屏 U | 已验证：用户列表、只读/权限 U | 未覆盖：所有管理弹层组合 |
| `/admin/users/[id]/activities` | 未覆盖：全部筛选 | 已验证：管理只读列表 U | 未覆盖：全部空/错误状态 |
| `/admin/users/[id]/activities/[activityId]` | 不适用：只读管理操作 | 已验证：详情只读 U | 未覆盖：空/错误状态 |
| `/settings` | 未覆盖：每个控件及弹层 | 已验证：资料保存、失败恢复 S/H | 需设备：输入法 |
| `/settings/preferences` | 未覆盖：所有开关组合 | 已验证：目标部分保存失败、权限保存 S/H | 需设备：输入法 |
| `/settings/shoes` | 已验证：新增、退役确认、冲突恢复、焦点 S | 已验证：创建与删除被引用鞋的失败恢复 S | 需设备：输入法 |
| `/settings/site` | 未覆盖：上传与全部确认 | 已验证：壳层及 SaveBar；上传失败未验 | 需设备：图片选择 |
| `/workspace/settings` | 未覆盖：每个控件及弹层 | 已验证：入口壳层；成员数据状态未逐项验 | 需设备：输入法 |
| `/workspace/settings/preferences` | 未覆盖：所有开关组合 | 已验证：入口壳层；成员保存状态未逐项验 | 需设备：输入法 |
| `/workspace/settings/shoes` | 未覆盖：独立鞋弹窗 | 已验证：入口壳层；成员增删状态未逐项验 | 需设备：输入法 |
| `/ai` | 已验证：历史菜单、键盘关闭、移动抽屉 I | 已验证：首次同意、流式、停止、错误重试、匿名只读 I | 需设备：键盘与弱网 |
| `/workspace/ai` | 未覆盖：独立历史抽屉 | 已验证：入口壳层；成员流式/错误未逐项验 | 需设备：键盘与弱网 |
| `/wellbeing` | 已验证：药物弹窗、校验、增删、未保存确认 W | 已验证：空保存拒绝、冲突、保存、编辑 W | 需设备：输入法 |
| `/workspace/wellbeing` | 未覆盖：独立药物弹窗 | 已验证：入口壳层；成员保存/冲突未逐项验 | 需设备：输入法 |
| `/together` | 已验证：筛选、动态选中、地图详情 T | 已验证：无人、单人非空、多参与者、分页失败重试 T | 需设备：地图手势与弱网 |
| `/shared/[token]` | 不适用：摘要无编辑弹窗 | 已验证：非空、撤销/失效、404 H；合成 503 后重试恢复 | 需设备：浏览器前后台 |
| `/public/activities/[id]` | 不适用：摘要无编辑弹窗 | 已验证：非空、失效、404 H；合成 503 后重试恢复 | 需设备：浏览器前后台 |
| `/privacy` | 不适用：静态页面无业务弹窗 | 已验证：匿名页面壳层 | 未覆盖：无障碍逐项朗读 |

共享手机壳层中底栏入口、当前态、探索/我的二级分区、输入聚焦隐藏、模拟安全区已由 N 覆盖；不同路由内每个二级菜单仍按本表逐项标注。真实 Android 返回、软键盘、WebView、安全区与屏幕阅读器均为**需设备**，不能从合成测试推断通过。
