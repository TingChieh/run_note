package com.tingchieh.runnote.ui.screens

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import com.tingchieh.runnote.R
import com.tingchieh.runnote.data.ActivityItem
import com.tingchieh.runnote.data.ActivityUpdatePayload
import com.tingchieh.runnote.data.ActivityVisibility
import com.tingchieh.runnote.data.CompanionFormatters
import com.tingchieh.runnote.map.BasemapStatus
import com.tingchieh.runnote.map.RunNoteRouteMap
import com.tingchieh.runnote.ui.activity.ActivityDeleteConfirmDialog
import com.tingchieh.runnote.ui.activity.ActivityEditBottomSheet
import com.tingchieh.runnote.ui.activity.ActivityEditDiscardDialog
import com.tingchieh.runnote.ui.activity.ActivityEditFormContent
import com.tingchieh.runnote.ui.activity.ActivityEditFormState
import com.tingchieh.runnote.ui.activity.ActivityEditFormStateSaver
import com.tingchieh.runnote.ui.activity.ActivityEditSupport
import com.tingchieh.runnote.ui.activity.ActivityFullScreenMapOverlay
import com.tingchieh.runnote.ui.activity.ActivityShoePickerSheet
import com.tingchieh.runnote.ui.companion.ActivityDetailUiState
import com.tingchieh.runnote.ui.companion.Loadable
import com.tingchieh.runnote.ui.companion.RouteLoadState
import com.tingchieh.runnote.ui.companion.ShoeBindingLoadState
import com.tingchieh.runnote.ui.components.RunNoteBannerTone
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteButtonEmphasis
import com.tingchieh.runnote.ui.components.RunNoteCard
import com.tingchieh.runnote.ui.components.RunNoteCardDefaults
import com.tingchieh.runnote.ui.components.RunNoteDivider
import com.tingchieh.runnote.ui.components.RunNoteErrorState
import com.tingchieh.runnote.ui.components.RunNoteInlineBanner
import com.tingchieh.runnote.ui.components.RunNoteListRow
import com.tingchieh.runnote.ui.components.RunNoteMotionSpecs
import com.tingchieh.runnote.ui.components.RunNoteSectionHeader
import com.tingchieh.runnote.ui.components.RunNoteSkeleton
import com.tingchieh.runnote.ui.components.RunNoteTintedStatusPill
import com.tingchieh.runnote.ui.navigation.LocalRunNoteWindowWidthClass
import com.tingchieh.runnote.ui.navigation.RunNoteWindowWidthClass
import com.tingchieh.runnote.ui.recording.TreadmillDetailRulerCard
import com.tingchieh.runnote.ui.theme.RunNoteTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivityDetailScreen(
    state: ActivityDetailUiState,
    onBack: () -> Unit,
    onRetryDetail: () -> Unit,
    onRetryRoute: () -> Unit,
    modifier: Modifier = Modifier,
    initialMapBasemapStatus: BasemapStatus = BasemapStatus.Loading,
    showTopBar: Boolean = true,
    isOffline: Boolean = false,
    lastSyncLabel: String? = null,
    onRetryShoeBinding: () -> Unit = {},
    onOpenShoePicker: () -> Unit = {},
    onBindShoe: (String?, () -> Unit) -> Unit = { _, _ -> },
    onClearShoeSaveError: () -> Unit = {},
    onSaveEdit: (ActivityUpdatePayload, () -> Unit) -> Unit = { _, _ -> },
    onClearEditError: () -> Unit = {},
    onConfirmDelete: (() -> Unit) -> Unit = {},
    onClearDeleteError: () -> Unit = {},
    onFullScreenMapChange: (Boolean) -> Unit = {},
    onHasUnsavedChangesChange: (Boolean) -> Unit = {},
    externalEditTrigger: Int = 0,
    externalDeleteTrigger: Int = 0,
    externalBackRequestTrigger: Int = 0,
    onEditSavedConsumed: () -> Unit = {},
    onShoeSavedConsumed: () -> Unit = {},
    onManageShoes: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val fixed = RunNoteTheme.fixed
    val widthClass = LocalRunNoteWindowWidthClass.current
    val useExpandedSidePanel = widthClass == RunNoteWindowWidthClass.Expanded

    // Hoisted across fullscreen map toggle so returning restores the exact scroll position.
    val detailScrollState = rememberScrollState()

    var showFullScreenMap by rememberSaveable(state.activityId) { mutableStateOf(false) }
    var editForm by rememberSaveable(state.activityId, stateSaver = ActivityEditFormStateSaver) {
        mutableStateOf<ActivityEditFormState?>(null)
    }
    val showEdit = editForm != null
    var showDiscardConfirm by rememberSaveable(state.activityId) { mutableStateOf(false) }
    var showDeleteDialog by rememberSaveable(state.activityId) { mutableStateOf(false) }
    var showShoePicker by rememberSaveable(state.activityId) { mutableStateOf(false) }
    var moreMenuExpanded by remember { mutableStateOf(false) }

    var hasLastShoeAction by rememberSaveable(state.activityId) { mutableStateOf(false) }
    var lastShoeTargetId by rememberSaveable(state.activityId) { mutableStateOf<String?>(null) }

    val loadedActivity = (state.activity as? Loadable.Content)?.data
    val loadedRoute = (state.route as? RouteLoadState.Content)?.route
    val currentBoundShoe = (state.shoeBinding as? ShoeBindingLoadState.Content)?.binding?.shoe

    val hasUnsavedChanges = remember(loadedActivity, editForm) {
        val current = loadedActivity
        val form = editForm
        // Treat a restored draft while detail is still Loading/Error as unsaved so Back never
        // silently discards edits before the server baseline has reloaded.
        form != null && (current == null || ActivityEditSupport.hasUnsavedChanges(current, form))
    }

    LaunchedEffect(showFullScreenMap) {
        onFullScreenMapChange(showFullScreenMap)
    }
    DisposableEffect(Unit) {
        onDispose {
            onFullScreenMapChange(false)
            onHasUnsavedChangesChange(false)
        }
    }
    LaunchedEffect(hasUnsavedChanges) {
        onHasUnsavedChangesChange(hasUnsavedChanges)
    }

    val openEdit: () -> Unit = {
        val activity = loadedActivity
        // Never overwrite an already-open draft (e.g. Expanded side panel + More -> 编辑).
        if (activity != null && editForm == null) {
            onClearEditError()
            editForm = ActivityEditSupport.fromActivity(activity)
            showDiscardConfirm = false
        }
    }

    val closeEditImmediately: () -> Unit = {
        showDiscardConfirm = false
        editForm = null
        onClearEditError()
    }

    val requestCloseEdit: () -> Unit = {
        if (!state.isSavingEdit) {
            if (hasUnsavedChanges) {
                showDiscardConfirm = true
            } else {
                closeEditImmediately()
            }
        }
    }

    val openDelete: () -> Unit = {
        if (loadedActivity != null) {
            onClearDeleteError()
            showDeleteDialog = true
        }
    }

    val openShoePickerSheet: () -> Unit = {
        if (loadedActivity != null) {
            onClearShoeSaveError()
            hasLastShoeAction = false
            lastShoeTargetId = null
            onOpenShoePicker()
            showShoePicker = true
        }
    }

    val handleTopBack: () -> Unit = {
        when {
            showFullScreenMap -> showFullScreenMap = false
            showEdit -> requestCloseEdit()
            else -> onBack()
        }
    }

    // The onDone callbacks below belong to the composition that started the request. After a
    // recreation only these state events reach the visible screen.
    LaunchedEffect(state.editSaved) {
        if (state.editSaved) {
            closeEditImmediately()
            onEditSavedConsumed()
        }
    }
    LaunchedEffect(state.isDeleted) {
        if (state.isDeleted) showDeleteDialog = false
    }
    LaunchedEffect(state.shoeSaved) {
        if (state.shoeSaved) {
            showShoePicker = false
            onShoeSavedConsumed()
        }
    }

    var appliedEditTrigger by remember(state.activityId) { mutableIntStateOf(externalEditTrigger) }
    LaunchedEffect(externalEditTrigger) {
        if (externalEditTrigger > appliedEditTrigger) {
            appliedEditTrigger = externalEditTrigger
            openEdit()
        }
    }

    var appliedDeleteTrigger by remember(state.activityId) { mutableIntStateOf(externalDeleteTrigger) }
    LaunchedEffect(externalDeleteTrigger) {
        if (externalDeleteTrigger > appliedDeleteTrigger) {
            appliedDeleteTrigger = externalDeleteTrigger
            openDelete()
        }
    }

    var appliedBackRequestTrigger by remember(state.activityId) { mutableIntStateOf(externalBackRequestTrigger) }
    LaunchedEffect(externalBackRequestTrigger) {
        if (externalBackRequestTrigger > appliedBackRequestTrigger) {
            appliedBackRequestTrigger = externalBackRequestTrigger
            handleTopBack()
        }
    }

    val reduceMotion = RunNoteTheme.reduceMotion
    val fullScreenActive = showFullScreenMap && loadedActivity != null && loadedRoute != null

    BackHandler(enabled = showEdit && !fullScreenActive) {
        requestCloseEdit()
    }

    AnimatedContent(
        targetState = fullScreenActive,
        transitionSpec = {
            if (reduceMotion) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                val ms = RunNoteTheme.motion.containerTransformMs
                if (targetState) {
                    (scaleIn(tween(ms, easing = RunNoteMotionSpecs.emphasizedDecelerate), initialScale = 0.94f) +
                        fadeIn(tween((ms * 0.7f).toInt(), easing = RunNoteMotionSpecs.standardEasing))) togetherWith
                        (scaleOut(tween((ms * 0.7f).toInt(), easing = RunNoteMotionSpecs.emphasizedAccelerate), targetScale = 0.97f) +
                            fadeOut(tween((ms * 0.6f).toInt(), easing = RunNoteMotionSpecs.standardEasing)))
                } else {
                    (scaleIn(tween(ms, easing = RunNoteMotionSpecs.emphasizedDecelerate), initialScale = 0.97f) +
                        fadeIn(tween((ms * 0.75f).toInt(), easing = RunNoteMotionSpecs.standardEasing))) togetherWith
                        (scaleOut(tween((ms * 0.75f).toInt(), easing = RunNoteMotionSpecs.emphasizedAccelerate), targetScale = 0.94f) +
                            fadeOut(tween((ms * 0.65f).toInt(), easing = RunNoteMotionSpecs.standardEasing)))
                }
            }
        },
        modifier = modifier.fillMaxSize(),
        label = "activity_detail_fullscreen_map",
    ) { isFullScreen ->
        if (isFullScreen && loadedActivity != null && loadedRoute != null) {
            ActivityFullScreenMapOverlay(
                activityTitle = loadedActivity.title,
                route = loadedRoute,
                initialBasemapStatus = initialMapBasemapStatus,
                onClose = { showFullScreenMap = false },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.surface)
            .let { base -> if (showTopBar) base.windowInsetsPadding(WindowInsets.safeDrawing) else base }
            .testTag("activity_detail_screen"),
    ) {
        if (showTopBar) {
            TopAppBar(
                title = {
                    Text(
                        text = loadedActivity?.title ?: "活动详情",
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .semantics { heading() }
                            .testTag("activity_detail_top_bar_title"),
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = handleTopBack,
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = RunNoteTheme.dimens.touchMin,
                                minHeight = RunNoteTheme.dimens.touchMin,
                            )
                            .testTag("activity_detail_back_button"),
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_rn_chevron_left),
                            contentDescription = "返回",
                            modifier = Modifier.size(RunNoteTheme.dimens.navigationIconSize),
                        )
                    }
                },
                actions = {
                    if (loadedActivity != null) {
                        Box {
                            IconButton(
                                onClick = { moreMenuExpanded = true },
                                modifier = Modifier
                                    .defaultMinSize(
                                        minWidth = RunNoteTheme.dimens.touchMin,
                                        minHeight = RunNoteTheme.dimens.touchMin,
                                    )
                                    .testTag("activity_detail_more_button"),
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_rn_more_vert),
                                    contentDescription = "更多操作",
                                    modifier = Modifier.size(RunNoteTheme.dimens.navigationIconSize),
                                )
                            }
                            DropdownMenu(
                                expanded = moreMenuExpanded,
                                onDismissRequest = { moreMenuExpanded = false },
                                containerColor = scheme.surfaceContainerHigh,
                            ) {
                                DropdownMenuItem(
                                    text = { Text(text = "编辑", style = MaterialTheme.typography.bodyLarge) },
                                    leadingIcon = {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_rn_edit),
                                            contentDescription = null,
                                            modifier = Modifier.size(RunNoteTheme.iconSizes.control),
                                        )
                                    },
                                    onClick = {
                                        moreMenuExpanded = false
                                        openEdit()
                                    },
                                    modifier = Modifier.testTag("activity_detail_action_edit"),
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "删除",
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = fixed.error,
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_rn_delete),
                                            contentDescription = null,
                                            tint = fixed.error,
                                            modifier = Modifier.size(RunNoteTheme.iconSizes.control),
                                        )
                                    },
                                    onClick = {
                                        moreMenuExpanded = false
                                        openDelete()
                                    },
                                    modifier = Modifier.testTag("activity_detail_action_delete"),
                                )
                            }
                        }
                    }
                },
                windowInsets = WindowInsets(0, 0, 0, 0),
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = scheme.surface,
                    scrolledContainerColor = scheme.surfaceContainer,
                    titleContentColor = scheme.onSurface,
                    navigationIconContentColor = scheme.onSurface,
                    actionIconContentColor = scheme.onSurfaceVariant,
                ),
            )
        }

        val pageHorizontalPadding = when (widthClass) {
            RunNoteWindowWidthClass.Compact -> RunNoteTheme.dimens.pageMarginCompact
            RunNoteWindowWidthClass.Medium -> RunNoteTheme.dimens.pageMarginMedium
            RunNoteWindowWidthClass.Expanded -> RunNoteTheme.dimens.pageMarginExpanded
        }

        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                val density = LocalDensity.current
                val isNarrowOrLargeFont = maxWidth < RunNoteTheme.dimens.paneListWidth ||
                    density.fontScale >= RunNoteTheme.androidTypography.METRIC_MAX_FONT_SCALE

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(detailScrollState)
                        .testTag("activity_detail_scroll_container")
                        .padding(
                            horizontal = pageHorizontalPadding,
                            vertical = RunNoteTheme.androidSpacing.space4,
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = RunNoteTheme.dimens.contentMaxWidthSingle)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space5),
                    ) {
                        if (isOffline) {
                            val syncInfo = lastSyncLabel?.takeIf { it.isNotBlank() } ?: "尚未完成同步"
                            RunNoteInlineBanner(
                                message = "离线模式 · 上次同步：$syncInfo",
                                tone = RunNoteBannerTone.Warning,
                                modifier = Modifier.testTag("activity_detail_offline_banner"),
                            )
                        }

                        when (val activityState = state.activity) {
                            Loadable.Loading -> {
                                RunNoteCard(
                                    modifier = Modifier.testTag("activity_detail_loading"),
                                ) {
                                    RunNoteSkeleton(
                                        lineCount = 6,
                                        delayMs = 0,
                                        contentDescription = "正在加载活动详情",
                                    )
                                }
                            }
                            is Loadable.Error -> {
                                RunNoteErrorState(
                                    title = "活动详情加载失败",
                                    description = activityState.message,
                                    actionLabel = "重试",
                                    onAction = onRetryDetail,
                                    modifier = Modifier.testTag("activity_detail_error"),
                                )
                            }
                            is Loadable.Content -> {
                                ActivityDetailBody(
                                    activity = activityState.data,
                                    routeState = state.route,
                                    shoeState = state.shoeBinding,
                                    isNarrowOrLargeFont = isNarrowOrLargeFont,
                                    initialMapBasemapStatus = initialMapBasemapStatus,
                                    onRetryRoute = onRetryRoute,
                                    onOpenFullScreenMap = { showFullScreenMap = true },
                                    onOpenShoePicker = openShoePickerSheet,
                                    onRetryShoeBinding = onRetryShoeBinding,
                                    onManageShoes = onManageShoes,
                                )
                            }
                        }
                    }
                }
            }

            // Expanded layout: side panel for editing without losing detail context
            if (showEdit && useExpandedSidePanel && loadedActivity != null && editForm != null) {
                VerticalDivider(
                    thickness = RunNoteTheme.borders.hairline,
                    color = scheme.outlineVariant,
                )
                Surface(
                    color = RunNoteCardDefaults.containerColor(),
                    contentColor = scheme.onSurface,
                    modifier = Modifier
                        .widthIn(
                            min = RunNoteTheme.dimens.paneListWidth,
                            max = RunNoteTheme.dimens.mapHeroHeightMax,
                        )
                        .fillMaxHeight()
                        .testTag("activity_edit_panel"),
                ) {
                    ActivityEditFormContent(
                        activity = loadedActivity,
                        form = requireNotNull(editForm),
                        onFormChange = { editForm = it },
                        categorySuggestions = state.categorySuggestions,
                        isSaving = state.isSavingEdit,
                        saveError = state.editError,
                        onSubmit = {
                            val currentForm = editForm ?: return@ActivityEditFormContent
                            val patch = ActivityEditSupport.buildPatch(loadedActivity, currentForm)
                            if (patch.isEmpty) {
                                closeEditImmediately()
                            } else {
                                onSaveEdit(patch) { closeEditImmediately() }
                            }
                        },
                        onCancel = requestCloseEdit,
                        modifier = Modifier.padding(top = RunNoteTheme.androidSpacing.space4),
                    )
                }
            }
        }
    }
        }
    }

    // Compact / Medium layout: ModalBottomSheet for editing
    if (showEdit && !useExpandedSidePanel && loadedActivity != null && editForm != null) {
        ActivityEditBottomSheet(
            activity = loadedActivity,
            form = requireNotNull(editForm),
            onFormChange = { editForm = it },
            categorySuggestions = state.categorySuggestions,
            isSaving = state.isSavingEdit,
            saveError = state.editError,
            hasUnsavedChanges = hasUnsavedChanges,
            onSubmit = {
                val currentForm = editForm ?: return@ActivityEditBottomSheet
                val patch = ActivityEditSupport.buildPatch(loadedActivity, currentForm)
                if (patch.isEmpty) {
                    closeEditImmediately()
                } else {
                    onSaveEdit(patch) { closeEditImmediately() }
                }
            },
            onRequestDismiss = requestCloseEdit,
        )
    }

    if (showDiscardConfirm && showEdit) {
        ActivityEditDiscardDialog(
            onConfirmDiscard = closeEditImmediately,
            onContinueEditing = { showDiscardConfirm = false },
        )
    }

    if (showDeleteDialog && loadedActivity != null) {
        ActivityDeleteConfirmDialog(
            activityTitle = loadedActivity.title,
            isDeleting = state.isDeleting,
            errorMessage = state.deleteError,
            onConfirmDelete = {
                onConfirmDelete {
                    showDeleteDialog = false
                }
            },
            onDismiss = {
                if (!state.isDeleting) {
                    showDeleteDialog = false
                    onClearDeleteError()
                }
            },
        )
    }

    val manageShoesFromPicker: (() -> Unit)? = onManageShoes?.let { manage ->
        {
            // Close first: the flag is saved state and would reopen the sheet on the way back.
            showShoePicker = false
            onClearShoeSaveError()
            manage()
        }
    }

    if (showShoePicker && loadedActivity != null) {
        ActivityShoePickerSheet(
            onManageShoes = manageShoesFromPicker,
            currentShoe = currentBoundShoe,
            activeShoes = state.activeShoes,
            isSaving = state.isSavingShoe,
            saveError = state.shoeSaveError,
            onRetryLoadShoes = onOpenShoePicker,
            onSelectShoe = { shoeId ->
                hasLastShoeAction = true
                lastShoeTargetId = shoeId
                onBindShoe(shoeId) {
                    showShoePicker = false
                }
            },
            onUnbindShoe = {
                hasLastShoeAction = true
                lastShoeTargetId = null
                onBindShoe(null) {
                    showShoePicker = false
                }
            },
            onRetryLastSave = if (hasLastShoeAction) {
                {
                    onBindShoe(lastShoeTargetId) {
                        showShoePicker = false
                    }
                }
            } else {
                null
            },
            onDismiss = {
                showShoePicker = false
                onClearShoeSaveError()
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActivityDetailBody(
    activity: ActivityItem,
    routeState: RouteLoadState,
    shoeState: ShoeBindingLoadState,
    isNarrowOrLargeFont: Boolean,
    initialMapBasemapStatus: BasemapStatus,
    onRetryRoute: () -> Unit,
    onOpenFullScreenMap: () -> Unit,
    onOpenShoePicker: () -> Unit,
    onRetryShoeBinding: () -> Unit,
    onManageShoes: (() -> Unit)?,
) {
    val scheme = MaterialTheme.colorScheme
    val fixed = RunNoteTheme.fixed
    val density = LocalDensity.current
    val cappedMetricDensity = Density(
        density = density.density,
        fontScale = density.fontScale.coerceAtMost(RunNoteTheme.androidTypography.METRIC_MAX_FONT_SCALE),
    )

    val dateWithWeekday = CompanionFormatters.formatDateWithWeekday(activity.activityDate)
    val timeRange = CompanionFormatters.formatTimeRange(
        startedAt = activity.startedAt,
        endedAt = activity.endedAt,
        timezoneId = activity.timezone,
    )
    val distanceVal = CompanionFormatters.formatDistanceValue(activity.distanceM)
    val durationVal = CompanionFormatters.formatDuration(activity.primaryDurationSeconds)
    val paceVal = CompanionFormatters.formatPaceValue(activity.avgPaceSecondsPerKm)
    val avgHrVal = activity.avgHeartRateBpm?.toString() ?: CompanionFormatters.MISSING_VALUE

    // Map Hero height: 280dp (within spec's 240-320dp range) using design tokens only.
    val mapHeroHeight = RunNoteTheme.dimens.mapHeroHeightMin + RunNoteTheme.androidSpacing.space10

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("activity_detail_content"),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space5),
    ) {
        // 1. Map Hero (240-320dp static mode, tap / "全屏" opens interactive fullscreen map)
        when (routeState) {
            RouteLoadState.Idle, RouteLoadState.Loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(mapHeroHeight)
                        .clip(RunNoteTheme.androidShapes.large)
                        .background(scheme.surfaceContainerHigh)
                        .padding(RunNoteTheme.androidSpacing.space4)
                        .testTag("activity_route_loading"),
                    contentAlignment = Alignment.Center,
                ) {
                    RunNoteSkeleton(
                        lineCount = 3,
                        delayMs = 0,
                        contentDescription = "正在加载运动轨迹",
                    )
                }
            }
            RouteLoadState.NoRoute -> {
                if (activity.isTreadmill) {
                    val boundShoeName = (shoeState as? ShoeBindingLoadState.Content)?.binding?.shoe?.name
                    TreadmillDetailRulerCard(
                        activity = activity,
                        shoeName = boundShoeName,
                    )
                } else {
                    Surface(
                        shape = RunNoteCardDefaults.shape,
                        color = RunNoteCardDefaults.containerColor(),
                        contentColor = scheme.onSurfaceVariant,
                        tonalElevation = RunNoteTheme.androidElevation.level0,
                        shadowElevation = RunNoteTheme.androidElevation.level0,
                        border = BorderStroke(RunNoteTheme.borders.hairline, scheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics(mergeDescendants = true) {
                                contentDescription = "无轨迹，此活动没有轨迹"
                            }
                            .testTag("activity_route_empty"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    horizontal = RunNoteTheme.androidSpacing.space4,
                                    vertical = RunNoteTheme.androidSpacing.space5,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_rn_route),
                                contentDescription = null,
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(RunNoteTheme.dimens.navigationIconSize),
                            )
                            Text(
                                text = "此活动没有轨迹",
                                style = MaterialTheme.typography.bodyLarge,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            is RouteLoadState.Error -> {
                RunNoteInlineBanner(
                    message = "轨迹加载失败：${routeState.message}",
                    tone = RunNoteBannerTone.Error,
                    actionLabel = "重试轨迹",
                    onAction = onRetryRoute,
                    modifier = Modifier.testTag("activity_route_error"),
                )
            }
            is RouteLoadState.Content -> {
                RunNoteRouteMap(
                    route = routeState.route,
                    interactive = false,
                    fullScreen = false,
                    mapHeight = mapHeroHeight,
                    initialBasemapStatus = initialMapBasemapStatus,
                    onOpenFullScreen = onOpenFullScreenMap,
                )
            }
        }

        // 2. Title area: title, date/weekday, time range, category, tags, visibility
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("activity_detail_title_section"),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
        ) {
            Text(
                text = activity.title,
                style = MaterialTheme.typography.headlineSmall,
                color = scheme.onSurface,
                modifier = Modifier
                    .semantics { heading() }
                    .testTag("activity_detail_title"),
            )

            val dateTimeLine = buildList {
                add(dateWithWeekday)
                if (!timeRange.isNullOrBlank()) add(timeRange)
                if (activity.timezone.isNotBlank()) add(activity.timezone)
            }.joinToString(" · ")
            Text(
                text = dateTimeLine,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.testTag("activity_detail_datetime"),
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                modifier = Modifier.testTag("activity_detail_meta_row"),
            ) {
                if (activity.category.isNotBlank()) {
                    RunNoteTintedStatusPill(
                        text = activity.category,
                        tone = scheme.primary,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                ) {
                    val visibilityIcon = when (activity.visibility) {
                        ActivityVisibility.PUBLIC -> R.drawable.ic_rn_globe
                        ActivityVisibility.UNLISTED -> R.drawable.ic_rn_link
                        ActivityVisibility.PRIVATE -> R.drawable.ic_rn_lock
                    }
                    Icon(
                        painter = painterResource(id = visibilityIcon),
                        contentDescription = null,
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(RunNoteTheme.iconSizes.stepper),
                    )
                    Text(
                        text = CompanionFormatters.visibilityLabel(activity.visibility),
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.onSurfaceVariant,
                    )
                }
                activity.tags.forEach { tag ->
                    Text(
                        text = "#$tag",
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        }

        // 3. Hero distance + 3 key metrics (duration, average pace, average heart rate)
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space4),
        ) {
            val heroStyle = if (isNarrowOrLargeFont) {
                RunNoteTheme.androidTypography.metricLarge
            } else {
                RunNoteTheme.androidTypography.metricHero
            }
            CompositionLocalProvider(LocalDensity provides cappedMetricDensity) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics(mergeDescendants = true) {
                            contentDescription = CompanionFormatters.talkBackMetric("距离", distanceVal, "公里")
                        }
                        .testTag("activity_detail_hero_distance"),
                ) {
                    Text(
                        text = distanceVal,
                        style = heroStyle,
                        color = scheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                    )
                    Text(
                        text = "km",
                        style = RunNoteTheme.androidTypography.unitHero,
                        color = scheme.primary,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(bottom = RunNoteTheme.androidSpacing.space1),
                    )
                }
            }

            PrimaryMetricsStrip(
                durationVal = durationVal,
                paceVal = paceVal,
                avgHrVal = avgHrVal,
                isNarrowOrLargeFont = isNarrowOrLargeFont,
                cappedMetricDensity = cappedMetricDensity,
            )
        }

        RunNoteDivider()

        // 4. Detailed Metric Grid (elapsed, moving/timer, max HR, min HR, cadence, calories, steps)
        val gridMetrics = listOf(
            DetailGridMetric(
                label = "经过时间",
                value = CompanionFormatters.formatDuration(activity.elapsedSeconds),
                iconRes = R.drawable.ic_rn_clock,
                accent = scheme.primary,
            ),
            DetailGridMetric(
                label = "运动计时",
                value = CompanionFormatters.formatDuration(activity.timerSeconds),
                iconRes = R.drawable.ic_rn_timer,
                accent = fixed.dataPrimary,
            ),
            DetailGridMetric(
                label = "最高心率",
                value = activity.maxHeartRateBpm?.toString() ?: CompanionFormatters.MISSING_VALUE,
                unit = "bpm",
                iconRes = R.drawable.ic_rn_heart_pulse,
                accent = fixed.error,
            ),
            DetailGridMetric(
                label = "最低心率",
                value = activity.minHeartRateBpm?.toString() ?: CompanionFormatters.MISSING_VALUE,
                unit = "bpm",
                iconRes = R.drawable.ic_rn_health,
                accent = fixed.wellbeingMood,
            ),
            DetailGridMetric(
                label = "平均步频",
                value = activity.avgCadenceSpm?.toInt()?.toString() ?: CompanionFormatters.MISSING_VALUE,
                unit = "spm",
                iconRes = R.drawable.ic_rn_cadence,
                accent = fixed.wellbeingSleepQuality,
            ),
            DetailGridMetric(
                label = "消耗热量",
                value = activity.caloriesKcal?.toString() ?: CompanionFormatters.MISSING_VALUE,
                unit = "kcal",
                iconRes = R.drawable.ic_rn_flame,
                accent = fixed.wellbeingAnxiety,
            ),
            DetailGridMetric(
                label = "步数",
                value = activity.steps?.toString() ?: CompanionFormatters.MISSING_VALUE,
                unit = "步",
                iconRes = R.drawable.ic_rn_steps,
                accent = fixed.dataPrimary,
            ),
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("activity_detail_metric_grid"),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
        ) {
            RunNoteSectionHeader(title = "详细指标", compact = true)
            if (isNarrowOrLargeFont) {
                Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1)) {
                    gridMetrics.forEach { metric ->
                        DetailIconKeyValueRow(
                            metric = metric,
                            cappedMetricDensity = cappedMetricDensity,
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3)) {
                    gridMetrics.chunked(2).forEach { rowItems ->
                        if (rowItems.size == 1) {
                            DetailMetricFullWidthRow(
                                metric = rowItems.first(),
                                cappedMetricDensity = cappedMetricDensity,
                            )
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
                            ) {
                                rowItems.forEach { metric ->
                                    DetailMetricCell(
                                        metric = metric,
                                        cappedMetricDensity = cappedMetricDensity,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        RunNoteDivider()

        // 5. Shoe Row, with the way into shoe management
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("activity_detail_shoe_section"),
        ) {
            when (shoeState) {
                ShoeBindingLoadState.Idle, ShoeBindingLoadState.Loading -> {
                    RunNoteListRow(
                        overlineText = "跑鞋",
                        headline = "正在加载跑鞋…",
                        leadingIconRes = R.drawable.ic_rn_shoe,
                        modifier = Modifier.testTag("activity_detail_shoe_loading"),
                    )
                }
                is ShoeBindingLoadState.Error -> {
                    RunNoteInlineBanner(
                        message = "跑鞋信息加载失败：${shoeState.message}",
                        tone = RunNoteBannerTone.Error,
                        actionLabel = "重试",
                        onAction = onRetryShoeBinding,
                        modifier = Modifier.testTag("activity_detail_shoe_error"),
                    )
                }
                is ShoeBindingLoadState.Content -> {
                    val boundShoe = shoeState.binding.shoe
                    RunNoteListRow(
                        overlineText = "跑鞋",
                        headline = boundShoe?.name ?: "绑定跑鞋",
                        supportingText = if (boundShoe?.isRetired == true) "已退役" else null,
                        leadingIconRes = R.drawable.ic_rn_shoe,
                        trailingContent = {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_rn_chevron_right),
                                contentDescription = null,
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(RunNoteTheme.dimens.navigationIconSize),
                            )
                        },
                        onClick = onOpenShoePicker,
                        itemModifier = Modifier.testTag("activity_detail_shoe_row"),
                    )
                }
            }
            if (onManageShoes != null) {
                RunNoteButton(
                    text = "管理跑鞋 →",
                    onClick = onManageShoes,
                    emphasis = RunNoteButtonEmphasis.Text,
                    modifier = Modifier
                        .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                        .testTag("activity_detail_manage_shoes"),
                )
            }
        }

        // 6. Notes (shown only when present; edited via Edit sheet)
        if (activity.notes.isNotBlank()) {
            RunNoteDivider()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("activity_detail_notes"),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
            ) {
                RunNoteSectionHeader(title = "备注", compact = true)
                Text(
                    text = activity.notes,
                    style = MaterialTheme.typography.bodyLarge,
                    color = scheme.onSurface,
                )
            }
        }

        Spacer(modifier = Modifier.height(RunNoteTheme.androidSpacing.space4))
    }
}

private data class DetailGridMetric(
    val label: String,
    val value: String,
    val unit: String = "",
    @DrawableRes val iconRes: Int,
    val accent: Color,
)

@Composable
private fun PrimaryMetricsStrip(
    durationVal: String,
    paceVal: String,
    avgHrVal: String,
    isNarrowOrLargeFont: Boolean,
    cappedMetricDensity: Density,
) {
    val scheme = MaterialTheme.colorScheme
    val fixed = RunNoteTheme.fixed
    val metrics = listOf(
        DetailGridMetric(
            label = "用时",
            value = durationVal,
            iconRes = R.drawable.ic_rn_clock,
            accent = scheme.primary,
        ),
        DetailGridMetric(
            label = "平均配速",
            value = paceVal,
            unit = "/km",
            iconRes = R.drawable.ic_rn_pace,
            accent = fixed.dataPrimary,
        ),
        DetailGridMetric(
            label = "平均心率",
            value = avgHrVal,
            unit = "bpm",
            iconRes = R.drawable.ic_rn_heart_pulse,
            accent = fixed.error,
        ),
    )

    if (isNarrowOrLargeFont) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("activity_detail_primary_metrics"),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
        ) {
            metrics.forEach { metric ->
                DetailIconKeyValueRow(
                    metric = metric,
                    cappedMetricDensity = cappedMetricDensity,
                )
            }
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("activity_detail_primary_metrics"),
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
        ) {
            metrics.forEach { metric ->
                PrimaryMetricTile(
                    metric = metric,
                    cappedMetricDensity = cappedMetricDensity,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun MetricIconBadge(
    @DrawableRes iconRes: Int,
    accent: Color,
    badgeSize: androidx.compose.ui.unit.Dp,
) {
    val bgAlpha = if (RunNoteTheme.isDark) 0.22f else 0.12f
    Box(
        modifier = Modifier
            .size(badgeSize)
            .clip(RunNoteTheme.androidShapes.full)
            .background(accent.copy(alpha = bgAlpha)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(RunNoteTheme.iconSizes.stepper),
        )
    }
}

@Composable
private fun PrimaryMetricTile(
    metric: DetailGridMetric,
    cappedMetricDensity: Density,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val spoken = CompanionFormatters.talkBackMetric(metric.label, metric.value, metric.unit)

    Surface(
        shape = RunNoteTheme.androidShapes.large,
        color = RunNoteCardDefaults.containerColor(),
        border = BorderStroke(RunNoteTheme.borders.hairline, scheme.outlineVariant),
        modifier = modifier.clearAndSetSemantics { contentDescription = spoken },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(RunNoteTheme.androidSpacing.space3),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
        ) {
            MetricIconBadge(
                iconRes = metric.iconRes,
                accent = metric.accent,
                badgeSize = RunNoteTheme.iconSizes.goalRing,
            )
            Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1)) {
                Text(
                    text = metric.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                CompositionLocalProvider(LocalDensity provides cappedMetricDensity) {
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                    ) {
                        Text(
                            text = metric.value,
                            style = RunNoteTheme.androidTypography.metricMedium,
                            color = scheme.onSurface,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (metric.unit.isNotBlank() && metric.value != CompanionFormatters.MISSING_VALUE) {
                            Text(
                                text = metric.unit,
                                style = RunNoteTheme.androidTypography.unit,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailMetricCell(
    metric: DetailGridMetric,
    cappedMetricDensity: Density,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val spoken = CompanionFormatters.talkBackMetric(metric.label, metric.value, metric.unit)

    Surface(
        shape = RunNoteTheme.androidShapes.medium,
        color = RunNoteCardDefaults.wellColor(),
        modifier = modifier.clearAndSetSemantics { contentDescription = spoken },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = RunNoteTheme.androidSpacing.space3,
                    vertical = RunNoteTheme.androidSpacing.space3,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
        ) {
            MetricIconBadge(
                iconRes = metric.iconRes,
                accent = metric.accent,
                badgeSize = RunNoteTheme.androidSpacing.space8,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
            ) {
                Text(
                    text = metric.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                CompositionLocalProvider(LocalDensity provides cappedMetricDensity) {
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                    ) {
                        Text(
                            text = metric.value,
                            style = RunNoteTheme.androidTypography.metricSmall,
                            color = scheme.onSurface,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (metric.unit.isNotBlank() && metric.value != CompanionFormatters.MISSING_VALUE) {
                            Text(
                                text = metric.unit,
                                style = RunNoteTheme.androidTypography.unit,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailMetricFullWidthRow(
    metric: DetailGridMetric,
    cappedMetricDensity: Density,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val spoken = CompanionFormatters.talkBackMetric(metric.label, metric.value, metric.unit)

    Surface(
        shape = RunNoteTheme.androidShapes.medium,
        color = RunNoteCardDefaults.wellColor(),
        modifier = modifier
            .fillMaxWidth()
            .clearAndSetSemantics { contentDescription = spoken },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = RunNoteTheme.androidSpacing.space3,
                    vertical = RunNoteTheme.androidSpacing.space3,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
        ) {
            MetricIconBadge(
                iconRes = metric.iconRes,
                accent = metric.accent,
                badgeSize = RunNoteTheme.androidSpacing.space8,
            )
            Text(
                text = metric.label,
                style = MaterialTheme.typography.labelLarge,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            CompositionLocalProvider(LocalDensity provides cappedMetricDensity) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                ) {
                    Text(
                        text = metric.value,
                        style = RunNoteTheme.androidTypography.metricSmall,
                        color = scheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                    )
                    if (metric.unit.isNotBlank() && metric.value != CompanionFormatters.MISSING_VALUE) {
                        Text(
                            text = metric.unit,
                            style = RunNoteTheme.androidTypography.unit,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailIconKeyValueRow(
    metric: DetailGridMetric,
    cappedMetricDensity: Density,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val spoken = CompanionFormatters.talkBackMetric(metric.label, metric.value, metric.unit)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = RunNoteTheme.androidSpacing.space2)
            .clearAndSetSemantics { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
    ) {
        MetricIconBadge(
            iconRes = metric.iconRes,
            accent = metric.accent,
            badgeSize = RunNoteTheme.dimens.navigationIconSize,
        )
        Text(
            text = metric.label,
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        CompositionLocalProvider(LocalDensity provides cappedMetricDensity) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
            ) {
                Text(
                    text = metric.value,
                    style = RunNoteTheme.androidTypography.metricSmall,
                    color = scheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                )
                if (metric.unit.isNotBlank() && metric.value != CompanionFormatters.MISSING_VALUE) {
                    Text(
                        text = metric.unit,
                        style = RunNoteTheme.androidTypography.unit,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}
