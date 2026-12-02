#!/usr/bin/env python3
"""Render design/reference/screenshots/manifest.json (written by capture.mjs) into design/reference/manifest.md."""

import json
from collections import Counter, defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
REF = ROOT / "design" / "reference"
data = json.loads((REF / "screenshots" / "manifest.json").read_text(encoding="utf-8"))
shots = data["shots"]
pages = [s for s in shots if s["kind"] == "page" and s.get("file")]
components = [s for s in shots if s["kind"] == "component" and s.get("file")]
failed = [s for s in shots if not s.get("file")]
commits = Counter(s.get("commit", data["commit"]) for s in shots)
trees = {s["frontendSrcTree"] for s in shots if s.get("frontendSrcTree")}

out = [
    "# 参考截图清单",
    "",
    "由 [`capture/capture.mjs`](capture/capture.mjs) 生成、[`capture/manifest.py`](capture/manifest.py) 渲染；不要手改，重新捕获后重新生成。",
    "",
    "| 项 | 值 |",
    "| --- | --- |",
    "| 捕获时 commit | 见每张图的 `commit` 列：" + "；".join(f"`{c[:7]}` × {n}" for c, n in sorted(commits.items(), key=lambda kv: -kv[1])) + "。各 commit 的 `frontend/src` 树哈希" + ("相同（`" + next(iter(trees))[:12] + "`），即应用代码完全一致" if len(trees) == 1 else "不同：" + "、".join(t[:12] for t in trees)) + "；捕获脚本的未提交改动只涉及 `design/` |",
    f"| 浏览器 | {data['browser']} |",
    f"| 服务 | {data['server']}；端口 8391（API）/ 5391（Web） |",
    f"| 浏览器时间 | 固定 `{data['fixedNow']}`（Asia/Shanghai 10:00），`context.clock.setFixedTime`；时区 Asia/Shanghai，语言 zh-CN |",
    f"| 动效 | `reducedMotion: reduce`（与设计系统视觉基线一致） |",
    f"| 像素比 | {data['deviceScaleFactor']}（CSS 像素 = 图片像素） |",
    "| 网络 | 只允许 127.0.0.1；底图（OpenFreeMap）等外部请求一律 `abort()` → 地图显示本地背景与「底图暂不可用」 |",
    "| 数据 | 合成：`tests/fixtures/ui-api.mjs` + `tests/fixtures/activities.ts` 的 `installActivities`（2 条活动：有轨迹的「河畔晨跑」与无时间的长标题记录）+ capture.mjs 中的数据汇总补丁（汇总、日历、连续记录、目标 20/80/1000 km、趋势） |",
    "| 身份 | `owner` = 合成站主 runner@example.com（合成密码，非真实账户）；`anon` = 未登录 |",
    "| 格式 | JPEG（页面 q80、组件 q85），只截首屏视口（非整页） |",
    "| dev-only overlay | 使用生产构建（adapter-node），**没有**「玻璃调节 DEV」按钮；每张图捕获时检查 `玻璃调节` 文本数量，全部为 0 |",
    "",
    "## 已知限制",
    "",
    "- 合成 API 的 `statistics/streaks` 用服务器真实日期计算「今天」；数据汇总页面已用固定数据覆盖，其他页面若显示「今天」以浏览器固定时间为准。",
    "- 足迹、常跑路线、一起跑步使用合成 API 默认数据（空集合），因此显示的是空状态。",
    "- 只覆盖 Chrome（Blink）渲染；WebKit 的磨砂玻璃回退、Firefox、Android WebView 未截。",
    "- 首屏截图不包含页面下方内容；页面下方的关键组件另有组件裁剪图（见下）。",
    "",
    "## 页面",
    "",
    "| 文件 | 路由 | 视口 | 主题 | 身份 | 数据 / 状态 | 说明 | HTTP | pageerror | commit |",
    "| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |",
]
for s in pages:
    out.append(
        f"| [{s['file']}](screenshots/{s['file']}) | `{s['route']}` | {s['viewport']} | {s['theme']} | {s['auth']} | {s['state']} | {s['note']} | {s.get('status')} | {s.get('pageErrors', 0)} | `{s.get('commit', data['commit'])[:7]}` |"
    )
out += [
    "",
    "## 组件裁剪",
    "",
    "| 文件 | 路由 | 选择器 | 视口 | 主题 | commit |",
    "| --- | --- | --- | --- | --- | --- |",
]
for s in components:
    out.append(f"| [{s['file']}](screenshots/{s['file']}) | `{s['route']}` | `{s['selector']}` | {s['viewport']} | {s['theme']} | `{s.get('commit', data['commit'])[:7]}` |")

by_page = defaultdict(int)
for s in pages:
    by_page[s["id"]] += 1
out += [
    "",
    "## 汇总",
    "",
    f"- 页面截图 {len(pages)} 张（{len(by_page)} 个场景），组件裁剪 {len(components)} 张，失败 {len(failed)} 张。",
    f"- 有 pageerror 的截图：{sum(1 for s in pages if s.get('pageErrors'))} 张；含 DEV 调节器的截图：{sum(1 for s in pages if s.get('devOverlay'))} 张。",
]
if failed:
    out.append("- 失败项：" + "；".join(f"{s['id']} {s['viewport']} {s['theme']}：{s.get('error')}" for s in failed))
(REF / "manifest.md").write_text("\n".join(out) + "\n", encoding="utf-8")
print(f"manifest.md: {len(pages)} pages, {len(components)} components, {len(failed)} failed")
