package com.tingchieh.runnote.ui.appearance

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingchieh.runnote.ui.components.RunNoteBannerTone
import com.tingchieh.runnote.ui.components.RunNoteCard
import com.tingchieh.runnote.ui.components.RunNoteInlineBanner
import com.tingchieh.runnote.ui.components.RunNoteListRow
import com.tingchieh.runnote.ui.components.RunNoteSectionHeader
import com.tingchieh.runnote.ui.components.RunNoteSegmentOption
import com.tingchieh.runnote.ui.components.RunNoteSegmentedSelector
import com.tingchieh.runnote.ui.components.RunNoteSurfaceLevel
import com.tingchieh.runnote.ui.navigation.runNoteScrollBottomPadding
import com.tingchieh.runnote.ui.theme.AppearancePreference
import com.tingchieh.runnote.ui.theme.AppearancePreferenceStore
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.ui.theme.ThemeMode
import com.tingchieh.runnote.ui.theme.supportsDynamicColor

fun formatThemeModeLabel(mode: ThemeMode): String = when (mode) {
    ThemeMode.SYSTEM -> "跟随系统"
    ThemeMode.LIGHT -> "浅色"
    ThemeMode.DARK -> "深色"
}

fun formatAppearanceSummary(
    preference: AppearancePreference,
    dynamicColorSupported: Boolean = supportsDynamicColor(),
): String {
    val modeLabel = formatThemeModeLabel(preference.themeMode)
    val colorLabel = if (dynamicColorSupported && preference.useSystemColor) "系统取色" else "品牌色"
    return "$modeLabel · $colorLabel"
}

@Composable
fun AppearanceRoute(
    store: AppearancePreferenceStore,
    modifier: Modifier = Modifier,
    sdkInt: Int = Build.VERSION.SDK_INT,
) {
    val preference by store.preference.collectAsStateWithLifecycle()
    AppearanceScreen(
        preference = preference,
        onSelectThemeMode = store::setThemeMode,
        onSetUseSystemColor = store::setUseSystemColor,
        dynamicColorSupported = supportsDynamicColor(sdkInt),
        modifier = modifier,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppearanceScreen(
    preference: AppearancePreference,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onSetUseSystemColor: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    dynamicColorSupported: Boolean = supportsDynamicColor(),
) {
    val scheme = MaterialTheme.colorScheme
    val fixed = RunNoteTheme.fixed
    val modeOptions = listOf(
        RunNoteSegmentOption(ThemeMode.SYSTEM, "跟随系统", testTag = "appearance_mode_system"),
        RunNoteSegmentOption(ThemeMode.LIGHT, "浅色", testTag = "appearance_mode_light"),
        RunNoteSegmentOption(ThemeMode.DARK, "深色", testTag = "appearance_mode_dark"),
    )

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
            .testTag("appearance_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = RunNoteTheme.dimens.contentMaxWidthSingle),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space5),
        ) {
            // Theme mode section
            Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
                RunNoteSectionHeader(title = "主题模式", compact = true)
                RunNoteCard(level = RunNoteSurfaceLevel.Low) {
                    RunNoteSegmentedSelector(
                        options = modeOptions,
                        selectedValue = preference.themeMode,
                        onSelect = onSelectThemeMode,
                        modifier = Modifier.testTag("appearance_mode_selector"),
                    )
                    Text(
                        text = "外观偏好仅保存在本机，切换后立即生效，不会中断跑步记录。",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }

            // Dynamic color (Material You) section
            Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
                RunNoteSectionHeader(title = "配色", compact = true)
                if (dynamicColorSupported) {
                    RunNoteCard(
                        level = RunNoteSurfaceLevel.Low,
                        contentPadding = PaddingValues(),
                    ) {
                        RunNoteListRow(
                            headline = "使用系统取色",
                            supportingText = "跟随系统壁纸调整界面配色；图表、地图、健康指标与记录状态保持固定配色",
                            trailingContent = {
                                Switch(
                                    checked = preference.useSystemColor,
                                    onCheckedChange = null,
                                )
                            },
                            itemModifier = Modifier
                                .toggleable(
                                    value = preference.useSystemColor,
                                    role = Role.Switch,
                                    onValueChange = onSetUseSystemColor,
                                )
                                .testTag("appearance_system_color_switch"),
                            modifier = Modifier.testTag("appearance_system_color_row"),
                        )
                    }
                } else {
                    RunNoteInlineBanner(
                        message = "系统取色需要 Android 12（API 31）及以上版本，当前设备固定使用 RunNote 品牌配色。",
                        tone = RunNoteBannerTone.Info,
                        modifier = Modifier.testTag("appearance_system_color_unavailable"),
                    )
                }
            }

            // Live palette preview
            Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
                RunNoteSectionHeader(title = "当前效果预览", compact = true)
                RunNoteCard(
                    level = RunNoteSurfaceLevel.Low,
                    modifier = Modifier.testTag("appearance_preview_card"),
                ) {
                    Text(
                        text = formatAppearanceSummary(preference, dynamicColorSupported),
                        style = MaterialTheme.typography.titleSmall,
                        color = scheme.onSurface,
                        modifier = Modifier.testTag("appearance_preview_summary"),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
                        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                    ) {
                        ColorSwatch(label = "主操作", color = scheme.primary)
                        ColorSwatch(label = "界面容器", color = scheme.secondaryContainer)
                        ColorSwatch(label = "数据主色", color = fixed.dataPrimary)
                        ColorSwatch(label = "峰值高亮", color = fixed.dataHighlight)
                        ColorSwatch(label = "记录中", color = fixed.recordingPill)
                    }
                    Text(
                        text = "数据主色、峰值高亮与记录中状态始终使用固定高对比配色。",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ColorSwatch(
    label: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier.semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
    ) {
        Box(
            modifier = Modifier
                .size(RunNoteTheme.androidSpacing.space5)
                .clip(RunNoteTheme.androidShapes.full)
                .background(color)
                .border(
                    width = RunNoteTheme.borders.hairline,
                    color = scheme.outline,
                    shape = RunNoteTheme.androidShapes.full,
                ),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
        )
    }
}
