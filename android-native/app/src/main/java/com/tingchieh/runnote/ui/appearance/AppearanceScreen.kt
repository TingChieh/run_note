package com.tingchieh.runnote.ui.appearance

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.tanh
import com.tingchieh.runnote.ui.components.RunNoteBannerTone
import com.tingchieh.runnote.ui.components.RunNoteCard
import com.tingchieh.runnote.ui.components.RunNoteCardDefaults
import com.tingchieh.runnote.ui.components.RunNoteInlineBanner
import com.tingchieh.runnote.ui.components.RunNoteListRow
import com.tingchieh.runnote.ui.components.RunNoteSectionHeader
import com.tingchieh.runnote.ui.components.RunNoteSegmentOption
import com.tingchieh.runnote.ui.components.RunNoteSegmentedSelector
import com.tingchieh.runnote.ui.glass.GlassRecipe
import com.tingchieh.runnote.ui.glass.RunNoteGlassBackdropHost
import com.tingchieh.runnote.ui.glass.RunNoteGlassSurface
import com.tingchieh.runnote.ui.glass.supportsRealTimeGlassBlur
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
        onSetUseLiquidGlass = store::setUseLiquidGlass,
        dynamicColorSupported = supportsDynamicColor(sdkInt),
        glassBlurSupported = supportsRealTimeGlassBlur(sdkInt),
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
    onSetUseLiquidGlass: (Boolean) -> Unit = {},
    dynamicColorSupported: Boolean = supportsDynamicColor(),
    glassBlurSupported: Boolean = supportsRealTimeGlassBlur(),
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
                RunNoteCard {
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
                        contentPadding = PaddingValues(),
                    ) {
                        RunNoteListRow(
                            headline = "使用系统取色",
                            supportingText = "跟随系统壁纸调整按钮、导航与选中强调色；页面底色、卡片与数据图表保持澄净固定配色",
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

            // Material (Liquid Glass) section
            Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
                RunNoteSectionHeader(title = "材质", compact = true)
                RunNoteCard(
                    contentPadding = PaddingValues(),
                ) {
                    RunNoteListRow(
                        headline = "液态玻璃浮层",
                        supportingText = if (glassBlurSupported) {
                            "底部导航、地图浮层与滑块使用半透明玻璃；省电模式下自动改为实色"
                        } else {
                            "底部导航、地图浮层与滑块使用高光半透明材质；实时模糊需要 Android 12 及以上"
                        },
                        trailingContent = {
                            Switch(
                                checked = preference.useLiquidGlass,
                                onCheckedChange = null,
                            )
                        },
                        itemModifier = Modifier
                            .toggleable(
                                value = preference.useLiquidGlass,
                                role = Role.Switch,
                                onValueChange = onSetUseLiquidGlass,
                            )
                            .testTag("appearance_liquid_glass_switch"),
                        modifier = Modifier.testTag("appearance_liquid_glass_row"),
                    )
                }
            }

            // Live palette preview
            Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
                RunNoteSectionHeader(title = "当前效果预览", compact = true)
                RunNoteCard(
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
                        ColorSwatch(label = "强调色", color = scheme.primary)
                        ColorSwatch(label = "浅强调容器", color = scheme.primaryContainer)
                        ColorSwatch(label = "卡片底色", color = RunNoteCardDefaults.containerColor())
                        ColorSwatch(label = "数据主色", color = fixed.dataPrimary)
                        ColorSwatch(label = "记录中", color = fixed.recordingPill)
                    }
                    GlassPreviewStrip(useLiquidGlass = preference.useLiquidGlass)
                    Text(
                        text = "卡片底色、数据主色与记录中状态始终使用固定配色。",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun GlassPreviewStrip(
    useLiquidGlass: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val fixed = RunNoteTheme.fixed
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val reduceMotion = RunNoteTheme.reduceMotion
    val glassTier = RunNoteTheme.glassTier

    var isDragging by remember { mutableStateOf(false) }
    var dragVelocityPxPerSec by remember { mutableFloatStateOf(0f) }
    var dragVerticalTargetPx by remember { mutableFloatStateOf(0f) }
    var lastMoveTimeMs by remember { mutableLongStateOf(0L) }
    var pillWidthPx by remember { mutableFloatStateOf(0f) }
    var stripWidthPx by remember { mutableFloatStateOf(0f) }
    val offsetXAnim = remember { Animatable(0f) }
    val latestReduceMotion by rememberUpdatedState(reduceMotion)

    LaunchedEffect(isDragging, lastMoveTimeMs) {
        if (isDragging && abs(dragVelocityPxPerSec) > 1f) {
            delay(65L)
            dragVelocityPxPerSec = 0f
        }
    }

    val pressProgress by animateFloatAsState(
        targetValue = if (isDragging && !reduceMotion && glassTier.isGlassActive) 1f else 0f,
        animationSpec = if (reduceMotion) {
            snap()
        } else if (isDragging) {
            spring(dampingRatio = 0.56f, stiffness = 420f)
        } else {
            spring(dampingRatio = 0.72f, stiffness = 340f)
        },
        label = "appearance_glass_press",
    )
    val animatedVerticalGivePx by animateFloatAsState(
        targetValue = if (reduceMotion) 0f else dragVerticalTargetPx,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.58f, stiffness = 400f),
        label = "appearance_glass_vertical_give",
    )
    val speedNorm = if (reduceMotion) {
        0f
    } else {
        maxOf(
            (abs(dragVelocityPxPerSec) / 2200f).coerceIn(0f, 1f),
            (abs(offsetXAnim.velocity) / 2400f).coerceIn(0f, 1f),
        )
    }
    val stretchAmount by animateFloatAsState(
        targetValue = speedNorm,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.52f, stiffness = 360f),
        label = "appearance_glass_stretch",
    )
    val positionNorm = if (stripWidthPx > 1f) {
        (offsetXAnim.value / (stripWidthPx * 0.35f)).coerceIn(-1f, 1f)
    } else {
        0f
    }
    val signedVel = if (isDragging) dragVelocityPxPerSec else offsetXAnim.velocity
    val lightShift by animateFloatAsState(
        targetValue = if (reduceMotion) {
            0f
        } else {
            (positionNorm * 0.22f + (signedVel / 2600f).coerceIn(-1f, 1f) * 0.22f).coerceIn(-0.42f, 0.42f)
        },
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.74f, stiffness = 300f),
        label = "appearance_glass_light",
    )

    RunNoteGlassBackdropHost(
        modifier = modifier
            .fillMaxWidth()
            .height(RunNoteTheme.dimens.glassDockHeight)
            .clip(RunNoteTheme.androidShapes.medium)
            .border(
                width = RunNoteTheme.borders.hairline,
                color = scheme.outlineVariant,
                shape = RunNoteTheme.androidShapes.medium,
            ),
        backdropContent = {
            // Vivid geometric stripes & route wave behind the floating pill so live Snell's-law
            // curved bezel refraction and chromatic rim dispersion are immediately visible.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(scheme.surfaceContainerLow),
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val bandCount = 8
                    val step = w / bandCount
                    val stripeStroke = RunNoteTheme.androidSpacing.space2.toPx()
                    val fineStroke = RunNoteTheme.borders.rule.toPx()
                    for (i in 0..bandCount) {
                        val x = i * step
                        val color = when (i % 3) {
                            0 -> fixed.dataPrimary.copy(alpha = 0.72f)
                            1 -> fixed.dataHighlight.copy(alpha = 0.85f)
                            else -> scheme.primary.copy(alpha = 0.52f)
                        }
                        drawLine(
                            color = color,
                            start = Offset(x - h * 0.35f, h),
                            end = Offset(x + h * 0.45f, 0f),
                            strokeWidth = stripeStroke,
                            cap = StrokeCap.Round,
                        )
                    }
                    drawLine(
                        color = scheme.onSurface.copy(alpha = 0.18f),
                        start = Offset(0f, h * 0.32f),
                        end = Offset(w, h * 0.32f),
                        strokeWidth = fineStroke,
                    )
                    drawLine(
                        color = scheme.onSurface.copy(alpha = 0.18f),
                        start = Offset(0f, h * 0.68f),
                        end = Offset(w, h * 0.68f),
                        strokeWidth = fineStroke,
                    )
                }
            }
        },
        overlayContent = {
            val maxVerticalGivePx = with(density) { RunNoteTheme.androidSpacing.space1.toPx() }
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { stripWidthPx = it.width.toFloat() }
                    .pointerInput(useLiquidGlass, glassTier) {
                        val insetPx = with(density) { RunNoteTheme.androidSpacing.space2.toPx() }
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val halfStrip = size.width * 0.5f
                            val halfPill = (pillWidthPx * 0.5f).coerceAtLeast(1f)
                            val maxOffset = (halfStrip - halfPill - insetPx).coerceAtLeast(0f)
                            var prevX = down.position.x
                            val downY = down.position.y
                            var prevTime = down.uptimeMillis
                            val startOffset = (down.position.x - halfStrip).coerceIn(-maxOffset, maxOffset)
                            isDragging = true
                            dragVelocityPxPerSec = 0f
                            dragVerticalTargetPx = 0f
                            scope.launch {
                                if (latestReduceMotion) {
                                    offsetXAnim.snapTo(startOffset)
                                } else {
                                    offsetXAnim.animateTo(
                                        targetValue = startOffset,
                                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 560f),
                                    )
                                }
                            }
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    val releaseVel = dragVelocityPxPerSec.coerceIn(-3600f, 3600f)
                                    isDragging = false
                                    dragVelocityPxPerSec = 0f
                                    dragVerticalTargetPx = 0f
                                    scope.launch {
                                        if (latestReduceMotion) {
                                            offsetXAnim.snapTo(0f)
                                        } else {
                                            offsetXAnim.animateTo(
                                                targetValue = 0f,
                                                initialVelocity = releaseVel,
                                                animationSpec = spring(dampingRatio = 0.62f, stiffness = 280f),
                                            )
                                        }
                                    }
                                    break
                                }
                                change.consume()
                                val curX = change.position.x
                                val curTime = change.uptimeMillis
                                val dtSec = ((curTime - prevTime).coerceAtLeast(1L)) / 1000f
                                val instantVx = (curX - prevX) / dtSec
                                dragVelocityPxPerSec = dragVelocityPxPerSec * 0.60f + instantVx * 0.40f
                                lastMoveTimeMs = curTime
                                val rawOffset = curX - halfStrip
                                val rubberOffset = when {
                                    rawOffset < -maxOffset -> -maxOffset + (rawOffset + maxOffset) * 0.20f
                                    rawOffset > maxOffset -> maxOffset + (rawOffset - maxOffset) * 0.20f
                                    else -> rawOffset
                                }
                                dragVerticalTargetPx = tanh(((change.position.y - downY) / (maxVerticalGivePx * 8f)).toDouble())
                                    .toFloat() * maxVerticalGivePx
                                scope.launch {
                                    if (latestReduceMotion) {
                                        offsetXAnim.snapTo(rubberOffset)
                                    } else {
                                        offsetXAnim.animateTo(
                                            targetValue = rubberOffset,
                                            animationSpec = spring(dampingRatio = 0.84f, stiffness = 1400f),
                                        )
                                    }
                                }
                                prevX = curX
                                prevTime = curTime
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                // Continuous crystal morph: smooth refraction & magnification swell from rest -> active drag.
                val extraPadH = RunNoteTheme.androidSpacing.space4 * (1f + 0.22f * pressProgress + 0.30f * stretchAmount)
                val extraPadV = RunNoteTheme.androidSpacing.space2 * (1f + 0.28f * pressProgress - 0.12f * stretchAmount)
                val previewRecipe = if (glassTier.usesLiveBackdrop) GlassRecipe.Loupe else GlassRecipe.MapOverlay
                val previewStrength = if (glassTier.usesLiveBackdrop) {
                    (0.70f + 0.45f * pressProgress).coerceIn(0.70f, 1.20f)
                } else {
                    1f
                }
                RunNoteGlassSurface(
                    recipe = previewRecipe,
                    shape = RunNoteTheme.androidShapes.full,
                    shadowElevation = RunNoteTheme.androidElevation.level3,
                    opticalStrength = previewStrength,
                    lightShift = lightShift,
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                x = offsetXAnim.value.roundToInt(),
                                y = animatedVerticalGivePx.roundToInt(),
                            )
                        }
                        .onSizeChanged { pillWidthPx = it.width.toFloat() }
                        .testTag("appearance_glass_preview_pill"),
                ) {
                    Text(
                        text = if (useLiquidGlass) "液态玻璃 · 按住拖动" else "实色浮层 · 已关闭",
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.onSurface,
                        modifier = Modifier.padding(
                            horizontal = extraPadH,
                            vertical = extraPadV,
                        ),
                    )
                }
            }
        },
    )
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
