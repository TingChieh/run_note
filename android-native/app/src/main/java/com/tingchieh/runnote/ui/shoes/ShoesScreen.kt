package com.tingchieh.runnote.ui.shoes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import com.tingchieh.runnote.R
import com.tingchieh.runnote.data.CompanionFormatters
import com.tingchieh.runnote.data.ShoeItem
import com.tingchieh.runnote.data.ShoeReminder
import com.tingchieh.runnote.ui.companion.Loadable
import com.tingchieh.runnote.ui.components.RunNoteBannerTone
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteCard
import com.tingchieh.runnote.ui.components.RunNoteEmptyState
import com.tingchieh.runnote.ui.components.RunNoteErrorState
import com.tingchieh.runnote.ui.components.RunNoteInlineBanner
import com.tingchieh.runnote.ui.components.RunNoteListRow
import com.tingchieh.runnote.ui.components.RunNoteSectionHeader
import com.tingchieh.runnote.ui.components.RunNoteSkeleton
import com.tingchieh.runnote.ui.components.RunNoteSurfaceLevel
import com.tingchieh.runnote.ui.navigation.runNoteScrollBottomPadding
import com.tingchieh.runnote.ui.theme.RunNoteTheme

/** One-line status for the account page. */
fun shoesSummaryText(lists: Loadable<ShoeLists>): String = when (lists) {
    Loadable.Loading -> "正在读取…"
    is Loadable.Error -> "暂时无法读取"
    is Loadable.Content -> {
        val data = lists.data
        if (data.isEmpty) {
            "还没有跑鞋"
        } else {
            listOfNotNull(
                "使用中 ${data.active.size} 双",
                "已退役 ${data.retired.size} 双",
                data.active.count { it.reminder == ShoeReminder.DUE }.takeIf { it > 0 }?.let { "$it 双建议更换" },
                data.active.count { it.reminder == ShoeReminder.NEAR }.takeIf { it > 0 }?.let { "$it 双临近更换" },
            ).joinToString(" · ")
        }
    }
}

@Composable
fun ShoesScreen(
    state: ShoesUiState,
    onRetry: () -> Unit,
    onAddShoe: () -> Unit,
    onOpenShoe: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(scheme.surface)
            .verticalScroll(rememberScrollState())
            .padding(
                start = RunNoteTheme.dimens.pageMarginCompact,
                top = RunNoteTheme.androidSpacing.space4,
                end = RunNoteTheme.dimens.pageMarginCompact,
                bottom = runNoteScrollBottomPadding(),
            )
            .testTag("shoes_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = RunNoteTheme.dimens.contentMaxWidthSingle),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space4),
        ) {
            when (val lists = state.lists) {
                Loadable.Loading -> RunNoteSkeleton(
                    lineCount = 4,
                    contentDescription = "正在加载跑鞋列表",
                    modifier = Modifier.testTag("shoes_loading"),
                )
                is Loadable.Error -> RunNoteErrorState(
                    title = "跑鞋加载失败",
                    description = lists.message,
                    actionLabel = "重试",
                    onAction = onRetry,
                    modifier = Modifier.testTag("shoes_error"),
                )
                is Loadable.Content -> {
                    if (state.refreshError != null) {
                        RunNoteInlineBanner(
                            message = "刷新失败：${state.refreshError}",
                            tone = RunNoteBannerTone.Error,
                            actionLabel = "重试",
                            onAction = onRetry,
                            modifier = Modifier.testTag("shoes_refresh_error"),
                        )
                    }
                    if (lists.data.isEmpty) {
                        RunNoteEmptyState(
                            title = "还没有跑鞋",
                            description = "添加后可以在活动详情里绑定，并累计里程。",
                            iconRes = R.drawable.ic_rn_shoe,
                            modifier = Modifier.testTag("shoes_empty"),
                        )
                    }
                    RunNoteButton(
                        text = "添加跑鞋",
                        onClick = onAddShoe,
                        fullWidth = true,
                        modifier = Modifier
                            .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                            .testTag("shoes_add_button"),
                    )
                    ShoeSection("使用中", lists.data.active, onOpenShoe, "shoes_active")
                    ShoeSection("已退役", lists.data.retired, onOpenShoe, "shoes_retired")
                }
            }
        }
    }
}

@Composable
private fun ShoeSection(
    title: String,
    shoes: List<ShoeItem>,
    onOpenShoe: (String) -> Unit,
    tag: String,
) {
    if (shoes.isEmpty()) return
    Column(
        modifier = Modifier.testTag(tag),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
    ) {
        RunNoteSectionHeader(title = title, compact = true)
        RunNoteCard(level = RunNoteSurfaceLevel.Low, contentPadding = PaddingValues()) {
            Column {
                shoes.forEachIndexed { index, shoe ->
                    RunNoteListRow(
                        headline = shoe.name,
                        supportingText = listOfNotNull(
                            shoe.brandModel().ifBlank { null },
                            "累计 ${CompanionFormatters.formatDistanceKm(shoe.totalDistanceM)}",
                            shoe.reminderText(),
                        ).joinToString(" · "),
                        leadingIconRes = R.drawable.ic_rn_shoe,
                        trailingContent = {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_rn_chevron_right),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(RunNoteTheme.iconSizes.control),
                            )
                        },
                        onClick = { onOpenShoe(shoe.id) },
                        showDivider = index < shoes.lastIndex,
                        itemModifier = Modifier.testTag("shoe_row_${shoe.id}"),
                    )
                }
            }
        }
    }
}
