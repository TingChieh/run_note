package com.tingchieh.runnote.testing

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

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
        val oneDiffPixel = solidBitmap(100, 100, Color.rgb(24, 116, 92)).apply {
            setPixel(0, 0, Color.RED)
        }

        val exactDiff = ScreenshotBaselineSupport.compareBitmaps(expected, exact)
        assertTrue(exactDiff.matched)
        assertEquals(0, exactDiff.diffPixels)

        val deltaDiff = ScreenshotBaselineSupport.compareBitmaps(expected, withinChannelDelta)
        assertTrue(deltaDiff.matched)
        assertEquals(0, deltaDiff.diffPixels)
        assertEquals(2, deltaDiff.maxObservedChannelDelta)

        // 1/10,000 = 0.0001 <= default 0.002 tolerance
        val tinyFractionDiff = ScreenshotBaselineSupport.compareBitmaps(expected, oneDiffPixel)
        assertTrue(tinyFractionDiff.matched)
        assertEquals(1, tinyFractionDiff.diffPixels)
    }

    @Test
    fun excessiveDiffAndDimensionMismatchFailWithDiffBitmap() {
        val expected = solidBitmap(20, 20, Color.WHITE)
        val altered = solidBitmap(20, 20, Color.WHITE).apply {
            // Change 40 / 400 = 10% pixels beyond tolerance
            for (x in 0 until 20) {
                for (y in 0 until 2) {
                    setPixel(x, y, Color.BLACK)
                }
            }
        }
        val wrongSize = solidBitmap(21, 20, Color.WHITE)

        val diffResult = ScreenshotBaselineSupport.compareBitmaps(expected, altered)
        assertFalse(diffResult.matched)
        assertEquals(40, diffResult.diffPixels)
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
                ScreenshotBaselineSupport.assertMatchesBaseline(
                    relativePath = "nonexistent/missing_baseline_test_only.png",
                    actual = sample,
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
        val baselineFile = ScreenshotBaselineSupport.baselineSourceFile(rel)
        val diffDir = ScreenshotBaselineSupport.diffOutputDir(rel)
        val prev = System.getProperty(ScreenshotBaselineSupport.UPDATE_PROPERTY)
        try {
            baselineFile.parentFile?.mkdirs()
            baselineFile.outputStream().use { expected.compress(Bitmap.CompressFormat.PNG, 100, it) }
            System.clearProperty(ScreenshotBaselineSupport.UPDATE_PROPERTY)

            val err = runCatching {
                ScreenshotBaselineSupport.assertMatchesBaseline(rel, actual)
            }.exceptionOrNull()
            assertTrue(err is AssertionError)
            assertTrue(File(diffDir, "expected.png").isFile)
            assertTrue(File(diffDir, "actual.png").isFile)
            assertTrue(File(diffDir, "diff.png").isFile)
        } finally {
            if (prev != null) {
                System.setProperty(ScreenshotBaselineSupport.UPDATE_PROPERTY, prev)
            }
            baselineFile.delete()
            diffDir.deleteRecursively()
            expected.recycle()
            actual.recycle()
        }
    }
}
