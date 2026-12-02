#!/usr/bin/env python3
"""Generate Jetpack Compose theme tokens from design/tokens/{tokens.json,themes/*.json}.

    python3 design/tokens/tools/build_android_tokens.py           # regenerate Kotlin files
    python3 design/tokens/tools/build_android_tokens.py --check   # exit 1 on any drift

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
HEADER = (
    "// GENERATED FILE - DO NOT HAND-EDIT.\n"
    "// Source: design/tokens/tokens.json + design/tokens/themes/{light,dark}.json\n"
    "// Regenerate: python3 design/tokens/tools/build_android_tokens.py\n"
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


def parse_dp_token(token: dict) -> float | None:
    ext = token.get("$extensions", {}).get("runnote", {})
    if "dp" in ext and ext["dp"] is not None:
        return float(ext["dp"])
    val = str(token.get("$value", "")).strip()
    m = re.fullmatch(r"(-?[\d.]+)dp", val)
    if m:
        return float(m.group(1))
    return None


def resolve_ref(tokens: dict, ref: str) -> dict:
    m = re.fullmatch(r"\{([a-zA-Z0-9._-]+)\}", ref.strip())
    if not m:
        raise ValueError(f"Expected token reference, got: {ref!r}")
    cur = tokens
    for part in m.group(1).split("."):
        cur = cur[part]
    return cur


def generate_colors(tokens: dict, light: dict, dark: dict) -> str:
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
        HEADER,
        f"package {PACKAGE}",
        "",
        "import androidx.compose.material3.ColorScheme",
        "import androidx.compose.material3.darkColorScheme",
        "import androidx.compose.material3.lightColorScheme",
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

    # Material 3 ColorScheme mapping (dynamicColor is intentionally never used)
    lines.extend(
        [
            "    fun toMaterial3ColorScheme(darkTheme: Boolean): ColorScheme {",
            "        val c = if (darkTheme) Dark else Light",
            "        return if (darkTheme) {",
            "            darkColorScheme(",
            "                primary = c.brandPrimary,",
            "                onPrimary = c.brandOnPrimary,",
            "                primaryContainer = c.brandPrimarySoft,",
            "                onPrimaryContainer = c.textDefault,",
            "                secondary = c.controlAccent,",
            "                onSecondary = c.brandOnPrimary,",
            "                secondaryContainer = c.controlAccentSoft,",
            "                onSecondaryContainer = c.textDefault,",
            "                tertiary = c.receiptMark,",
            "                onTertiary = c.receiptInk,",
            "                background = c.surfaceBackground,",
            "                onBackground = c.textDefault,",
            "                surface = c.surfaceDefault,",
            "                onSurface = c.textDefault,",
            "                surfaceVariant = c.surfaceMuted,",
            "                onSurfaceVariant = c.textMuted,",
            "                surfaceTint = Color.Transparent,",
            "                surfaceContainerLowest = c.surfaceDefault,",
            "                surfaceContainerLow = c.surfacePaper,",
            "                surfaceContainer = c.surfaceWell,",
            "                surfaceContainerHigh = c.surfaceMuted,",
            "                surfaceContainerHighest = c.surfaceDesk,",
            "                outline = c.borderControl,",
            "                outlineVariant = c.borderDefault,",
            "                error = c.statusError,",
            "                onError = c.brandOnPrimary,",
            "                errorContainer = c.statusErrorSoft,",
            "                onErrorContainer = c.statusError,",
            "                scrim = c.overlayScrim,",
            "            )",
            "        } else {",
            "            lightColorScheme(",
            "                primary = c.brandPrimary,",
            "                onPrimary = c.brandOnPrimary,",
            "                primaryContainer = c.brandPrimarySoft,",
            "                onPrimaryContainer = c.textDefault,",
            "                secondary = c.controlAccent,",
            "                onSecondary = c.brandOnPrimary,",
            "                secondaryContainer = c.controlAccentSoft,",
            "                onSecondaryContainer = c.textDefault,",
            "                tertiary = c.receiptMark,",
            "                onTertiary = c.receiptInk,",
            "                background = c.surfaceBackground,",
            "                onBackground = c.textDefault,",
            "                surface = c.surfaceDefault,",
            "                onSurface = c.textDefault,",
            "                surfaceVariant = c.surfaceMuted,",
            "                onSurfaceVariant = c.textMuted,",
            "                surfaceTint = Color.Transparent,",
            "                surfaceContainerLowest = c.surfaceDefault,",
            "                surfaceContainerLow = c.surfacePaper,",
            "                surfaceContainer = c.surfaceWell,",
            "                surfaceContainerHigh = c.surfaceMuted,",
            "                surfaceContainerHighest = c.surfaceDesk,",
            "                outline = c.borderControl,",
            "                outlineVariant = c.borderDefault,",
            "                error = c.statusError,",
            "                onError = c.brandOnPrimary,",
            "                errorContainer = c.statusErrorSoft,",
            "                onErrorContainer = c.statusError,",
            "                scrim = c.overlayScrim,",
            "            )",
            "        }",
            "    }",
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
        HEADER,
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
            "    val Material3Typography: Typography = Typography(",
            "        displayLarge = periodHero,",
            "        displayMedium = figure,",
            "        displaySmall = pageTitle,",
            "        headlineLarge = pageTitle,",
            "        headlineMedium = sectionTitle,",
            "        headlineSmall = cardTitle,",
            "        titleLarge = sectionTitle,",
            "        titleMedium = cardTitle,",
            "        titleSmall = labelSemibold,",
            "        bodyLarge = body,",
            "        bodyMedium = label,",
            "        bodySmall = caption,",
            "        labelLarge = labelSemibold,",
            "        labelMedium = label,",
            "        labelSmall = caption,",
            "    )",
            "}",
            "",
        ]
    )
    return "\n".join(lines)


def generate_shapes(tokens: dict) -> str:
    radii = tokens["radius"]
    lines = [
        HEADER,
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
            "    val Material3Shapes: Shapes = Shapes(",
            "        extraSmall = sheet,",
            "        small = controlEditorial,",
            "        medium = controlEditorial,",
            "        large = header,",
            "        extraLarge = card,",
            "    )",
            "}",
            "",
        ]
    )
    return "\n".join(lines)


def generate_spacing(tokens: dict) -> str:
    lines = [
        HEADER,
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


def generate_xml_colors(light: dict, dark: dict, *, night: bool) -> str:
    mode = dark if night else light
    c = mode["color"]
    lc = light["color"]
    def xml_color(name: str, hex_value: str) -> str:
        return f'    <color name="{name}">{css_hex_to_android_xml(hex_value)}</color>'

    lines = [
        '<?xml version="1.0" encoding="utf-8"?>',
        "<!-- GENERATED FILE - DO NOT HAND-EDIT.",
        "     Source: design/tokens/themes/{light,dark}.json",
        "     Regenerate: python3 design/tokens/tools/build_android_tokens.py -->",
        "<resources>",
        xml_color("runnote_surface_background", c["surface.background"]["value"]),
        xml_color("runnote_brand_logo", c["brand.logo"]["value"]),
        xml_color("runnote_brand_on_logo", c["brand.on-logo"]["value"]),
    ]
    if not night:
        lines.append(xml_color("runnote_launcher_logo_bg", lc["brand.logo"]["value"]))
        lines.append(xml_color("runnote_launcher_logo_fg", lc["brand.on-logo"]["value"]))
    lines.append("</resources>")
    lines.append("")
    return "\n".join(lines)


def build() -> dict[Path, str]:
    tokens = json.loads((TOKENS_DIR / "tokens.json").read_text(encoding="utf-8"))
    light = json.loads((TOKENS_DIR / "themes" / "light.json").read_text(encoding="utf-8"))
    dark = json.loads((TOKENS_DIR / "themes" / "dark.json").read_text(encoding="utf-8"))
    return {
        OUT_DIR / "RunNoteColors.kt": generate_colors(tokens, light, dark),
        OUT_DIR / "RunNoteTypography.kt": generate_typography(tokens),
        OUT_DIR / "RunNoteShapes.kt": generate_shapes(tokens),
        OUT_DIR / "RunNoteSpacing.kt": generate_spacing(tokens),
        RES_DIR / "values" / "runnote_tokens_colors.xml": generate_xml_colors(
            light, dark, night=False
        ),
        RES_DIR / "values-night" / "runnote_tokens_colors.xml": generate_xml_colors(
            light, dark, night=True
        ),
    }


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument(
        "--check",
        action="store_true",
        help="Exit 1 if generated Android token files differ from design/tokens",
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
        print("Android Compose design tokens match design/tokens")
        return 0

    for target, content in generated.items():
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(content, encoding="utf-8")
    names = ", ".join(str(p.relative_to(ROOT)) for p in generated)
    print(f"wrote {names}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
