package com.tingchieh.runnote.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.max
import com.tingchieh.runnote.data.FootprintCollectionData
import com.tingchieh.runnote.data.FootprintMode
import com.tingchieh.runnote.map.BasemapFallbackNotice
import com.tingchieh.runnote.map.BasemapStatus
import com.tingchieh.runnote.map.MapEdgePadding
import com.tingchieh.runnote.map.RunNoteFootprintMap
import com.tingchieh.runnote.ui.companion.FootprintsContentState
import com.tingchieh.runnote.ui.companion.FootprintsUiState
import com.tingchieh.runnote.ui.components.RunNoteBannerTone
import com.tingchieh.runnote.ui.components.RunNoteInlineBanner
import com.tingchieh.runnote.ui.components.RunNoteMotionSpecs
import com.tingchieh.runnote.ui.components.RunNoteSheetDefaults
import com.tingchieh.runnote.ui.footprints.FootprintsMapControls
import com.tingchieh.runnote.ui.footprints.FootprintsMapNotice
import com.tingchieh.runnote.ui.footprints.FootprintsProgressPill
import com.tingchieh.runnote.ui.footprints.FootprintsSheetDetails
import com.tingchieh.runnote.ui.footprints.FootprintsSheetSummary
import com.tingchieh.runnote.ui.footprints.FootprintsTopControls
import com.tingchieh.runnote.ui.footprints.FootprintsViewState
import com.tingchieh.runnote.ui.glass.GlassRecipe
import com.tingchieh.runnote.ui.glass.RunNoteGlassBackdropHost
import com.tingchieh.runnote.ui.glass.RunNoteGlassSurface
import com.tingchieh.runnote.ui.navigation.LocalRunNoteCompactFabVisible
import com.tingchieh.runnote.ui.navigation.RunNoteTopBarAction
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import kotlinx.coroutines.launch

/** Share of the screen the sheet may take, so the map stays visible and usable above it. */
private const val SHEET_PEEK_MAX_FRACTION = 0.45f
private const val SHEET_EXPANDED_MAX_FRACTION = 0.55f

/**
 * Full-screen footprint map with floating controls and a standard (non-modal) bottom sheet: the map
 * keeps receiving gestures outside the sheet, and the sheet follows Material nested scrolling.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FootprintsScreen(
    state: FootprintsUiState,
    onSelectMode: (FootprintMode) -> Unit,
    onSelectAllYears: () -> Unit,
    onSelectYear: (Int) -> Unit,
    onPreviousYear: () -> Unit,
    onNextYear: () -> Unit,
    onRefresh: () -> Unit,
    onRetryFootprints: () -> Unit,
    onRetryProvinces: () -> Unit,
    onOpenActivitiesTab: () -> Unit,
    onActivityClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    initialMapBasemapStatus: BasemapStatus = BasemapStatus.Loading,
    onBack: () -> Unit = {},
    topBarActions: List<RunNoteTopBarAction> = emptyList(),
    viewState: FootprintsViewState = remember { FootprintsViewState() },
    isOffline: Boolean = false,
    lastSyncLabel: String? = null,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val sheetState = rememberStandardBottomSheetState(
        initialValue = if (viewState.sheetExpanded) SheetValue.Expanded else SheetValue.PartiallyExpanded,
        skipHiddenState = true,
    )
    val scaffoldState = rememberBottomSheetScaffoldState(bottomSheetState = sheetState)
    LaunchedEffect(sheetState) {
        snapshotFlow { sheetState.currentValue }.collect { viewState.sheetExpanded = it == SheetValue.Expanded }
    }

    var basemapStatus by remember { mutableStateOf(initialMapBasemapStatus) }
    var basemapRetry by remember { mutableIntStateOf(0) }
    var handleHeightPx by remember { mutableIntStateOf(0) }
    var summaryHeightPx by remember { mutableIntStateOf(0) }
    var sheetContentHeightPx by remember { mutableIntStateOf(0) }
    var topControlsHeightPx by remember { mutableIntStateOf(0) }

    val content = state.content as? FootprintsContentState.Content
    val mapped = content?.collection?.takeIf { !it.geometryOmitted && !it.isEmpty }

    BoxWithConstraints(modifier = modifier.fillMaxSize().testTag("footprints_screen")) {
        val screenHeight = maxHeight
        val bottomInset = WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding()
        // The shell's recording pill floats over the bottom edge; reserve its strip under the sheet.
        val pillClearance = if (LocalRunNoteCompactFabVisible.current) {
            RunNoteTheme.androidSpacing.space4 + RunNoteTheme.dimens.fabExtendedHeight +
                RunNoteTheme.androidSpacing.space2
        } else {
            Dp(0f)
        }
        val handleHeight = with(density) { handleHeightPx.toDp() }
        val summaryHeight = with(density) { summaryHeightPx.toDp() }
        val peekHeight = (max(RunNoteTheme.dimens.bottomSheetPeekHeight, handleHeight + summaryHeight) +
            bottomInset + pillClearance).coerceAtMost(screenHeight * SHEET_PEEK_MAX_FRACTION)
        val sheetMaxHeight = max(screenHeight * SHEET_EXPANDED_MAX_FRACTION, peekHeight)
        val topControlsHeight = with(density) { topControlsHeightPx.toDp() }
        // What the sheet hides now: framing, attribution and map controls all stay above it.
        val sheetCovers = if (sheetState.targetValue == SheetValue.Expanded) {
            max(peekHeight, handleHeight + with(density) { sheetContentHeightPx.toDp() })
        } else {
            peekHeight
        }
        val coveredTop = topControlsHeight + WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
        // On very short windows keep a strip to fit into rather than padding away the whole map.
        val minimumStrip = RunNoteTheme.dimens.touchMin * 3
        val mapPadding = MapEdgePadding(
            top = coveredTop.value,
            bottom = sheetCovers.coerceAtMost(max(peekHeight, screenHeight - coveredTop - minimumStrip)).value,
        )

        BottomSheetScaffold(
            scaffoldState = scaffoldState,
            sheetPeekHeight = peekHeight,
            sheetContainerColor = RunNoteSheetDefaults.containerColor(),
            sheetShape = RunNoteSheetDefaults.shape,
            sheetShadowElevation = RunNoteTheme.androidElevation.level1,
            containerColor = RunNoteTheme.fixed.mapLocalBackground,
            sheetDragHandle = {
                Box(modifier = Modifier.onSizeChanged { handleHeightPx = it.height }) {
                    BottomSheetDefaults.DragHandle()
                }
            },
            sheetContent = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = sheetMaxHeight - handleHeight)
                        .onSizeChanged { sheetContentHeightPx = it.height }
                        .testTag("footprints_sheet"),
                ) {
                    FootprintsSheetSummary(
                        state = state,
                        expanded = viewState.sheetExpanded,
                        onToggle = {
                            scope.launch {
                                if (sheetState.currentValue == SheetValue.Expanded) {
                                    sheetState.partialExpand()
                                } else {
                                    sheetState.expand()
                                }
                            }
                        },
                        modifier = Modifier.onSizeChanged { summaryHeightPx = it.height },
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(viewState.sheetScroll)
                            .testTag("footprints_sheet_body"),
                    ) {
                        FootprintsSheetDetails(
                            state = state,
                            isOffline = isOffline,
                            lastSyncLabel = lastSyncLabel,
                            notesExpanded = viewState.notesExpanded,
                            onToggleNotes = { viewState.notesExpanded = !viewState.notesExpanded },
                            onRefresh = onRefresh,
                            onRetryProvinces = onRetryProvinces,
                            onActivityClick = onActivityClick,
                        )
                        Spacer(
                            modifier = Modifier.height(
                                bottomInset + pillClearance + RunNoteTheme.androidSpacing.space4,
                            ),
                        )
                    }
                }
            },
        ) {
            RunNoteGlassBackdropHost(
                modifier = Modifier.fillMaxSize(),
                backdropContent = {
                    RunNoteFootprintMap(
                        collection = content?.collection,
                        camera = viewState.camera,
                        contentPadding = mapPadding,
                        basemap = viewState.basemap,
                        basemapRetryToken = basemapRetry,
                        initialBasemapStatus = initialMapBasemapStatus,
                        onBasemapStatusChange = { basemapStatus = it },
                    )
                },
                overlayContent = {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = sheetCovers)
                            .windowInsetsPadding(
                                WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                            )
                            .padding(RunNoteTheme.androidSpacing.space3),
                        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                    ) {
                        FootprintsTopControls(
                            state = state,
                            actions = topBarActions,
                            basemap = viewState.basemap,
                            onBack = onBack,
                            onSelectBasemap = { viewState.basemap = it },
                            onSelectMode = onSelectMode,
                            onSelectAllYears = onSelectAllYears,
                            onSelectYear = onSelectYear,
                            onPreviousYear = onPreviousYear,
                            onNextYear = onNextYear,
                            modifier = Modifier.onSizeChanged { topControlsHeightPx = it.height },
                        )

                        val reduceMotion = RunNoteTheme.reduceMotion
                        AnimatedVisibility(
                            visible = basemapStatus == BasemapStatus.Failed,
                            enter = RunNoteMotionSpecs.expandVerticalEnter(reduceMotion),
                            exit = RunNoteMotionSpecs.shrinkVerticalExit(reduceMotion),
                        ) {
                            RunNoteGlassSurface(
                                recipe = GlassRecipe.MapOverlay,
                                shape = RunNoteTheme.androidShapes.medium,
                                shadowElevation = RunNoteTheme.androidElevation.level2,
                                cornerRadiusHint = RunNoteTheme.androidSpacing.space3,
                            ) {
                                BasemapFallbackNotice(
                                    onRetry = { basemapRetry++ },
                                    message = if (mapped != null) "底图暂不可用，轨迹仍可查看。" else "底图暂不可用。",
                                    modifier = Modifier.padding(horizontal = RunNoteTheme.androidSpacing.space3),
                                )
                            }
                        }
                        val skipped = mapped?.unsupportedSegmentCount ?: 0
                        AnimatedVisibility(
                            visible = skipped > 0,
                            enter = RunNoteMotionSpecs.expandVerticalEnter(reduceMotion),
                            exit = RunNoteMotionSpecs.shrinkVerticalExit(reduceMotion),
                        ) {
                            RunNoteInlineBanner(
                                message = "有 $skipped 段轨迹位于极区范围外，已跳过投影显示。",
                                tone = RunNoteBannerTone.Warning,
                                modifier = Modifier.testTag("footprints_polar_notice"),
                            )
                        }

                        BoxWithConstraints(modifier = Modifier.fillMaxWidth().weight(1f)) {
                            FootprintsStateOverlay(
                                state = state,
                                onRetryFootprints = onRetryFootprints,
                                onOpenActivitiesTab = onOpenActivitiesTab,
                            )
                            if (mapped != null) {
                                val column = RunNoteTheme.dimens.touchMin * 3 + RunNoteTheme.dimens.touchGapMin * 2
                                FootprintsMapControls(
                                    horizontal = maxHeight < column,
                                    onAction = viewState.camera::request,
                                    modifier = Modifier.align(Alignment.TopEnd),
                                )
                            }
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun BoxScope.FootprintsStateOverlay(
    state: FootprintsUiState,
    onRetryFootprints: () -> Unit,
    onOpenActivitiesTab: () -> Unit,
) {
    val reduceMotion = RunNoteTheme.reduceMotion
    val center = Modifier.align(Alignment.Center)
    val content = state.content
    val contentData = (content as? FootprintsContentState.Content)?.collection
    val centerStateKey = when {
        content is FootprintsContentState.Loading -> "loading"
        content is FootprintsContentState.PendingSnapshot -> "pending"
        content is FootprintsContentState.Error -> "error"
        contentData != null && contentData.isEmpty -> "empty_${contentData.mode}"
        contentData != null && contentData.geometryOmitted -> "omitted"
        else -> "none"
    }
    AnimatedContent(
        targetState = centerStateKey,
        transitionSpec = {
            if (reduceMotion) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                val ms = RunNoteTheme.motion.destinationFadeMs
                (fadeIn(tween(ms, easing = RunNoteMotionSpecs.standardEasing)) +
                    scaleIn(tween(ms, easing = RunNoteMotionSpecs.emphasizedDecelerate), initialScale = 0.96f)) togetherWith
                    (fadeOut(tween((ms * 0.75f).toInt(), easing = RunNoteMotionSpecs.standardEasing)) +
                        scaleOut(tween((ms * 0.75f).toInt(), easing = RunNoteMotionSpecs.emphasizedAccelerate), targetScale = 0.96f))
            }
        },
        modifier = center,
        label = "footprints_state_overlay",
    ) { key ->
        when {
            key == "loading" -> FootprintsProgressPill(
                text = "正在加载足迹",
                modifier = Modifier.testTag("footprints_loading"),
            )
            key == "pending" && content is FootprintsContentState.PendingSnapshot -> FootprintsMapNotice(
                tag = "footprints_pending",
                title = "正在构建足迹快照",
                detail = content.message,
                actionLabel = "刷新查看",
                onAction = onRetryFootprints,
            )
            key == "error" && content is FootprintsContentState.Error -> FootprintsMapNotice(
                tag = "footprints_error",
                title = "足迹加载失败",
                detail = content.message,
                actionLabel = "重试",
                onAction = onRetryFootprints,
                isError = true,
            )
            key.startsWith("empty_") && contentData != null -> FootprintsMapNotice(
                tag = "footprints_empty",
                title = if (contentData.mode == FootprintMode.HEATMAP) {
                    "还没有可显示的热力"
                } else {
                    "还没有可显示的足迹"
                },
                detail = "导入带路线的运动记录后，足迹会自动生成。",
                actionLabel = "查看跑步记录",
                onAction = onOpenActivitiesTab,
            )
            key == "omitted" -> FootprintsMapNotice(
                tag = "footprints_metadata_only",
                title = "离线缓存只保存足迹统计",
                detail = "轨迹与热力网格不写入本机缓存，联网后刷新即可查看地图。",
            )
        }
    }
    AnimatedVisibility(
        visible = contentData != null && !contentData.isEmpty && !contentData.geometryOmitted && state.isRefreshing,
        enter = if (reduceMotion) EnterTransition.None else fadeIn(tween(RunNoteTheme.motion.chartSelectionMs)),
        exit = if (reduceMotion) ExitTransition.None else fadeOut(tween(RunNoteTheme.motion.chartSelectionMs)),
        modifier = Modifier.align(Alignment.TopStart),
    ) {
        FootprintsProgressPill(
            text = "正在刷新",
            modifier = Modifier.testTag("footprints_refreshing"),
        )
    }
}
