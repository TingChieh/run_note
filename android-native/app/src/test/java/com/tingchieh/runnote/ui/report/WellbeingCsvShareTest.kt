package com.tingchieh.runnote.ui.report

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.tingchieh.runnote.wellbeing.WellbeingCsvExport
import com.tingchieh.runnote.wellbeing.WellbeingCsvKind
import com.tingchieh.runnote.wellbeing.WellbeingReportMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WellbeingCsvShareTest {

    private val start = LocalDate.parse("2026-11-27")
    private val end = LocalDate.parse("2026-12-03")

    @Test
    fun sanitizesMaliciousFilenamesToCanonicalPattern() {
        assertEquals(
            "wellbeing-entries-2026-11-27_2026-12-03.csv",
            WellbeingReportMath.sanitizeCsvFilename(
                WellbeingCsvKind.ENTRIES,
                start,
                end,
                "attachment; filename=\"../../etc/passwd\"",
            ),
        )
        assertEquals(
            "wellbeing-doses-2026-11-27_2026-12-03.csv",
            WellbeingReportMath.sanitizeCsvFilename(
                WellbeingCsvKind.DOSES,
                start,
                end,
                "attachment; filename=\"bad\r\nname?.csv\"",
            ),
        )
        assertEquals(
            "wellbeing-symptoms-2026-11-27_2026-12-03.csv",
            WellbeingReportMath.sanitizeCsvFilename(
                WellbeingCsvKind.SYMPTOMS,
                start,
                end,
                "attachment; filename=\"wellbeing-symptoms-2026-11-27_2026-12-03.csv\"",
            ),
        )
    }

    @Test
    fun writesToImmutableUniqueSubdirsPreservesOldFileProviderUriAndBuildsShareIntent() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val exportDir = WellbeingCsvShare.exportDirectory(context.cacheDir)
        exportDir.deleteRecursively()

        val firstBytes = "\uFEFF日期,开心程度\r\n2026-11-27,4\r\n".toByteArray(Charsets.UTF_8)
        val secondBytes = "\uFEFF日期,开心程度\r\n2026-11-27,9\r\n".toByteArray(Charsets.UTF_8)

        val firstFile = WellbeingCsvShare.writeExportToCache(
            cacheDir = context.cacheDir,
            export = WellbeingCsvExport(
                kind = WellbeingCsvKind.ENTRIES,
                start = start,
                end = end,
                suggestedFilename = "../../evil.csv",
                bytes = firstBytes,
            ),
            nowMs = 10_000_000L,
            staleMaxAgeMs = 100_000L,
        )
        assertEquals("wellbeing-entries-2026-11-27_2026-12-03.csv", firstFile.name)
        val firstUniqueDir = firstFile.parentFile
        assertNotNull(firstUniqueDir)
        assertNotEquals(exportDir.canonicalFile, firstUniqueDir!!.canonicalFile)
        assertEquals(exportDir.canonicalFile, firstUniqueDir.parentFile?.canonicalFile)

        val firstChooser = WellbeingCsvShare.createShareChooser(context, firstFile)
        assertEquals(Intent.ACTION_CHOOSER, firstChooser.action)
        @Suppress("DEPRECATION")
        val firstTarget = firstChooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        assertNotNull(firstTarget)
        assertEquals(Intent.ACTION_SEND, firstTarget!!.action)
        assertEquals("text/csv", firstTarget.type)
        assertEquals(firstFile.name, firstTarget.getStringExtra(Intent.EXTRA_TITLE))
        assertTrue((firstTarget.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
        @Suppress("DEPRECATION")
        val firstUri = firstTarget.getParcelableExtra<android.net.Uri>(Intent.EXTRA_STREAM)
        assertNotNull(firstUri)
        assertEquals("${context.packageName}.fileprovider", firstUri!!.authority)
        assertTrue(firstUri.toString().contains("wellbeing-entries-2026-11-27_2026-12-03.csv"))

        // Second export with identical kind + dates (and same clock) must not overwrite first export.
        val secondFile = WellbeingCsvShare.writeExportToCache(
            cacheDir = context.cacheDir,
            export = WellbeingCsvExport(
                kind = WellbeingCsvKind.ENTRIES,
                start = start,
                end = end,
                suggestedFilename = "wellbeing-entries-2026-11-27_2026-12-03.csv",
                bytes = secondBytes,
            ),
            nowMs = 10_000_000L,
            staleMaxAgeMs = 100_000L,
        )
        val secondChooser = WellbeingCsvShare.createShareChooser(context, secondFile)
        @Suppress("DEPRECATION")
        val secondUri = secondChooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
            .getParcelableExtra<android.net.Uri>(Intent.EXTRA_STREAM)!!

        assertNotEquals(firstFile.canonicalPath, secondFile.canonicalPath)
        assertNotEquals(firstFile.parentFile?.canonicalPath, secondFile.parentFile?.canonicalPath)
        assertEquals("wellbeing-entries-2026-11-27_2026-12-03.csv", secondFile.name)
        assertEquals(exportDir.canonicalFile, secondFile.parentFile?.parentFile?.canonicalFile)
        assertNotEquals(firstUri, secondUri)

        // Old file and old FileProvider URI must still return first export bytes after second write.
        assertTrue(firstFile.readBytes().contentEquals(firstBytes))
        assertTrue(secondFile.readBytes().contentEquals(secondBytes))
        val uri1Bytes = context.contentResolver.openInputStream(firstUri)?.use { it.readBytes() }
        val uri2Bytes = context.contentResolver.openInputStream(secondUri)?.use { it.readBytes() }
        assertNotNull(uri1Bytes)
        assertNotNull(uri2Bytes)
        assertTrue(uri1Bytes!!.contentEquals(firstBytes))
        assertTrue(uri2Bytes!!.contentEquals(secondBytes))
    }

    @Test
    fun cleanupStaleDeletesExpiredSubdirsAndFilesProtectsActiveDirAndClearsAll() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val exportDir = WellbeingCsvShare.exportDirectory(context.cacheDir)
        exportDir.deleteRecursively()
        exportDir.mkdirs()

        val staleFlat = File(exportDir, "wellbeing-entries-2026-10-01_2026-10-07.csv").apply {
            writeText("stale")
            setLastModified(1_000L)
        }
        val recentFlat = File(exportDir, "wellbeing-doses-2026-11-20_2026-11-26.csv").apply {
            writeText("recent")
            setLastModified(9_950_000L)
        }
        val staleSubdir = File(exportDir, "1000-old-uuid").apply { mkdirs() }
        val staleSubdirFile = File(staleSubdir, "wellbeing-entries-2026-10-01_2026-10-07.csv").apply {
            writeText("stale-subdir")
        }
        staleSubdir.setLastModified(1_000L)

        val recentSubdir = File(exportDir, "9950000-recent-uuid").apply { mkdirs() }
        val recentSubdirFile = File(recentSubdir, "wellbeing-doses-2026-11-20_2026-11-26.csv").apply {
            writeText("recent-subdir")
        }
        recentSubdir.setLastModified(9_950_000L)

        val activeFile = WellbeingCsvShare.writeExportToCache(
            cacheDir = context.cacheDir,
            export = WellbeingCsvExport(
                kind = WellbeingCsvKind.SYMPTOMS,
                start = start,
                end = end,
                suggestedFilename = "wellbeing-symptoms-2026-11-27_2026-12-03.csv",
                bytes = "header\r\n".toByteArray(Charsets.UTF_8),
            ),
            nowMs = 10_000_000L,
            staleMaxAgeMs = 100_000L,
        )

        assertFalse("stale flat export should be cleaned up", staleFlat.exists())
        assertTrue("recent flat export should remain", recentFlat.exists())
        assertFalse("stale subdir should be deleted recursively", staleSubdir.exists())
        assertFalse("stale subdir file should be deleted", staleSubdirFile.exists())
        assertTrue("recent subdir should remain", recentSubdir.exists())
        assertTrue("recent subdir file should remain", recentSubdirFile.exists())
        assertTrue(activeFile.exists())

        // Even with maxAge = 0, excludeDir prevents deleting the active export directory.
        val deleted = WellbeingCsvShare.cleanupStale(
            exportDir = exportDir,
            nowMs = 10_000_000L,
            staleMaxAgeMs = 0L,
            excludeDir = activeFile.parentFile!!,
        )
        assertTrue(activeFile.exists())
        // recentFlat and recentSubdir have mtime <= 10_000_000L when staleMaxAgeMs == 0L, activeDir stays.
        assertEquals(2, deleted)

        assertTrue(WellbeingCsvShare.clearAll(context.cacheDir))
        assertFalse(activeFile.exists())
        assertFalse(exportDir.exists())
    }
}
