package com.tingchieh.runnote.ui.health

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.tingchieh.runnote.health.HealthMetric
import com.tingchieh.runnote.ui.components.ReceiptSheetSurface
import com.tingchieh.runnote.ui.components.RunNoteSecondaryButton
import com.tingchieh.runnote.ui.theme.RunNoteTheme

/** Privacy rationale shown when Health Connect asks why RunNote wants these permissions. */
@Composable
fun HealthRationaleScreen(onClose: () -> Unit) {
    val colors = RunNoteTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.surfaceBackground)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(
                horizontal = RunNoteTheme.layout.appPageMarginPhone,
                vertical = RunNoteTheme.spacing.space4,
            )
            .testTag("health_rationale"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space4),
    ) {
        ReceiptSheetSurface(
            title = "健康数据权限说明",
            meta = "HEALTH CONNECT · 只读",
            modifier = Modifier.widthIn(max = RunNoteTheme.layout.mobileTabbarMaxWidth),
        ) {
            listOf(
                "RunNote 只在你主动授权后读取以下指标：" +
                    HealthMetric.entries.joinToString("、") { it.label } + "。",
                HEALTH_PRIVACY_SUMMARY,
                "不向 Health Connect 写入或修改任何数据，不在后台读取，不读取运动 GPS 路线。",
                "云端健康汇总默认关闭；开启后也只上传当天的汇总数值，不上传原始记录或路线，可随时关闭并删除已上传的汇总。",
                "你可以随时在系统 Health Connect 设置中撤销全部或部分授权。",
            ).forEach {
                Text(text = it, style = RunNoteTheme.typography.body, color = colors.textDefault)
            }
        }
        RunNoteSecondaryButton(
            text = "关闭",
            onClick = onClose,
            modifier = Modifier
                .widthIn(max = RunNoteTheme.layout.mobileTabbarMaxWidth)
                .testTag("health_rationale_close"),
        )
    }
}
