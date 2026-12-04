package com.tingchieh.runnote.testing

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.view.ViewGroup
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import kotlin.math.abs
import kotlin.math.ceil

/**
 * Pixel comparison tolerances for deterministic Robolectric native-graphics screenshot baselines.
 *
 * Limitations:
 * - Minimal in-repo ARGB pixel comparator with no structural SSIM/perceptual metric or external
 *   dependency; minor subpixel anti-aliasing differences across host CPUs/Skia versions are absorbed
 *   only via [maxChannelDelta] and [maxDiffPixelFraction].
 * - Requires exact pixel dimensions (`width` and `height` must match the baseline 1:1).
 */
data class PixelComparisonConfig(
    val maxChannelDelta: Int = 2,
    val maxDiffPixelFraction: Double = 0.002,
) {
    init {
        require(maxChannelDelta >= 0) { "maxChannelDelta must be >= 0" }
        require(maxDiffPixelFraction in 0.0..1.0) { "maxDiffPixelFraction must be in [0.0, 1.0]" }
    }

    companion object {
        val Default = PixelComparisonConfig()
    }
}

data class PixelDiffResult(
    val matched: Boolean,
    val width: Int,
    val height: Int,
    val diffPixels: Int,
    val totalPixels: Int,
    val diffFraction: Double,
    val maxObservedChannelDelta: Int,
    val dimensionMismatch: Boolean = false,
    val expectedSize: Pair<Int, Int>? = null,
    val diffBitmap: Bitmap? = null,
)

object ScreenshotBaselineSupport {

    const val RESOURCE_ROOT = "screenshot-baselines"
    const val UPDATE_PROPERTY = "runnote.updateScreenshots"

    private val json = Json { ignoreUnknownKeys = true }

    private val fixturePalettes: JsonObject by lazy {
        val file = File(repoRoot(), "design/tokens/android/dynamic-fixtures.json")
        json.parseToJsonElement(file.readText(Charsets.UTF_8)).jsonObject["palettes"]!!.jsonObject
    }

    fun isUpdateMode(): Boolean = java.lang.Boolean.getBoolean(UPDATE_PROPERTY)

    fun repoRoot(): File {
        val prop = System.getProperty("runnote.repoRoot")
        if (!prop.isNullOrBlank()) {
            val dir = File(prop)
            if (File(dir, "design/tokens/android/dynamic-fixtures.json").exists()) return dir
        }
        var cur = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            if (File(cur, "design/tokens/android/dynamic-fixtures.json").exists()) return cur
            cur = cur.parentFile ?: return@repeat
        }
        error("Could not locate repository root containing design/tokens/android/dynamic-fixtures.json")
    }

    fun baselineSourceFile(relativePath: String): File =
        File(repoRoot(), "android-native/app/src/test/resources/$RESOURCE_ROOT/$relativePath")

    fun diffOutputDir(relativePath: String): File {
        val sanitized = relativePath.removeSuffix(".png").replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(repoRoot(), "android-native/app/build/outputs/screenshot-diffs/$sanitized")
    }

    fun loadDynamicFixtureScheme(paletteName: String, darkTheme: Boolean): ColorScheme {
        val pal = fixturePalettes[paletteName]?.jsonObject
            ?: error("Unknown dynamic fixture palette '$paletteName'")
        val mode = pal[if (darkTheme) "dark" else "light"]!!.jsonObject
        fun c(name: String): Color {
            val clean = mode[name]!!.jsonPrimitive.content.removePrefix("#")
            val argb = when (clean.length) {
                6 -> "FF$clean".toLong(16)
                8 -> (clean.substring(6, 8) + clean.substring(0, 6)).toLong(16)
                else -> error("Unsupported hex color '$clean' for $paletteName.$name")
            }
            return Color(argb)
        }
        return if (darkTheme) {
            darkColorScheme(
                primary = c("primary"),
                onPrimary = c("onPrimary"),
                primaryContainer = c("primaryContainer"),
                onPrimaryContainer = c("onPrimaryContainer"),
                secondary = c("secondary"),
                onSecondary = c("onSecondary"),
                secondaryContainer = c("secondaryContainer"),
                onSecondaryContainer = c("onSecondaryContainer"),
                tertiary = c("tertiary"),
                onTertiary = c("onTertiary"),
                tertiaryContainer = c("tertiaryContainer"),
                onTertiaryContainer = c("onTertiaryContainer"),
                background = c("background"),
                onBackground = c("onBackground"),
                surface = c("surface"),
                onSurface = c("onSurface"),
                surfaceVariant = c("surfaceVariant"),
                onSurfaceVariant = c("onSurfaceVariant"),
                surfaceContainerLowest = c("surfaceContainerLowest"),
                surfaceContainerLow = c("surfaceContainerLow"),
                surfaceContainer = c("surfaceContainer"),
                surfaceContainerHigh = c("surfaceContainerHigh"),
                surfaceContainerHighest = c("surfaceContainerHighest"),
                outline = c("outline"),
                outlineVariant = c("outlineVariant"),
                error = c("error"),
                onError = c("onError"),
                errorContainer = c("errorContainer"),
                onErrorContainer = c("onErrorContainer"),
                inverseSurface = c("inverseSurface"),
                inverseOnSurface = c("inverseOnSurface"),
                inversePrimary = c("inversePrimary"),
                scrim = c("scrim"),
            )
        } else {
            lightColorScheme(
                primary = c("primary"),
                onPrimary = c("onPrimary"),
                primaryContainer = c("primaryContainer"),
                onPrimaryContainer = c("onPrimaryContainer"),
                secondary = c("secondary"),
                onSecondary = c("onSecondary"),
                secondaryContainer = c("secondaryContainer"),
                onSecondaryContainer = c("onSecondaryContainer"),
                tertiary = c("tertiary"),
                onTertiary = c("onTertiary"),
                tertiaryContainer = c("tertiaryContainer"),
                onTertiaryContainer = c("onTertiaryContainer"),
                background = c("background"),
                onBackground = c("onBackground"),
                surface = c("surface"),
                onSurface = c("onSurface"),
                surfaceVariant = c("surfaceVariant"),
                onSurfaceVariant = c("onSurfaceVariant"),
                surfaceContainerLowest = c("surfaceContainerLowest"),
                surfaceContainerLow = c("surfaceContainerLow"),
                surfaceContainer = c("surfaceContainer"),
                surfaceContainerHigh = c("surfaceContainerHigh"),
                surfaceContainerHighest = c("surfaceContainerHighest"),
                outline = c("outline"),
                outlineVariant = c("outlineVariant"),
                error = c("error"),
                onError = c("onError"),
                errorContainer = c("errorContainer"),
                onErrorContainer = c("onErrorContainer"),
                inverseSurface = c("inverseSurface"),
                inverseOnSurface = c("inverseOnSurface"),
                inversePrimary = c("inversePrimary"),
                scrim = c("scrim"),
            )
        }
    }

    /**
     * Captures the rendered Compose root view (or a tightly cropped [cropTag] subtree) as an
     * ARGB_8888 [Bitmap] under Robolectric native graphics.
     */
    fun captureComposeBitmap(
        composeRule: AndroidComposeTestRule<*, *>,
        cropTag: String? = null,
    ): Bitmap {
        composeRule.waitForIdle()
        val cropBounds = cropTag?.let { tag ->
            composeRule.onNodeWithTag(tag, useUnmergedTree = true)
                .fetchSemanticsNode()
                .boundsInRoot
        }
        var fullBitmap: Bitmap? = null
        composeRule.runOnUiThread {
            val contentRoot = composeRule.activity.findViewById<ViewGroup>(android.R.id.content)
            val targetView = contentRoot.getChildAt(0) ?: contentRoot
            val width = targetView.width.coerceAtLeast(1)
            val height = targetView.height.coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            targetView.draw(Canvas(bmp))
            fullBitmap = bmp
        }
        val rootBmp = requireNotNull(fullBitmap) { "Failed to render Compose view into Bitmap" }
        if (cropBounds == null) return rootBmp

        check(cropBounds.right <= rootBmp.width + 1f && cropBounds.bottom <= rootBmp.height + 1f) {
            "Snapshot target '$cropTag' bounds $cropBounds exceed root view ${rootBmp.width}x${rootBmp.height}; " +
                "increase test viewport dimensions or split the panel to avoid clipped baselines."
        }
        val left = cropBounds.left.toInt().coerceIn(0, rootBmp.width - 1)
        val top = cropBounds.top.toInt().coerceIn(0, rootBmp.height - 1)
        val right = ceil(cropBounds.right.toDouble()).toInt().coerceIn(left + 1, rootBmp.width)
        val bottom = ceil(cropBounds.bottom.toDouble()).toInt().coerceIn(top + 1, rootBmp.height)
        val cropped = Bitmap.createBitmap(rootBmp, left, top, right - left, bottom - top)
        rootBmp.recycle()
        return cropped
    }

    fun compareBitmaps(
        expected: Bitmap,
        actual: Bitmap,
        config: PixelComparisonConfig = PixelComparisonConfig.Default,
        buildDiffBitmap: Boolean = true,
    ): PixelDiffResult {
        if (expected.width != actual.width || expected.height != actual.height) {
            return PixelDiffResult(
                matched = false,
                width = actual.width,
                height = actual.height,
                diffPixels = actual.width * actual.height,
                totalPixels = actual.width * actual.height,
                diffFraction = 1.0,
                maxObservedChannelDelta = 255,
                dimensionMismatch = true,
                expectedSize = expected.width to expected.height,
                diffBitmap = null,
            )
        }
        val w = expected.width
        val h = expected.height
        val total = w * h
        val expectedPixels = IntArray(total)
        val actualPixels = IntArray(total)
        expected.getPixels(expectedPixels, 0, w, 0, 0, w, h)
        actual.getPixels(actualPixels, 0, w, 0, 0, w, h)

        var diffCount = 0
        var maxDelta = 0
        for (i in 0 until total) {
            val e = expectedPixels[i]
            val a = actualPixels[i]
            if (e == a) continue
            val dA = abs(((e ushr 24) and 0xFF) - ((a ushr 24) and 0xFF))
            val dR = abs(((e ushr 16) and 0xFF) - ((a ushr 16) and 0xFF))
            val dG = abs(((e ushr 8) and 0xFF) - ((a ushr 8) and 0xFF))
            val dB = abs((e and 0xFF) - (a and 0xFF))
            val pxMax = maxOf(dA, dR, dG, dB)
            if (pxMax > maxDelta) maxDelta = pxMax
            if (pxMax > config.maxChannelDelta) {
                diffCount++
            }
        }
        val fraction = if (total == 0) 0.0 else diffCount.toDouble() / total.toDouble()
        val matched = fraction <= config.maxDiffPixelFraction

        val diffBmp = if (!matched && buildDiffBitmap) {
            val diffPixels = IntArray(total)
            for (i in 0 until total) {
                val e = expectedPixels[i]
                val a = actualPixels[i]
                val dA = abs(((e ushr 24) and 0xFF) - ((a ushr 24) and 0xFF))
                val dR = abs(((e ushr 16) and 0xFF) - ((a ushr 16) and 0xFF))
                val dG = abs(((e ushr 8) and 0xFF) - ((a ushr 8) and 0xFF))
                val dB = abs((e and 0xFF) - (a and 0xFF))
                val pxMax = maxOf(dA, dR, dG, dB)
                diffPixels[i] = if (pxMax > config.maxChannelDelta) {
                    0xFFFF00FF.toInt() // High-visibility magenta highlight
                } else {
                    val r = ((a ushr 16) and 0xFF) / 3
                    val g = ((a ushr 8) and 0xFF) / 3
                    val b = (a and 0xFF) / 3
                    (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
            Bitmap.createBitmap(diffPixels, w, h, Bitmap.Config.ARGB_8888)
        } else {
            null
        }

        return PixelDiffResult(
            matched = matched,
            width = w,
            height = h,
            diffPixels = diffCount,
            totalPixels = total,
            diffFraction = fraction,
            maxObservedChannelDelta = maxDelta,
            dimensionMismatch = false,
            expectedSize = expected.width to expected.height,
            diffBitmap = diffBmp,
        )
    }

    /**
     * Verifies [actual] against the checked-in baseline PNG at `test/resources/screenshot-baselines/[relativePath]`.
     * When `-Prunnote.updateScreenshots=true` (or `-Drunnote.updateScreenshots=true`) is passed, writes
     * [actual] to the baseline file instead of comparing.
     */
    fun assertMatchesBaseline(
        relativePath: String,
        actual: Bitmap,
        config: PixelComparisonConfig = PixelComparisonConfig.Default,
    ) {
        if (isUpdateMode()) {
            val outFile = baselineSourceFile(relativePath)
            outFile.parentFile?.mkdirs()
            FileOutputStream(outFile).use { fos ->
                check(actual.compress(Bitmap.CompressFormat.PNG, 100, fos)) {
                    "Failed to encode PNG baseline to $outFile"
                }
            }
            check(outFile.length() > 0L) { "Written baseline file is empty: $outFile" }
            return
        }

        val resourcePath = "$RESOURCE_ROOT/$relativePath"
        val stream: InputStream = ScreenshotBaselineSupport::class.java.classLoader
            ?.getResourceAsStream(resourcePath)
            ?: baselineSourceFile(relativePath).takeIf { it.isFile }?.inputStream()
            ?: throw AssertionError(
                "Missing screenshot baseline '$resourcePath' (${baselineSourceFile(relativePath).absolutePath}). " +
                    "To generate baselines intentionally after visual review, run:\n" +
                    "  ./gradlew --no-daemon testDebugUnitTest -P$UPDATE_PROPERTY=true",
            )

        val expected = stream.use { input ->
            BitmapFactory.Options().run {
                inScaled = false
                inPreferredConfig = Bitmap.Config.ARGB_8888
                BitmapFactory.decodeStream(input, null, this)
            }
        } ?: throw AssertionError("Failed to decode baseline PNG '$resourcePath'")

        try {
            val result = compareBitmaps(expected, actual, config)
            if (!result.matched) {
                val outDir = diffOutputDir(relativePath).apply { mkdirs() }
                writePng(File(outDir, "expected.png"), expected)
                writePng(File(outDir, "actual.png"), actual)
                result.diffBitmap?.let {
                    writePng(File(outDir, "diff.png"), it)
                    it.recycle()
                }
                val reason = if (result.dimensionMismatch) {
                    "dimension mismatch: expected ${result.expectedSize?.first}x${result.expectedSize?.second}, " +
                        "actual ${result.width}x${result.height}"
                } else {
                    "pixel diff ${result.diffPixels}/${result.totalPixels} " +
                        "(${String.format(java.util.Locale.ROOT, "%.4f%%", result.diffFraction * 100.0)} > " +
                        "allowed ${String.format(java.util.Locale.ROOT, "%.4f%%", config.maxDiffPixelFraction * 100.0)}, " +
                        "maxChannelDelta=${result.maxObservedChannelDelta}, allowed=${config.maxChannelDelta})"
                }
                throw AssertionError(
                    "Screenshot baseline mismatch for '$relativePath': $reason.\n" +
                        "Diff artifacts saved under: ${outDir.absolutePath}\n" +
                        "If this UI change is intentional, review the diff artifacts and update baselines with:\n" +
                        "  ./gradlew --no-daemon testDebugUnitTest -P$UPDATE_PROPERTY=true",
                )
            }
        } finally {
            expected.recycle()
        }
    }

    private fun writePng(file: File, bitmap: Bitmap) {
        FileOutputStream(file).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
    }
}
