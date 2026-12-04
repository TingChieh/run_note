package com.tingchieh.runnote.testing

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import com.tingchieh.runnote.ui.components.B4ComponentsBaselineTest
import com.tingchieh.runnote.ui.navigation.B3ShellBaselineTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.io.path.createTempDirectory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ScreenshotComparatorTest {

    private fun solidBitmap(width: Int, height: Int, color: Int): Bitmap =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            eraseColor(color)
        }

    @Test
    fun identicalAndWithinToleranceBitmapsMatch() {
        val expected = solidBitmap(100, 100, Color.rgb(24, 116, 92))
        val exact = solidBitmap(100, 100, Color.rgb(24, 116, 92))
        val withinChannelDelta = solidBitmap(100, 100, Color.rgb(26, 115, 91))
        val slightAntiAliasing = solidBitmap(100, 100, Color.rgb(24, 116, 92)).apply {
            // 4 isolated edge pixels scattered across separate tiles stay well under tile/global budgets
            setPixel(0, 0, Color.RED)
            setPixel(40, 0, Color.RED)
            setPixel(0, 40, Color.RED)
            setPixel(80, 80, Color.RED)
        }

        val exactDiff = ScreenshotBaselineSupport.compareBitmaps(expected, exact)
        assertTrue(exactDiff.matched)
        assertEquals(0, exactDiff.diffPixels)

        val deltaDiff = ScreenshotBaselineSupport.compareBitmaps(expected, withinChannelDelta)
        assertTrue(deltaDiff.matched)
        assertEquals(0, deltaDiff.diffPixels)
        assertEquals(2, deltaDiff.maxObservedChannelDelta)

        val aaDiff = ScreenshotBaselineSupport.compareBitmaps(expected, slightAntiAliasing)
        assertTrue(aaDiff.matched)
        assertEquals(4, aaDiff.diffPixels)
    }

    private fun decodeBaselineBitmap(relativePath: String): Bitmap {
        val baselineFile = ScreenshotBaselineSupport.baselineSourceFile(relativePath)
        assertTrue("Expected baseline file $baselineFile to exist", baselineFile.isFile)
        return BitmapFactory.Options().run {
            inScaled = false
            inPreferredConfig = Bitmap.Config.ARGB_8888
            BitmapFactory.decodeFile(baselineFile.absolutePath, this)
        }!!
    }

    private fun fillRect(bitmap: Bitmap, left: Int, top: Int, rightInclusive: Int, bottomInclusive: Int, color: Int) {
        for (y in top..bottomInclusive) {
            for (x in left..rightInclusive) {
                bitmap.setPixel(x, y, color)
            }
        }
    }

    @Test
    fun erasingLoadingSpinnerInButtonsBaselineFailsLocalizedTileCheck() {
        val expected = decodeBaselineBitmap("components/buttons_390_brand_light.png")
        val mutated = expected.copy(Bitmap.Config.ARGB_8888, true)
        try {
            // Disabled "提交中" button background beside the spinner on 390x260; erases only the spinner (x=125..144).
            val buttonBg = expected.getPixel(120, 90)
            fillRect(mutated, left = 124, top = 88, rightInclusive = 145, bottomInclusive = 110, color = buttonBg)

            val result = ScreenshotBaselineSupport.compareBitmaps(expected, mutated)
            assertFalse("Erasing loading spinner must fail localized tile check", result.matched)
            assertTrue("Expected localized 32x32 tile guard to trigger", result.exceededLocalizedTile)
            assertFalse("Global 0.2% budget alone would miss spinner disappearance", result.exceededGlobalFraction)
            assertNotNull(result.diffBitmap)
        } finally {
            expected.recycle()
            mutated.recycle()
        }
    }

    @Test
    fun erasingTopBarRefreshIconInCompactAndExpandedShellBaselinesFailsLocalizedTileCheck() {
        listOf(
            "shell/shell_390x844_brand_light.png" to (353 to 15),
            "shell/shell_1440x900_brand_light.png" to (1403 to 15),
        ).forEach { (path, origin) ->
            val expected = decodeBaselineBitmap(path)
            val mutated = expected.copy(Bitmap.Config.ARGB_8888, true)
            try {
                val barBg = expected.getPixel(origin.first - 3, origin.second)
                fillRect(
                    mutated,
                    left = origin.first,
                    top = origin.second,
                    rightInclusive = origin.first + 17,
                    bottomInclusive = origin.second + 17,
                    color = barBg,
                )
                val result = ScreenshotBaselineSupport.compareBitmaps(expected, mutated)
                assertFalse("Erasing top-bar refresh icon in $path must fail", result.matched)
                assertTrue("Expected localized tile failure for $path", result.exceededLocalizedTile)
                assertFalse("Global 0.2% fraction alone misses 144px icon in $path", result.exceededGlobalFraction)
                assertNotNull(result.diffBitmap)
            } finally {
                expected.recycle()
                mutated.recycle()
            }
        }
    }

    @Test
    fun erasingTrueTextInCompactShellBaselineFailsLocalizedTileCheck() {
        val expected = decodeBaselineBitmap("shell/shell_390x844_brand_light.png")
        val mutated = expected.copy(Bitmap.Config.ARGB_8888, true)
        try {
            val rowBg = expected.getPixel(324, 240)
            fillRect(mutated, left = 328, top = 240, rightInclusive = 357, bottomInclusive = 252, color = rowBg)

            val result = ScreenshotBaselineSupport.compareBitmaps(expected, mutated)
            assertFalse("Erasing key-value text 'true' must fail localized tile check", result.matched)
            assertTrue("Expected localized tile failure for erased 'true' text", result.exceededLocalizedTile)
            assertFalse("Global 0.2% fraction alone misses erased 'true' text", result.exceededGlobalFraction)
            assertNotNull(result.diffBitmap)
        } finally {
            expected.recycle()
            mutated.recycle()
        }
    }

    @Test
    fun smallHighSignalLocalizedRegressionAndSelectedRailItemDisappearanceFailOn1440x900() {
        val expected = decodeBaselineBitmap("shell/shell_1440x900_brand_light.png")
        val mutatedIconOnly = expected.copy(Bitmap.Config.ARGB_8888, true)
        val mutatedWholeSelectedRailItem = expected.copy(Bitmap.Config.ARGB_8888, true)
        try {
            // Case A: fill only the selected home icon rect (29,113)-(50,134) (~0.034% of 1440x900).
            val indicatorBg = Color.rgb(0xE3, 0xF3, 0xD9)
            fillRect(mutatedIconOnly, left = 29, top = 113, rightInclusive = 50, bottomInclusive = 134, color = indicatorBg)
            val iconResult = ScreenshotBaselineSupport.compareBitmaps(expected, mutatedIconOnly)
            assertFalse("Erasing a 22x22 icon on 1440x900 must fail localized tile check", iconResult.matched)
            assertTrue("Expected localized tile gate to trigger", iconResult.exceededLocalizedTile)
            assertFalse("Global 0.2% budget alone would not have caught 0.034% diff", iconResult.exceededGlobalFraction)
            assertNotNull(iconResult.diffBitmap)

            // Case B: erase the entire selected NavigationRailItem (indicator pill + icon + label, ~0.09%-0.13% of 1440x900).
            val railBg = expected.getPixel(10, 100)
            fillRect(mutatedWholeSelectedRailItem, left = 12, top = 108, rightInclusive = 67, bottomInclusive = 158, color = railBg)
            val railItemResult = ScreenshotBaselineSupport.compareBitmaps(expected, mutatedWholeSelectedRailItem)
            assertFalse("Erasing whole selected 1440 rail item must fail localized tile check", railItemResult.matched)
            assertTrue("Expected localized tile gate for whole selected rail item", railItemResult.exceededLocalizedTile)
            assertFalse("Global 0.2% budget alone misses single selected rail item", railItemResult.exceededGlobalFraction)
            assertNotNull(railItemResult.diffBitmap)

            // Case C: small 10x10 solid glyph/dot disappearance (100 px) fails on 1440x900
            val smallMutated = solidBitmap(1440, 900, Color.WHITE)
            val smallExpected = solidBitmap(1440, 900, Color.WHITE).apply {
                for (y in 400 until 410) {
                    for (x in 700 until 710) {
                        setPixel(x, y, Color.BLACK)
                    }
                }
            }
            val smallResult = ScreenshotBaselineSupport.compareBitmaps(smallExpected, smallMutated)
            assertFalse("10x10 glyph disappearance must fail localized tile check", smallResult.matched)
            assertTrue(smallResult.exceededLocalizedTile)
            smallMutated.recycle()
            smallExpected.recycle()
        } finally {
            expected.recycle()
            mutatedIconOnly.recycle()
            mutatedWholeSelectedRailItem.recycle()
        }
    }

    @Test
    fun removing1dpDividersInRowsAndSurfacesBaselinesFailsContiguousRunGate() {
        val cases = listOf(
            Triple("components/rows_390_brand_light.png", 88, 32..357),
            Triple("components/rows_390_brand_light.png", 173, 104..357),
            Triple("components/rows_768_brand_dark.png", 88, 32..735),
            Triple("components/rows_768_brand_dark.png", 173, 104..735),
            Triple("components/surfaces_390_brand_light.png", 365, 88..373),
        )
        cases.forEach { (path, y, xRange) ->
            val expected = decodeBaselineBitmap(path)
            val mutated = expected.copy(Bitmap.Config.ARGB_8888, true)
            try {
                val bg = expected.getPixel(xRange.first, y - 1)
                fillRect(mutated, left = xRange.first, top = y, rightInclusive = xRange.last, bottomInclusive = y, color = bg)

                val expectedLen = xRange.last - xRange.first + 1
                val result = ScreenshotBaselineSupport.compareBitmaps(expected, mutated)
                assertFalse("Removing 1dp divider ($expectedLen px) in $path at y=$y must fail", result.matched)
                assertTrue("Expected contiguous run gate to catch divider removal in $path", result.exceededContiguousRun)
                assertFalse("1dp mdpi divider falls under 32x32 tile cap in $path", result.exceededLocalizedTile)
                assertFalse("Single divider removal falls under 0.2% global fraction in $path", result.exceededGlobalFraction)
                assertEquals(expectedLen, result.longestHorizontalRun)
                assertNotNull(result.diffBitmap)
            } finally {
                expected.recycle()
                mutated.recycle()
            }
        }

        // Vertical 1dp boundary check: 64px vertical run fails while 63px stays within contiguous run limit.
        val expectedVert = solidBitmap(200, 200, Color.WHITE)
        val mutated64 = solidBitmap(200, 200, Color.WHITE).apply {
            for (y in 10 until 74) setPixel(50, y, Color.DKGRAY)
        }
        val mutated63 = solidBitmap(200, 200, Color.WHITE).apply {
            for (y in 10 until 73) setPixel(50, y, Color.DKGRAY)
        }
        try {
            val res64 = ScreenshotBaselineSupport.compareBitmaps(expectedVert, mutated64)
            assertFalse("64px vertical hairline must fail contiguous run gate", res64.matched)
            assertTrue(res64.exceededContiguousRun)
            assertEquals(64, res64.longestVerticalRun)

            val res63 = ScreenshotBaselineSupport.compareBitmaps(expectedVert, mutated63)
            assertTrue("63px vertical run remains tolerated", res63.matched)
            assertFalse(res63.exceededContiguousRun)
        } finally {
            expectedVert.recycle()
            mutated64.recycle()
            mutated63.recycle()
        }
    }

    @Test
    fun legitimateWideAntiAliasingPassesWithoutArtificial600PxCap() {
        val expected = solidBitmap(1440, 900, Color.WHITE)
        val mutatedAaTint = solidBitmap(1440, 900, Color.WHITE).apply {
            // Simulate a 1px vertical anti-aliasing seam shift across all 900px of height:
            // channel delta 10 (> maxChannelDelta=2, <= runChannelDelta=12), 900 changed px = 0.0694% (< 0.2%),
            // and <= 32 diff px per 32x32 tile (<= 48).
            val aaShade = Color.rgb(245, 245, 245)
            for (y in 0 until 900) {
                setPixel(500, y, aaShade)
            }
        }
        val mutatedSlantedHighContrast = solidBitmap(1440, 900, Color.WHITE).apply {
            // Also verify a high-contrast 1px slanted edge across 900px (runs <= 32px < 64px) passes.
            for (y in 0 until 900) {
                setPixel(500 + (y / 32), y, Color.BLACK)
            }
        }
        try {
            val defaultResult = ScreenshotBaselineSupport.compareBitmaps(expected, mutatedAaTint)
            assertTrue(
                "Legitimate 1px vertical AA edge (900 px < 0.2%, <= 32 px/tile, delta=10) must pass without 600px cap",
                defaultResult.matched,
            )
            assertEquals(900, defaultResult.diffPixels)
            assertFalse(defaultResult.exceededGlobalAbsolute)
            assertFalse(defaultResult.exceededGlobalFraction)
            assertFalse(defaultResult.exceededLocalizedTile)
            assertFalse(defaultResult.exceededContiguousRun)

            val slantedResult = ScreenshotBaselineSupport.compareBitmaps(expected, mutatedSlantedHighContrast)
            assertTrue("Slanted 900px seam with runs <= 32px must pass", slantedResult.matched)
            assertEquals(900, slantedResult.diffPixels)
            assertFalse(slantedResult.exceededContiguousRun)

            // Opt-in explicit absolute cap remains functional when requested.
            val cappedResult = ScreenshotBaselineSupport.compareBitmaps(
                expected,
                mutatedAaTint,
                config = PixelComparisonConfig(maxAbsoluteDiffPixels = 600),
            )
            assertFalse(cappedResult.matched)
            assertTrue(cappedResult.exceededGlobalAbsolute)
        } finally {
            expected.recycle()
            mutatedAaTint.recycle()
            mutatedSlantedHighContrast.recycle()
        }
    }

    @Test
    fun truthyFlagParsesExplicitAllowedAndDisabledValuesOnly() {
        listOf("true", "TRUE", " 1 ", "yes", "YES", "on", " ON ").forEach { enabled ->
            assertTrue("Expected '$enabled' to enable flag", ScreenshotBaselineSupport.isTruthyFlag(enabled))
        }
        listOf(null, "", "   ", "false", "FALSE", "0", "no", "NO", "off", " OFF ", "maybe").forEach { disabled ->
            assertFalse("Expected '$disabled' to disable flag", ScreenshotBaselineSupport.isTruthyFlag(disabled))
        }

        // Verify System property -Drunnote.updateScreenshots=no / =off never overwrites baseline or trips CI guard
        val original = solidBitmap(16, 16, Color.WHITE)
        val blackened = solidBitmap(16, 16, Color.BLACK)
        val tmpDir = createTempDirectory("rn_flag_parse").toFile()
        val targetFile = File(tmpDir, "flag_probe.png")
        val prevProp = System.getProperty(ScreenshotBaselineSupport.UPDATE_PROPERTY)
        try {
            targetFile.outputStream().use { original.compress(Bitmap.CompressFormat.PNG, 100, it) }
            listOf("no", "off", "false", "0").forEach { disabledVal ->
                System.setProperty(ScreenshotBaselineSupport.UPDATE_PROPERTY, disabledVal)
                assertFalse("isUpdateMode must be false for '$disabledVal'", ScreenshotBaselineSupport.isUpdateMode())
                ScreenshotBaselineSupport.requireUpdateAllowed(envLookup = { key -> if (key == "CI") "true" else null })
                val mismatchErr = runCatching {
                    ScreenshotBaselineSupport.assertMatchesBaselineInternal(
                        relativePath = "shell/flag_probe.png",
                        actual = blackened,
                        updateMode = ScreenshotBaselineSupport.isUpdateMode(),
                        envLookup = { key -> if (key == "CI") "true" else null },
                        baselineFileOverride = targetFile,
                    )
                }.exceptionOrNull()
                assertTrue("Expected normal verification failure (not update mode) for '$disabledVal'", mismatchErr is AssertionError)
                ScreenshotBaselineSupport.diffOutputDir("shell/flag_probe.png").deleteRecursively()
            }

            listOf("yes", "on", "1", "true").forEach { enabledVal ->
                System.setProperty(ScreenshotBaselineSupport.UPDATE_PROPERTY, enabledVal)
                assertTrue("isUpdateMode must be true for '$enabledVal'", ScreenshotBaselineSupport.isUpdateMode())
                val ciErr = runCatching {
                    ScreenshotBaselineSupport.requireUpdateAllowed(envLookup = { key -> if (key == "CI") "true" else null })
                }.exceptionOrNull()
                assertTrue("Expected CI guard for '$enabledVal'", ciErr is IllegalStateException)
            }
        } finally {
            if (prevProp == null) {
                System.clearProperty(ScreenshotBaselineSupport.UPDATE_PROPERTY)
            } else {
                System.setProperty(ScreenshotBaselineSupport.UPDATE_PROPERTY, prevProp)
            }
            tmpDir.deleteRecursively()
            original.recycle()
            blackened.recycle()
        }
    }

    @Test
    fun excessiveDiffAndDimensionMismatchFailWithDiffBitmap() {
        val expected = solidBitmap(20, 20, Color.WHITE)
        val altered = solidBitmap(20, 20, Color.WHITE).apply {
            for (x in 0 until 20) {
                for (y in 0 until 3) {
                    setPixel(x, y, Color.BLACK)
                }
            }
        }
        val wrongSize = solidBitmap(21, 20, Color.WHITE)

        val diffResult = ScreenshotBaselineSupport.compareBitmaps(expected, altered)
        assertFalse(diffResult.matched)
        assertEquals(60, diffResult.diffPixels)
        assertNotNull(diffResult.diffBitmap)
        assertEquals(Color.MAGENTA, diffResult.diffBitmap!!.getPixel(0, 0))

        val sizeResult = ScreenshotBaselineSupport.compareBitmaps(expected, wrongSize)
        assertFalse(sizeResult.matched)
        assertTrue(sizeResult.dimensionMismatch)
    }

    @Test
    fun missingBaselineThrowsActionableUpdateInstruction() {
        val sample = solidBitmap(10, 10, Color.BLUE)
        val prev = System.getProperty(ScreenshotBaselineSupport.UPDATE_PROPERTY)
        try {
            System.clearProperty(ScreenshotBaselineSupport.UPDATE_PROPERTY)
            val err = runCatching {
                ScreenshotBaselineSupport.assertMatchesBaselineInternal(
                    relativePath = "nonexistent/missing_baseline_test_only.png",
                    actual = sample,
                    updateMode = false,
                )
            }.exceptionOrNull()
            assertTrue(err is AssertionError)
            assertTrue(err!!.message!!.contains(ScreenshotBaselineSupport.UPDATE_PROPERTY))
        } finally {
            if (prev != null) {
                System.setProperty(ScreenshotBaselineSupport.UPDATE_PROPERTY, prev)
            }
            sample.recycle()
        }
    }

    @Test
    fun mismatchBaselineWritesDiffArtifacts() {
        val expected = solidBitmap(20, 20, Color.WHITE)
        val actual = solidBitmap(20, 20, Color.BLACK)
        val rel = "test_tmp_comparator_mismatch.png"
        val tmpDir = createTempDirectory("rn_cmp_diff").toFile()
        val baselineFile = File(tmpDir, rel)
        val diffDir = ScreenshotBaselineSupport.diffOutputDir(rel)
        try {
            baselineFile.outputStream().use { expected.compress(Bitmap.CompressFormat.PNG, 100, it) }

            val err = runCatching {
                ScreenshotBaselineSupport.assertMatchesBaselineInternal(
                    relativePath = rel,
                    actual = actual,
                    updateMode = false,
                    baselineFileOverride = baselineFile,
                )
            }.exceptionOrNull()
            assertTrue(err is AssertionError)
            assertTrue(File(diffDir, "expected.png").isFile)
            assertTrue(File(diffDir, "actual.png").isFile)
            assertTrue(File(diffDir, "diff.png").isFile)
        } finally {
            tmpDir.deleteRecursively()
            diffDir.deleteRecursively()
            expected.recycle()
            actual.recycle()
        }
    }

    @Test
    fun updateModeIsRefusedInCiAndDoesNotOverwriteBaselineWhileAllowedLocally() {
        val original = solidBitmap(16, 16, Color.WHITE)
        val blackened = solidBitmap(16, 16, Color.BLACK)
        val tmpDir = createTempDirectory("rn_ci_guard").toFile()
        val targetFile = File(tmpDir, "shell_probe.png")
        try {
            targetFile.outputStream().use { original.compress(Bitmap.CompressFormat.PNG, 100, it) }

            // CI=true refuses update mode and leaves original intact
            val ciErr = runCatching {
                ScreenshotBaselineSupport.assertMatchesBaselineInternal(
                    relativePath = "shell/shell_probe.png",
                    actual = blackened,
                    updateMode = true,
                    envLookup = { key -> if (key == "CI") "true" else null },
                    baselineFileOverride = targetFile,
                )
            }.exceptionOrNull()
            assertTrue("Expected IllegalStateException when CI=true", ciErr is IllegalStateException)
            assertTrue(ciErr!!.message!!.contains("CI"))

            // GITHUB_ACTIONS=true also refuses update mode
            val ghaErr = runCatching {
                ScreenshotBaselineSupport.assertMatchesBaselineInternal(
                    relativePath = "shell/shell_probe.png",
                    actual = blackened,
                    updateMode = true,
                    envLookup = { key -> if (key == "GITHUB_ACTIONS") "true" else null },
                    baselineFileOverride = targetFile,
                )
            }.exceptionOrNull()
            assertTrue("Expected IllegalStateException when GITHUB_ACTIONS=true", ghaErr is IllegalStateException)

            val decodedAfterCiRefusal = BitmapFactory.decodeFile(targetFile.absolutePath)
            assertEquals("Baseline must remain untouched after CI refusal", Color.WHITE, decodedAfterCiRefusal.getPixel(4, 4))
            decodedAfterCiRefusal.recycle()

            // Local non-CI explicit update succeeds and overwrites cleanly
            ScreenshotBaselineSupport.assertMatchesBaselineInternal(
                relativePath = "shell/shell_probe.png",
                actual = blackened,
                updateMode = true,
                envLookup = { null },
                baselineFileOverride = targetFile,
            )
            val decodedAfterLocalUpdate = BitmapFactory.decodeFile(targetFile.absolutePath)
            assertEquals("Local opt-in update should write new bitmap", Color.BLACK, decodedAfterLocalUpdate.getPixel(4, 4))
            decodedAfterLocalUpdate.recycle()
        } finally {
            tmpDir.deleteRecursively()
            original.recycle()
            blackened.recycle()
        }
    }

    @Test
    fun checkedInRootManifestMatchesExact77BaselinesBidirectionally() {
        assertEquals(19, B3ShellBaselineTest.EXPECTED_BASELINE_PATHS.size)
        assertEquals(58, B4ComponentsBaselineTest.EXPECTED_BASELINE_PATHS.size)
        val expectedAll = B3ShellBaselineTest.EXPECTED_BASELINE_PATHS + B4ComponentsBaselineTest.EXPECTED_BASELINE_PATHS
        assertEquals(77, expectedAll.size)

        ScreenshotBaselineSupport.verifyDirectoryManifest("shell", B3ShellBaselineTest.EXPECTED_BASELINE_PATHS)
        ScreenshotBaselineSupport.verifyDirectoryManifest("components", B4ComponentsBaselineTest.EXPECTED_BASELINE_PATHS)
        ScreenshotBaselineSupport.verifyRootManifest(expectedAll)
    }

    @Test
    fun directoryManifestFailsOnMissingAndExtraOrphanBaselines() {
        val tmpRoot = createTempDirectory("rn_manifest_test").toFile()
        try {
            val shellDir = File(tmpRoot, "shell").apply { mkdirs() }
            val compDir = File(tmpRoot, "components").apply { mkdirs() }
            File(tmpRoot, "README.md").writeText("docs")
            File(shellDir, "a.png").writeBytes(byteArrayOf(1))
            File(shellDir, "b.png").writeBytes(byteArrayOf(1))
            File(compDir, "c.png").writeBytes(byteArrayOf(1))

            // Exact match succeeds
            ScreenshotBaselineSupport.verifyDirectoryManifest("shell", setOf("shell/a.png", "shell/b.png"), tmpRoot)
            ScreenshotBaselineSupport.verifyRootManifest(setOf("shell/a.png", "shell/b.png", "components/c.png"), rootDir = tmpRoot)

            // Extra orphan PNG in shell/ fails
            val orphanShell = File(shellDir, "orphan_probe.png").apply { writeBytes(byteArrayOf(2)) }
            val extraErr = runCatching {
                ScreenshotBaselineSupport.verifyDirectoryManifest("shell", setOf("shell/a.png", "shell/b.png"), tmpRoot)
            }.exceptionOrNull()
            assertTrue(extraErr is AssertionError)
            assertTrue(extraErr!!.message!!.contains("Extra/orphan"))
            assertTrue(extraErr.message!!.contains("shell/orphan_probe.png"))
            orphanShell.delete()

            // Extra stray file at root fails
            val orphanRoot = File(tmpRoot, "stray.png").apply { writeBytes(byteArrayOf(2)) }
            val rootExtraErr = runCatching {
                ScreenshotBaselineSupport.verifyRootManifest(setOf("shell/a.png", "shell/b.png", "components/c.png"), rootDir = tmpRoot)
            }.exceptionOrNull()
            assertTrue(rootExtraErr is AssertionError)
            assertTrue(rootExtraErr!!.message!!.contains("stray.png"))
            orphanRoot.delete()

            // Missing expected file fails
            File(shellDir, "b.png").delete()
            val missingErr = runCatching {
                ScreenshotBaselineSupport.verifyDirectoryManifest("shell", setOf("shell/a.png", "shell/b.png"), tmpRoot)
            }.exceptionOrNull()
            assertTrue(missingErr is AssertionError)
            assertTrue(missingErr!!.message!!.contains("Missing"))
            assertTrue(missingErr.message!!.contains("shell/b.png"))
        } finally {
            tmpRoot.deleteRecursively()
        }
    }
}
