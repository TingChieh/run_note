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
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.min

/**
 * Pixel comparison tolerances for deterministic Robolectric native-graphics screenshot baselines.
 *
 * Enforces three complementary gates:
 * 1. Global percentage budget ([maxDiffPixelFraction])
 * 2. Global absolute changed-pixel cap ([maxAbsoluteDiffPixels])
 * 3. Overlapping localized tile budget ([tileSize]×[tileSize] windows stepped by [tileStep] with at
 *    most [maxTileDiffPixels] changed pixels per tile) so small high-signal regressions (such as a
 *    missing icon, badge, or glyph on a 1440×900 viewport) fail deterministically while minor
 *    1–2 LSB anti-aliasing jitter stays tolerated.
 *
 * Limitations:
 * - Minimal in-repo ARGB pixel comparator with no structural SSIM/perceptual metric or external
 *   dependency; minor subpixel anti-aliasing differences across host CPUs/Skia versions are absorbed
 *   only via [maxChannelDelta] and the global/localized pixel budgets.
 * - Requires exact pixel dimensions (`width` and `height` must match the baseline 1:1).
 */
data class PixelComparisonConfig(
    val maxChannelDelta: Int = 2,
    val maxDiffPixelFraction: Double = 0.002,
    val maxAbsoluteDiffPixels: Int? = null,
    val tileSize: Int = 32,
    val tileStep: Int = 16,
    val maxTileDiffPixels: Int = 48,
    val runChannelDelta: Int = 12,
    val maxContiguousRunPixels: Int = 63,
) {
    init {
        require(maxChannelDelta >= 0) { "maxChannelDelta must be >= 0" }
        require(maxDiffPixelFraction in 0.0..1.0) { "maxDiffPixelFraction must be in [0.0, 1.0]" }
        maxAbsoluteDiffPixels?.let { require(it >= 0) { "maxAbsoluteDiffPixels must be >= 0" } }
        require(tileSize > 0) { "tileSize must be > 0" }
        require(tileStep in 1..tileSize) { "tileStep must be in 1..tileSize" }
        require(maxTileDiffPixels >= 0) { "maxTileDiffPixels must be >= 0" }
        require(runChannelDelta >= 0) { "runChannelDelta must be >= 0" }
        require(maxContiguousRunPixels >= 0) { "maxContiguousRunPixels must be >= 0" }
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
    val worstTileDiffPixels: Int = 0,
    val worstTileBudget: Int = 0,
    val worstTileOrigin: Pair<Int, Int>? = null,
    val longestHorizontalRun: Int = 0,
    val longestVerticalRun: Int = 0,
    val exceededGlobalFraction: Boolean = false,
    val exceededGlobalAbsolute: Boolean = false,
    val exceededLocalizedTile: Boolean = false,
    val exceededContiguousRun: Boolean = false,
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

    internal fun isTruthyFlag(raw: String?): Boolean {
        return when (raw?.trim()?.lowercase(Locale.ROOT).orEmpty()) {
            "true", "1", "yes", "on" -> true
            "false", "0", "no", "off", "" -> false
            else -> false
        }
    }

    fun isUpdateMode(): Boolean = isTruthyFlag(System.getProperty(UPDATE_PROPERTY))

    fun isCiEnvironment(envLookup: (String) -> String? = System::getenv): Boolean =
        isTruthyFlag(envLookup("CI")) || isTruthyFlag(envLookup("GITHUB_ACTIONS"))

    fun requireUpdateAllowed(
        updateRequested: Boolean = isUpdateMode(),
        envLookup: (String) -> String? = System::getenv,
    ) {
        if (updateRequested && isCiEnvironment(envLookup)) {
            throw IllegalStateException(
                "Refusing screenshot baseline update mode (-P$UPDATE_PROPERTY=true) when CI is set " +
                    "(CI=${envLookup("CI")}, GITHUB_ACTIONS=${envLookup("GITHUB_ACTIONS")}). " +
                    "Baselines may only be updated locally after visual review.",
            )
        }
    }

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

    fun baselineRootDir(): File =
        File(repoRoot(), "android-native/app/src/test/resources/$RESOURCE_ROOT")

    fun baselineSourceFile(relativePath: String): File =
        File(baselineRootDir(), relativePath)

    fun diffOutputDir(relativePath: String): File {
        val sanitized = relativePath.removeSuffix(".png").replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(repoRoot(), "android-native/app/build/outputs/screenshot-diffs/$sanitized")
    }

    /**
     * Verifies bidirectionally that [subDir] under [rootDir] contains the exact set of
     * [expectedRelativePaths] (paths relative to [rootDir], e.g. `shell/foo.png`).
     * Both missing expected files and extra/orphan files cause an [AssertionError].
     */
    fun verifyDirectoryManifest(
        subDir: String,
        expectedRelativePaths: Set<String>,
        rootDir: File = baselineRootDir(),
    ) {
        val targetDir = File(rootDir, subDir)
        if (!targetDir.isDirectory) {
            throw AssertionError("Expected baseline directory does not exist: ${targetDir.absolutePath}")
        }
        val actualPaths = targetDir.walkTopDown()
            .filter { it.isFile }
            .map { it.relativeTo(rootDir).path.replace(File.separatorChar, '/') }
            .toSortedSet()
        val expectedSorted = expectedRelativePaths.toSortedSet()
        val missing = expectedSorted - actualPaths
        val extra = actualPaths - expectedSorted
        if (missing.isNotEmpty() || extra.isNotEmpty()) {
            throw AssertionError(
                buildString {
                    appendLine("Screenshot baseline manifest mismatch in '$subDir' (${targetDir.absolutePath}):")
                    if (missing.isNotEmpty()) {
                        appendLine("  Missing (${missing.size}): ${missing.joinToString()}")
                    }
                    if (extra.isNotEmpty()) {
                        appendLine("  Extra/orphan (${extra.size}): ${extra.joinToString()}")
                    }
                }.trimEnd(),
            )
        }
    }

    /**
     * Verifies bidirectionally across the entire [rootDir] that no unexpected/orphan files exist
     * outside [expectedAllRelativePaths] and [allowedNonBaselineFiles].
     */
    fun verifyRootManifest(
        expectedAllRelativePaths: Set<String>,
        allowedNonBaselineFiles: Set<String> = setOf("README.md"),
        rootDir: File = baselineRootDir(),
    ) {
        if (!rootDir.isDirectory) {
            throw AssertionError("Expected baseline root directory does not exist: ${rootDir.absolutePath}")
        }
        val actualPaths = rootDir.walkTopDown()
            .filter { it.isFile }
            .map { it.relativeTo(rootDir).path.replace(File.separatorChar, '/') }
            .toSortedSet()
        val expectedSorted = (expectedAllRelativePaths + allowedNonBaselineFiles).toSortedSet()
        val missing = expectedSorted - actualPaths
        val extra = actualPaths - expectedSorted
        if (missing.isNotEmpty() || extra.isNotEmpty()) {
            throw AssertionError(
                buildString {
                    appendLine("Screenshot baseline root manifest mismatch (${rootDir.absolutePath}):")
                    if (missing.isNotEmpty()) {
                        appendLine("  Missing (${missing.size}): ${missing.joinToString()}")
                    }
                    if (extra.isNotEmpty()) {
                        appendLine("  Extra/orphan (${extra.size}): ${extra.joinToString()}")
                    }
                }.trimEnd(),
            )
        }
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

        val diffMask = IntArray(total)
        val runThreshold = maxOf(config.maxChannelDelta, config.runChannelDelta)
        val runMask = BooleanArray(total)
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
                diffMask[i] = 1
                diffCount++
            }
            if (pxMax > runThreshold) {
                runMask[i] = true
            }
        }

        // Track longest high-contrast horizontal/vertical contiguous runs to catch 1dp hairlines/dividers
        // whose 32px tile footprint falls under maxTileDiffPixels at mdpi.
        var longestHorizontalRun = 0
        var longestVerticalRun = 0
        val colRuns = IntArray(w)
        for (y in 0 until h) {
            var rowRun = 0
            val rowOffset = y * w
            for (x in 0 until w) {
                if (runMask[rowOffset + x]) {
                    rowRun++
                    if (rowRun > longestHorizontalRun) longestHorizontalRun = rowRun
                    val vRun = colRuns[x] + 1
                    colRuns[x] = vRun
                    if (vRun > longestVerticalRun) longestVerticalRun = vRun
                } else {
                    rowRun = 0
                    colRuns[x] = 0
                }
            }
        }

        // Build 2D prefix sums for O(1) localized tile queries across overlapping tileSize x tileSize windows.
        val stride = w + 1
        val prefix = IntArray((h + 1) * stride)
        for (y in 0 until h) {
            var rowSum = 0
            val srcRow = y * w
            val prevDstRow = y * stride
            val dstRow = (y + 1) * stride
            for (x in 0 until w) {
                rowSum += diffMask[srcRow + x]
                prefix[dstRow + x + 1] = prefix[prevDstRow + x + 1] + rowSum
            }
        }

        val yOrigins = tileOrigins(h, config.tileSize, config.tileStep)
        val xOrigins = tileOrigins(w, config.tileSize, config.tileStep)
        val fullTileArea = config.tileSize * config.tileSize
        var worstTileDiff = 0
        var worstTileBudget = config.maxTileDiffPixels
        var worstTileOrigin: Pair<Int, Int>? = null
        var exceededTile = false

        for (ty in yOrigins) {
            val y2 = min(h, ty + config.tileSize)
            val rowTop = ty * stride
            val rowBot = y2 * stride
            for (tx in xOrigins) {
                val x2 = min(w, tx + config.tileSize)
                val tileDiff = prefix[rowBot + x2] - prefix[rowTop + x2] - prefix[rowBot + tx] + prefix[rowTop + tx]
                val tileArea = (x2 - tx) * (y2 - ty)
                val tileBudget = if (tileArea >= fullTileArea) {
                    config.maxTileDiffPixels
                } else {
                    ((tileArea.toDouble() / fullTileArea.toDouble()) * config.maxTileDiffPixels)
                        .toInt()
                        .coerceAtLeast(min(8, tileArea))
                }
                if (tileDiff > tileBudget) {
                    exceededTile = true
                }
                if (tileDiff > worstTileDiff || (tileDiff > tileBudget && worstTileOrigin == null)) {
                    worstTileDiff = tileDiff
                    worstTileBudget = tileBudget
                    worstTileOrigin = tx to ty
                }
            }
        }

        val fraction = if (total == 0) 0.0 else diffCount.toDouble() / total.toDouble()
        val exceededFraction = fraction > config.maxDiffPixelFraction
        val exceededAbsolute = config.maxAbsoluteDiffPixels?.let { diffCount > it } ?: false
        val exceededContiguousRun =
            longestHorizontalRun > config.maxContiguousRunPixels ||
                longestVerticalRun > config.maxContiguousRunPixels
        val matched = !exceededFraction && !exceededAbsolute && !exceededTile && !exceededContiguousRun

        val diffBmp = if (!matched && buildDiffBitmap) {
            val diffPixels = IntArray(total)
            for (i in 0 until total) {
                val a = actualPixels[i]
                diffPixels[i] = if (diffMask[i] != 0) {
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
            worstTileDiffPixels = worstTileDiff,
            worstTileBudget = worstTileBudget,
            worstTileOrigin = worstTileOrigin,
            longestHorizontalRun = longestHorizontalRun,
            longestVerticalRun = longestVerticalRun,
            exceededGlobalFraction = exceededFraction,
            exceededGlobalAbsolute = exceededAbsolute,
            exceededLocalizedTile = exceededTile,
            exceededContiguousRun = exceededContiguousRun,
            diffBitmap = diffBmp,
        )
    }

    private fun tileOrigins(length: Int, tileSize: Int, tileStep: Int): List<Int> {
        if (length <= tileSize) return listOf(0)
        val origins = mutableListOf<Int>()
        var pos = 0
        while (pos + tileSize < length) {
            origins.add(pos)
            pos += tileStep
        }
        val tail = (length - tileSize).coerceAtLeast(0)
        if (origins.lastOrNull() != tail) {
            origins.add(tail)
        }
        return origins
    }

    /**
     * Verifies [actual] against the checked-in baseline PNG at `test/resources/screenshot-baselines/[relativePath]`.
     * When `-Prunnote.updateScreenshots=true` (or `-Drunnote.updateScreenshots=true`) is passed outside CI,
     * writes [actual] to the baseline file instead of comparing. Refuses update mode when CI is set.
     */
    fun assertMatchesBaseline(
        relativePath: String,
        actual: Bitmap,
        config: PixelComparisonConfig = PixelComparisonConfig.Default,
    ) {
        assertMatchesBaselineInternal(
            relativePath = relativePath,
            actual = actual,
            config = config,
            updateMode = isUpdateMode(),
            envLookup = System::getenv,
        )
    }

    internal fun assertMatchesBaselineInternal(
        relativePath: String,
        actual: Bitmap,
        config: PixelComparisonConfig = PixelComparisonConfig.Default,
        updateMode: Boolean,
        envLookup: (String) -> String? = System::getenv,
        baselineFileOverride: File? = null,
    ) {
        requireUpdateAllowed(updateRequested = updateMode, envLookup = envLookup)

        if (updateMode) {
            val outFile = baselineFileOverride ?: baselineSourceFile(relativePath)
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
        val stream: InputStream = if (baselineFileOverride != null) {
            baselineFileOverride.takeIf { it.isFile }?.inputStream()
        } else {
            ScreenshotBaselineSupport::class.java.classLoader
                ?.getResourceAsStream(resourcePath)
                ?: baselineSourceFile(relativePath).takeIf { it.isFile }?.inputStream()
        } ?: throw AssertionError(
            "Missing screenshot baseline '$resourcePath' (${(baselineFileOverride ?: baselineSourceFile(relativePath)).absolutePath}). " +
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
                val reasons = buildList {
                    if (result.dimensionMismatch) {
                        add(
                            "dimension mismatch: expected ${result.expectedSize?.first}x${result.expectedSize?.second}, " +
                                "actual ${result.width}x${result.height}",
                        )
                    } else {
                        if (result.exceededGlobalFraction) {
                            add(
                                "global diff ${result.diffPixels}/${result.totalPixels} " +
                                    "(${String.format(Locale.ROOT, "%.4f%%", result.diffFraction * 100.0)} > " +
                                    "allowed ${String.format(Locale.ROOT, "%.4f%%", config.maxDiffPixelFraction * 100.0)})",
                            )
                        }
                        if (result.exceededGlobalAbsolute) {
                            add(
                                "global pixel count ${result.diffPixels} > allowed ${config.maxAbsoluteDiffPixels}",
                            )
                        }
                        if (result.exceededLocalizedTile) {
                            val origin = result.worstTileOrigin?.let { "(${it.first},${it.second})" } ?: "(0,0)"
                            add(
                                "localized ${config.tileSize}x${config.tileSize} tile at $origin had " +
                                    "${result.worstTileDiffPixels} diff pixels > allowed ${result.worstTileBudget}",
                            )
                        }
                        if (result.exceededContiguousRun) {
                            add(
                                "contiguous hairline run (horizontal=${result.longestHorizontalRun}, " +
                                    "vertical=${result.longestVerticalRun}) > allowed ${config.maxContiguousRunPixels} " +
                                    "at runChannelDelta>${config.runChannelDelta}",
                            )
                        }
                        add("maxChannelDelta=${result.maxObservedChannelDelta}, allowed=${config.maxChannelDelta}")
                    }
                }
                throw AssertionError(
                    "Screenshot baseline mismatch for '$relativePath': ${reasons.joinToString("; ")}.\n" +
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
