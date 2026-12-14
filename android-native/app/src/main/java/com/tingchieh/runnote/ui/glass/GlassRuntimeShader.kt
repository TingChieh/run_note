package com.tingchieh.runnote.ui.glass

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect

/**
 * AGSL optical Liquid Glass shader (API 33+), porting RunNote Web's Snell's-law lens physics
 * (`frontend/src/lib/vendor/liquidglass/liquid-glass.js`) directly to the Android GPU:
 *
 * 1. Analytical rounded-box SDF and exact outward surface normal (zero corner aliasing).
 * 2. Squircle dome height profile `h(s) = (1 - (1 - s)^k)^(1/k)` with Snell's law refraction
 *    `tan(theta - asin(sin(theta) / ior))` bending pixels inward across the perimeter bezel plus
 *    a gentle interior convex lens magnification so scrolled cards & maps visibly curve through glass.
 * 3. Per-channel RGB chromatic dispersion along the curved bezel (`R < G < B` bend).
 * 4. Directional `-120°` double-rim specular light (`facing > 0 ? facing : -0.45 * facing`) plus
 *    a whisper-thin inner glass thickness shadow so bright glass rims pop even over white warm paper.
 */
private const val LIQUID_GLASS_AGSL = """
    uniform shader backdrop;
    uniform float2 resolution;
    uniform float cornerRadius;
    uniform float bezelWidth;
    uniform float refractionPx;
    uniform float magnification;
    uniform float chroma;
    uniform float saturation;
    uniform float specular;
    uniform float specularWidth;
    uniform float lightShift;
    uniform float isDark;

    float sdRoundedBox(float2 p, float2 b, float r) {
        float2 q = abs(p) - b + float2(r);
        return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
    }

    float2 exactOutwardNormal(float2 p, float2 b, float r) {
        float2 ap = abs(p);
        float2 q = ap - b + float2(r);
        float2 n;
        if (q.x > 0.0 && q.y > 0.0) {
            n = normalize(q);
        } else if (q.x > q.y) {
            n = float2(1.0, 0.0);
        } else {
            n = float2(0.0, 1.0);
        }
        return n * float2(p.x < 0.0 ? -1.0 : 1.0, p.y < 0.0 ? -1.0 : 1.0);
    }

    // Snell's-law curved bezel profile (k = 3.0, ior = 1.52) matching RunNote Web liquid-glass.js.
    float snellBend(float s) {
        if (s >= 1.0) return 0.0;
        const float k = 3.0;
        const float nIor = 1.52;
        float u = clamp(1.0 - s, 0.002, 0.992);
        float a = pow(u, k);
        float slope = pow(u, k - 1.0) * pow(max(1.0 - a, 0.0001), (1.0 / k) - 1.0);
        float theta = atan(slope);
        float sinRef = clamp(sin(theta) / nIor, -0.999, 0.999);
        float bend = tan(theta - asin(sinRef));
        // Peak reference at u = 0.985 (~0.98 rad tilt) so refractionPx equals true rim displacement.
        const float uMax = 0.985;
        float aMax = pow(uMax, k);
        float slopeMax = pow(uMax, k - 1.0) * pow(max(1.0 - aMax, 0.0001), (1.0 / k) - 1.0);
        float thetaMax = atan(slopeMax);
        float maxBend = max(tan(thetaMax - asin(clamp(sin(thetaMax) / nIor, -0.999, 0.999))), 0.001);
        return clamp(bend / maxBend, 0.0, 1.0);
    }

    half4 main(float2 coord) {
        float2 halfSize = max(resolution * 0.5, float2(1.0));
        float minHalf = min(halfSize.x, halfSize.y);
        float r = clamp(cornerRadius, 0.0, minHalf);
        float2 p = coord - halfSize;
        float dist = sdRoundedBox(p, halfSize, r);
        float inset = max(0.0, -dist);
        float bezel = clamp(bezelWidth, 1.0, minHalf * 0.85);
        float s = inset / bezel;

        float2 normal = exactOutwardNormal(p, halfSize, r);
        float m = snellBend(s);

        // Convex lens pulls pixels inward across the bevel + optical central dome magnification.
        float2 interiorMag = -p * magnification * (1.0 - m);
        float2 bendOffset = -normal * refractionPx * m + interiorMag;

        float2 maxCoord = resolution - float2(1.0);
        float2 sampleG = clamp(coord + bendOffset, float2(0.0), maxCoord);

        half4 sampled;
        if (chroma > 0.001 && m > 0.008) {
            float2 sampleR = clamp(coord + bendOffset * (1.0 - chroma), float2(0.0), maxCoord);
            float2 sampleB = clamp(coord + bendOffset * (1.0 + chroma), float2(0.0), maxCoord);
            half rCh = backdrop.eval(sampleR).r;
            half4 gCh = backdrop.eval(sampleG);
            half bCh = backdrop.eval(sampleB).b;
            sampled = half4(rCh, gCh.g, bCh, gCh.a);
        } else {
            sampled = backdrop.eval(sampleG);
        }

        // Vibrant optical saturation lift so greens, yellows, and map details glow through glass.
        half luma = dot(sampled.rgb, half3(0.2126, 0.7152, 0.0722));
        half3 rgb = mix(half3(luma), sampled.rgb, half(saturation));

        // Directional -120° double-rim specular light with subtle motion-driven shimmer around the rim.
        float lightAngle = -2.0943951 + lightShift;
        float2 lightDir = float2(cos(lightAngle), sin(lightAngle));
        float rimW = max(specularWidth, 1.0);
        float crisp = clamp(1.0 - inset / rimW, 0.0, 1.0);
        float glow = clamp(1.0 - inset / (rimW * 5.0), 0.0, 1.0);
        float baseRim = crisp * crisp + 0.34 * glow * glow;
        float facing = dot(normal, lightDir);
        float shade = 0.14 + 0.86 * (facing > 0.0 ? facing : -0.45 * facing);
        float rimSpec = clamp(baseRim * shade * specular, 0.0, 1.0);

        // Subtle inner refractive thickness shadow on the shadowed lip so glass pops on white paper.
        float edgeBand = clamp(1.0 - abs(inset - rimW * 1.4) / max(rimW * 2.0, 1.0), 0.0, 1.0);
        float shadowAmt = edgeBand * (isDark > 0.5 ? 0.10 : 0.09) * (1.0 - clamp(facing, 0.0, 1.0));
        rgb = rgb * half(1.0 - shadowAmt);

        // Luminous glass rim highlight.
        half specLift = half(rimSpec * (isDark > 0.5 ? 0.54 : 0.86));
        rgb = clamp(rgb + half3(specLift), half3(0.0), half3(1.0));

        return half4(rgb, sampled.a);
    }
"""

/**
 * Per-surface handle caching the compiled API 33+ [RuntimeShader] instance so resizing or
 * stretching a dragging glass loupe at 60–120fps updates float uniforms without recompiling AGSL.
 */
internal class GlassShaderHandle {
    private var cachedShader: Any? = null

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun acquire(): RuntimeShader {
        val existing = cachedShader as? RuntimeShader
        if (existing != null) return existing
        return RuntimeShader(LIQUID_GLASS_AGSL).also { cachedShader = it }
    }
}

internal fun createGlassRenderEffect(
    tier: GlassTier,
    shaderHandle: GlassShaderHandle,
    widthPx: Float,
    heightPx: Float,
    cornerRadiusPx: Float,
    blurPx: Float,
    bezelPx: Float,
    refractionPx: Float,
    magnification: Float,
    chroma: Float,
    saturation: Float,
    specular: Float,
    specularWidthPx: Float,
    isDark: Boolean,
    lightShift: Float = 0f,
): RenderEffect? {
    if (!tier.usesLiveBackdrop || widthPx <= 1f || heightPx <= 1f) return null
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    return runCatching {
        val blurEffect = if (blurPx > 0.5f) {
            createBlurRenderEffect(blurPx)
        } else {
            null
        }
        val effect = if (
            tier == GlassTier.FullOptical &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            (refractionPx > 0.5f || magnification > 0.005f || specular > 0.05f || saturation > 1.01f)
        ) {
            val shaderEffect = createRefractionRenderEffect(
                shaderHandle = shaderHandle,
                widthPx = widthPx,
                heightPx = heightPx,
                cornerRadiusPx = cornerRadiusPx,
                bezelPx = bezelPx,
                refractionPx = refractionPx,
                magnification = magnification,
                chroma = chroma,
                saturation = saturation,
                specular = specular,
                specularWidthPx = specularWidthPx,
                lightShift = lightShift,
                isDark = isDark,
            )
            if (blurEffect != null) {
                AndroidRenderEffect.createChainEffect(shaderEffect, blurEffect)
            } else {
                shaderEffect
            }
        } else {
            blurEffect
        }
        effect?.asComposeRenderEffect()
    }.getOrNull()
}

@RequiresApi(Build.VERSION_CODES.S)
private fun createBlurRenderEffect(blurPx: Float): AndroidRenderEffect =
    AndroidRenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createRefractionRenderEffect(
    shaderHandle: GlassShaderHandle,
    widthPx: Float,
    heightPx: Float,
    cornerRadiusPx: Float,
    bezelPx: Float,
    refractionPx: Float,
    magnification: Float,
    chroma: Float,
    saturation: Float,
    specular: Float,
    specularWidthPx: Float,
    lightShift: Float,
    isDark: Boolean,
): AndroidRenderEffect {
    val shader = shaderHandle.acquire().apply {
        setFloatUniform("resolution", widthPx, heightPx)
        setFloatUniform("cornerRadius", cornerRadiusPx)
        setFloatUniform("bezelWidth", bezelPx.coerceAtLeast(1f))
        setFloatUniform("refractionPx", refractionPx)
        setFloatUniform("magnification", magnification)
        setFloatUniform("chroma", chroma)
        setFloatUniform("saturation", saturation)
        setFloatUniform("specular", specular)
        setFloatUniform("specularWidth", specularWidthPx.coerceAtLeast(1f))
        setFloatUniform("lightShift", lightShift.coerceIn(-0.6f, 0.6f))
        setFloatUniform("isDark", if (isDark) 1f else 0f)
    }
    return AndroidRenderEffect.createRuntimeShaderEffect(shader, "backdrop")
}
