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

    @Test
    fun smallHighSignalLocalizedRegressionFailsEvenOn1440x900() {
        val baselineFile = ScreenshotBaselineSupport.baselineSourceFile("shell/shell_1440x900_brand_light.png")
        assertTrue("Expected baseline file $baselineFile to exist", baselineFile.isFile)
        val expected = BitmapFactory.Options().run {
            inScaled = false
            inPreferredConfig = Bitmap.Config.ARGB_8888
            BitmapFactory.decodeFile(baselineFile.absolutePath, this)
        }!!
        val mutated = expected.copy(Bitmap.Config.ARGB_8888, true)
        try {
            // Reproduce CRQA P2 finding: fill the selected home icon rect (29,113)-(50,134)
            // with the active indicator background #e3f3d9 (~441 px out of 1,296,000 px = 0.034%).
            val indicatorBg = Color.rgb(0xE3, 0xF3, 0xD9)
            for (y in 113..134) {
                for (x in 29..50) {
                    mutated.setPixel(x, y, indicatorBg)
                }
            }
            val result = ScreenshotBaselineSupport.compareBitmaps(expected, mutated)
            assertFalse("Erasing a 22x22 icon on 1440x900 must fail localized tile check", result.matched)
            assertTrue("Expected localized tile gate to trigger", result.exceededLocalizedTile)
            assertFalse("Global 0.2% budget alone would not have caught 0.034% diff", result.exceededGlobalFraction)
            assertNotNull(result.diffBitmap)

            // Also verify a smaller 10x10 solid glyph/dot disappearance (100 px) fails on 1440x900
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
            mutated.recycle()
        }
    }

    @Test
    fun sparseGlobalDiffExceedingAbsoluteCapFailsOn1440x900() {
        val expected = solidBitmap(1440, 900, Color.WHITE)
        val mutated = solidBitmap(1440, 900, Color.WHITE).apply {
            // Scatter 1 pixel every 32px in X and Y across a 44x16 grid = 704 changed pixels (< 0.06%, <= 1 px/tile)
            for (gy in 0 until 16) {
                for (gx in 0 until 44) {
                    setPixel(gx * 32 + 4, gy * 32 + 4, Color.BLACK)
                }
            }
        }
        try {
            val result = ScreenshotBaselineSupport.compareBitmaps(expected, mutated)
            assertFalse("Global absolute changed-pixel cap (>600 px) must fail", result.matched)
            assertTrue(result.exceededGlobalAbsolute)
            assertFalse(result.exceededLocalizedTile)
        } finally {
            expected.recycle()
            mutated.recycle()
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
