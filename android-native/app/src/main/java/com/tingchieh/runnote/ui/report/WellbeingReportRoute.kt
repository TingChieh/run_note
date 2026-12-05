package com.tingchieh.runnote.ui.report

import android.content.ActivityNotFoundException
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tingchieh.runnote.data.WellbeingRemote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Clock

/**
 * Binds the wellbeing report & CSV export screen to its navigation entry. All report data lives
 * strictly in memory inside [WellbeingReportViewModel] and is discarded when popped or on account
 * switch; CSV exports are written only to app cache right before handing off to Android's share sheet.
 */
@Composable
fun WellbeingReportRoute(
    remote: WellbeingRemote,
    isOnline: () -> Boolean,
    accountKey: String,
    accountTimezone: String?,
    clock: Clock? = null,
) {
    val context = LocalContext.current
    val viewModel: WellbeingReportViewModel = viewModel(
        key = "wellbeing_report_$accountKey",
        factory = WellbeingReportViewModel.factory(accountKey, accountTimezone, remote, isOnline, clock),
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            WellbeingCsvShare.cleanupStale(WellbeingCsvShare.exportDirectory(context.cacheDir))
        }
    }

    val pending = state.pendingShare
    LaunchedEffect(pending?.id) {
        val share = pending ?: return@LaunchedEffect
        val fileResult = withContext(Dispatchers.IO) {
            runCatching { WellbeingCsvShare.writeExportToCache(context.cacheDir, share.export) }
        }
        fileResult.fold(
            onSuccess = { file ->
                val launchResult = runCatching {
                    val chooser = WellbeingCsvShare.createShareChooser(context, file)
                    context.startActivity(chooser)
                    file.name
                }
                launchResult.fold(
                    onSuccess = { name -> viewModel.onShareSuccess(share.id, name) },
                    onFailure = { error ->
                        val message = if (error is ActivityNotFoundException) {
                            "未找到可接收 CSV 文件的应用"
                        } else {
                            "无法打开系统分享面板，请重试"
                        }
                        viewModel.onShareFailed(share.id, message)
                    },
                )
            },
            onFailure = {
                viewModel.onShareFailed(share.id, "保存临时 CSV 文件失败，请重试")
            },
        )
    }

    WellbeingReportScreen(
        state = state,
        actions = WellbeingReportActions(
            onSelectMode = viewModel::selectMode,
            onCustomStartChange = viewModel::updateCustomStart,
            onCustomEndChange = viewModel::updateCustomEnd,
            onApplyCustomRange = viewModel::applyCustomRange,
            onRegenerate = viewModel::regenerate,
            onRetry = viewModel::retry,
            onExportCsv = viewModel::exportCsv,
            onRetryExport = viewModel::retryFailedExport,
        ),
    )
}
