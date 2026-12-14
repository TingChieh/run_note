#!/usr/bin/env python3
"""Generate Jetpack Compose theme tokens from shared design/tokens + design/tokens/android/.

    python3 design/tokens/tools/build_android_tokens.py           # regenerate Kotlin & XML files
    python3 design/tokens/tools/build_android_tokens.py --check   # validate & exit 1 on any drift

Standard library only. Python >= 3.11.
"""

from __future__ import annotations

import argparse
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
TOKENS_DIR = ROOT / "design" / "tokens"
ANDROID_TOKENS_DIR = TOKENS_DIR / "android"
OUT_DIR = (
    ROOT
    / "android-native"
    / "app"
    / "src"
    / "main"
    / "java"
    / "com"
    / "tingchieh"
    / "runnote"
    / "ui"
    / "theme"
    / "generated"
)
RES_DIR = ROOT / "android-native" / "app" / "src" / "main" / "res"
PACKAGE = "com.tingchieh.runnote.ui.theme.generated"
HEADER_SHARED = (
    "// GENERATED FILE - DO NOT HAND-EDIT.\n"
    "// Source: design/tokens/tokens.json + design/tokens/themes/{light,dark}.json\n"
    "// Regenerate: python3 design/tokens/tools/build_android_tokens.py\n"
)
HEADER_ANDROID = (
    "// GENERATED FILE - DO NOT HAND-EDIT.\n"
    "// Source: design/tokens/android/android.tokens.json + design/tokens/themes/{light,dark}.json\n"
    "// Regenerate: python3 design/tokens/tools/build_android_tokens.py\n"
)

BRAND_M3_ROLES = (
    "primary",
    "onPrimary",
    "primaryContainer",
    "onPrimaryContainer",
    "secondary",
    "onSecondary",
    "secondaryContainer",
    "onSecondaryContainer",
    "tertiary",
    "onTertiary",
    "tertiaryContainer",
    "onTertiaryContainer",
    "background",
    "onBackground",
    "surface",
    "onSurface",
    "surfaceVariant",
    "onSurfaceVariant",
    "surfaceContainerLowest",
    "surfaceContainerLow",
    "surfaceContainer",
    "surfaceContainerHigh",
    "surfaceContainerHighest",
    "outline",
    "outlineVariant",
    "error",
    "onError",
    "errorContainer",
    "onErrorContainer",
    "inverseSurface",
    "inverseOnSurface",
    "inversePrimary",
    "scrim",
)

SURFACE_CONTAINER_ORDER = (
    "surfaceContainerLowest",
    "surfaceContainerLow",
    "surfaceContainer",
    "surfaceContainerHigh",
    "surfaceContainerHighest",
)

# Runtime contrast thresholds matching design/specs/android/material-you.md §4.
RUNTIME_CONTRAST_CHECKS = (
    ("onPrimary", "primary", 4.5),
    ("onPrimaryContainer", "primaryContainer", 4.5),
    ("onSecondaryContainer", "secondaryContainer", 4.5),
    ("onSurface", "surface", 4.5),
    ("onSurfaceVariant", "surface", 4.5),
    ("onSurfaceVariant", "surfaceContainerHighest", 4.5),
    ("primary", "surface", 4.5),
    ("inverseOnSurface", "inverseSurface", 4.5),
    ("outline", "surface", 3.0),
)

SHARED_COLOR_REF_RE = re.compile(
    r"^\{color\.(?:(light|dark)\.)?([a-z0-9-]+\.[a-z0-9-]+)\}$"
)


def to_camel(name: str, *, prefix_numeric: str = "") -> str:
    """Convert dotted/kebab token name to Kotlin camelCase identifier."""
    parts = [p for p in re.split(r"[.\-_/]+", name) if p]
    if not parts:
        raise ValueError(f"Empty token name: {name!r}")
    if parts[0][0].isdigit():
        if not prefix_numeric:
            raise ValueError(f"Numeric token name requires prefix: {name!r}")
        return prefix_numeric + "".join(p[0].upper() + p[1:] for p in parts)
    return parts[0] + "".join(p[0].upper() + p[1:] for p in parts[1:])


def format_float(val: float) -> str:
    """Format a Kotlin numeric literal cleanly (integer without .0 when exact)."""
    f = float(val)
    if f.is_integer():
        return str(int(f))
    return f"{f:.4f}".rstrip("0").rstrip(".")


def format_dp(val: float) -> str:
    return f"{format_float(val)}.dp"


def format_sp(val: float) -> str:
    return f"{format_float(val)}.sp"


def format_f(val: float) -> str:
    f = float(val)
    text = f"{f:.4f}".rstrip("0").rstrip(".")
    return f"{text}f"


def css_hex_to_argb_long(hex_str: str) -> str:
    """Convert CSS #RRGGBB or #RRGGBBAA hex to Kotlin Long literal 0xAARRGGBBL."""
    m = re.fullmatch(r"#([0-9a-fA-F]{6})([0-9a-fA-F]{2})?", hex_str.strip())
    if not m:
        raise ValueError(f"Unsupported colour hex: {hex_str!r}")
    rgb = m.group(1).upper()
    alpha = m.group(2).upper() if m.group(2) else "FF"
    return f"0x{alpha}{rgb}L"


def css_hex_to_rgb(hex_str: str) -> tuple[int, int, int]:
    m = re.fullmatch(r"#([0-9a-fA-F]{6})([0-9a-fA-F]{2})?", hex_str.strip())
    if not m:
        raise ValueError(f"Unsupported colour hex: {hex_str!r}")
    rgb = m.group(1)
    return int(rgb[0:2], 16), int(rgb[2:4], 16), int(rgb[4:6], 16)


def relative_luminance(hex_str: str) -> float:
    """WCAG 2.x relative luminance for an opaque #RRGGBB colour."""
    r, g, b = css_hex_to_rgb(hex_str)

    def linearize(channel: int) -> float:
        s = channel / 255.0
        return s / 12.92 if s <= 0.04045 else ((s + 0.055) / 1.055) ** 2.4

    return 0.2126 * linearize(r) + 0.7152 * linearize(g) + 0.0722 * linearize(b)


def contrast_ratio(fg_hex: str, bg_hex: str) -> float:
    l1 = relative_luminance(fg_hex)
    l2 = relative_luminance(bg_hex)
    lighter, darker = (l1, l2) if l1 >= l2 else (l2, l1)
    return (lighter + 0.05) / (darker + 0.05)


def parse_dp_token(token: dict) -> float | None:
    ext = token.get("$extensions", {}).get("runnote", {})
    if "dp" in ext and ext["dp"] is not None:
        return float(ext["dp"])
    val = str(token.get("$value", "")).strip()
    m = re.fullmatch(r"(-?[\d.]+)dp", val)
    if m:
        return float(m.group(1))
    return None


def parse_sp_str(raw: str, label: str) -> float:
    m = re.fullmatch(r"([0-9]+(?:\.[0-9]+)?)sp", raw.strip())
    if not m:
        raise ValueError(f"{label}: expected sp unit, got {raw!r}")
    return float(m.group(1))


def parse_ms_str(raw: str, label: str) -> int:
    m = re.fullmatch(r"([0-9]+)ms", raw.strip())
    if not m:
        raise ValueError(f"{label}: expected ms unit, got {raw!r}")
    return int(m.group(1))


def resolve_ref(tokens: dict, ref: str) -> dict:
    m = re.fullmatch(r"\{([a-zA-Z0-9._-]+)\}", ref.strip())
    if not m:
        raise ValueError(f"Expected token reference, got: {ref!r}")
    cur = tokens
    for part in m.group(1).split("."):
        cur = cur[part]
    return cur


def resolve_shared_color_ref(
    ref: str,
    *,
    mode: str,
    light_colors: dict[str, dict],
    dark_colors: dict[str, dict],
    label: str,
) -> tuple[str, str]:
    """Resolve an Android color ref strictly against shared themes/{light,dark}.json."""
    m = SHARED_COLOR_REF_RE.fullmatch(ref.strip())
    if not m:
        raise ValueError(
            f"{label}: must reference a shared semantic color ({{color.<group>.<name>}} or "
            f"{{color.{{light|dark}}.<group>.<name>}}), got {ref!r}"
        )
    explicit_mode, semantic_key = m.group(1), m.group(2)
    target_mode = explicit_mode or mode
    table = dark_colors if target_mode == "dark" else light_colors
    if semantic_key not in table:
        raise ValueError(
            f"{label}: shared semantic color {semantic_key!r} not found in themes/{target_mode}.json"
        )
    return table[semantic_key]["value"], f"{target_mode}:{semantic_key}"


def is_graphic_only(entry: dict) -> bool:
    return bool(entry.get("$extensions", {}).get("runnote", {}).get("graphicOnly", False))


def validate_and_resolve_android_tokens(
    tokens: dict,
    light: dict,
    dark: dict,
    android: dict,
    fixtures: dict,
) -> tuple[dict[str, dict[str, str]], dict[str, dict[str, str]]]:
    """Validate android.tokens.json and dynamic-fixtures.json; return resolved brand & fixed maps."""
    errors: list[str] = []

    shared_version = tokens["$extensions"]["runnote"]["version"]
    android_ext = android.get("$extensions", {}).get("runnote", {})
    if android_ext.get("sharedTokensVersion") != shared_version:
        errors.append(
            f"android.tokens.json sharedTokensVersion={android_ext.get('sharedTokensVersion')!r} "
            f"does not match tokens.json version={shared_version!r}"
        )

    light_colors: dict[str, dict] = light["color"]
    dark_colors: dict[str, dict] = dark["color"]

    # 1. Resolve brand roles and check schema completeness
    brand_resolved: dict[str, dict[str, str]] = {"light": {}, "dark": {}}
    brand_raw = android.get("color", {}).get("role", {}).get("brand", {})
    for mode in ("light", "dark"):
        mode_map = brand_raw.get(mode, {})
        missing = [r for r in BRAND_M3_ROLES if r not in mode_map]
        extra = [r for r in mode_map if r not in BRAND_M3_ROLES]
        if missing:
            errors.append(f"color.role.brand.{mode} missing M3 roles: {missing}")
        if extra:
            errors.append(f"color.role.brand.{mode} has unexpected M3 roles: {extra}")
        for role, entry in mode_map.items():
            try:
                hex_val, _ = resolve_shared_color_ref(
                    entry["$value"],
                    mode=mode,
                    light_colors=light_colors,
                    dark_colors=dark_colors,
                    label=f"color.role.brand.{mode}.{role}",
                )
                brand_resolved[mode][role] = hex_val
            except (KeyError, ValueError) as exc:
                errors.append(str(exc))

    # 2. Resolve fixed roles (strictly shared semantic refs only)
    fixed_resolved: dict[str, dict[str, str]] = {"light": {}, "dark": {}}
    fixed_raw = android.get("color", {}).get("fixed", {})
    if set(fixed_raw.get("light", {}).keys()) != set(fixed_raw.get("dark", {}).keys()):
        errors.append("color.fixed.light and color.fixed.dark key sets differ")
    for mode in ("light", "dark"):
        for role, entry in fixed_raw.get(mode, {}).items():
            try:
                hex_val, _ = resolve_shared_color_ref(
                    entry["$value"],
                    mode=mode,
                    light_colors=light_colors,
                    dark_colors=dark_colors,
                    label=f"color.fixed.{mode}.{role}",
                )
                fixed_resolved[mode][role] = hex_val
            except (KeyError, ValueError) as exc:
                errors.append(str(exc))

    if errors:
        raise SystemExit("Android token validation failed:\n  - " + "\n  - ".join(errors))

    # 3. Surface container luminance monotonicity (light strictly descending, dark strictly ascending)
    for mode in ("light", "dark"):
        lums = [
            (role, relative_luminance(brand_resolved[mode][role]))
            for role in SURFACE_CONTAINER_ORDER
        ]
        for (r1, l1), (r2, l2) in zip(lums, lums[1:]):
            if mode == "light" and not (l1 > l2):
                errors.append(
                    f"brand.light monotonicity failed: {r1} ({l1:.4f}) must be lighter than {r2} ({l2:.4f})"
                )
            if mode == "dark" and not (l1 < l2):
                errors.append(
                    f"brand.dark monotonicity failed: {r1} ({l1:.4f}) must be darker than {r2} ({l2:.4f})"
                )

    # 4. Brand scheme WCAG contrast checks
    extra_brand_checks = (
        ("onSecondary", "secondary", 4.5),
        ("onTertiary", "tertiary", 4.5),
        ("onTertiaryContainer", "tertiaryContainer", 4.5),
        ("onBackground", "background", 4.5),
        ("onError", "error", 4.5),
        ("onErrorContainer", "errorContainer", 4.5),
    )
    for mode in ("light", "dark"):
        bm = brand_resolved[mode]
        for fg, bg, minimum in RUNTIME_CONTRAST_CHECKS + extra_brand_checks:
            ratio = contrast_ratio(bm[fg], bm[bg])
            if ratio < minimum:
                errors.append(
                    f"brand.{mode} contrast {fg} ({bm[fg]}) / {bg} ({bm[bg]}) = {ratio:.2f} < {minimum}"
                )
        tert_ratio = contrast_ratio(bm["tertiary"], bm["surface"])
        if tert_ratio < 3.0 and not is_graphic_only(brand_raw[mode]["tertiary"]):
            errors.append(
                f"brand.{mode}.tertiary ({bm['tertiary']}) on surface has contrast {tert_ratio:.2f} < 3.0 "
                "and must declare graphicOnly: true"
            )

    # 5. Fixed color contrast checks (internal pairs + dynamic neutral surface envelope)
    # Light dynamic neutral surfaces span T87 (#dcdcdc) to T100 (#ffffff);
    # Dark dynamic neutral surfaces span T4 (#0c0c0c) to T24 (#3a3a3a).
    neutral_envelopes = {
        "light": ("#dcdcdc", "#ffffff"),
        "dark": ("#0c0c0c", "#3a3a3a"),
    }
    for mode in ("light", "dark"):
        fm = fixed_resolved[mode]
        fr = fixed_raw[mode]
        internal_pairs = (
            ("onBrand", "brand", 4.5),
            ("onDataHighlightContainer", "dataHighlightContainer", 4.5),
            ("onRecording", "recordingSurface", 15.0),
            ("onRecordingPill", "recordingPill", 7.0),
            ("onError", "error", 4.5),
            ("onErrorContainer", "errorContainer", 4.5),
            ("onWarningContainer", "warningContainer", 4.5),
            ("onSuccessContainer", "successContainer", 4.5),
        )
        for fg, bg, minimum in internal_pairs:
            ratio = contrast_ratio(fm[fg], fm[bg])
            if ratio < minimum:
                errors.append(
                    f"fixed.{mode} contrast {fg} ({fm[fg]}) / {bg} ({fm[bg]}) = {ratio:.2f} < {minimum}"
                )

        # Text status colors against dynamic neutral surface range
        for role in ("error", "warning", "success"):
            worst = min(contrast_ratio(fm[role], bg) for bg in neutral_envelopes[mode])
            if worst < 4.5:
                errors.append(
                    f"fixed.{mode}.{role} ({fm[role]}) worst neutral-surface contrast = {worst:.2f} < 4.5"
                )

        # Graphical data colors against dynamic neutral surface range
        for role in (
            "dataPrimary",
            "mapRoute",
            "mapFootprintRoute1",
            "mapFootprintRoute2",
            "mapFootprintRoute3",
            "mapFootprintRoute4",
            "mapFootprintRoute5",
            "mapFootprintRoute6",
        ):
            worst = min(contrast_ratio(fm[role], bg) for bg in neutral_envelopes[mode])
            if worst < 3.0:
                errors.append(
                    f"fixed.{mode}.{role} ({fm[role]}) worst neutral-surface contrast = {worst:.2f} < 3.0"
                )

        # Graphic-only highlight roles must be explicitly marked when < 3.0 against worst neutral surface
        for role in ("dataHighlight", "chartPeak", "recordingLive"):
            if role in fm:
                worst = min(contrast_ratio(fm[role], bg) for bg in neutral_envelopes[mode])
                if worst < 3.0 and not is_graphic_only(fr[role]):
                    errors.append(
                        f"fixed.{mode}.{role} ({fm[role]}) worst contrast {worst:.2f} < 3.0 "
                        "and must declare graphicOnly: true"
                    )

    # 6. Typography and dimension invariants
    touch_min = parse_dp_token(android["size"]["touchMin"])
    touch_gap = parse_dp_token(android["size"]["touchGapMin"])
    if touch_min is None or touch_min < 48:
        errors.append(f"size.touchMin must be >= 48dp, got {touch_min}")
    if touch_gap is None or touch_gap < 8:
        errors.append(f"size.touchGapMin must be >= 8dp, got {touch_gap}")

    for role, spec in android["typography"]["role"].items():
        fs = parse_sp_str(spec["fontSize"], f"typography.role.{role}.fontSize")
        lh = parse_sp_str(spec["lineHeight"], f"typography.role.{role}.lineHeight")
        if fs < 12:
            errors.append(f"typography.role.{role}.fontSize={fs}sp is below minimum 12sp")
        if lh < fs:
            errors.append(f"typography.role.{role}.lineHeight={lh}sp < fontSize={fs}sp")

    # 7. Validate dynamic-fixtures.json (valid palettes pass runtime gates + monotonicity; invalid fail)
    palettes = fixtures.get("palettes", {})
    if not palettes:
        errors.append("dynamic-fixtures.json has no palettes")
    for pal_name, pal in palettes.items():
        expected_valid = bool(pal.get("expectedValid", True))
        for mode in ("light", "dark"):
            pm = pal.get(mode, {})
            missing = [r for r in BRAND_M3_ROLES if r not in pm]
            if missing:
                errors.append(f"dynamic-fixtures.{pal_name}.{mode} missing roles: {missing}")
                continue
            failed_checks = []
            for fg, bg, minimum in RUNTIME_CONTRAST_CHECKS:
                ratio = contrast_ratio(pm[fg], pm[bg])
                if ratio < minimum:
                    failed_checks.append(f"{fg}/{bg}={ratio:.2f}<{minimum}")
            if expected_valid and failed_checks:
                errors.append(
                    f"dynamic-fixtures.{pal_name}.{mode} expected valid but failed: {', '.join(failed_checks)}"
                )
            if not expected_valid and not failed_checks:
                errors.append(
                    f"dynamic-fixtures.{pal_name}.{mode} expected invalid but passed all runtime contrast checks"
                )
            if expected_valid:
                lums = [(r, relative_luminance(pm[r])) for r in SURFACE_CONTAINER_ORDER]
                for (r1, l1), (r2, l2) in zip(lums, lums[1:]):
                    if mode == "light" and not (l1 > l2):
                        errors.append(
                            f"dynamic-fixtures.{pal_name}.light monotonicity failed: {r1} vs {r2}"
                        )
                    if mode == "dark" and not (l1 < l2):
                        errors.append(
                            f"dynamic-fixtures.{pal_name}.dark monotonicity failed: {r1} vs {r2}"
                        )

    if errors:
        raise SystemExit("Android token validation failed:\n  - " + "\n  - ".join(errors))

    return brand_resolved, fixed_resolved


def generate_brand_scheme(
    tokens: dict,
    android: dict,
    brand_resolved: dict[str, dict[str, str]],
) -> str:
    android_version = android["$extensions"]["runnote"]["version"]
    shared_version = tokens["$extensions"]["runnote"]["version"]

    lines = [
        HEADER_ANDROID,
        f"package {PACKAGE}",
        "",
        "import androidx.compose.material3.ColorScheme",
        "import androidx.compose.material3.darkColorScheme",
        "import androidx.compose.material3.lightColorScheme",
        "import androidx.compose.ui.graphics.Color",
        "",
        f'const val RUNNOTE_ANDROID_TOKENS_VERSION: String = "{android_version}"',
        f'const val RUNNOTE_SHARED_TOKENS_VERSION: String = "{shared_version}"',
        "",
        "/**",
        " * Normative RunNote brand Material 3 color schemes (light and dark).",
        " * Used on Android 11 and below, when system dynamic color is turned off,",
        " * or as full fallback when a dynamic scheme fails runtime contrast validation.",
        " */",
        "object RunNoteBrandScheme {",
    ]

    for mode_key, prop_name, fn_name in (
        ("light", "Light", "lightColorScheme"),
        ("dark", "Dark", "darkColorScheme"),
    ):
        bm = brand_resolved[mode_key]
        lines.append(f"    val {prop_name}: ColorScheme = {fn_name}(")
        for role in BRAND_M3_ROLES:
            argb = css_hex_to_argb_long(bm[role])
            lines.append(f"        {role} = Color({argb}), // {bm[role]}")
        lines.append("        surfaceTint = Color.Transparent,")
        lines.append("    )")
        lines.append("")

    lines.extend(
        [
            "    fun colorScheme(darkTheme: Boolean): ColorScheme =",
            "        if (darkTheme) Dark else Light",
            "",
            "    fun roleMap(darkTheme: Boolean): Map<String, Color> {",
            "        val s = colorScheme(darkTheme)",
            "        return mapOf(",
        ]
    )
    for role in BRAND_M3_ROLES:
        lines.append(f'            "{role}" to s.{role},')
    lines.extend(
        [
            "        )",
            "    }",
            "}",
            "",
        ]
    )
    return "\n".join(lines)


def generate_fixed_colors(
    fixed_resolved: dict[str, dict[str, str]],
) -> str:
    keys = list(fixed_resolved["light"].keys())
    lines = [
        HEADER_ANDROID,
        f"package {PACKAGE}",
        "",
        "import androidx.compose.runtime.Immutable",
        "import androidx.compose.ui.graphics.Color",
        "",
        "/**",
        " * Fixed Android extension colors that never follow Material You wallpaper extraction.",
        " * Covers brand mark, chart/data series & peak yellow, recording safety surface & yellow",
        " * live pill, semantic status, map/footprints/heatmap, and health/sleep indicators.",
        " */",
        "@Immutable",
        "data class RunNoteFixedColors(",
    ]
    for key in keys:
        lines.append(f"    val {key}: Color,")
    lines.append(") {")
    lines.append("    fun toTokenMap(): Map<String, Color> = mapOf(")
    for key in keys:
        lines.append(f'        "{key}" to {key},')
    lines.append("    )")
    lines.append("}")
    lines.append("")
    lines.append("object RunNoteFixedColorSchemes {")
    for mode_key, prop_name in (("light", "Light"), ("dark", "Dark")):
        fm = fixed_resolved[mode_key]
        lines.append(f"    val {prop_name}: RunNoteFixedColors = RunNoteFixedColors(")
        for key in keys:
            argb = css_hex_to_argb_long(fm[key])
            lines.append(f"        {key} = Color({argb}), // {fm[key]}")
        lines.append("    )")
        lines.append("")
    lines.extend(
        [
            "    fun forTheme(darkTheme: Boolean): RunNoteFixedColors =",
            "        if (darkTheme) Dark else Light",
            "}",
            "",
        ]
    )
    return "\n".join(lines)


def android_letter_spacing_expr(raw: str) -> str:
    val = raw.strip()
    if val == "0":
        return "0.sp"
    m = re.fullmatch(r"(-?[\d.]+)em", val)
    if m:
        return f"({format_float(float(m.group(1)))}).em"
    raise ValueError(f"Unsupported Android letterSpacing: {val!r}")


def generate_android_typography(android: dict) -> str:
    typo = android["typography"]
    max_scale = float(typo["metricMaxFontScale"])
    roles = typo["role"]

    lines = [
        HEADER_ANDROID,
        f"package {PACKAGE}",
        "",
        "import androidx.compose.material3.Typography",
        "import androidx.compose.ui.text.TextStyle",
        "import androidx.compose.ui.text.font.FontFamily",
        "import androidx.compose.ui.text.font.FontWeight",
        "import androidx.compose.ui.unit.em",
        "import androidx.compose.ui.unit.sp",
        "",
        "object RunNoteAndroidTypography {",
        f"    const val METRIC_MAX_FONT_SCALE: Float = {format_f(max_scale)}",
        "",
    ]

    for role, spec in roles.items():
        fs = parse_sp_str(spec["fontSize"], f"typography.role.{role}.fontSize")
        lh = parse_sp_str(spec["lineHeight"], f"typography.role.{role}.lineHeight")
        fw = int(spec["fontWeight"])
        ls = android_letter_spacing_expr(spec.get("letterSpacing", "0"))
        tabular = bool(spec.get("tabular", False))

        lines.append(f"    val {role}: TextStyle = TextStyle(")
        lines.append("        fontFamily = FontFamily.SansSerif,")
        lines.append(f"        fontSize = {format_sp(fs)},")
        lines.append(f"        fontWeight = FontWeight({fw}),")
        lines.append(f"        lineHeight = {format_sp(lh)},")
        lines.append(f"        letterSpacing = {ls},")
        if tabular:
            lines.append('        fontFeatureSettings = "tnum",')
        lines.append("    )")

    lines.extend(
        [
            "",
            "    val Material3Typography: Typography = Typography(",
            "        displayLarge = metricHeroExpanded,",
            "        displayMedium = metricHero,",
            "        displaySmall = displaySmall,",
            "        headlineLarge = headlineLarge,",
            "        headlineMedium = headlineSmall,",
            "        headlineSmall = headlineSmall,",
            "        titleLarge = titleLarge,",
            "        titleMedium = titleMedium,",
            "        titleSmall = titleSmall,",
            "        bodyLarge = bodyLarge,",
            "        bodyMedium = bodyMedium,",
            "        bodySmall = bodySmall,",
            "        labelLarge = labelLarge,",
            "        labelMedium = labelMedium,",
            "        labelSmall = labelSmall,",
            "    )",
            "}",
            "",
        ]
    )
    return "\n".join(lines)


def generate_android_shapes(android: dict) -> str:
    shapes = android["shape"]
    lines = [
        HEADER_ANDROID,
        f"package {PACKAGE}",
        "",
        "import androidx.compose.foundation.shape.CircleShape",
        "import androidx.compose.foundation.shape.RoundedCornerShape",
        "import androidx.compose.material3.Shapes",
        "import androidx.compose.ui.unit.Dp",
        "import androidx.compose.ui.unit.dp",
        "",
        "object RunNoteAndroidRadius {",
    ]
    dp_keys: list[str] = []
    for key, tok in shapes.items():
        raw = str(tok["$value"]).strip()
        if raw.endswith("dp"):
            dp_val = parse_dp_token(tok)
            if dp_val is None:
                raise ValueError(f"Cannot parse shape.{key}: {raw!r}")
            dp_keys.append(key)
            lines.append(f"    val {key}: Dp = {format_dp(dp_val)}")
    lines.append("}")
    lines.append("")
    lines.append("object RunNoteAndroidShapes {")
    for key in dp_keys:
        lines.append(
            f"    val {key}: RoundedCornerShape = RoundedCornerShape(RunNoteAndroidRadius.{key})"
        )
    lines.extend(
        [
            "    val full: RoundedCornerShape = CircleShape",
            "    val bottomSheetTop: RoundedCornerShape = RoundedCornerShape(",
            "        topStart = RunNoteAndroidRadius.large,",
            "        topEnd = RunNoteAndroidRadius.large,",
            "    )",
            "",
            "    val Material3Shapes: Shapes = Shapes(",
            "        extraSmall = extraSmall,",
            "        small = small,",
            "        medium = medium,",
            "        large = large,",
            "        extraLarge = extraLarge,",
            "    )",
            "}",
            "",
        ]
    )
    return "\n".join(lines)


def generate_android_dimens(android: dict) -> str:
    lines = [
        HEADER_ANDROID,
        f"package {PACKAGE}",
        "",
        "import androidx.compose.ui.unit.Dp",
        "import androidx.compose.ui.unit.dp",
        "",
        "object RunNoteAndroidSpacing {",
    ]
    for key, tok in android["space"].items():
        dp_val = parse_dp_token(tok)
        if dp_val is None:
            raise ValueError(f"Cannot parse space.{key}")
        lines.append(f"    val {key}: Dp = {format_dp(dp_val)}")
    lines.append("}")
    lines.append("")

    lines.append("object RunNoteDimens {")
    for key, tok in android["size"].items():
        dp_val = parse_dp_token(tok)
        if dp_val is None:
            raise ValueError(f"Cannot parse size.{key}")
        lines.append(f"    val {key}: Dp = {format_dp(dp_val)}")
    lines.append("}")
    lines.append("")

    lines.append("object RunNoteAndroidElevation {")
    for key, tok in android["elevation"].items():
        dp_val = parse_dp_token(tok)
        if dp_val is None:
            raise ValueError(f"Cannot parse elevation.{key}")
        lines.append(f"    val {key}: Dp = {format_dp(dp_val)}")
    lines.append("}")
    lines.append("")
    return "\n".join(lines)


def generate_android_motion(android: dict) -> str:
    motion = android["motion"]
    lines = [
        HEADER_ANDROID,
        f"package {PACKAGE}",
        "",
        "object RunNoteMotion {",
    ]
    for key, tok in motion["durationMs"].items():
        ms = parse_ms_str(tok["$value"], f"motion.durationMs.{key}")
        lines.append(f"    const val {key}Ms: Int = {ms}")
    for key, spec in motion["spring"].items():
        lines.append(f"    const val {key}DampingRatio: Float = {format_f(spec['dampingRatio'])}")
        lines.append(f"    const val {key}Stiffness: Float = {format_f(spec['stiffness'])}")
    lines.append("}")
    lines.append("")
    return "\n".join(lines)


def generate_android_glass(android: dict) -> str:
    glass = android["glass"]
    lines = [
        HEADER_ANDROID,
        f"package {PACKAGE}",
        "",
        "/** Optical constants for RunNote Android Liquid Glass surfaces and lenses. */",
        "object RunNoteGlassTokens {",
    ]
    for key, tok in glass.items():
        lines.append(f"    const val {key}: Float = {format_f(tok['$value'])}")
    lines.append("}")
    lines.append("")
    return "\n".join(lines)


def generate_colors(tokens: dict, light: dict, dark: dict) -> str:
    """Generate shared semantic color table (preserved for Phase B transition compatibility)."""
    version = tokens["$extensions"]["runnote"]["version"]
    baseline = tokens["$extensions"]["runnote"]["baseline"]
    expected_count = tokens["$extensions"]["runnote"]["counts"]["color"]

    light_colors: dict[str, dict] = light["color"]
    dark_colors: dict[str, dict] = dark["color"]

    if light.get("version") != version or dark.get("version") != version:
        raise SystemExit("themes/*.json version does not match tokens.json")
    if set(light_colors.keys()) != set(dark_colors.keys()):
        raise SystemExit("themes/light.json and themes/dark.json color keys differ")
    if len(light_colors) != expected_count:
        raise SystemExit(
            f"Expected {expected_count} semantic colors, found {len(light_colors)}"
        )

    keys = sorted(light_colors.keys())
    props: list[tuple[str, str]] = []
    seen_props: set[str] = set()
    for key in keys:
        prop = to_camel(key)
        if prop in seen_props:
            raise SystemExit(f"Duplicate Kotlin property name {prop!r} for token {key!r}")
        seen_props.add(prop)
        props.append((key, prop))

    lines = [
        HEADER_SHARED,
        f"package {PACKAGE}",
        "",
        "import androidx.compose.material3.ColorScheme",
        "import androidx.compose.runtime.Immutable",
        "import androidx.compose.ui.graphics.Color",
        "",
        f'const val RUNNOTE_TOKENS_VERSION: String = "{version}"',
        f'const val RUNNOTE_TOKENS_BASELINE: String = "{baseline}"',
        f"const val RUNNOTE_SEMANTIC_COLOR_COUNT: Int = {len(keys)}",
        "",
        "@Immutable",
        "class RunNoteColorScheme internal constructor(",
        "    private val argbValues: LongArray,",
        ") {",
    ]
    for idx, (key, prop) in enumerate(props):
        lines.append(f"    val {prop}: Color get() = Color(argbValues[{idx}]) // {key}")
    lines.append("")
    lines.append("    fun toTokenMap(): Map<String, Color> = mapOf(")
    for key, prop in props:
        lines.append(f'        "{key}" to {prop},')
    lines.append("    )")
    lines.append("")
    lines.append("    override fun equals(other: Any?): Boolean =")
    lines.append(
        "        this === other || (other is RunNoteColorScheme && "
        "argbValues.contentEquals(other.argbValues))"
    )
    lines.append("")
    lines.append("    override fun hashCode(): Int = argbValues.contentHashCode()")
    lines.append("}")
    lines.append("")
    lines.append("object RunNoteColors {")

    for mode_name, source in (("Light", light_colors), ("Dark", dark_colors)):
        lines.append(f"    val {mode_name}: RunNoteColorScheme = RunNoteColorScheme(")
        lines.append("        longArrayOf(")
        for key, prop in props:
            argb_lit = css_hex_to_argb_long(source[key]["value"])
            lines.append(f"            {argb_lit}, // {key} ({prop}): {source[key]['value']}")
        lines.append("        ),")
        lines.append("    )")
        lines.append("")

    lines.extend(
        [
            "    fun toMaterial3ColorScheme(darkTheme: Boolean): ColorScheme =",
            "        RunNoteBrandScheme.colorScheme(darkTheme = darkTheme)",
            "}",
            "",
        ]
    )
    return "\n".join(lines)


def letter_spacing_expr(token: dict) -> str:
    val = str(token["$value"]).strip()
    if val == "0":
        return "0.sp"
    m = re.fullmatch(r"(-?[\d.]+)em", val)
    if m:
        return f"({format_float(float(m.group(1)))}).em"
    raise ValueError(f"Unsupported letterSpacing token value: {val!r}")


def font_family_expr(ref: str) -> str:
    if ref == "{typography.family.mono}":
        return "FontFamily.Monospace"
    if ref == "{typography.family.body}":
        return "FontFamily.SansSerif"
    raise ValueError(f"Unsupported fontFamily ref: {ref!r}")


def resolve_size_sp(token: dict) -> float:
    ext = token.get("$extensions", {}).get("runnote", {})
    if ext.get("sp") is not None:
        return float(ext["sp"])
    compose = ext.get("compose", {})
    if compose.get("minSp") is not None:
        return float(compose["minSp"])
    if compose.get("maxSp") is not None:
        return float(compose["maxSp"])
    raise ValueError(f"Cannot resolve sp for typography size token: {token}")


def generate_typography(tokens: dict) -> str:
    typo = tokens["typography"]
    lines = [
        HEADER_SHARED,
        f"package {PACKAGE}",
        "",
        "import androidx.compose.material3.Typography",
        "import androidx.compose.ui.text.TextStyle",
        "import androidx.compose.ui.text.font.FontFamily",
        "import androidx.compose.ui.text.font.FontWeight",
        "import androidx.compose.ui.unit.TextUnit",
        "import androidx.compose.ui.unit.em",
        "import androidx.compose.ui.unit.sp",
        "",
        "object RunNoteFontSizes {",
    ]

    for key, tok in typo["size"].items():
        ext = tok.get("$extensions", {}).get("runnote", {})
        prop = to_camel(key)
        if ext.get("sp") is not None:
            lines.append(f"    val {prop}: TextUnit = {format_sp(ext['sp'])}")
        else:
            compose = ext.get("compose", {})
            if compose.get("minSp") is not None:
                lines.append(f"    val {prop}Min: TextUnit = {format_sp(compose['minSp'])}")
            if compose.get("maxSp") is not None:
                lines.append(f"    val {prop}Max: TextUnit = {format_sp(compose['maxSp'])}")
    lines.append("}")
    lines.append("")

    lines.append("object RunNoteFontWeights {")
    for key, tok in typo["weight"].items():
        prop = to_camel(key)
        lines.append(f"    val {prop}: FontWeight = FontWeight({int(tok['$value'])})")
    lines.append("}")
    lines.append("")

    lines.append("object RunNoteLineHeights {")
    for key, tok in typo["line-height"].items():
        prop = to_camel(key)
        lines.append(f"    const val {prop}: Float = {format_f(tok['$value'])}")
    lines.append("}")
    lines.append("")

    lines.append("object RunNoteLetterSpacings {")
    for key, tok in typo["letter-spacing"].items():
        prop = to_camel(key)
        lines.append(f"    val {prop}: TextUnit = {letter_spacing_expr(tok)}")
    lines.append("}")
    lines.append("")

    lines.append("object RunNoteTypography {")
    for key, tok in typo["role"].items():
        prop = to_camel(key)
        val = tok["$value"]
        family = font_family_expr(val["fontFamily"])
        size_tok = resolve_ref(tokens, val["fontSize"])
        weight_tok = resolve_ref(tokens, val["fontWeight"])
        lh_tok = resolve_ref(tokens, val["lineHeight"])
        ls_tok = resolve_ref(tokens, val["letterSpacing"])
        size_sp = resolve_size_sp(size_tok)
        lh_mult = float(lh_tok["$value"])
        line_height_sp = round(size_sp * lh_mult, 4)
        font_feature = tok.get("$extensions", {}).get("runnote", {}).get("fontFeature")

        lines.append(f"    val {prop}: TextStyle = TextStyle(")
        lines.append(f"        fontFamily = {family},")
        lines.append(f"        fontSize = {format_sp(size_sp)},")
        lines.append(f"        fontWeight = FontWeight({int(weight_tok['$value'])}),")
        lines.append(f"        lineHeight = {format_sp(line_height_sp)},")
        lines.append(f"        letterSpacing = {letter_spacing_expr(ls_tok)},")
        if font_feature:
            lines.append(f'        fontFeatureSettings = "{font_feature}",')
        lines.append("    )")

    lines.extend(
        [
            (
                "    val labelSemibold: TextStyle = "
                "label.copy(fontWeight = RunNoteFontWeights.semibold)"
            ),
            "",
            "    val Material3Typography: Typography = RunNoteAndroidTypography.Material3Typography",
            "}",
            "",
        ]
    )
    return "\n".join(lines)


def generate_shapes(tokens: dict) -> str:
    radii = tokens["radius"]
    lines = [
        HEADER_SHARED,
        f"package {PACKAGE}",
        "",
        "import androidx.compose.foundation.shape.RoundedCornerShape",
        "import androidx.compose.material3.Shapes",
        "import androidx.compose.ui.unit.Dp",
        "import androidx.compose.ui.unit.dp",
        "",
        "object RunNoteRadius {",
    ]
    props: list[tuple[str, str]] = []
    for key, tok in radii.items():
        dp_val = parse_dp_token(tok)
        if dp_val is None:
            raise ValueError(f"Cannot resolve dp for radius.{key}")
        prop = to_camel(key)
        props.append((key, prop))
        lines.append(f"    val {prop}: Dp = {format_dp(dp_val)}")
    lines.append("}")
    lines.append("")

    lines.append("object RunNoteShapes {")
    for _, prop in props:
        lines.append(
            f"    val {prop}: RoundedCornerShape = RoundedCornerShape(RunNoteRadius.{prop})"
        )
    lines.extend(
        [
            "    val receiptSheetTop: RoundedCornerShape = RoundedCornerShape(",
            "        topStart = RunNoteRadius.receiptSheet,",
            "        topEnd = RunNoteRadius.receiptSheet,",
            "    )",
            "    val headerTop: RoundedCornerShape = RoundedCornerShape(",
            "        topStart = RunNoteRadius.header,",
            "        topEnd = RunNoteRadius.header,",
            "    )",
            "",
            "    val Material3Shapes: Shapes = RunNoteAndroidShapes.Material3Shapes",
            "}",
            "",
        ]
    )
    return "\n".join(lines)


def generate_spacing(tokens: dict) -> str:
    lines = [
        HEADER_SHARED,
        f"package {PACKAGE}",
        "",
        "import androidx.compose.ui.unit.Dp",
        "import androidx.compose.ui.unit.dp",
        "",
        "object RunNoteSpacing {",
    ]
    for key, tok in tokens["spacing"].items():
        prop = to_camel(key, prefix_numeric="space")
        dp_val = parse_dp_token(tok)
        if dp_val is not None:
            lines.append(f"    val {prop}: Dp = {format_dp(dp_val)}")
        else:
            compose = tok.get("$extensions", {}).get("runnote", {}).get("compose", {})
            if compose.get("minDp") is not None:
                lines.append(f"    val {prop}Min: Dp = {format_dp(compose['minDp'])}")
            if compose.get("maxDp") is not None:
                lines.append(f"    val {prop}Max: Dp = {format_dp(compose['maxDp'])}")
    lines.append("}")
    lines.append("")

    lines.append("object RunNoteLayout {")
    for key, tok in tokens["layout"].items():
        prop = to_camel(key)
        tok_type = tok.get("$type")
        if tok_type == "dimension":
            dp_val = parse_dp_token(tok)
            if dp_val is not None:
                lines.append(f"    val {prop}: Dp = {format_dp(dp_val)}")
        elif tok_type == "number":
            lines.append(f"    const val {prop}: Int = {int(tok['$value'])}")
    lines.append("}")
    lines.append("")

    lines.append("object RunNoteBorders {")
    for key, tok in tokens["border"].items():
        prop = to_camel(key)
        dp_val = parse_dp_token(tok)
        if dp_val is None:
            raise ValueError(f"Cannot resolve dp for border.{key}")
        lines.append(f"    val {prop}: Dp = {format_dp(dp_val)}")
    lines.append("}")
    lines.append("")

    lines.append("object RunNoteTouchTargets {")
    for key, tok in tokens["touch-target"].items():
        prop = to_camel(key)
        dp_val = parse_dp_token(tok)
        if dp_val is None:
            raise ValueError(f"Cannot resolve dp for touch-target.{key}")
        lines.append(f"    val {prop}: Dp = {format_dp(dp_val)}")
    lines.append("}")
    lines.append("")

    lines.append("object RunNoteOpacity {")
    for key, tok in tokens["opacity"].items():
        prop = to_camel(key)
        lines.append(f"    const val {prop}: Float = {format_f(tok['$value'])}")
    lines.append("}")
    lines.append("")

    lines.append("object RunNoteIconSizes {")
    for key, tok in tokens["icon"]["size"].items():
        prop = to_camel(key)
        dp_val = parse_dp_token(tok)
        if dp_val is None:
            raise ValueError(f"Cannot resolve dp for icon.size.{key}")
        lines.append(f"    val {prop}: Dp = {format_dp(dp_val)}")
    for key, tok in tokens["icon"]["stroke"].items():
        prop = "stroke" + key[0].upper() + to_camel(key)[1:]
        lines.append(f"    const val {prop}: Float = {format_f(tok['$value'])}")
    lines.append("}")
    lines.append("")

    lines.append("object RunNoteElevation {")
    if "level-0" in tokens["elevation"]:
        lines.append("    val level0: Dp = 0.dp")
    lines.append("}")
    lines.append("")
    return "\n".join(lines)


def css_hex_to_android_xml(hex_str: str) -> str:
    """Convert CSS #RRGGBB or #RRGGBBAA hex to Android XML #RRGGBB or #AARRGGBB."""
    m = re.fullmatch(r"#([0-9a-fA-F]{6})([0-9a-fA-F]{2})?", hex_str.strip())
    if not m:
        raise ValueError(f"Unsupported colour hex: {hex_str!r}")
    rgb = m.group(1).upper()
    if m.group(2):
        return f"#{m.group(2).upper()}{rgb}"
    return f"#{rgb}"


def generate_xml_colors(
    brand_resolved: dict[str, dict[str, str]],
    fixed_resolved: dict[str, dict[str, str]],
    *,
    night: bool,
) -> str:
    mode = "dark" if night else "light"
    bm = brand_resolved[mode]
    fm = fixed_resolved[mode]
    lfm = fixed_resolved["light"]

    def xml_color(name: str, hex_value: str) -> str:
        return f'    <color name="{name}">{css_hex_to_android_xml(hex_value)}</color>'

    lines = [
        '<?xml version="1.0" encoding="utf-8"?>',
        "<!-- GENERATED FILE - DO NOT HAND-EDIT.",
        "     Source: design/tokens/android/android.tokens.json + design/tokens/themes/{light,dark}.json",
        "     Regenerate: python3 design/tokens/tools/build_android_tokens.py -->",
        "<resources>",
        xml_color("runnote_surface_background", bm["surface"]),
        xml_color("runnote_brand_logo", fm["brandLogo"]),
        xml_color("runnote_brand_on_logo", fm["brandOnLogo"]),
    ]
    if not night:
        lines.append(xml_color("runnote_launcher_logo_bg", lfm["brandLogo"]))
        lines.append(xml_color("runnote_launcher_logo_fg", lfm["brandOnLogo"]))
    lines.append("</resources>")
    lines.append("")
    return "\n".join(lines)


def build() -> dict[Path, str]:
    tokens = json.loads((TOKENS_DIR / "tokens.json").read_text(encoding="utf-8"))
    light = json.loads((TOKENS_DIR / "themes" / "light.json").read_text(encoding="utf-8"))
    dark = json.loads((TOKENS_DIR / "themes" / "dark.json").read_text(encoding="utf-8"))
    android = json.loads((ANDROID_TOKENS_DIR / "android.tokens.json").read_text(encoding="utf-8"))
    fixtures = json.loads(
        (ANDROID_TOKENS_DIR / "dynamic-fixtures.json").read_text(encoding="utf-8")
    )

    brand_resolved, fixed_resolved = validate_and_resolve_android_tokens(
        tokens, light, dark, android, fixtures
    )

    return {
        OUT_DIR / "RunNoteBrandScheme.kt": generate_brand_scheme(tokens, android, brand_resolved),
        OUT_DIR / "RunNoteFixedColors.kt": generate_fixed_colors(fixed_resolved),
        OUT_DIR / "RunNoteAndroidTypography.kt": generate_android_typography(android),
        OUT_DIR / "RunNoteAndroidShapes.kt": generate_android_shapes(android),
        OUT_DIR / "RunNoteDimens.kt": generate_android_dimens(android),
        OUT_DIR / "RunNoteMotion.kt": generate_android_motion(android),
        OUT_DIR / "RunNoteGlassTokens.kt": generate_android_glass(android),
        OUT_DIR / "RunNoteColors.kt": generate_colors(tokens, light, dark),
        OUT_DIR / "RunNoteTypography.kt": generate_typography(tokens),
        OUT_DIR / "RunNoteShapes.kt": generate_shapes(tokens),
        OUT_DIR / "RunNoteSpacing.kt": generate_spacing(tokens),
        RES_DIR / "values" / "runnote_tokens_colors.xml": generate_xml_colors(
            brand_resolved, fixed_resolved, night=False
        ),
        RES_DIR / "values-night" / "runnote_tokens_colors.xml": generate_xml_colors(
            brand_resolved, fixed_resolved, night=True
        ),
    }


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument(
        "--check",
        action="store_true",
        help="Validate Android tokens and exit 1 if generated files differ from design/tokens",
    )
    args = parser.parse_args(argv)

    generated = build()
    if args.check:
        stale: list[str] = []
        for target, expected in generated.items():
            if not target.exists() or target.read_text(encoding="utf-8") != expected:
                stale.append(str(target.relative_to(ROOT)))
        if stale:
            print(
                "Android Compose design tokens are out of date:\n  "
                + "\n  ".join(stale)
                + "\nrun: python3 design/tokens/tools/build_android_tokens.py",
                file=sys.stderr,
            )
            return 1
        print("Android Compose design tokens match design/tokens and pass validation")
        return 0

    for target, content in generated.items():
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(content, encoding="utf-8")
    names = ", ".join(str(p.relative_to(ROOT)) for p in generated)
    print(f"wrote {names}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
