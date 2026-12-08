package com.tingchieh.runnote.ui.health

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.tingchieh.runnote.health.HealthPolicy
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteButtonEmphasis
import com.tingchieh.runnote.ui.navigation.runNoteScrollBottomPadding
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import java.time.ZoneId

const val HEALTH_PRIVACY_SUMMARY =
    "只读：数据仅在本机读取并显示，不写回 Health Connect、不写入运动记录、不离线保存，也不发给任何第三方。" +
        "只有你在“云端副本”中主动开启并点上传时，才会把当天的汇总数值上传到你自己的 RunNote 服务器。"

/** Health Connect on its own, for builds without the wellbeing journal. */
@Composable
fun HealthScreen(
    state: HealthUiState,
    onBack: () -> Unit,
    onRequestPermissions: () -> Unit,
    onManagePermissions: () -> Unit,
    onInstallProvider: () -> Unit,
    onRetry: () -> Unit,
    onPreviousDay: () -> Unit,
    onNextDay: () -> Unit,
    modifier: Modifier = Modifier,
    zone: ZoneId = ZoneId.systemDefault(),
    showBackButton: Boolean = true,
    scrollToTopTrigger: Int = 0,
    onToday: () -> Unit = {},
) {
    val scrollState = rememberScrollState()
    val reduceMotion = RunNoteTheme.reduceMotion
    var lastHandledScrollTrigger by remember { mutableIntStateOf(scrollToTopTrigger) }
    LaunchedEffect(scrollToTopTrigger) {
        if (scrollToTopTrigger > lastHandledScrollTrigger) {
            lastHandledScrollTrigger = scrollToTopTrigger
            if (reduceMotion) scrollState.scrollTo(0) else scrollState.animateScrollTo(0)
        }
    }
    var showPrivacy by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .verticalScroll(scrollState)
            .padding(
                start = RunNoteTheme.layout.appPageMarginPhone,
                top = RunNoteTheme.androidSpacing.space4,
                end = RunNoteTheme.layout.appPageMarginPhone,
                bottom = runNoteScrollBottomPadding(),
            )
            .testTag("health_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
    ) {
        val column = Modifier.widthIn(max = RunNoteTheme.dimens.contentMaxWidthSingle).fillMaxWidth()
        if (showBackButton) {
            RunNoteButton(
                text = "返回",
                onClick = onBack,
                emphasis = RunNoteButtonEmphasis.Outlined,
                modifier = column.testTag("health_back"),
            )
        }
        (state as? HealthUiState.Ready)?.let { ready ->
            HealthDateBar(
                label = healthDateLabel(ready.date, ready.today),
                caption = "可查看最近 ${HealthPolicy.HISTORY_DAYS + 1} 天",
                canGoPrevious = ready.canGoPrevious,
                canGoNext = ready.canGoNext,
                isToday = ready.date == ready.today,
                onPrevious = onPreviousDay,
                onNext = onNextDay,
                onToday = onToday,
                tagPrefix = "health",
                modifier = column,
            )
        }
        HealthPrivacyLine(
            text = HEALTH_PRIVACY_LINE,
            onInfo = { showPrivacy = true },
            tag = "health_privacy",
            modifier = column,
        )
        HealthContent(
            state = state,
            actions = HealthContentActions(onRequestPermissions, onManagePermissions, onInstallProvider, onRetry),
            zone = zone,
            keyTagPrefix = "health_metric",
            modifier = column,
        )
    }
    if (showPrivacy) HealthPrivacySheet(onDismiss = { showPrivacy = false })
}
