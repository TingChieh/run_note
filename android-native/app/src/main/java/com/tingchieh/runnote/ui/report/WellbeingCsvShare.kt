package com.tingchieh.runnote.ui.report

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.tingchieh.runnote.wellbeing.WellbeingCsvExport
import com.tingchieh.runnote.wellbeing.WellbeingReportLimits
import com.tingchieh.runnote.wellbeing.WellbeingReportMath
import java.io.File
import java.nio.file.Files

/**
 * Writes owner CSV exports strictly into app cache (`cacheDir/wellbeing-exports/`), cleans up
 * stale export files, and constructs an explicit `ACTION_SEND` chooser via [FileProvider].
 * No CSV content is logged or persisted outside app cache.
 */
object WellbeingCsvShare {
    const val DEFAULT_STALE_MAX_AGE_MS = 10L * 60L * 1000L
    const val CSV_MIME_TYPE = "text/csv"

    fun exportDirectory(cacheDir: File): File =
        File(cacheDir, WellbeingReportLimits.CSV_CACHE_DIR)

    fun cleanupStale(
        exportDir: File,
        nowMs: Long = System.currentTimeMillis(),
        staleMaxAgeMs: Long = DEFAULT_STALE_MAX_AGE_MS,
    ): Int {
        if (!exportDir.isDirectory) return 0
        val cutoff = nowMs - staleMaxAgeMs
        var deleted = 0
        exportDir.listFiles()?.forEach { child ->
            if (child.isFile && child.lastModified() <= cutoff) {
                if (child.delete()) deleted++
            }
        }
        return deleted
    }

    fun writeExportToCache(
        cacheDir: File,
        export: WellbeingCsvExport,
        nowMs: Long = System.currentTimeMillis(),
        staleMaxAgeMs: Long = DEFAULT_STALE_MAX_AGE_MS,
    ): File {
        val dir = exportDirectory(cacheDir)
        if (!dir.exists() && !dir.mkdirs()) {
            error("无法创建临时导出目录")
        }
        cleanupStale(dir, nowMs = nowMs, staleMaxAgeMs = staleMaxAgeMs)

        val safeName = WellbeingReportMath.sanitizeCsvFilename(
            kind = export.kind,
            start = export.start,
            end = export.end,
            contentDisposition = "filename=\"${export.suggestedFilename}\"",
        )
        val target = File(dir, safeName)
        val canonicalDir = dir.canonicalFile
        val canonicalTarget = target.canonicalFile
        require(canonicalTarget.parentFile == canonicalDir) { "无效的导出文件名" }

        Files.write(canonicalTarget.toPath(), export.bytes)
        canonicalTarget.setLastModified(nowMs)
        return canonicalTarget
    }

    fun createShareChooser(context: Context, file: File): Intent {
        val authority = "${context.packageName}.fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, file)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = CSV_MIME_TYPE
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, file.name)
            clipData = ClipData.newUri(context.contentResolver, file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, "导出 CSV")
    }

    fun shareExport(context: Context, export: WellbeingCsvExport): Result<String> = runCatching {
        val file = writeExportToCache(context.cacheDir, export)
        val chooser = createShareChooser(context, file)
        try {
            context.startActivity(chooser)
        } catch (_: ActivityNotFoundException) {
            throw IllegalStateException("未找到可接收 CSV 文件的应用")
        }
        file.name
    }
}
