package com.tingchieh.runnote.ui.report

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.tingchieh.runnote.wellbeing.WellbeingCsvExport
import com.tingchieh.runnote.wellbeing.WellbeingCsvKind
import com.tingchieh.runnote.wellbeing.WellbeingReportMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun writesInsideAppCacheCleansStaleFilesAndBuildsFileProviderShareIntent() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val exportDir = WellbeingCsvShare.exportDirectory(context.cacheDir)
        exportDir.deleteRecursively()
        exportDir.mkdirs()

        val stale = File(exportDir, "wellbeing-entries-2026-10-01_2026-10-07.csv").apply {
            writeText("stale")
            setLastModified(1_000L)
        }
        val recent = File(exportDir, "wellbeing-doses-2026-11-20_2026-11-26.csv").apply {
            writeText("recent")
            setLastModified(9_950_000L)
        }

        val csvBytes = "\uFEFF日期,开心程度\r\n2026-11-27,7\r\n".toByteArray(Charsets.UTF_8)
        val written = WellbeingCsvShare.writeExportToCache(
            cacheDir = context.cacheDir,
            export = WellbeingCsvExport(
                kind = WellbeingCsvKind.ENTRIES,
                start = start,
                end = end,
                suggestedFilename = "../../evil.csv",
                bytes = csvBytes,
            ),
            nowMs = 10_000_000L,
            staleMaxAgeMs = 100_000L,
        )

        assertFalse("stale export should be cleaned up", stale.exists())
        assertTrue("recent export should remain", recent.exists())
        assertTrue(written.exists())
        assertEquals("wellbeing-entries-2026-11-27_2026-12-03.csv", written.name)
        assertEquals(exportDir.canonicalFile, written.parentFile?.canonicalFile)
        assertTrue(written.readBytes().contentEquals(csvBytes))

        val chooser = WellbeingCsvShare.createShareChooser(context, written)
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        @Suppress("DEPRECATION")
        val target = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        assertNotNull(target)
        assertEquals(Intent.ACTION_SEND, target!!.action)
        assertEquals("text/csv", target.type)
        assertEquals(written.name, target.getStringExtra(Intent.EXTRA_TITLE))
        assertTrue((target.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
        @Suppress("DEPRECATION")
        val uri = target.getParcelableExtra<android.net.Uri>(Intent.EXTRA_STREAM)
        assertNotNull(uri)
        assertEquals("${context.packageName}.fileprovider", uri!!.authority)
        assertTrue(uri.toString().contains("wellbeing-entries-2026-11-27_2026-12-03.csv"))
    }
}
