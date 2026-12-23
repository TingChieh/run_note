#!/usr/bin/env python3
"""Build design/tokens/* from the Web implementation (the code is the source of the values).

    python3 design/tokens/tools/build_tokens.py           # regenerate tokens.json, themes/*.json, tokens.css
    python3 design/tokens/tools/build_tokens.py --check   # exit 1 if the committed files no longer match the code

Values are read from frontend/src/app.css and a few TypeScript/Svelte sources (map, chart, glass,
icon geometry); nothing numeric is typed in here except where a source line is cited for it. The
semantic layer below only decides *names* and which Web variable each name maps to.

Standard library only. Python >= 3.11.
"""

from __future__ import annotations

import colorsys
import json
import math
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
OUT = ROOT / "design" / "tokens"
APP_CSS = "frontend/src/app.css"
VERSION = "1.0.0"
BASELINE = "4f4892c33bfbd5706c5ef56fe3e1316e0779b323"


# ---------------------------------------------------------------------------------------------
# Source readers
# ---------------------------------------------------------------------------------------------


def read(rel: str) -> list[str]:
    return (ROOT / rel).read_text(encoding="utf-8").splitlines()


def find_line(rel: str, pattern: str, start: int = 1) -> int:
    """1-based line of the first regex match at or after `start`."""
    rx = re.compile(pattern)
    for number, line in enumerate(read(rel), 1):
        if number >= start and rx.search(line):
            return number
    raise SystemExit(f"pattern not found in {rel}: {pattern}")


def src(rel: str, line: int) -> str:
    return f"{rel}:{line}"


def css_blocks(rel: str) -> list[dict]:
    """Every rule block with custom-property declarations: prelude, start line and {name: (value, line)}."""
    text = (ROOT / rel).read_text(encoding="utf-8")
    text = re.sub(r"/\*.*?\*/", lambda m: re.sub(r"[^\n]", " ", m.group(0)), text, flags=re.S)
    blocks: list[dict] = []
    stack: list[dict] = []
    prelude_start = 0
    line = 1
    buf = ""
    i = 0
    decl_start_line = 1
    while i < len(text):
        ch = text[i]
        if ch == "{":
            stack.append({"prelude": " ".join(buf.split()), "line": prelude_start or line, "vars": {}})
            buf = ""
            prelude_start = 0
        elif ch == "}":
            if stack:
                block = stack.pop()
                if block["vars"]:
                    block["parents"] = [b["prelude"] for b in stack]
                    blocks.append(block)
            buf = ""
            prelude_start = 0
        elif ch == ";":
            decl = buf.strip()
            m = re.match(r"(--[A-Za-z0-9-]+)\s*:\s*(.+)$", decl, re.S)
            if m and stack:
                stack[-1]["vars"][m.group(1)] = (" ".join(m.group(2).split()), decl_start_line)
            buf = ""
            prelude_start = 0
        else:
            if not buf.strip() and not ch.isspace():
                decl_start_line = line
                prelude_start = line
            buf += ch
        if ch == "\n":
            line += 1
        i += 1
    return blocks


BLOCKS = css_blocks(APP_CSS)


def block(match) -> dict:
    found = [b for b in BLOCKS if match(b)]
    if not found:
        raise SystemExit("css block not found")
    return found[0]


ROOT_BLOCK = block(lambda b: b["prelude"].startswith(":root, [data-poster-theme='light']"))
SPORT_BLOCK = block(lambda b: b["prelude"] == ".sport-theme" and "--sport-brand" in b["vars"])
DARK_BLOCK = block(lambda b: b["prelude"].startswith(":root[data-theme='dark'], :root[data-theme='dark'] .sport-theme"))
ALIAS_BLOCK = block(lambda b: b["prelude"] == ":root, .sport-theme, [data-poster-theme]")
THEME_INLINE = block(lambda b: b["prelude"] == "@theme inline")
EDITORIAL_BLOCK = block(lambda b: b["prelude"] == ".editorial-page")


NATIVE_TAB_SPEC = "design/specs/components.md"
LIQUID_GLASS_CSS = "frontend/src/lib/styles/liquid-glass.css"
# liquid-glass.css is @imported at the top of app.css, so its .sport-theme block precedes (and loses to)
# app.css's own .sport-theme block on any shared property.
LIQUID_SPORT_BLOCK = next(b for b in css_blocks(LIQUID_GLASS_CSS) if b["prelude"] == ".sport-theme" and not b["parents"])
SCOPE_FILE = {"sport": APP_CSS, "glass": LIQUID_GLASS_CSS, "alias": APP_CSS, "root": APP_CSS, "dark": APP_CSS}
# Custom properties resolve var() where they are declared and inherit the computed value, so a
# property declared on :root sees :root's values even inside .sport-theme. Every app page renders
# inside .sport-theme (routes/+layout.svelte), so tokens take the value computed there.
LIGHT_CHAIN = {
    "sport": (("sport", SPORT_BLOCK), ("glass", LIQUID_SPORT_BLOCK), ("alias", ALIAS_BLOCK), ("root", ROOT_BLOCK)),
    "root": (("alias", ALIAS_BLOCK), ("root", ROOT_BLOCK)),
}


def chain_scope(scope: str) -> str:
    return "root" if scope == "root" else "sport"


def lookup(name: str, mode: str, at: str = "sport") -> tuple[str, int, str] | None:
    """(value, line, scope) of `name` as seen by an element at `at` ('sport' or 'root') in `mode`."""
    if mode == "dark" and name in DARK_BLOCK["vars"]:  # the dark block targets :root and .sport-theme alike
        value, line = DARK_BLOCK["vars"][name]
        return value, line, "dark"
    for scope, b in LIGHT_CHAIN[at]:
        if name in b["vars"]:
            value, line = b["vars"][name]
            return value, line, scope
    return None


def light_decl(name: str) -> tuple[str, int, str]:
    """(value, line, scope) in app.css: the sports shell owns the app palette, root is the fallback."""
    for scope, b in (("sport", SPORT_BLOCK), ("alias", ALIAS_BLOCK), ("root", ROOT_BLOCK)):
        if name in b["vars"]:
            value, line = b["vars"][name]
            return value, line, scope
    raise SystemExit(f"light declaration missing: {name}")


def dark_decl(name: str) -> tuple[str, int, str] | None:
    if name in DARK_BLOCK["vars"]:
        value, line = DARK_BLOCK["vars"][name]
        return value, line, "dark"
    return None


# ---------------------------------------------------------------------------------------------
# Colour maths (hex <-> rgb, OKLCH for primitive naming, WCAG contrast)
# ---------------------------------------------------------------------------------------------


def parse_color(value: str) -> tuple[float, float, float, float] | None:
    value = value.strip()
    m = re.fullmatch(r"#([0-9a-fA-F]{3,8})", value)
    if m:
        h = m.group(1)
        if len(h) in (3, 4):
            h = "".join(c * 2 for c in h)
        r, g, b = (int(h[i : i + 2], 16) / 255 for i in (0, 2, 4))
        a = int(h[6:8], 16) / 255 if len(h) == 8 else 1.0
        return r, g, b, a
    m = re.fullmatch(r"rgb\(\s*(\d+)\s+(\d+)\s+(\d+)\s*/\s*([\d.]+)\s*\)", value)
    if m:
        return int(m.group(1)) / 255, int(m.group(2)) / 255, int(m.group(3)) / 255, float(m.group(4))
    if value == "transparent":
        return 0.0, 0.0, 0.0, 0.0
    if value == "#ffffff":
        return 1.0, 1.0, 1.0, 1.0
    return None


def to_hex(rgba: tuple[float, float, float, float]) -> str:
    r, g, b, a = rgba
    out = "#" + "".join(f"{round(c * 255):02x}" for c in (r, g, b))
    if a < 0.9995:
        out += f"{round(a * 255):02x}"
    return out


def oklch(rgba) -> tuple[float, float, float]:
    def lin(c: float) -> float:
        return c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4

    r, g, b = (lin(c) for c in rgba[:3])
    l_ = 0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b
    m_ = 0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b
    s_ = 0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b
    l_, m_, s_ = (math.copysign(abs(x) ** (1 / 3), x) for x in (l_, m_, s_))
    L = 0.2104542553 * l_ + 0.7936177850 * m_ - 0.0040720468 * s_
    A = 1.9779984951 * l_ - 2.4285922050 * m_ + 0.4505937099 * s_
    B = 0.0259040371 * l_ + 0.7827717662 * m_ - 0.8086757660 * s_
    C = math.hypot(A, B)
    H = math.degrees(math.atan2(B, A)) % 360
    return L, C, H


def luminance(rgba) -> float:
    def lin(c: float) -> float:
        return c / 12.92 if c <= 0.03928 else ((c + 0.055) / 1.055) ** 2.4

    r, g, b = (lin(c) for c in rgba[:3])
    return 0.2126 * r + 0.7152 * g + 0.0722 * b


def contrast(a: str, b: str) -> float:
    la, lb = luminance(parse_color(a)), luminance(parse_color(b))
    hi, lo = max(la, lb), min(la, lb)
    return round((hi + 0.05) / (lo + 0.05), 2)


def family(rgba) -> str:
    L, C, H = oklch(rgba)
    if C < 0.012:
        return "neutral"
    if C < 0.035:
        return "stone" if 20 <= H < 110 else "sage"
    for name, lo, hi in (
        ("red", 0, 35), ("orange", 35, 70), ("yellow", 70, 110), ("lime", 110, 135),
        ("green", 135, 175), ("teal", 175, 215), ("blue", 215, 280), ("purple", 280, 330),
        ("pink", 330, 360),
    ):
        if lo <= H < hi:
            return name
    return "red"


# ---------------------------------------------------------------------------------------------
# Resolution of Web values (var(), color-mix) per mode
# ---------------------------------------------------------------------------------------------


def percent(expr: str, mode: str, at: str, depth: int) -> float | None:
    """A color-mix percentage: a literal `12%` or `calc(<arithmetic over var()> * 100%)`."""
    if m := re.fullmatch(r"([\d.]+)%", expr):
        return float(m.group(1))
    if not expr.startswith("calc("):
        return None
    body = expr[5:-1]
    def number(m: re.Match) -> str:
        return f"({resolve(m.group(0), mode, depth + 1, at)})"
    body = re.sub(r"var\(--[A-Za-z0-9-]+\)", number, body).replace("%", "")
    if not re.fullmatch(r"[\d.\s()+*/-]+", body):
        return None
    return round(eval(body, {"__builtins__": {}}), 6)  # digits and operators only, checked above


def resolve(value: str, mode: str, depth: int = 0, at: str = "sport") -> str:
    """Resolve var(), calc() percentages and srgb color-mix(…, transparent) to a literal for `mode`,
    as computed on an element at `at`; each var() resolves in the scope that declares it."""
    if depth > 8:
        return value
    value = re.sub(r"\(\s+", "(", re.sub(r"\s+\)", ")", value.strip()))
    m = re.fullmatch(r"var\((--[A-Za-z0-9-]+)(?:,\s*(.+))?\)", value)
    if m:
        decl = lookup(m.group(1), mode, at)
        if decl is None:
            return resolve(m.group(2), mode, depth + 1, at) if m.group(2) else value
        return resolve(decl[0], mode, depth + 1, chain_scope(decl[2]) if at == "sport" else at)
    m = re.fullmatch(r"color-mix\(in srgb,\s*(.+?)\s+((?:calc\(.*\))|[\d.]+%),\s*transparent\)", value)
    if m:
        base = parse_color(resolve(m.group(1), mode, depth + 1, at))
        pct = percent(m.group(2), mode, at, depth)
        if base and pct is not None:
            return to_hex((base[0], base[1], base[2], base[3] * pct / 100))
    return value


def mode_value(name: str, mode: str) -> tuple[str, str, str]:
    """(raw declaration, resolved literal, source) of a Web variable in `mode`, as computed in .sport-theme."""
    decl = lookup(name, mode)
    if decl is None:
        raise SystemExit(f"declaration missing: {name}")
    raw, line, scope = decl
    return raw, resolve(raw, mode, at=chain_scope(scope)), src(SCOPE_FILE[scope], line)


# ---------------------------------------------------------------------------------------------
# Primitive palette (generated from every literal colour the semantic layer reaches)
# ---------------------------------------------------------------------------------------------

PRIMITIVES: dict[str, dict] = {}  # hex -> {"path", "sources"}


def primitive(hex_value: str, source: str) -> str:
    rgba = parse_color(hex_value)
    if rgba is None:
        raise SystemExit(f"not a colour: {hex_value}")
    key = to_hex(rgba)
    if key not in PRIMITIVES:
        if rgba[3] < 0.9995:
            base = "white" if min(rgba[:3]) > 0.97 else "black" if max(rgba[:3]) < 0.03 else None
            alpha = round(rgba[3] * 100)
            if base:
                name = f"alpha.{base}-a{alpha:02d}"
            else:
                L, _, _ = oklch(rgba)
                name = f"alpha.{family(rgba)}-{round((1 - L) * 1000):03d}-a{alpha:02d}"
        else:
            L, _, _ = oklch(rgba)
            name = f"{family(rgba)}.{round((1 - L) * 1000):03d}"
            if key == "#ffffff":
                name = "neutral.white"
            elif key == "#000000":
                name = "neutral.black"
        taken = {p["path"] for p in PRIMITIVES.values()}
        candidate, n = name, 2
        while candidate in taken:
            candidate, n = f"{name}-{n}", n + 1
        PRIMITIVES[key] = {"path": candidate, "sources": []}
    if source not in PRIMITIVES[key]["sources"]:
        PRIMITIVES[key]["sources"].append(source)
    return "{color." + PRIMITIVES[key]["path"] + "}"


# ---------------------------------------------------------------------------------------------
# Semantic colour layer: name -> Web variable (or source literal), with a role description
# ---------------------------------------------------------------------------------------------

CSS_COLORS: list[tuple[str, str, str]] = [
    # path, css variable, description
    ("brand.primary", "--primary", "唯一强调色：数字、单位、链接、进度、开关与主操作（Web `--primary`）"),
    ("brand.primary-hover", "--primary-hover", "强调色悬停/按下"),
    ("brand.primary-soft", "--primary-soft", "强调色浅底：轻选择表面"),
    ("brand.on-primary", "--primary-foreground", "强调色实底上的文字"),
    ("brand.logo", "--sport-brand", "Logo 方块底色（浅：品牌绿；深：中性浅灰）"),
    ("brand.on-logo", "--brand-foreground", "Logo 方块字母色"),
    ("brand.action", "--action", "玻璃主操作按钮染色（浅：品牌绿；深：中性灰）"),
    ("brand.action-hover", "--action-hover", "玻璃主操作按钮染色悬停"),
    ("surface.background", "--background", "页面底色（暖白 / 暖炭灰）"),
    ("surface.default", "--surface", "输入框、弹层、SaveBar、未迁移卡片的实底"),
    ("surface.muted", "--muted", "次级区域、骨架条"),
    ("surface.paper", "--paper", "票据纸面（= --recap-paper）"),
    ("surface.desk", "--desk", "票据背后的桌面（= --recap-desk）"),
    ("surface.well", "--receipt-well", "纸面内的下凹票井：图表槽、地图槽（= --recap-well）"),
    ("surface.header", "--header-tint", "PageHeader 底色（浅：奶油黄；深：中性深灰）"),
    ("surface.hero", "--hero-bg", "活动详情 hero 与登录说明底色"),
    ("surface.recording", "--rec-bg", "户外实时记录高对比表面"),
    ("text.default", "--foreground", "正文、主数字"),
    ("text.muted", "--muted-foreground", "标签、元信息、次级文字"),
    ("text.header", "--header-ink", "页头文字"),
    ("text.header-muted", "--header-ink-muted", "页头元信息"),
    ("text.recording", "--rec-ink", "实时记录全墨色文字（对比 ≥15:1）"),
    ("text.detail", "--sport-detail-ink", "详情文字（深色为暖黄）"),
    ("border.default", "--border", "结构发丝线（1px），不用于控件描边"),
    ("border.control", "--control-border", "输入框、次级按钮描边（对纸 ≥3:1）"),
    ("border.control-hover", "--control-hover-border", "字段悬停描边"),
    ("border.rule", "--rule", "当前标签下划线与选中描边（= --foreground）"),
    ("border.hero", "--hero-border", "详情 hero 描边（浅：透明；深：--border）"),
    ("border.focus", "--ring", "可见焦点环（2px，offset 3px）"),
    ("control.accent", "--control-accent", "表单控件强调：聚焦边框、字段图标、步进器（深色不用薄荷绿）"),
    ("control.accent-soft", "--control-accent-soft", "表单控件强调浅底"),
    ("nav.hover", "--sport-nav-hover", "导航项悬停底"),
    ("nav.active", "--sport-nav-active", "当前导航胶囊底（也用于头像底）"),
    ("nav.on-active", "--sport-nav-active-ink", "当前导航胶囊文字"),
    ("nav.segment-lens", "--segment-lens", "分段控件选中滑块（未迁移的玻璃分段）"),
    ("nav.on-segment-lens", "--segment-lens-ink", "分段控件选中文字"),
    ("nav.segment-track", "--segment-track", "分段控件轨道"),
    ("nav.header-tab-track", "--header-tab-track", "页头内分段轨道"),
    ("status.error", "--error", "错误前景"),
    ("status.error-soft", "--error-soft", "错误浅底"),
    ("status.error-border", "--error-border", "错误描边/状态条左线"),
    ("status.success", "--success", "成功前景"),
    ("status.success-soft", "--success-soft", "成功浅底"),
    ("status.success-border", "--success-border", "成功描边"),
    ("status.warning", "--warning", "警告前景"),
    ("status.warning-soft", "--warning-soft", "警告浅底"),
    ("status.warning-border", "--warning-border", "警告描边"),
    ("receipt.yellow", "--receipt", "票据黄：票头底色（= --recap-gold）"),
    ("receipt.mark", "--receipt-mark", "纸面上的黄标记：峰值柱、今天、最快一公里；浅色对纸约 2:1，必须配文字"),
    ("receipt.ink", "--receipt-ink", "黄票头文字；深色作票头底"),
    ("receipt.cap-bg", "--receipt-cap-bg", "票据顶头色带底（浅：品牌黄；深：暖炭黑）"),
    ("receipt.cap-ink", "--receipt-cap-ink", "票据顶头标题"),
    ("receipt.cap-muted", "--receipt-cap-muted", "票据顶头元信息"),
    ("receipt.cap-accent", "--receipt-cap-accent", "票据顶头强调"),
    ("receipt.cap-border", "--receipt-cap-border", "票据顶头底边线"),
    ("receipt.edge", "--receipt-edge", "票据纸外边线、装订孔、锯齿轮廓"),
    ("receipt.perforation", "--perforation-line", "虚线撕裂线与账目分栏虚线"),
    ("receipt.leader", "--leader-line", "点线引导行"),
    ("chart.series", "--chart-series", "通用图表主序列（brand.md 拟并入 primary）"),
    ("chart.peak", "--receipt-mark", "峰值/当前标记（每图最多一个）"),
    ("chart.comparison-down", "--comparison-down", "同期下降"),
    ("chart.calendar-0", "--calendar-0", "日历热力 0（无活动）"),
    ("chart.calendar-1", "--calendar-1", "日历热力 1"),
    ("chart.calendar-2", "--calendar-2", "日历热力 2"),
    ("chart.calendar-3", "--calendar-3", "日历热力 3"),
    ("chart.calendar-4", "--calendar-4", "日历热力 4（最高）"),
    ("chart.calendar-ring", "--calendar-ring", "日历选中环"),
    ("chart.calendar-label", "--calendar-label", "日历格文字"),
    ("chart.calendar-active-label", "--calendar-active-label", "日历激活格文字"),
    ("chart.calendar-strong-label", "--calendar-strong-label", "日历深色格文字"),
    ("map.route-thumbnail", "--route-thumbnail", "路线缩略图底"),
    ("map.province-unvisited", "--province-unvisited", "省份未到达"),
    ("map.province-sea", "--province-sea", "省份地图海域/描边"),
    ("overlay.scrim", "--surface-backdrop", "模态遮罩（dialog backdrop 角色）"),
    ("overlay.shadow-popover", "--shadow-popover-color", "弹层阴影颜色"),
    ("overlay.scrollbar-thumb", "--scrollbar-thumb", "滚动条滑块（muted-foreground 混合透明）"),
    ("glass.surface", "--glass-surface", "玻璃静态底（实际由 --glass-fill-base × --glass-opacity 合成，见 liquid-glass.css:3）"),
    ("glass.surface-hover", "--glass-surface-hover", "玻璃悬停底"),
    ("glass.fill-base", "--glass-fill-base", "玻璃底色基色"),
    ("glass.edge", "--glass-edge", "玻璃亮边"),
    ("glass.sheen", "--glass-sheen", "玻璃内高光"),
    ("glass.reflection", "--glass-reflection", "玻璃反射"),
    ("glass.rim", "--glass-rim", "玻璃外缘"),
    ("glass.shadow", "--glass-shadow", "玻璃投影色"),
    ("glass.action-foreground", "--glass-action-foreground", "玻璃主操作文字"),
    ("glass.danger-foreground", "--glass-danger-foreground", "玻璃危险操作文字"),
    ("recap.forest", "--recap-forest", "回顾/分享图深绿面板"),
    ("recap.forest-deep", "--recap-forest-deep", "回顾深绿暗部"),
    ("recap.forest-ink", "--recap-forest-ink", "深绿面板文字"),
    ("recap.forest-muted", "--recap-forest-muted", "深绿面板次级文字"),
    ("recap.hero-number", "--recap-hero-num", "回顾主数字"),
    ("recap.dock-tint", "--recap-dock-tint", "回顾停靠条底"),
    ("decorative.green", "--sport-green", "装饰绿（旧组件类别区分；不用于指标）"),
    ("decorative.blue", "--sport-blue", "装饰蓝"),
    ("decorative.coral", "--sport-coral", "装饰珊瑚"),
    ("decorative.yellow", "--sport-yellow-accent", "装饰黄"),
    ("decorative.ink", "--sport-ink", "装饰墨"),
    ("decorative.poster-yellow", "--sport-yellow", "海报标题块与分享预览（深色为暗黄）"),
    ("decorative.poster-heading-ink", "--sport-heading-ink", "海报标题文字"),
    ("decorative.heading-border", "--sport-heading-border", "业务标题边界"),
    ("wellbeing.mood", "--well-mood", "身心健康：情绪（私人模块，仅 WellbeingTile）"),
    ("wellbeing.anxiety", "--well-anxiety", "身心健康：焦虑"),
    ("wellbeing.energy", "--well-energy", "身心健康：精力"),
    ("wellbeing.focus", "--well-focus", "身心健康：专注"),
    ("wellbeing.function", "--well-function", "身心健康：功能"),
    ("wellbeing.sleep", "--well-sleep", "身心健康：睡眠"),
    ("wellbeing.sleep-quality", "--well-sleep-quality", "身心健康：睡眠质量"),
    ("wellbeing.wakeups", "--well-wakeups", "身心健康：夜醒"),
    ("wellbeing.effect", "--well-effect", "身心健康：副作用"),
    ("wellbeing.note", "--well-note", "身心健康：备注"),
    ("wellbeing.dose", "--well-dose", "身心健康：服药"),
    ("swatch.light-bg", "--swatch-light-bg", "站点设置浅色迷你预览底（不随主题）"),
    ("swatch.light-fg", "--swatch-light-fg", "站点设置浅色迷你预览字"),
    ("swatch.dark-bg", "--swatch-dark-bg", "站点设置深色迷你预览底"),
    ("swatch.dark-fg", "--swatch-dark-fg", "站点设置深色迷你预览字"),
]


def ts_literal(rel: str, pattern: str, group: int = 1) -> tuple[str, str]:
    """A colour literal in a TS/Svelte source located by regex: (value, file:line)."""
    for number, line in enumerate(read(rel), 1):
        m = re.search(pattern, line)
        if m:
            return m.group(group), src(rel, number)
    raise SystemExit(f"literal not found in {rel}: {pattern}")


MAP_STYLE = "frontend/src/lib/api/map-style.ts"
FOOTPRINT_COLORS = "frontend/src/lib/map/footprint-colors.ts"
TOGETHER_COLORS = "frontend/src/lib/map/together-colors.ts"
FOOTPRINT_MAP = "frontend/src/lib/components/FootprintMap.svelte"


def map_colors() -> list[tuple[str, dict[str, tuple[str, str]], str]]:
    """(path, {mode: (value, source)}, description) for MapLibre paint colours (not CSS variables)."""
    rows = []
    bg_dark, bg_src = ts_literal(MAP_STYLE, r"routeMapBackground = .*\? '(#[0-9a-f]{6})'")
    bg_light, _ = ts_literal(MAP_STYLE, r"routeMapBackground = .*: '(#[0-9a-f]{6})'")
    rows.append(("map.local-background", {"light": (bg_light, bg_src), "dark": (bg_dark, bg_src)}, "本地底图背景（底图失败/关闭/加载中都显示它）"))
    rd, rd_src = ts_literal(MAP_STYLE, r"'route-lines', 'line-color', routeColor \?\? \(dark \? '(#[0-9a-f]{6})'")
    rl, _ = ts_literal(MAP_STYLE, r"'route-lines', 'line-color', routeColor \?\? \(dark \? '#[0-9a-f]{6}' : '(#[0-9a-f]{6})'")
    rows.append(("map.route", {"light": (rl, rd_src), "dark": (rd, rd_src)}, "单条路线与起终点颜色"))
    base_d, base_src = ts_literal(MAP_STYLE, r"base: dark \? '(#[0-9a-f]{6})'")
    base_l, _ = ts_literal(MAP_STYLE, r"base: dark \? '#[0-9a-f]{6}' : '(#[0-9a-f]{6})'")
    rows.append(("map.replay-untravelled", {"light": (base_l, base_src), "dark": (base_d, base_src)}, "回放：未走过的轨迹"))
    pr_d, pr_src = ts_literal(MAP_STYLE, r"progress: dark \? '(#[0-9a-f]{6})'")
    pr_l, _ = ts_literal(MAP_STYLE, r"progress: dark \? '#[0-9a-f]{6}' : '(#[0-9a-f]{6})'")
    rows.append(("map.replay-travelled", {"light": (pr_l, pr_src), "dark": (pr_d, pr_src)}, "回放：已走过的轨迹与笔头"))
    # Footprint route identity colours: light palette in FootprintMap, dark remap pairs in map-style.
    palette_line = find_line(FOOTPRINT_MAP, r"const palette = \['#")
    light_palette = re.findall(r"#[0-9a-f]{6}", read(FOOTPRINT_MAP)[palette_line - 1])
    match_line = find_line(MAP_STYLE, r"'match',")
    pairs = []
    lines = read(MAP_STYLE)
    for number in range(match_line, match_line + 16):
        m = re.search(r"'(#[0-9a-f]{6})'", lines[number])
        if m:
            pairs.append((m.group(1), number + 1))
    dark_of = {pairs[i][0]: pairs[i + 1] for i in range(0, len(pairs) - 1, 2)}
    for index, color in enumerate(light_palette, 1):
        dark, dark_line = dark_of[color]
        rows.append((f"map.footprint-route-{index}", {"light": (color, src(FOOTPRINT_MAP, palette_line)), "dark": (dark, src(MAP_STYLE, dark_line))}, f"足迹轨迹区分色 {index}/6（按活动轮换）"))
    heat_line = find_line(FOOTPRINT_COLORS, r"export const HEAT_LEVELS")
    for offset, line in enumerate(read(FOOTPRINT_COLORS)[heat_line : heat_line + 6], heat_line + 1):
        m = re.search(r"min: (\d+), color: '(#[0-9a-f]{6})', label: '([^']+)'", line)
        if m:
            rows.append((f"map.heat-{m.group(1)}", {"light": (m.group(2), src(FOOTPRINT_COLORS, offset)), "dark": (m.group(2), src(FOOTPRINT_COLORS, offset))}, f"足迹热力格：{m.group(3)}（不随主题）"))
    # Global footprint globe palette.
    light_start = find_line(FOOTPRINT_COLORS, r"^\s*light: \{")
    dark_start = find_line(FOOTPRINT_COLORS, r"^\s*dark: \{")
    flines = read(FOOTPRINT_COLORS)

    def globe(start: int) -> dict[str, tuple[str, int]]:
        values = {}
        for number in range(start, start + 16):
            m = re.match(r"\s*(\w+): '(#[0-9a-f]{6})'", flines[number])
            if m:
                values[m.group(1)] = (m.group(2), number + 1)
        return values

    gl, gd = globe(light_start), globe(dark_start)
    for key in gl:
        if key in gd:
            slug = re.sub(r"([A-Z])", lambda m: "-" + m.group(1).lower(), key)
            rows.append((f"map.globe-{slug}", {"light": (gl[key][0], src(FOOTPRINT_COLORS, gl[key][1])), "dark": (gd[key][0], src(FOOTPRINT_COLORS, gd[key][1]))}, f"全球足迹地球：{key}"))
    # Together participant palette (not themed).
    tline = find_line(TOGETHER_COLORS, r"const palette = \[") if (ROOT / TOGETHER_COLORS).exists() else None
    return rows


def together_palette() -> list[tuple[str, str]]:
    rel = TOGETHER_COLORS
    lines = read(rel)
    start = find_line(rel, r"palette")
    out = []
    for number in range(start - 1, min(len(lines), start + 8)):
        for color in re.findall(r"'(#[0-9a-f]{6})'", lines[number]):
            out.append((color, src(rel, number + 1)))
    return out


# ---------------------------------------------------------------------------------------------
# Dimension helpers
# ---------------------------------------------------------------------------------------------


def to_px(value: str) -> float | None:
    m = re.fullmatch(r"(-?[\d.]+)(rem|px)", value.strip())
    if not m:
        return None
    number = float(m.group(1))
    return number * 16 if m.group(2) == "rem" else number


def clamp_parts(value: str) -> dict | None:
    m = re.fullmatch(r"clamp\(\s*([^,]+),\s*([^,]+),\s*(.+)\)", value)
    if m:
        lo, pref, hi = (x.strip() for x in m.groups())
        return {"min": lo, "preferred": pref, "max": hi, "minPx": to_px(lo), "maxPx": to_px(hi)}
    m = re.fullmatch(r"min\(\s*([^,]+),\s*(.+)\)", value)
    if m:
        hi, pref = (x.strip() for x in m.groups())
        return {"min": None, "preferred": pref, "max": hi, "minPx": None, "maxPx": to_px(hi)}
    return None


def dim_token(value: str, source: str, description: str, kind: str = "dimension", font: bool = False, css: str | None = None) -> dict:
    token: dict = {"$type": kind, "$value": value, "$description": description}
    ext: dict = {"source": source}
    if css:
        ext["css"] = css
    px = to_px(value)
    if px is not None:
        ext["px"] = px
        ext["sp" if font else "dp"] = px
    elif (parts := clamp_parts(value)) is not None:
        ext["responsive"] = parts
        if parts["minPx"] is not None:
            ext["compose" if not font else "compose"] = {
                "min" + ("Sp" if font else "Dp"): parts["minPx"],
                "max" + ("Sp" if font else "Dp"): parts["maxPx"],
                "note": "Web 按视口宽度连续插值；Compose 用 WindowSizeClass 取 min（Compact）/中间值（Medium）/max（Expanded），不要按 dp 宽度逐像素插值",
            }
        else:
            ext["compose"] = {("max" + ("Sp" if font else "Dp")): parts["maxPx"], "note": "Web 为 min(上限, vw)；Compose 按可用宽度比例计算并封顶"}
    token["$extensions"] = {"runnote": ext}
    return token


def css_dim(name: str, description: str, kind: str = "dimension", font: bool = False) -> dict:
    value, line, _ = light_decl(name)
    return dim_token(value, src(APP_CSS, line), description, kind, font, css=name)


def num(text: str):
    value = float(text)
    return int(value) if value.is_integer() and "." not in text else value


def css_number(name: str, description: str, kind: str = "number") -> dict:
    value, line, _ = light_decl(name)
    resolved = resolve(value, "light")
    token = {"$type": kind, "$value": num(resolved) if re.fullmatch(r"-?[\d.]+", resolved) else resolved, "$description": description,
             "$extensions": {"runnote": {"css": name, "source": src(APP_CSS, line)}}}
    if value != resolved:
        token["$extensions"]["runnote"]["alias"] = value
    return token


def lit(value, rel: str, pattern: str, description: str, kind: str = "dimension", font: bool = False) -> dict:
    line = find_line(rel, pattern)
    if kind == "dimension" and isinstance(value, str):
        return dim_token(value, src(rel, line), description, kind, font)
    return {"$type": kind, "$value": value, "$description": description, "$extensions": {"runnote": {"source": src(rel, line)}}}


# ---------------------------------------------------------------------------------------------
# Build
# ---------------------------------------------------------------------------------------------


def nest(tree: dict, path: str, value) -> None:
    parts = path.split(".")
    for part in parts[:-1]:
        tree = tree.setdefault(part, {})
    tree[parts[-1]] = value


RN_LAYOUT = "frontend/src/routes/+layout.svelte"
ROUTE_MAP = "frontend/src/lib/components/RouteMap.svelte"
MAP_STYLE = "frontend/src/lib/api/map-style.ts"
TOKENS_MD = "docs/design-system/tokens.md"
BRAND_MD = "docs/design-system/brand.md"
ANDROID_COLORS = "capacitor/native/app/src/main/res/values/colors.xml"
SPLASH_LOGO = "capacitor/native/app/src/main/res/drawable/ic_splash_logo.xml"


def web_differences(themes: dict) -> list[dict]:
    """Inconsistencies in the Web implementation and its docs (现状差异): recorded, never "fixed" here.
    design/tokens/README.md has one row per id; build() refuses to run when they drift apart."""
    at = lambda rel, pattern, start=1: src(rel, find_line(rel, pattern, start))
    shell_line = find_line(RN_LAYOUT, r"sport-theme")
    out: list[dict] = []

    def add(id_: str, title: str, current: str, tokens: str, sources: list[str]) -> None:
        out.append({"id": id_, "title": title, "current": current, "tokens": tokens, "sources": sources})

    root_shell = [n for n in ("--foreground", "--muted-foreground", "--muted", "--border", "--primary-soft")
                  if n in SPORT_BLOCK["vars"] and n in ROOT_BLOCK["vars"] and SPORT_BLOCK["vars"][n][0] != ROOT_BLOCK["vars"][n][0]]
    add("root-vs-shell", "根元素 vs 运动壳层颜色",
        "；".join(f"{n} 根 {ROOT_BLOCK['vars'][n][0]} ≠ 壳层 {SPORT_BLOCK['vars'][n][0]}" for n in root_shell),
        "取运动壳层：所有应用页面都包在 .sport-theme 里",
        [src(APP_CSS, ROOT_BLOCK["vars"][n][1]) for n in root_shell] + [src(APP_CSS, SPORT_BLOCK["vars"][n][1]) for n in root_shell] + [src(RN_LAYOUT, shell_line)])
    glass = [("--glass-surface", "glass.surface"), ("--glass-surface-hover", "glass.surface-hover")]
    add("glass-root-overridden", "浅色玻璃底：:root 声明值不生效",
        "；".join(f"{n} 在 :root 写 {ROOT_BLOCK['vars'][n][0]}，被 liquid-glass.css 的 .sport-theme 覆盖为 color-mix(--glass-fill-base × --glass-opacity)，实际 {themes['light'][path]['value']}" for n, path in glass),
        "取 .sport-theme 中的实际生效值（Chromium 计算样式一致）；:root 值只在壳层外生效，应用里没有这种页面",
        [src(APP_CSS, ROOT_BLOCK["vars"][n][1]) for n, _ in glass] + [src(LIQUID_GLASS_CSS, LIQUID_SPORT_BLOCK["vars"][n][1]) for n, _ in glass])
    add("root-scoped-var", "只在 :root 声明的派生变量按根元素取值",
        f"--scrollbar-thumb 在 :root 由 --muted-foreground 混合；自定义属性在声明处解析后继承，所以壳层内仍是根元素的 #596b63 派生值 {themes['light']['overlay.scrollbar-thumb']['value']}，不是壳层 muted-foreground 的派生值",
        "取实际继承值", [src(APP_CSS, ROOT_BLOCK["vars"]["--scrollbar-thumb"][1])])
    add("android-colors-xml", "Android 现有颜色资源用根元素值",
        "runnote_foreground #1E302B、runnote_muted_foreground #596B63（根元素值）",
        "Compose 改用 tokens（#202d23 / #5c695e）；本 PR 不改 Android",
        [at(ANDROID_COLORS, r"runnote_foreground"), at(ANDROID_COLORS, r"runnote_muted_foreground")])
    add("tokens-md-drift", "docs/design-system/tokens.md 的过期值",
        "--ring 深色文档 #9ce4c3（代码 #d9d5cf）；--receipt-edge、--perforation-line、--leader-line、--receipt-cap-border、--receipt-cap-accent、--shadow-sheet 的浅/深色文档值与代码不同",
        "一律取代码值",
        [at(TOKENS_MD, r"^\| `--ring`"), at(TOKENS_MD, r"^\| `--receipt-edge`"), at(TOKENS_MD, r"^\| `--perforation-line`"), at(TOKENS_MD, r"^\| `--leader-line`"),
         at(TOKENS_MD, r"--receipt-cap-border"), at(TOKENS_MD, r"--receipt-cap-accent"), at(TOKENS_MD, r"^\| `--shadow-sheet`"), src(APP_CSS, DARK_BLOCK["vars"]["--ring"][1])])
    add("map-route-color", "地图路线色不是品牌主色",
        f"路线 #14785b ≠ --primary {light_decl('--primary')[0]}", "color.map.route 单列",
        [at(MAP_STYLE, r"#14785b"), at(ROUTE_MAP, r"'line-color': color \?\? '#14785b'"), src(APP_CSS, light_decl("--primary")[1])])
    add("map-local-background", "本地地图背景与 brand.md 不一致",
        "代码 #edf3ef / #302e2c，无网格与水色图层；brand.md 写 #eef0e8 + 网格 #dfe4d8 + 水 #d9e3e3", "取代码值",
        [at(MAP_STYLE, r"routeMapBackground = "), at(BRAND_MD, r"#eef0e8")])
    add("route-markers", "起终点标记与 brand.md 不一致",
        "brand.md 写「起点实心圆、终点实心方块」；代码两者都是 28px 圆，终点色 #bd4d29 未令牌化", "记录在 assets/maps 样式元数据",
        [at(ROUTE_MAP, r"\[route\.start, '起'"), at(ROUTE_MAP, r"\[route\.end, '终'"), at(BRAND_MD, r"终点实心方块")])
    add("icon-stroke", "图标描边宽度不统一",
        "顶部条 1.6、字段/主题 1.7、指标 1.8、日期步进箭头 2.4", "跨端统一 1.7（icon.stroke.default）",
        [at("frontend/src/lib/components/AppNavigation.svelte", r'stroke-width="1\.6"'), at("frontend/src/lib/components/ThemeToggle.svelte", r'stroke-width="1\.7"'),
         at("frontend/src/lib/components/MetricSummary.svelte", r'stroke-width="1\.8"'), at("frontend/src/lib/components/DatePicker.svelte", r'stroke-width="2\.4"')])
    disabled = [
        (APP_CSS, r"opacity: 0\.55;", "0.55 原生 button/input/select/textarea"),
        (APP_CSS, r"opacity: 0\.45;", "0.45 已迁移页面内容按钮", find_line(APP_CSS, r"\.editorial-page :is\(\.button-primary, \.button-secondary, \.button-text\)\:where\(:not\(\[data-glass-overlay\] \*\)\)\:disabled")),
        ("frontend/src/lib/styles/liquid-glass-controls.css", r"rn-menu-option:disabled", "0.45 玻璃菜单项"),
        (APP_CSS, r"opacity: 0\.5;", "0.5 文件选择", find_line(APP_CSS, r"\.file-pick:has\(input:disabled\)")),
        ("frontend/src/lib/styles/liquid-glass-controls.css", r"rn-slider input:disabled", "0.5 滑块"),
        ("frontend/src/routes/dashboard/+page.svelte", r"opacity: 0\.4;", "0.4 年份步进", find_line("frontend/src/routes/dashboard/+page.svelte", r"\.year-arrow:disabled")),
        ("frontend/src/lib/components/TimePicker.svelte", r"\.wheel button:disabled", "0.4 时间滚轮"),
        ("frontend/src/lib/components/WellbeingHistory.svelte", r"\.day:disabled", "0.35 身心健康日期格"),
        ("frontend/src/lib/components/RoutePosterDialog.svelte", r"\.poster-appearance:disabled label", "0.65 海报选项组"),
    ]
    add("disabled-opacity", "禁用态透明度不统一",
        "；".join(d[2] for d in disabled) + "。未找到 0.7 的禁用态用法（app.css 中 opacity: 0.7 是输入框占位符）",
        "按钮取 0.45（opacity.disabled-button，已迁移页面规范）；0.55 记为 opacity.disabled（原生控件全局默认）",
        [src(d[0], find_line(d[0], d[1], d[3] if len(d) > 3 else 1)) for d in disabled])
    add("control-radius", "控件圆角两套",
        "全局 --radius-control 12px，已迁移页面 .editorial-page 10px", "跨端以 10px（radius.control-editorial）为准，12px 保留作对照",
        [src(APP_CSS, light_decl("--radius-control")[1]), at(APP_CSS, r"^  \.editorial-page \{")])
    add("logo-mark", "Logo：Web 文字标 vs Android 矢量（待负责人签收）",
        "Web .brand-mark 是站点标题首字母的斜体文字，32px 方块、10px 圆角（31%）；Android 启动图矢量方块圆角 24/120（20%）",
        "design/assets 暂取 Android 矢量；统一方式与圆角待负责人签收",
        [at(APP_CSS, r"^  \.brand-mark \{"), at(SPLASH_LOGO, r"M108,84h72c13\.3")])
    add("favicon", "favicon.ico 不是 RunNote 标志",
        "frontend/static/favicon.ico 是遗留图片，来源与许可未知", "不收录、不修改；建议后续用 runnote-mark-light.svg 重新生成并确认许可",
        ["frontend/static/favicon.ico"])
    return out


def check_readme_differences(differences: list[dict]) -> None:
    readme = (ROOT / "design" / "tokens" / "README.md").read_text(encoding="utf-8")
    rows = set(re.findall(r"^\| `([a-z0-9-]+)` \|", readme.split("## 现状差异", 1)[-1], re.M))
    ids = {d["id"] for d in differences}
    if rows != ids:
        raise SystemExit(f"design/tokens/README.md 现状差异 out of sync: missing {sorted(ids - rows)}, extra {sorted(rows - ids)}")


def build() -> dict[str, str]:
    PRIMITIVES.clear()
    semantic_colors: dict[str, dict] = {}
    themes = {"light": {}, "dark": {}}
    differences: list[dict] = []

    def add_color(path: str, modes: dict[str, tuple[str, str, str]], description: str, css: str | None) -> None:
        """modes[m] = (raw, resolved, source)."""
        refs = {}
        for mode, (raw, value, source) in modes.items():
            if parse_color(value) is None:
                raise SystemExit(f"unresolved colour for {path} ({mode}): {raw}")
            refs[mode] = primitive(value, source)
            themes[mode][path] = {"value": to_hex(parse_color(value)), "ref": refs[mode], "source": source}
            if raw != value and raw.startswith(("var(", "color-mix(")):
                themes[mode][path]["web"] = raw
        ext = {"modes": {m: refs[m] for m in refs}, "source": {m: modes[m][2] for m in modes}}
        if css:
            ext["css"] = css
        semantic_colors[path] = {"$type": "color", "$value": refs["light"], "$description": description, "$extensions": {"runnote": ext}}

    for path, css, description in CSS_COLORS:
        add_color(path, {m: mode_value(css, m) for m in ("light", "dark")}, description, css)
    for path, modes, description in map_colors():
        add_color(path, {m: (v, v, s) for m, (v, s) in modes.items()}, description, None)
    for index, (color, source) in enumerate(together_palette(), 1):
        add_color(f"map.participant-{index:02d}", {m: (color, color, source) for m in ("light", "dark")}, f"一起跑步参与者区分色 {index}/16（不随主题）", None)

    differences.extend(web_differences(themes))

    # ---- typography -------------------------------------------------------------------------
    typo: dict = {"family": {}, "size": {}, "weight": {}, "line-height": {}, "letter-spacing": {}}
    for key, name in (("body", "--font-body"), ("mono", "--font-mono")):
        value, line, _ = light_decl(name)
        typo["family"][key] = {"$type": "fontFamily", "$value": [s.strip().strip("'") for s in value.split(",")], "$description": "系统字体栈（不打包品牌字体）" if key == "body" else "等宽：日期/时段/周期、单位、元信息、坐标轴、分享图眉题",
                               "$extensions": {"runnote": {"css": name, "source": src(APP_CSS, line)}}}
    sizes = [
        ("caption", "--text-caption", "眉题、日期、角标、图例、轴刻度（最小字号）"),
        ("small", "--text-small", "次要说明、按钮、表单标签、表头"),
        ("body", "--text-body", "正文、行标题；移动端输入框字号下限"),
        ("card", "--text-card", "卡片/设置分组/弹层标题（600）"),
        ("section", "--text-section", "区块 h2、行内数字（600）"),
        ("stat", "--text-stat", "页面 h1（= --text-sport-title）、表格大数、三联指标（700）"),
        ("title", "--text-title", "主数字旁的 KPI（700）"),
        ("display", "--text-display", "特大展示数字（700）"),
        ("figure", "--text-figure", "单次跑步主数字 64→88px"),
        ("period-hero", "--text-period-hero", "档案页周期主数字 56→128px（数据汇总年度距离）"),
        ("recap-hero", "--text-recap-hero", "回顾页周期主数字 44→96px"),
        ("recap-unit", "--text-recap-unit", "回顾主数字单位"),
        ("recap-ledger", "--text-recap-ledger", "回顾账目行数字"),
        ("rec-hero", "--text-rec-hero", "实时记录主距离（≤31vw，上限 136px）"),
        ("rec-hero-long", "--text-rec-hero-long", "实时记录主距离 ≥100 km"),
        ("rec-hero-xlong", "--text-rec-hero-xlong", "实时记录主距离 ≥1000 km"),
        ("rec-sub", "--text-rec-sub", "实时记录用时/配速 52px"),
        ("rec-sub-narrow", "--text-rec-sub-narrow", "实时记录用时/配速（极窄屏/超 1 小时）"),
        ("rec-unit", "--text-rec-unit", "实时记录距离单位"),
        ("rec-action", "--text-rec-action", "实时记录 76px 主操作按钮字号"),
        ("caption-fluid", "--text-caption-fluid", "容器查询字号（卡片 cqi），封顶 caption"),
        ("body-fluid", "--text-body-fluid", "容器查询字号，封顶 body"),
        ("stat-fluid", "--text-stat-fluid", "容器查询字号，封顶 stat"),
    ]
    for key, name, description in sizes:
        typo["size"][key] = css_dim(name, description, font=True)
    for key, name, description in (
        ("regular", "--weight-regular", "正文、输入内容"), ("medium", "--weight-medium", "标签、未选中导航"),
        ("semibold", "--weight-semibold", "标题、按钮、当前导航"), ("bold", "--weight-bold", "h1 与大数字"),
    ):
        typo["weight"][key] = css_number(name, description + "；禁止 550/650/750（苹方无此档）", "fontWeight")
    for key, name, description in (
        ("rec", "--line-height-rec", "户外大号实时数字"), ("solid", "--line-height-solid", "图标与单行居中"),
        ("hero", "--line-height-hero", "回顾主数字"), ("tight", "--line-height-tight", "大数字"),
        ("title", "--line-height-title", "h1"), ("heading", "--line-height-heading", "h2/h3 与控件"),
        ("body", "--line-height-body", "正文（舒展的中文正文）"),
    ):
        typo["line-height"][key] = css_number(name, description)
    for key, name, description in (
        ("title", "--tracking-title", "中文标题字距 0"), ("heading", "--tracking-heading", "中文小标题字距 0"),
        ("tight", "--tracking-tight", "主数字紧字距"), ("rec", "--tracking-rec", "实时记录主距离"),
        ("rec-sub", "--tracking-rec-sub", "实时记录副数字"), ("caps", "--tracking-caps", "全大写拉丁短标（ANNUAL RECEIPT 等）"),
    ):
        value, line, _ = light_decl(name)
        typo["letter-spacing"][key] = {"$type": "dimension", "$value": value, "$description": description,
                                       "$extensions": {"runnote": {"css": name, "source": src(APP_CSS, line), "compose": "TextUnit.Em" if value.endswith("em") else "0.sp"}}}
    # Composite roles (what Compose Typography / iOS Font styles should map to).
    role_rows = [
        ("page-title", "stat", "bold", "title", "页面 h1：28/700", "frontend/src/app.css", r"--text-sport-title: var\(--text-stat\)"),
        ("section-title", "section", "semibold", "heading", "区块 h2：20/600", "docs/design-system/tokens.md", r"所有区块 h2 为 20/600"),
        ("card-title", "card", "semibold", "heading", "卡片/弹层标题：18/600", "docs/design-system/tokens.md", r"卡片标题为 18/600"),
        ("body", "body", "regular", "body", "正文 16/400，行高 1.65", "frontend/src/app.css", r"--line-height-body: 1.65"),
        ("label", "small", "medium", "heading", "标签/按钮 14/500–600", "docs/design-system/tokens.md", r"\| `--text-small` \|"),
        ("caption", "caption", "regular", "heading", "元信息/图例 12/400", "docs/design-system/tokens.md", r"\| `--text-caption` \|"),
        ("meta-mono", "small", "regular", "heading", "PageHeader 元信息：14 等宽 tabular-nums", "frontend/src/app.css", r"\.page-meta"),
        ("eyebrow-mono", "caption", "bold", "heading", "票据章节眉题：12/700 等宽，caps 字距", "docs/design-system/brand.md", r"等宽 12/700"),
        ("figure", "figure", "bold", "solid", "单次主数字：700 + tracking-tight + tabular，行高 1（同样用于路线详情、记录完成页 routes/routes/[id]/+page.svelte、RecordingWorkspace.svelte）", "frontend/src/routes/activities/[id]/+page.svelte", (r"^  \.stub-distance-num \{", r"line-height: var\(--line-height-solid\)")),
        ("period-hero", "period-hero", "bold", "solid", "档案页周期主数字（数据汇总年度距离），行高 1", "frontend/src/routes/dashboard/+page.svelte", (r"^  \.hero-figure \{", r"line-height: var\(--line-height-solid\)")),
        ("unit-mono", "small", "semibold", "solid", "数字后的等宽小写单位（--primary）", "docs/design-system/brand.md", r"单位 600 等宽"),
    ]
    typo["role"] = {}
    for key, size, weight, lh, description, rel, pattern in role_rows:
        typo["role"][key] = {"$type": "typography", "$value": {
            "fontFamily": "{typography.family.mono}" if "mono" in key else "{typography.family.body}",
            "fontSize": f"{{typography.size.{size}}}", "fontWeight": f"{{typography.weight.{weight}}}",
            "lineHeight": f"{{typography.line-height.{lh}}}",
            "letterSpacing": "{typography.letter-spacing.caps}" if key == "eyebrow-mono" else "{typography.letter-spacing.tight}" if key in ("figure", "period-hero") else "{typography.letter-spacing.heading}",
        }, "$description": description, "$extensions": {"runnote": {"source": src(rel, find_line(rel, pattern[1], find_line(rel, pattern[0])) if isinstance(pattern, tuple) else find_line(rel, pattern)), "fontFeature": "tnum" if key in ("figure", "period-hero", "meta-mono", "unit-mono") else None}}}

    # ---- spacing, radius, border ------------------------------------------------------------
    spacing = {k: css_dim(f"--space-{k}", d) for k, d in (
        ("1", "4px：图标与文字、紧凑间隙"), ("2", "8px：控件内间隙、行内"), ("3", "12px：字段组、卡片内边距（紧凑）"),
        ("4", "16px：区块标题到内容、手机页边"), ("6", "24px：模块内边距"), ("8", "32px：栏距（≥1024）"), ("12", "48px：区块之间"),
    )}
    spacing["page-inline"] = lit("clamp(1rem, 3vw, 3rem)", APP_CSS, r"padding: var\(--space-12\) clamp\(1rem, 3vw, 3rem\)", "页面水平内边距（16→48px）")
    spacing["header-pad"] = css_dim("--header-pad", "页头内边距（20→32px）")
    spacing["receipt-sheet-pad"] = lit("clamp(1.25rem, 2.5vw, 1.75rem)", APP_CSS, r"--sheet-pad: clamp", "票据纸内边距（20→28px）")
    radius = {
        "control": css_dim("--radius-control", "全局控件圆角 12px（`.editorial-page` 内 10px，见 radius.control-editorial）"),
        "control-editorial": dim_token(EDITORIAL_BLOCK["vars"]["--radius-control"][0], src(APP_CSS, EDITORIAL_BLOCK["vars"]["--radius-control"][1]), "已迁移页面（.editorial-page）的按钮/输入/选择器圆角 10px；跨端以此为准"),
        "field": css_dim("--radius-field", "紧凑文本框 .text-field"),
        "card": css_dim("--radius-card", "弹层与对话框；未迁移页面的内容卡片（内容区拟停用）"),
        "header": css_dim("--radius-header", "已迁移页面的页头色带"),
        "receipt-sheet": css_dim("--radius-receipt-sheet", "票据纸张顶部圆角（<640px 为 12px，ReceiptSurface.svelte:162）"),
        "well": css_dim("--radius-well", "纸面内凹票井"),
        "sheet": css_dim("--radius-sheet", "票据纸、地图外框 4px"),
        "pill": css_dim("--radius-pill", "顶部条（桌面与手机）、地图浮层控件、开关"),
        "brand-mark": lit("0.625rem", APP_CSS, r"border-radius: 0\.625rem;", "Logo 方块圆角（2rem 方块的 10px）"),
    }
    border = {
        "hairline": dim_token("1px", src(APP_CSS, find_line(APP_CSS, r"border-top: 1px solid var\(--border\)", find_line(APP_CSS, r"\.hairline-rows > \* \+ \*"))), "结构发丝线（行/列/次级分组），颜色 border.default"),
        "rule": lit("2px", APP_CSS, r"border-bottom: 2px solid transparent", "当前标签下划线，颜色 border.rule"),
        "perforation": lit("2px", APP_CSS, r"border-top: 2px dashed var\(--border\)", "票据打孔虚线（dashed）"),
        "status-strip": lit("3px", APP_CSS, r"border-left: 3px solid var\(--warning\)", "状态条左边线"),
        "focus-width": lit("2px", APP_CSS, r"outline: 2px solid var\(--ring\)", "焦点环宽度"),
        "focus-offset": lit("3px", APP_CSS, r"outline-offset: 3px", "焦点环外偏移"),
        "field-focus-halo": lit("3px", APP_CSS, r"box-shadow: 0 0 0 3px color-mix\(in srgb, var\(--control-accent\) 20%", "字段聚焦外圈（control.accent 20%）"),
    }

    # ---- elevation, opacity, blur, z-index --------------------------------------------------
    def shadow(name: str, description: str) -> dict:
        light_raw, light_line, _ = light_decl(name)
        token = {"$type": "shadow", "$value": light_raw, "$description": description, "$extensions": {"runnote": {"css": name, "source": {"light": src(APP_CSS, light_line)}}}}
        if (d := dark_decl(name)):
            token["$extensions"]["runnote"]["modes"] = {"light": light_raw, "dark": d[0]}
            token["$extensions"]["runnote"]["source"]["dark"] = src(APP_CSS, d[1])
        return token

    elevation = {
        "level-0": {"$type": "shadow", "$value": "none", "$description": "内容区：按钮、卡片、数据区一律无阴影（brand.md §3.6）", "$extensions": {"runnote": {"source": src("docs/design-system/brand.md", find_line("docs/design-system/brand.md", r"按钮与内容区无阴影"))}}},
        "sheet": shadow("--shadow-sheet", "票据纸落在桌面上的纸影"),
        "popover": shadow("--shadow-popover", "弹层/日期选择器"),
        "floating-bar": lit("inset 0 1px var(--glass-sheen), 0 0.5rem 1.5rem var(--glass-shadow)", APP_CSS, r"0 0\.5rem 1\.5rem var\(--glass-shadow\);", "悬浮顶部条（玻璃，桌面与手机）", "shadow"),
    }
    opacity = {
        "glass": css_number("--glass-opacity", "玻璃淡底基准（顶部条悬浮态取其 75%）"),
        "scrim": {"$type": "number", "$value": 0.5, "$description": "模态遮罩 rgb(0 0 0 / .5)", "$extensions": {"runnote": {"source": src(APP_CSS, light_decl("--surface-backdrop")[1])}}},
        "disabled": lit(0.55, APP_CSS, r"opacity: 0\.55;", "原生 button/input/select/textarea 禁用的全局默认（其余组件各自取 0.35–0.65，见现状差异 disabled-opacity）", "number"),
        "disabled-button": {"$type": "number", "$value": 0.45, "$description": "已迁移页面内容按钮禁用 45%（跨端按钮禁用取此值；Web 各组件不统一，见现状差异 disabled-opacity）",
                            "$extensions": {"runnote": {"source": src(APP_CSS, find_line(APP_CSS, r"opacity: 0\.45;", find_line(APP_CSS, r"\.editorial-page :is\(\.button-primary, \.button-secondary, \.button-text\)\:where\(:not\(\[data-glass-overlay\] \*\)\)\:disabled")))}}},
        "pending-refresh": lit(0.6, "docs/design-system/components.md", r"降为60%不透明度", "详情切换读取期间页头与指标区（保留旧内容）", "number"),
    }
    glass_settings = "frontend/src/lib/styles/liquid-glass-settings.ts"
    menu_glass = "frontend/src/lib/styles/menu-glass.ts"
    blur = {
        "glass-optical": lit(2, glass_settings, r"blur: 2, highlight", "玻璃引擎默认光学模糊（DEFAULT_GLASS_SETTINGS.blur）", "number"),
        "phone-bar-frost": lit(4, menu_glass, r"PHONE_BAR_GLASS: ChromeGlass", "手机顶部条额外模糊（PHONE_BAR_GLASS.frost）", "number"),
        "frosted-fallback": lit("14px", APP_CSS, r"backdrop-filter: blur\(14px\) saturate\(1\.5\)", "WebKit 磨砂回退：blur(14px) saturate(1.5)"),
    }
    z_index = {k: css_number(n, d) for k, n, d in (
        ("top-navigation", "--z-top-navigation", "桌面顶部条"), ("navigation-progress", "--z-navigation-progress", "导航进度条"),
        ("dev-tools", "--z-dev-tools", "仅开发环境的玻璃调节器"), ("skip-link", "--z-skip-link", "跳到主要内容"),
    )}
    z_index["note"] = {"$type": "string", "$value": "原生 dialog/popover 位于 top layer，不参与 z-index 排序；Compose 对应 Dialog/Popup 窗口层级", "$description": "规则", "$extensions": {"runnote": {"source": src("docs/design-system/tokens.md", find_line("docs/design-system/tokens.md", r"原生 dialog/popover 属 top layer"))}}}

    # ---- motion -----------------------------------------------------------------------------
    def split_motion(name: str) -> tuple[str, str | None]:
        value = re.sub(r"var\((--ease-[a-z]+)\)", lambda m: light_decl(m.group(1))[0], light_decl(name)[0])
        m = re.match(r"(\d+ms)\s*(.*)$", value)
        return (m.group(1), m.group(2) or None) if m else (value, None)

    motion = {"duration": {}, "easing": {}}
    for key, name, description in (
        ("control", "--transition-control", "控件颜色/边框过渡"), ("reveal", "--motion-reveal", "淡入、详情数值替换"),
        ("hover", "--motion-hover", "卡片抬升、日期格悬停"), ("enter", "--motion-enter", "反馈条/工具栏/认证卡/stagger 子项进场"),
        ("page-enter", "--motion-page-enter", "页面进入"), ("fold", "--motion-fold", "区块按高度展开/收起"),
        ("draw", "--motion-draw", "图表线条、柱与进度条首次绘出"),
    ):
        duration, easing = split_motion(name)
        line = light_decl(name)[1]
        motion["duration"][key] = {"$type": "duration", "$value": duration, "$description": description, "$extensions": {"runnote": {"css": name, "source": src(APP_CSS, line)}}}
        if easing:
            motion["easing"][key] = {"$type": "cubicBezier" if easing.startswith("cubic") else "string", "$value": [num(x) for x in re.findall(r"-?[\d.]+", easing)] if easing.startswith("cubic") else easing, "$description": description, "$extensions": {"runnote": {"css": name, "source": src(APP_CSS, line)}}}
    for key, name, description in (
        ("popover-enter", "--motion-popover-enter-duration", "菜单/日期从触发控件展开（轻微回弹）"),
        ("popover-exit", "--motion-popover-exit-duration", "收回触发控件"),
        ("stagger", "--motion-stagger", "stagger 子项错峰间隔（最多 12 档）"),
    ):
        value, line, _ = light_decl(name)
        motion["duration"][key] = {"$type": "duration", "$value": value, "$description": description, "$extensions": {"runnote": {"css": name, "source": src(APP_CSS, line)}}}
    for key, name, description in (
        ("popover-enter", "--motion-popover-enter-ease", "展开回弹曲线"), ("popover-exit", "--motion-popover-exit-ease", "收回曲线"),
    ):
        value, line, _ = light_decl(name)
        motion["easing"][key] = {"$type": "cubicBezier", "$value": [num(x) for x in re.findall(r"-?[\d.]+", value)], "$description": description, "$extensions": {"runnote": {"css": name, "source": src(APP_CSS, line)}}}
    motion["reduced-motion"] = {"$type": "string", "$value": "disable", "$description": "prefers-reduced-motion: reduce 时禁用全部动画、过渡与平滑滚动；JS 动效同样遵循。Compose：读取系统『移除动画』/动画缩放为 0 时跳过动画，直接落到终态", "$extensions": {"runnote": {"source": src(APP_CSS, find_line(APP_CSS, r"@media \(prefers-reduced-motion: reduce\)"))}}}

    # ---- breakpoints, layout, icons, touch --------------------------------------------------
    nav_css = find_line(APP_CSS, r"@media \(min-width: 800px\) and \(max-width: 1359px\)")
    breakpoints = {
        "xs": lit("480px", APP_CSS, r"\(max-width: 479px\)", "479 以下：公开页导航按钮只留图标；设置分区两列网格"),
        "sm": lit("640px", APP_CSS, r"\(max-width: 639px\)", "页头动作换行全宽、指标纵排、票据纸圆角收紧"),
        "md": lit("768px", "frontend/src/routes/dashboard/+page.svelte", r"\(m(in|ax)-width: 76[78]px\)", "DatePicker 全宽；数据汇总两栏/单栏；日历 <768 隐藏"),
        "shell": lit("800px", APP_CSS, r"\(min-width: 800px\)", "壳层断点 B：≥800 桌面悬浮顶部条，<800 手机顶部条加菜单（CSS/enhanceNavigation/matchMedia 三处同值）"),
        "lg": lit("1024px", APP_CSS, r"\(m(in|ax)-width: 102[34]px\)", "跑步记录双栏、站点设置吸顶预览、12 栏并排"),
        "nav-labels": dim_token("1360px", src(APP_CSS, nav_css), "顶部条图标+文字下限（800–1359 只有图标）"),
        "note": {"$type": "string", "$value": "次级断点 720（海报对话框堆叠）、900（身心健康三列）、1200、1280 及组件容器查询（rem）只在各自组件内使用", "$description": "未提升为全局断点", "$extensions": {"runnote": {"source": src(APP_CSS, find_line(APP_CSS, r"@media \(max-width: 719px\), \(max-height: 500px\)"))}}},
    }
    layout = {
        "content-max-width": css_dim("--content-width", "内容最大宽度 1376px"),
        "top-navigation-height": css_dim("--top-navigation-height", "桌面顶部条高度"),
        "top-navigation-offset": css_dim("--top-navigation-offset", "桌面顶部条距视口顶/左右"),
        # The Web dropped its bottom tab bar; the native app keeps one, so its metrics are sourced from the spec.
        "mobile-tabbar-height": lit("4rem", NATIVE_TAB_SPEC, r"高 `layout\.mobile-tabbar-height` 64", "原生 App 底部导航高度"),
        "mobile-tabbar-max-width": lit("34rem", NATIVE_TAB_SPEC, r"最宽 `layout\.mobile-tabbar-max-width` 544", "原生 App 底部导航最大宽度（居中）"),
        "grid-columns-desktop": lit(12, "docs/design-system/brand.md", r"\| Web ≥1024 \| 12 栏", "Web ≥1024：12 栏", "number"),
        "grid-gutter-desktop": lit("32px", "docs/design-system/brand.md", r"\| Web ≥1024 \| 12 栏", "Web ≥1024 栏距"),
        "grid-gutter-medium": lit("24px", "docs/design-system/brand.md", r"\| Web 800–1023 \|", "Web 800–1023 栏距"),
        "app-page-margin-phone": lit("20px", "docs/design-system/brand.md", r"\| 手机 Web / App <800 \|", "App 手机页边（规范值；Web 手机实际为 page-inline 16px）"),
        "app-page-margin-tablet": lit("32px", "docs/design-system/brand.md", r"\| 平板 600–1023（App） \|", "App 平板页边与栏距（双栏：列表/地图 + 详情）"),
        "section-gap": lit("48px", "docs/design-system/brand.md", r"区块之间 48px", "区块之间"),
        "map-height-detail": lit("560px", "docs/design-system/brand.md", r"详情 560px", "Web 详情地图高度"),
        "map-height-footprints": lit("620px", "docs/design-system/brand.md", r"足迹 620px", "Web 足迹地图高度"),
        "map-height-app-detail": lit("340px", "docs/design-system/brand.md", r"详情顶部满宽 340px", "App 详情顶部满宽地图"),
        "safe-area": {"$type": "string", "$value": "max(env(safe-area-inset-*), var(--safe-area-inset-*))", "$description": "Web 安全区；Compose 用 WindowInsets（systemBars/displayCutout/ime），二者只能选其一", "$extensions": {"runnote": {"css": "--safe-top/right/bottom/left", "source": src(APP_CSS, light_decl("--safe-top")[1])}}},
    }
    nav_svelte = "frontend/src/lib/components/AppNavigation.svelte"
    theme_svelte = "frontend/src/lib/components/ThemeToggle.svelte"
    metric_svelte = "frontend/src/lib/components/MetricSummary.svelte"
    date_svelte = "frontend/src/lib/components/DatePicker.svelte"
    icon = {
        "size": {
            "nav": lit("20px", nav_svelte, r'width="20"', "桌面顶部条导航图标"),
            "tabbar": lit("22px", NATIVE_TAB_SPEC, r"图标 22", "原生 App 底部导航图标"),
            "control": lit("20px", date_svelte, r'<svg width="20" height="20"', "字段内图标（日历/时钟）、主题切换"),
            "stepper": lit("16px", date_svelte, r'<svg width="16" height="16"', "步进器箭头"),
            "metric": lit("26px", metric_svelte, r'<svg width="26" height="26"', "MetricSummary（sport 外观）指标图标"),
            "goal-ring": lit("28px", "frontend/src/lib/components/GoalRing.svelte", r'width="28"', "顶部条进度环"),
        },
        "stroke": {
            "nav": lit(1.6, nav_svelte, r'stroke-width="1\.6"', "顶部条图标描边", "number"),
            "default": lit(1.7, theme_svelte, r'stroke-width="1\.7"', "字段/主题切换图标描边（跨端统一取此值）", "number"),
            "metric": lit(1.8, metric_svelte, r'stroke-width="1\.8"', "指标图标描边", "number"),
            "stepper": lit(2.4, date_svelte, r'stroke-width="2\.4"', "16px 步进器箭头描边", "number"),
        },
        "viewbox": lit("0 0 24 24", theme_svelte, r'viewBox="0 0 24 24"', "全部线性图标的 viewBox", "string"),
    }
    touch = {
        "min-web": lit("2.75rem", APP_CSS, r"min-height: 2\.75rem;", "Web 常用控件最小高度 44px"),
        "min-android": {"$type": "dimension", "$value": "48dp", "$description": "Android/Material 最小触控目标（跨端规范要求 ≥48dp；Web 44px 换算到 Android 时一律上调）", "$extensions": {"runnote": {"source": src("docs/design-system/brand.md", find_line("docs/design-system/brand.md", r"48px 字段"))}}},
        "tabbar-item": lit("48px", NATIVE_TAB_SPEC, r"标签 ≥44×48", "原生 App 底部标签项最小 44×48"),
        "nav-item-exception": lit("40px", "docs/design-system/README.md", r"40px 控件", "桌面顶部条导航项 40px（负责人决定保留的例外）"),
        "record-action": lit("76px", "docs/design-system/brand.md", r"单一 76px「暂停」", "实时记录单一主操作按钮"),
        "field-touch": lit("48px", "docs/design-system/brand.md", r"44px（触屏 48px、16px 字号）", "触屏字段高度 48，字号 16"),
    }

    # ---- assemble ---------------------------------------------------------------------------
    primitive_tree: dict = {}
    for hex_value, info in sorted(PRIMITIVES.items(), key=lambda kv: kv[1]["path"]):
        nest(primitive_tree, info["path"], {"$type": "color", "$value": hex_value, "$extensions": {"runnote": {"source": info["sources"]}}})
    semantic_tree: dict = {}
    for path, token in semantic_colors.items():
        nest(semantic_tree, path, token)

    # Contrast of the main text/surface pairs (computed, for android-acceptance.md).
    pairs = [("text.default", "surface.background"), ("text.muted", "surface.background"), ("text.default", "surface.paper"),
             ("text.muted", "surface.paper"), ("brand.primary", "surface.background"), ("brand.primary", "surface.paper"),
             ("brand.on-primary", "brand.primary"), ("text.header", "surface.header"), ("receipt.cap-ink", "receipt.cap-bg"),
             ("receipt.mark", "surface.paper"), ("border.control", "surface.paper"), ("status.error", "status.error-soft"),
             ("status.warning", "status.warning-soft"), ("status.success", "status.success-soft"), ("text.recording", "surface.recording"),
             ("nav.on-active", "nav.active")]
    contrast_table = {mode: {f"{a} / {b}": contrast(themes[mode][a]["value"][:7], themes[mode][b]["value"][:7]) for a, b in pairs} for mode in ("light", "dark")}

    tokens = {
        "$schema": "./tokens.schema.json",
        "$description": "RunNote cross-platform design tokens. Generated by design/tokens/tools/build_tokens.py from the Web implementation; do not hand-edit values.",
        "$extensions": {"runnote": {"version": VERSION, "baseline": BASELINE, "unit": {"rem": "16px", "px→dp": 1, "px→sp (font)": 1, "pt (iOS)": 1}, "modes": ["light", "dark"]}},
        "primitive": {"color": primitive_tree},
        "color": semantic_tree,
        "typography": typo,
        "spacing": spacing,
        "radius": radius,
        "border": border,
        "elevation": elevation,
        "opacity": opacity,
        "blur": blur,
        "z-index": z_index,
        "motion": motion,
        "breakpoint": breakpoints,
        "layout": layout,
        "icon": icon,
        "touch-target": touch,
    }

    def count(node) -> int:
        if isinstance(node, dict) and "$value" in node:
            return 1
        if isinstance(node, dict):
            return sum(count(v) for k, v in node.items() if not k.startswith("$"))
        return 0

    counts = {key: count(tokens[key]) for key in tokens if not key.startswith("$")}
    counts["total"] = sum(counts.values())
    tokens["$extensions"]["runnote"]["counts"] = counts
    tokens["$extensions"]["runnote"]["contrast"] = contrast_table
    tokens["$extensions"]["runnote"]["differences"] = differences
    check_readme_differences(differences)

    files: dict[str, str] = {}
    files["tokens.json"] = json.dumps(tokens, ensure_ascii=False, indent=2) + "\n"
    for mode in ("light", "dark"):
        theme = {
            "$description": f"RunNote {mode} theme: semantic colour → primitive reference and resolved value. Generated; do not hand-edit.",
            "mode": mode, "version": VERSION, "baseline": BASELINE,
            "selector": "html (root) + .sport-theme" if mode == "light" else ":root[data-theme='dark'], :root[data-theme='dark'] .sport-theme, [data-poster-theme='dark']",
            "color": dict(sorted(themes[mode].items())),
        }
        files[f"themes/{mode}.json"] = json.dumps(theme, ensure_ascii=False, indent=2) + "\n"

    # Web reference mapping only. It is NOT imported anywhere in frontend/.
    css = [
        "/*",
        " * RunNote design tokens — Web reference mapping (generated by design/tokens/tools/build_tokens.py).",
        " * NOT used by the app: frontend/src/app.css stays the Web source. This file only shows how each",
        " * cross-platform semantic name maps onto the existing Web variable (fallback = resolved value).",
        " */",
        ":root {",
    ]
    for path in sorted(semantic_colors):
        token = semantic_colors[path]
        web = token["$extensions"]["runnote"].get("css")
        name = "--rn-color-" + path.replace(".", "-")
        value = themes["light"][path]["value"]
        css.append(f"  {name}: {'var(' + web + ', ' + value + ')' if web else value};")
    css.append("}")
    css.append(":root[data-theme='dark'] {")
    for path in sorted(semantic_colors):
        token = semantic_colors[path]
        if token["$extensions"]["runnote"].get("css"):
            continue
        css.append(f"  --rn-color-{path.replace('.', '-')}: {themes['dark'][path]['value']};")
    css.append("}")
    files["tokens.css"] = "\n".join(css) + "\n"
    return files


def main() -> int:
    files = build()
    check = "--check" in sys.argv
    drift = []
    for rel, content in files.items():
        path = OUT / rel
        if check:
            if not path.exists() or path.read_text(encoding="utf-8") != content:
                drift.append(rel)
        else:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(content, encoding="utf-8")
    if check:
        if drift:
            print("design tokens are out of date with the Web source:", ", ".join(drift))
            print("run: python3 design/tokens/tools/build_tokens.py")
            return 1
        print("design tokens match the Web source")
        return 0
    counts = json.loads(files["tokens.json"])["$extensions"]["runnote"]["counts"]
    print("wrote", ", ".join(files), "|", json.dumps(counts, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    sys.exit(main())
