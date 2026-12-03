#!/usr/bin/env python3
"""Extract design/assets/{logo,icons,maps} from files already in the repository.

    python3 design/assets/tools/build_assets.py           # (re)write the SVG/JSON assets
    python3 design/assets/tools/build_assets.py --check   # exit 1 if an asset no longer matches its source

Nothing is redrawn: every path string below is asserted to occur verbatim in the cited source file,
and its line number is looked up, so a change in the Web/Android source fails --check.
Standard library only.
"""

from __future__ import annotations

import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
ASSETS = ROOT / "design" / "assets"


def text(rel: str) -> str:
    return (ROOT / rel).read_text(encoding="utf-8")


def locate(rel: str, needle: str, quoted: bool = False) -> str:
    """file:line of the first line containing `needle` verbatim. With quoted=True the needle must be a
    whole quoted string ('…' or "…"), so a path that is a prefix of a longer path is not matched."""
    pattern = re.compile(rf"""(?<=['"]){re.escape(needle)}(?=['"])""") if quoted else None
    for number, line in enumerate(text(rel).splitlines(), 1):
        if (pattern.search(line) if pattern else needle in line):
            return f"{rel}:{number}"
    raise SystemExit(f"not found in {rel}: {needle[:60]}")


def attr(rel: str, name: str, nth: int = 0) -> tuple[str, str]:
    """Value of the nth android:<name>="…" attribute and its file:line."""
    lines = text(rel).splitlines()
    seen = 0
    for number, line in enumerate(lines, 1):
        m = re.search(rf'android:{name}="([^"]+)"', line)
        if m:
            if seen == nth:
                return m.group(1), f"{rel}:{number}"
            seen += 1
    raise SystemExit(f"android:{name} #{nth} not found in {rel}")


FILES: dict[str, str] = {}


def emit(rel: str, content: str) -> None:
    FILES[rel] = content if content.endswith("\n") else content + "\n"


# ---------------------------------------------------------------------------------------------
# Logo — geometry from the Android splash/launcher vectors, colours from app.css
# ---------------------------------------------------------------------------------------------
SPLASH = "capacitor/native/app/src/main/res/drawable/ic_splash_logo.xml"
FOREGROUND = "capacitor/native/app/src/main/res/drawable/ic_launcher_foreground.xml"
APP_CSS = "frontend/src/app.css"

badge_path, badge_src = attr(SPLASH, "pathData", 0)
splash_r_path, splash_r_src = attr(SPLASH, "pathData", 1)
glyph_path, glyph_src = attr(FOREGROUND, "pathData", 0)


def css_value(selector_hint: str, name: str) -> tuple[str, str]:
    """First declaration of `name` after the line containing `selector_hint`."""
    lines = text(APP_CSS).splitlines()
    start = next(i for i, line in enumerate(lines) if selector_hint in line)
    for number in range(start, len(lines)):
        m = re.match(rf"\s*{re.escape(name)}:\s*([^;]+);", lines[number])
        if m:
            return m.group(1).strip(), f"{APP_CSS}:{number + 1}"
    raise SystemExit(f"{name} not found after {selector_hint}")


light_bg, light_bg_src = css_value("  .sport-theme {", "--sport-brand")
light_fg, light_fg_src = css_value("  .sport-theme {", "--brand-foreground")
dark_bg, dark_bg_src = css_value(":root[data-theme='dark'],", "--sport-brand")
dark_fg, dark_fg_src = css_value(":root[data-theme='dark'],", "--brand-foreground")

# The badge occupies 84..204 of the 288 splash canvas; crop the viewBox to it (no geometry change).
VIEWBOX = "84 84 120 120"
provenance = (
    f"geometry: {badge_src} (badge) + {splash_r_src} (R); "
    f"colours: light {light_bg_src}/{light_fg_src}, dark {dark_bg_src}/{dark_fg_src}"
)


def logo_svg(title: str, bg: str, fg: str, note: str) -> str:
    return (
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{VIEWBOX}" width="120" height="120" role="img" aria-labelledby="t">\n'
        f"  <title id=\"t\">{title}</title>\n"
        f"  <!-- Extracted, not redrawn. {note} -->\n"
        f'  <path fill="{bg}" d="{badge_path}"/>\n'
        f'  <path fill="{fg}" d="{splash_r_path}"/>\n'
        f"</svg>\n"
    )


emit("logo/runnote-mark-light.svg", logo_svg("RunNote（浅色底）", light_bg, light_fg, provenance))
emit("logo/runnote-mark-dark.svg", logo_svg("RunNote（深色底）", dark_bg, dark_fg, provenance))
emit(
    "logo/runnote-mark-mono.svg",
    f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{VIEWBOX}" width="120" height="120" role="img" aria-labelledby="t">\n'
    f'  <title id="t">RunNote（单色，字母镂空）</title>\n'
    f"  <!-- Extracted, not redrawn. Badge and R combined with evenodd so the letter is knocked out; colour = currentColor. {provenance} -->\n"
    f'  <path fill="currentColor" fill-rule="evenodd" d="{badge_path} {splash_r_path}"/>\n'
    f"</svg>\n",
)
emit(
    "logo/runnote-glyph.svg",
    '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108" width="108" height="108" role="img" aria-labelledby="t">\n'
    '  <title id="t">RunNote 字母 R（自适应图标前景，66dp 安全区内）</title>\n'
    f"  <!-- Extracted, not redrawn: {glyph_src}. Use as Android 13+ themed (monochrome) icon layer; colour = currentColor. -->\n"
    f'  <path fill="currentColor" d="{glyph_path}"/>\n'
    "</svg>\n",
)
# Clear-space and misuse sheets reuse the extracted mark; they only add guides/labels.
mark_light = f'<path fill="{light_bg}" d="{badge_path}"/><path fill="{light_fg}" d="{splash_r_path}"/>'
emit(
    "logo/runnote-clearspace.svg",
    '<svg xmlns="http://www.w3.org/2000/svg" viewBox="54 54 180 180" width="180" height="180" role="img" aria-labelledby="t">\n'
    '  <title id="t">RunNote 标志安全区：四周至少 0.25 × 标志边长</title>\n'
    '  <rect x="54" y="54" width="180" height="180" fill="#fcfcf7"/>\n'
    '  <rect x="54" y="54" width="180" height="180" fill="none" stroke="#c4cfc0" stroke-dasharray="4 4"/>\n'
    '  <rect x="84" y="84" width="120" height="120" fill="none" stroke="#e0ab00" stroke-dasharray="2 3"/>\n'
    f"  <g>{mark_light}</g>\n"
    '  <text x="144" y="72" font-family="ui-monospace, Menlo, monospace" font-size="9" text-anchor="middle" fill="#5c695e">0.25×</text>\n'
    '  <text x="69" y="148" font-family="ui-monospace, Menlo, monospace" font-size="9" text-anchor="middle" fill="#5c695e" transform="rotate(-90 69 148)">0.25×</text>\n'
    "</svg>\n",
)


def misuse_cell(x: int, label: str, transform: str = "", bg: str = light_bg, fg: str = light_fg, extra: str = "") -> str:
    return (
        f'  <g transform="translate({x} 0)">\n'
        f'    <g transform="{transform}">{extra}<path fill="{bg}" d="{badge_path}"/><path fill="{fg}" d="{splash_r_path}"/></g>\n'
        f'    <line x1="84" y1="84" x2="204" y2="204" stroke="#a52b32" stroke-width="4"/>\n'
        f'    <text x="144" y="236" font-family="system-ui, sans-serif" font-size="14" text-anchor="middle" fill="#202d23">{label}</text>\n'
        "  </g>\n"
    )


emit(
    "logo/runnote-misuse.svg",
    '<svg xmlns="http://www.w3.org/2000/svg" viewBox="60 60 1000 190" width="1000" height="190" role="img" aria-labelledby="t">\n'
    '  <title id="t">RunNote 标志禁用示例：拉伸、改色、旋转、加阴影/渐变、低对比底</title>\n'
    '  <defs><filter id="s"><feDropShadow dx="0" dy="6" stdDeviation="6" flood-opacity=".45"/></filter></defs>\n'
    + misuse_cell(0, "不要拉伸", "translate(144 144) scale(1.35 0.8) translate(-144 -144)")
    + misuse_cell(200, "不要改色", bg="#4bb6df", fg="#f5c519")
    + misuse_cell(400, "不要旋转", "rotate(-14 144 144)")
    + misuse_cell(600, "不要加阴影", extra="").replace('<g transform="">', '<g filter="url(#s)">')
    + misuse_cell(800, "不要放在同色底", extra=f'<rect x="76" y="76" width="136" height="136" fill="{light_bg}"/>')
    + "</svg>\n",
)

# ---------------------------------------------------------------------------------------------
# Icons — every path string is verified verbatim in its source file
# ---------------------------------------------------------------------------------------------
NAV = "frontend/src/lib/components/AppNavigation.svelte"
NAVTS = "frontend/src/lib/navigation.ts"
TAB = "frontend/src/lib/components/MobileTabBar.svelte"
METRIC = "frontend/src/lib/components/MetricSummary.svelte"
DATE = "frontend/src/lib/components/DatePicker.svelte"
TIME = "frontend/src/lib/components/TimePicker.svelte"
THEME = "frontend/src/lib/components/ThemeToggle.svelte"
BASEMAP = "frontend/src/lib/components/BasemapPicker.svelte"

# name, group, source file, inner SVG markup (verbatim fragments), original size, original stroke, fill mode, used by
ICONS = [
    ("home", "navigation", NAV, ['<path d="M3 10 12 3l9 7v10H3z M9 20v-7h6v7"/>'], 20, 1.6, "stroke", "数据汇总 / 今天"),
    ("bar-chart", "navigation", NAV, ['<path d="M5 20V10 M12 20V4 M19 20v-7 M3 20h18"/>'], 20, 1.6, "stroke", "个人记录"),
    ("calendar-list", "navigation", NAV, ['<path d="M4 5h16v15H4z M8 2v6 M16 2v6 M4 10h16 M8 14h3 M8 17h7"/>'], 20, 1.6, "stroke", "跑步记录 / 记录"),
    ("together", "navigation", NAV, ['<path d="M3 20h18 M7 17l2-6 3 2 2-6 3 2 2 8 M13 4a1 1 0 1 0 2 0 1 1 0 0 0-2 0"/>'], 20, 1.6, "stroke", "一起跑步"),
    ("map", "navigation", NAV, ['<path d="m3 5 6-2 6 2 6-2v16l-6 2-6-2-6 2z M9 3v16 M15 5v16"/>'], 20, 1.6, "stroke", "个人足迹 / 探索"),
    ("route", "navigation", NAV, ['<path d="M6 19a2 2 0 1 0 0-4 2 2 0 0 0 0 4z M18 9a2 2 0 1 0 0-4 2 2 0 0 0 0 4z M8 17h5a3 3 0 0 0 0-6h-2a3 3 0 0 1 0-6h5"/>'], 20, 1.6, "stroke", "常跑路线"),
    ("sparkle", "navigation", NAV, ['<path d="m12 3 3 6 6 3-6 3-3 6-3-6-6-3 6-3z"/>'], 20, 1.6, "stroke", "AI 助手"),
    ("heart-pulse", "navigation", NAV, ['<path d="M12 20s-7-4.4-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.6-7 10-7 10z M9 12h2l1-2 1.5 4 1-2H17"/>'], 20, 1.6, "stroke", "身心健康"),
    ("home-outline", "navigation", NAV, ['<path d="M3 10 12 3l9 7v10H3z"/>'], 20, 1.6, "stroke", "本人工作区"),
    ("sliders", "navigation", NAV, ['<path d="M4 6h16 M4 12h16 M4 18h16 M8 3v6 M16 9v6 M10 15v6"/>'], 20, 1.6, "stroke", "设置"),
    ("user", "navigation", NAVTS, ['<path d="M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8z M4 21c1.6-3.6 4.5-5 8-5s6.4 1.4 8 5"/>'], 22, 1.7, "stroke", "底部标签：我的"),
    ("play", "navigation", TAB, ['<path d="M8 5.5v13l10.5-6.5z"/>'], 22, None, "fill", "底部标签：开跑（实心）"),
    ("metric-count", "metric", METRIC, ['<path d="M6 5h12 M6 12h12 M6 19h12 M3 5h.01 M3 12h.01 M3 19h.01"/>'], 26, 1.8, "stroke", "次数"),
    ("metric-days", "metric", METRIC, ['<rect x="3" y="5" width="18" height="16" rx="2"/>', '<path d="M7 3v4 M17 3v4 M3 11h18 M8 16l3 3 5-5"/>'], 26, 1.8, "stroke", "活动天数"),
    ("metric-duration", "metric", METRIC, ['<circle cx="12" cy="12" r="8"/>', '<path d="M12 7v5l3 2 M9 2h6"/>'], 26, 1.8, "stroke", "运动时间"),
    ("metric-elapsed", "metric", METRIC, ['<circle cx="12" cy="12" r="9"/>', '<path d="M12 6v6l4 2"/>'], 26, 1.8, "stroke", "经过时间"),
    ("metric-heart", "metric", METRIC, ['<path d="M20.8 4.6a5.5 5.5 0 0 0-7.8 0L12 5.7l-1.1-1.1a5.5 5.5 0 0 0-7.8 7.8L12 21l8.8-8.6a5.5 5.5 0 0 0 0-7.8Z M3 12h4l2-4 4 8 2-4h6"/>'], 26, 1.8, "stroke", "心率"),
    ("metric-calories", "metric", METRIC, ['<path d="M13 2c1 5-4 5-3 10 2-1 3-3 3-5 4 3 7 6 7 9a8 8 0 0 1-16 0c0-4 3-7 5-9-1 4 0 5 1 5"/>', '<path d="M12 14c-3 3-3 6 0 7 3-1 3-4 0-7Z"/>'], 26, 1.8, "stroke", "热量"),
    ("metric-steps", "metric", METRIC, ['<ellipse cx="8" cy="6" rx="3" ry="4" transform="rotate(-20 8 6)"/>', '<path d="m6 12 4-1 1 3-4 1Z"/>', '<ellipse cx="17" cy="15" rx="3" ry="4" transform="rotate(20 17 15)"/>', '<path d="m14 21 4 1 1-3-4-1Z"/>'], 26, 1.8, "stroke", "步数"),
    ("metric-pace", "metric", METRIC, ['<path d="M4 17a9 9 0 1 1 16 0 M12 13l4-5 M5 13h1 M18 13h1 M9 5l1 2"/>', '<circle cx="12" cy="13" r="1.5"/>'], 26, 1.8, "stroke", "配速"),
    ("metric-distance", "metric", METRIC, ['<circle cx="5" cy="6" r="2"/>', '<circle cx="19" cy="18" r="2"/>', '<path d="M5 8v5a4 4 0 0 0 4 4h2a4 4 0 0 0 0-8h-1a3 3 0 0 1 0-6h5"/>'], 26, 1.8, "stroke", "距离（默认）"),
    ("calendar", "control", DATE, ['<rect x="3" y="5" width="18" height="16" rx="3"/>', '<path d="M16 3v4M8 3v4M3 11h18"/>'], 20, 1.7, "stroke", "日期字段"),
    ("clock", "control", TIME, ['<circle cx="12" cy="12" r="9"/>', '<path d="M12 7v5l3 2"/>'], 20, 1.7, "stroke", "时间字段"),
    ("chevron-left", "control", DATE, ['<path d="m15 6-6 6 6 6"/>'], 16, 2.4, "stroke", "上一月/年"),
    ("chevron-right", "control", DATE, ['<path d="m9 6 6 6-6 6"/>'], 16, 2.4, "stroke", "下一月/年"),
    ("sun", "control", THEME, ['<circle cx="12" cy="12" r="4"/>', '<path d="M12 2v2 M12 20v2 M2 12h2 M20 12h2 M5 5l1.5 1.5 M17.5 17.5 19 19 M5 19l1.5-1.5 M17.5 6.5 19 5"/>'], 20, 1.7, "stroke", "主题：浅色"),
    ("moon", "control", THEME, ['<path d="M20.5 13A8.5 8.5 0 0 1 11 3.5 8.5 8.5 0 1 0 20.5 13Z"/>'], 20, 1.7, "stroke", "主题：深色"),
    ("layers", "control", BASEMAP, ['<path d="m12 3 9 5-9 5-9-5 9-5Zm-9 9 9 5 9-5M3 16l9 5 9-5"/>'], 18, 1.8, "stroke", "底图/图层"),
]
STROKE = 1.7  # tokens.json icon.stroke.default — one stroke weight for the normalized set


def needle_of(fragment: str) -> str:
    """The distinctive part to look up in the source (Svelte writes `d={…}` for data-driven paths)."""
    m = re.search(r'd="([^"]+)"', fragment)
    if m:
        return m.group(1)
    return fragment.replace("/>", "").replace("<", "").split(" ", 1)[1].split('"')[0] if " " in fragment else fragment


manifest = []
for name, group, rel, fragments, size, stroke, mode, usage in ICONS:
    sources = []
    for fragment in fragments:
        m = re.search(r'd="([^"]+)"', fragment)
        if m:
            sources.append(locate(rel, m.group(1), quoted=True))
        else:
            # Shapes (circle/rect/ellipse): match the attribute run as written in the source.
            attrs = re.findall(r'(\w+)="([^"]+)"', fragment)
            needle = " ".join(f'{k}="{v}"' for k, v in attrs[:3])
            sources.append(locate(rel, needle))
    inner = "\n".join(f"  {f}" for f in fragments)
    paint = (
        f'fill="none" stroke="currentColor" stroke-width="{STROKE}" stroke-linecap="round" stroke-linejoin="round"'
        if mode == "stroke"
        else 'fill="currentColor"'
    )
    emit(
        f"icons/svg/{name}.svg",
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" width="24" height="24" {paint}>\n{inner}\n</svg>\n',
    )
    manifest.append({"name": name, "group": group, "file": f"svg/{name}.svg", "usage": usage, "source": sources,
                     "web": {"size": size, "strokeWidth": stroke}, "normalized": {"viewBox": "0 0 24 24", "strokeWidth": STROKE if mode == "stroke" else None, "paint": mode}})

emit("icons/icons.json", json.dumps({
    "$description": "RunNote icon set extracted from the Web implementation (generated by design/assets/tools/build_assets.py).",
    "license": "Same as the repository (see LICENSE); original artwork in this repository, no third-party icon font.",
    "conventions": {"viewBox": "0 0 24 24", "strokeWidth": STROKE, "linecap": "round", "linejoin": "round", "color": "currentColor", "naming": "kebab-case; group prefix only for metric-*"},
    "icons": manifest,
}, ensure_ascii=False, indent=2))

# ---------------------------------------------------------------------------------------------
# Maps — MapLibre style references built from the layer code
# ---------------------------------------------------------------------------------------------
MAP_STYLE = "frontend/src/lib/api/map-style.ts"
ROUTE_MAP = "frontend/src/lib/components/RouteMap.svelte"
FOOTPRINT_MAP = "frontend/src/lib/components/FootprintMap.svelte"
REPLAY = "frontend/src/lib/replay/replay-map.ts"


def literal(rel: str, pattern: str, group: int = 1) -> tuple[str, str]:
    for number, line in enumerate(text(rel).splitlines(), 1):
        m = re.search(pattern, line)
        if m:
            return m.group(group), f"{rel}:{number}"
    raise SystemExit(f"pattern not found in {rel}: {pattern}")


bg_dark, bg_src = literal(MAP_STYLE, r"routeMapBackground = .*\? '(#[0-9a-f]{6})'")
bg_light, _ = literal(MAP_STYLE, r"routeMapBackground = .*: '(#[0-9a-f]{6})'")
route_dark, route_src = literal(MAP_STYLE, r"'route-lines', 'line-color', routeColor \?\? \(dark \? '(#[0-9a-f]{6})'")
route_light, _ = literal(MAP_STYLE, r"'route-lines', 'line-color', routeColor \?\? \(dark \? '#[0-9a-f]{6}' : '(#[0-9a-f]{6})'")
end_marker, end_src = literal(ROUTE_MAP, r"\[route\.end, '终', '(#[0-9a-f]{6})'\]")
route_width, route_width_src = literal(ROUTE_MAP, r"'line-color': color \?\? '#[0-9a-f]{6}', 'line-width': (\d+)")
point_radius, point_src = literal(ROUTE_MAP, r"'circle-radius': (\d+), 'circle-color': color")
casing_width, casing_src = literal(FOOTPRINT_MAP, r"'line-color': dark \? '#[0-9a-f]{6}' : '#[0-9a-f]{6}', 'line-width': (\d+), 'line-opacity': 0\.65")
casing_dark, _ = literal(FOOTPRINT_MAP, r"'line-color': dark \? '(#[0-9a-f]{6})' : '#[0-9a-f]{6}', 'line-width': \d+, 'line-opacity': 0\.65")
casing_light, _ = literal(FOOTPRINT_MAP, r"'line-color': dark \? '#[0-9a-f]{6}' : '(#[0-9a-f]{6})', 'line-width': \d+, 'line-opacity': 0\.65")
fp_line, fp_line_src = literal(FOOTPRINT_MAP, r"'line-color': \['get', 'color'\], 'line-width': (\d+), 'line-opacity': 0\.8")
replay_base_w, replay_base_src = literal(REPLAY, r"paint: \{ 'line-width': (\d+), 'line-opacity': 0\.75")
base_dark, replay_src = literal(MAP_STYLE, r"base: dark \? '(#[0-9a-f]{6})'")
base_light, _ = literal(MAP_STYLE, r"base: dark \? '#[0-9a-f]{6}' : '(#[0-9a-f]{6})'")
prog_dark, prog_src = literal(MAP_STYLE, r"progress: dark \? '(#[0-9a-f]{6})'")
prog_light, _ = literal(MAP_STYLE, r"progress: dark \? '#[0-9a-f]{6}' : '(#[0-9a-f]{6})'")
palette_src = locate(FOOTPRINT_MAP, "const palette = ['#14785b'")
palette = re.findall(r"#[0-9a-f]{6}", text(FOOTPRINT_MAP).splitlines()[int(palette_src.rsplit(":", 1)[1]) - 1])
match_src = locate(MAP_STYLE, "'match',")
match_line = int(match_src.rsplit(":", 1)[1])
pairs = re.findall(r"'(#[0-9a-f]{6})'", "\n".join(text(MAP_STYLE).splitlines()[match_line : match_line + 14]))
dark_palette = [dict(zip(pairs[0::2], pairs[1::2]))[c] for c in palette]


def style(mode: str) -> dict:
    dark = mode == "dark"
    route = route_dark if dark else route_light
    return {
        "version": 8,
        "name": f"RunNote local ({mode})",
        "metadata": {
            "runnote:description": "Reference only. The Web app builds this style in code (createRouteMapStyle) and adds layers at runtime; external basemaps (OpenFreeMap positron/dark/liberty) are inserted below these layers by basemap-controller.ts and may fail without blocking the route.",
            "runnote:sources": {
                "background": bg_src, "route-color": route_src, "route-width": route_width_src, "route-point-radius": point_src,
                "end-marker": end_src, "footprint-palette-light": palette_src, "footprint-palette-dark": match_src,
                "footprint-line": fp_line_src, "footprint-casing": casing_src, "replay": replay_src, "replay-width": replay_base_src,
            },
            "runnote:markers": {"start": {"label": "起", "color": route, "size": 28, "border": "2px #ffffff", "shape": "circle"},
                                "end": {"label": "终", "color": end_marker, "size": 28, "border": "2px #ffffff", "shape": "circle"}},
            "runnote:footprint-palette": dark_palette if dark else palette,
            "runnote:replay": {"untravelled": base_dark if dark else base_light, "travelled": prog_dark if dark else prog_light},
        },
        "sources": {
            "route": {"type": "geojson", "data": {"type": "FeatureCollection", "features": []}},
            "footprints": {"type": "geojson", "data": {"type": "FeatureCollection", "features": []}},
        },
        "layers": [
            {"id": "background", "type": "background", "paint": {"background-color": bg_dark if dark else bg_light}},
            {"id": "footprint-casing", "type": "line", "source": "footprints", "filter": ["==", "$type", "LineString"],
             "paint": {"line-color": casing_dark if dark else casing_light, "line-width": int(casing_width), "line-opacity": 0.65},
             "layout": {"line-join": "round", "line-cap": "round"}},
            {"id": "footprint-lines", "type": "line", "source": "footprints", "filter": ["==", "$type", "LineString"],
             "paint": {"line-color": ["get", "color"], "line-width": int(fp_line), "line-opacity": 0.8},
             "layout": {"line-join": "round", "line-cap": "round"}},
            {"id": "route-lines", "type": "line", "source": "route", "filter": ["==", "$type", "LineString"],
             "paint": {"line-color": route, "line-width": int(route_width)}, "layout": {"line-join": "round", "line-cap": "round"}},
            {"id": "route-points", "type": "circle", "source": "route", "filter": ["==", "$type", "Point"],
             "paint": {"circle-radius": int(point_radius), "circle-color": route}},
        ],
    }


for mode in ("light", "dark"):
    emit(f"maps/runnote-local-style.{mode}.json", json.dumps(style(mode), ensure_ascii=False, indent=2))


def main() -> int:
    check = "--check" in sys.argv
    drift = []
    for rel, content in FILES.items():
        path = ASSETS / rel
        if check:
            if not path.exists() or path.read_text(encoding="utf-8") != content:
                drift.append(rel)
        else:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(content, encoding="utf-8")
    if check:
        if drift:
            print("assets drifted from source:", ", ".join(drift))
            return 1
        print(f"{len(FILES)} assets match their sources")
        return 0
    print(f"wrote {len(FILES)} files ({len(ICONS)} icons)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
