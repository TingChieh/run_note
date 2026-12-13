package com.tingchieh.runnote.ui.navigation

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.tingchieh.runnote.R
import com.tingchieh.runnote.ui.components.RunNoteCardDefaults
import com.tingchieh.runnote.ui.theme.RunNoteTheme

/**
 * Window width breakpoints matching design/specs/android/design-system.md §5
 * and design/tokens/android/android.tokens.json:
 * - Compact: width < 600dp (bottom navigation bar; StartRun lives in the top app bar)
 * - Medium: 600dp <= width < 840dp (navigation rail with labels + rail header action)
 * - Expanded: width >= 840dp (navigation rail with labels + rail header action)
 */
enum class RunNoteWindowWidthClass {
    Compact,
    Medium,
    Expanded,
}

fun resolveWindowWidthClass(width: Dp): RunNoteWindowWidthClass = when {
    width < RunNoteTheme.dimens.windowWidthMediumMin -> RunNoteWindowWidthClass.Compact
    width < RunNoteTheme.dimens.windowWidthExpandedMin -> RunNoteWindowWidthClass.Medium
    else -> RunNoteWindowWidthClass.Expanded
}

val LocalRunNoteWindowWidthClass = staticCompositionLocalOf { RunNoteWindowWidthClass.Compact }

/**
 * True when [RunNoteScaffold] floats the fixed yellow recording pill in the [Scaffold] FAB slot
 * (Compact layouts during an active recording, including pushed Footprints). StartRun never
 * floats: it sits in the top app bar, so idle pages need no bottom dead zone. Scrollable screens
 * add bottom clearance while the pill is shown so their last item can scroll clear of it.
 */
val LocalRunNoteCompactFabVisible = staticCompositionLocalOf { false }

/**
 * Bottom content padding for scrollable screens hosted inside [RunNoteScaffold], reserving
 * clearance below the final item while the Compact recording pill is floating.
 */
@Composable
fun runNoteScrollBottomPadding(): Dp = if (LocalRunNoteCompactFabVisible.current) {
    RunNoteTheme.spacing.space4 + RunNoteTheme.dimens.fabExtendedHeight + RunNoteTheme.androidSpacing.space6
} else {
    RunNoteTheme.spacing.space4
}

@Immutable
data class RunNoteNavDestination(
    val route: String,
    val label: String,
    @DrawableRes val iconRes: Int,
    val testTag: String,
)

/**
 * Top app bar action. With a [label] the action renders as a compact outlined text button when the
 * bar has room (regular width and font scale) and falls back to a plain icon button otherwise;
 * [emphasized] fills it with `primaryContainer` (e.g. an active filter).
 */
@Immutable
data class RunNoteTopBarAction(
    @DrawableRes val iconRes: Int,
    val contentDescription: String,
    val testTag: String,
    val onClick: () -> Unit,
    val tint: Color? = null,
    val enabled: Boolean = true,
    val showBadge: Boolean = false,
    val liveRegion: LiveRegionMode? = null,
    val label: String? = null,
    val emphasized: Boolean = false,
)

@Immutable
data class RunNoteTopBarConfig(
    val title: String,
    val subtitle: String? = null,
    val navigationBackTag: String? = null,
    val onNavigateBack: (() -> Unit)? = null,
    val actions: List<RunNoteTopBarAction> = emptyList(),
    val overflowMenu: (@Composable () -> Unit)? = null,
)

sealed interface RunNotePrimaryFabState {
    data object Hidden : RunNotePrimaryFabState
    data class StartRun(val onClick: () -> Unit) : RunNotePrimaryFabState
    data class RecordingInProgress(
        val text: String,
        val railShortText: String,
        val onClick: () -> Unit,
    ) : RunNotePrimaryFabState
}

/**
 * Unified Material 3 adaptive navigation shell for RunNote Android.
 *
 * Uses one shared [Scaffold] slot across Compact, Medium, and Expanded window widths so
 * resizing across breakpoints never disposes or recreates the hosted navigation graph.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RunNoteScaffold(
    destinations: List<RunNoteNavDestination>,
    currentRoute: String?,
    onSelectDestination: (RunNoteNavDestination) -> Unit,
    topBar: RunNoteTopBarConfig?,
    primaryFab: RunNotePrimaryFabState,
    showNavigationChrome: Boolean,
    fullScreenContent: Boolean,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    topBarScrollResetTrigger: Int = 0,
    edgeToEdgeContent: Boolean = false,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    LaunchedEffect(topBarScrollResetTrigger) {
        if (topBarScrollResetTrigger > 0) {
            scrollBehavior.state.contentOffset = 0f
        }
    }
    val currentContent by rememberUpdatedState(content)
    val movableContent = remember {
        movableContentOf { currentContent() }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .testTag("companion_shell"),
    ) {
        val widthClass = resolveWindowWidthClass(maxWidth)
        val showRail = showNavigationChrome && !fullScreenContent && widthClass != RunNoteWindowWidthClass.Compact
        val showBottomBar = showNavigationChrome && !fullScreenContent &&
            widthClass == RunNoteWindowWidthClass.Compact && !isImeVisible
        // StartRun is placed exactly once: top app bar on Compact, rail header otherwise. Only
        // the live recording pill floats in the Scaffold FAB slot.
        val showScaffoldFab = !fullScreenContent && !showRail &&
            primaryFab is RunNotePrimaryFabState.RecordingInProgress
        val topBarStartRun = (primaryFab as? RunNotePrimaryFabState.StartRun)
            ?.takeIf { !showRail }
        val roomyTopBar = maxWidth >= RunNoteTheme.dimens.paneListWidth &&
            density.fontScale < RunNoteTheme.androidTypography.METRIC_MAX_FONT_SCALE

        val topBarInsets = if (showRail) {
            WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.End)
        } else {
            WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
        }
        val scaffoldContentInsets = when {
            fullScreenContent -> WindowInsets(0, 0, 0, 0)
            showRail -> WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.End)
            else -> WindowInsets.safeDrawing
        }

        CompositionLocalProvider(
            LocalRunNoteWindowWidthClass provides widthClass,
            LocalRunNoteCompactFabVisible provides showScaffoldFab,
        ) {
            Row(modifier = Modifier.fillMaxSize()) {
                if (showRail) {
                    key("navigation_rail") {
                        RunNoteNavigationRail(
                            destinations = destinations,
                            currentRoute = currentRoute,
                            onSelectDestination = onSelectDestination,
                            primaryFab = primaryFab,
                        )
                    }
                }

                key("shell_scaffold") {
                    val scaffoldModifier = if (topBar != null && !fullScreenContent) {
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .nestedScroll(scrollBehavior.nestedScrollConnection)
                    } else {
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    }
                    Scaffold(
                        modifier = scaffoldModifier,
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentWindowInsets = scaffoldContentInsets,
                        topBar = {
                            if (topBar != null && !fullScreenContent) {
                                RunNoteTopAppBar(
                                    config = topBar,
                                    windowInsets = topBarInsets,
                                    scrollBehavior = scrollBehavior,
                                    startRun = topBarStartRun,
                                    roomy = roomyTopBar,
                                )
                            }
                        },
                        bottomBar = {
                            if (showBottomBar) {
                                RunNoteBottomNavigationBar(
                                    destinations = destinations,
                                    currentRoute = currentRoute,
                                    onSelectDestination = onSelectDestination,
                                )
                            }
                        },
                        floatingActionButton = {
                            if (showScaffoldFab) {
                                CompactPrimaryFab(state = primaryFab)
                            }
                        },
                        snackbarHost = {
                            if (!fullScreenContent) {
                                SnackbarHost(
                                    hostState = snackbarHostState,
                                    modifier = Modifier.testTag("shell_snackbar_host"),
                                )
                            }
                        },
                    ) { innerPadding ->
                        // Edge-to-edge pages draw under the system bars and apply the insets
                        // themselves; the FAB and snackbar slots keep their usual inset placement.
                        Box(
                            modifier = if (edgeToEdgeContent) {
                                Modifier.fillMaxSize()
                            } else {
                                Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding)
                                    .consumeWindowInsets(innerPadding)
                            },
                        ) {
                            movableContent()
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RunNoteTopAppBar(
    config: RunNoteTopBarConfig,
    windowInsets: WindowInsets,
    scrollBehavior: TopAppBarScrollBehavior,
    startRun: RunNotePrimaryFabState.StartRun?,
    roomy: Boolean,
) {
    val density = LocalDensity.current
    val scheme = MaterialTheme.colorScheme
    // Stays on the paper surface while scrolled; a single hairline marks the overlap instead.
    val scrolled by remember(scrollBehavior) {
        derivedStateOf { scrollBehavior.state.overlappedFraction > 0.01f }
    }
    Column(
        modifier = Modifier
            .background(scheme.surface)
            .testTag("shell_top_bar"),
    ) {
        TopAppBar(
            title = {
                val subtitle = config.subtitle?.takeIf { it.isNotBlank() }
                val titleText: @Composable () -> Unit = {
                    Text(
                        text = config.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .semantics { heading() }
                            .testTag("shell_top_bar_title"),
                    )
                }
                val subtitleText: @Composable (String) -> Unit = { text ->
                    Text(
                        text = text,
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("shell_top_bar_subtitle"),
                    )
                }
                if (subtitle == null) {
                    titleText()
                } else if (density.fontScale > RunNoteTheme.androidTypography.METRIC_MAX_FONT_SCALE) {
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                    ) {
                        titleText()
                        subtitleText(subtitle)
                    }
                } else {
                    Column {
                        titleText()
                        subtitleText(subtitle)
                    }
                }
            },
            navigationIcon = {
                val onBack = config.onNavigateBack
                if (onBack != null) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = RunNoteTheme.dimens.touchMin,
                                minHeight = RunNoteTheme.dimens.touchMin,
                            )
                            .let { base ->
                                if (config.navigationBackTag != null) base.testTag(config.navigationBackTag) else base
                            },
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_rn_chevron_left),
                            contentDescription = "返回",
                            modifier = Modifier.size(RunNoteTheme.dimens.navigationIconSize),
                        )
                    }
                }
            },
            actions = {
                config.actions.forEach { action ->
                    if (action.label != null && roomy) {
                        TopBarLabeledAction(action = action, label = action.label)
                    } else {
                        TopBarIconAction(action = action)
                    }
                }
                config.overflowMenu?.invoke()
                if (startRun != null) {
                    TopBarStartRunPill(state = startRun, showLabel = roomy)
                    Spacer(modifier = Modifier.width(RunNoteTheme.androidSpacing.space2))
                }
            },
            windowInsets = windowInsets,
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = scheme.surface,
                scrolledContainerColor = scheme.surface,
                titleContentColor = scheme.onSurface,
                navigationIconContentColor = scheme.onSurface,
                actionIconContentColor = scheme.onSurfaceVariant,
            ),
            scrollBehavior = scrollBehavior,
            modifier = Modifier.defaultMinSize(minHeight = RunNoteTheme.dimens.topAppBarSmallHeight),
        )
        HorizontalDivider(
            thickness = RunNoteTheme.borders.hairline,
            color = if (scrolled) scheme.outlineVariant else Color.Transparent,
            modifier = Modifier.testTag("shell_top_bar_divider"),
        )
    }
}

@Composable
private fun TopBarActionIcon(action: RunNoteTopBarAction, contentDescription: String?) {
    Icon(
        painter = painterResource(id = action.iconRes),
        contentDescription = contentDescription,
        tint = LocalContentColor.current,
        modifier = Modifier.size(RunNoteTheme.dimens.navigationIconSize),
    )
}

@Composable
private fun TopBarActionBadge(action: RunNoteTopBarAction) {
    Badge(
        containerColor = MaterialTheme.colorScheme.primary,
        modifier = Modifier.testTag("${action.testTag}_badge"),
    )
}

@Composable
private fun TopBarIconAction(action: RunNoteTopBarAction) {
    val baseContent = action.tint ?: if (action.emphasized) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    IconButton(
        onClick = action.onClick,
        enabled = action.enabled,
        colors = IconButtonDefaults.iconButtonColors(
            contentColor = baseContent,
            disabledContentColor = baseContent.copy(alpha = 0.38f),
        ),
        modifier = Modifier
            .defaultMinSize(
                minWidth = RunNoteTheme.dimens.touchMin,
                minHeight = RunNoteTheme.dimens.touchMin,
            )
            .let { base ->
                if (action.liveRegion != null) {
                    base.semantics { liveRegion = action.liveRegion }
                } else {
                    base
                }
            }
            .testTag(action.testTag),
    ) {
        if (action.showBadge) {
            BadgedBox(badge = { TopBarActionBadge(action) }) {
                TopBarActionIcon(action, action.contentDescription)
            }
        } else {
            TopBarActionIcon(action, action.contentDescription)
        }
    }
}

/**
 * 48dp touch node that hosts a 36dp visual pill. The tagged, clickable node owns the full touch
 * target (and its semantics), while the ripple is drawn only on the visible pill.
 */
@Composable
private fun TopBarPillTarget(
    onClick: () -> Unit,
    enabled: Boolean,
    shape: Shape,
    color: Color,
    contentColor: Color,
    border: BorderStroke?,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .defaultMinSize(minWidth = RunNoteTheme.dimens.touchMin, minHeight = RunNoteTheme.dimens.touchMin)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        Surface(
            shape = shape,
            color = color,
            contentColor = contentColor,
            border = border,
            modifier = Modifier
                .clip(shape)
                .indication(interactionSource, ripple()),
            content = content,
        )
    }
}

/** Compact outlined text button (36dp visual, 48dp touch) used for plain-language bar actions. */
@Composable
private fun TopBarLabeledAction(action: RunNoteTopBarAction, label: String) {
    val scheme = MaterialTheme.colorScheme
    val container = if (action.emphasized) scheme.primaryContainer else Color.Transparent
    val content = action.tint ?: if (action.emphasized) scheme.onPrimaryContainer else scheme.onSurface
    TopBarPillTarget(
        onClick = action.onClick,
        enabled = action.enabled,
        shape = RunNoteTheme.androidShapes.small,
        color = container,
        contentColor = content,
        border = if (action.emphasized) {
            null
        } else {
            BorderStroke(RunNoteTheme.borders.hairline, scheme.outline)
        },
        modifier = Modifier
            .padding(horizontal = RunNoteTheme.androidSpacing.space1)
            .semantics {
                contentDescription = action.contentDescription
                action.liveRegion?.let { liveRegion = it }
            }
            .testTag(action.testTag),
    ) {
        Row(
            modifier = Modifier
                .height(RunNoteTheme.dimens.topBarPillHeight)
                .padding(horizontal = RunNoteTheme.androidSpacing.space3),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
        ) {
            Icon(
                painter = painterResource(id = action.iconRes),
                contentDescription = null,
                modifier = Modifier.size(RunNoteTheme.iconSizes.control),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                modifier = Modifier.clearAndSetSemantics {},
            )
            if (action.showBadge) {
                TopBarActionBadge(action)
            }
        }
    }
}

/**
 * Compact-only StartRun entry: a dynamic-primary pill at the end of the top app bar. Collapses to
 * an icon-only pill at large font scales or narrow widths so the bar never wraps.
 */
@Composable
private fun TopBarStartRunPill(state: RunNotePrimaryFabState.StartRun, showLabel: Boolean) {
    val scheme = MaterialTheme.colorScheme
    TopBarPillTarget(
        onClick = state.onClick,
        enabled = true,
        shape = RunNoteTheme.androidShapes.full,
        color = scheme.primary,
        contentColor = scheme.onPrimary,
        border = null,
        modifier = Modifier
            .padding(start = RunNoteTheme.androidSpacing.space1)
            .semantics { contentDescription = "开跑" }
            .testTag("nav_record"),
    ) {
        Row(
            modifier = Modifier
                .height(RunNoteTheme.dimens.topBarPillHeight)
                .defaultMinSize(minWidth = RunNoteTheme.dimens.topBarPillHeight)
                .padding(
                    horizontal = if (showLabel) {
                        RunNoteTheme.androidSpacing.space3
                    } else {
                        RunNoteTheme.androidSpacing.space2
                    },
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(
                RunNoteTheme.androidSpacing.space1,
                Alignment.CenterHorizontally,
            ),
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_rn_play),
                contentDescription = null,
                modifier = Modifier.size(RunNoteTheme.iconSizes.control),
            )
            if (showLabel) {
                Text(
                    text = "开跑",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier.clearAndSetSemantics {},
                )
            }
        }
    }
}

/**
 * Editorial bottom bar: card-face surface, top hairline, no pill indicator. The selected tab is
 * marked by a short primary rule above the icon plus a primary icon and SemiBold label, so it
 * stays distinguishable on monochrome wallpapers.
 */
@Composable
private fun RunNoteBottomNavigationBar(
    destinations: List<RunNoteNavDestination>,
    currentRoute: String?,
    onSelectDestination: (RunNoteNavDestination) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(RunNoteCardDefaults.containerColor())
            .semantics { contentDescription = "主导航" }
            .testTag("companion_bottom_nav"),
    ) {
        HorizontalDivider(thickness = RunNoteTheme.borders.hairline, color = scheme.outlineVariant)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                )
                .defaultMinSize(minHeight = RunNoteTheme.dimens.navigationBarHeight)
                .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            destinations.forEach { dest ->
                val selected = currentRoute == dest.route
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(
                            minWidth = RunNoteTheme.dimens.touchMin,
                            minHeight = RunNoteTheme.dimens.navigationBarHeight,
                        )
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            onClick = { onSelectDestination(dest) },
                        )
                        .testTag(dest.testTag),
                ) {
                    if (selected) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .size(
                                    width = RunNoteTheme.dimens.navIndicatorLength,
                                    height = RunNoteTheme.borders.rule,
                                )
                                .background(scheme.primary, RunNoteTheme.androidShapes.full),
                        )
                    }
                    NavItemContent(dest = dest, selected = selected)
                }
            }
        }
    }
}

@Composable
private fun NavItemContent(dest: RunNoteNavDestination, selected: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val tint = if (selected) scheme.primary else scheme.onSurfaceVariant
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
        modifier = Modifier.padding(vertical = RunNoteTheme.androidSpacing.space2),
    ) {
        Icon(
            painter = painterResource(id = dest.iconRes),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(RunNoteTheme.dimens.navigationIconSize),
        )
        Text(
            text = dest.label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * Editorial navigation rail for Medium/Expanded widths: card-face surface with a trailing
 * hairline; the selected item gets a 3dp primary bar on its leading edge.
 */
@Composable
private fun RunNoteNavigationRail(
    destinations: List<RunNoteNavDestination>,
    currentRoute: String?,
    onSelectDestination: (RunNoteNavDestination) -> Unit,
    primaryFab: RunNotePrimaryFabState,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxHeight()
            .background(RunNoteCardDefaults.containerColor())
            .semantics { contentDescription = "主导航" }
            .testTag("companion_nav_rail"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start),
                )
                .widthIn(min = RunNoteTheme.dimens.navigationRailWidth)
                .selectableGroup(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
        ) {
            Spacer(modifier = Modifier.height(RunNoteTheme.androidSpacing.space2))
            if (primaryFab !is RunNotePrimaryFabState.Hidden) {
                RailPrimaryAction(state = primaryFab)
                Spacer(modifier = Modifier.height(RunNoteTheme.androidSpacing.space3))
            }
            destinations.forEach { dest ->
                val selected = currentRoute == dest.route
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .width(RunNoteTheme.dimens.navigationRailWidth)
                        .defaultMinSize(minHeight = RunNoteTheme.dimens.listItemHeight1)
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            onClick = { onSelectDestination(dest) },
                        )
                        .testTag(dest.testTag),
                ) {
                    if (selected) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .size(
                                    width = RunNoteTheme.dimens.railIndicatorWidth,
                                    height = RunNoteTheme.dimens.navIndicatorLength,
                                )
                                .background(scheme.primary, RunNoteTheme.androidShapes.full),
                        )
                    }
                    NavItemContent(dest = dest, selected = selected)
                }
            }
        }
        VerticalDivider(thickness = RunNoteTheme.borders.hairline, color = scheme.outlineVariant)
    }
}

/** Compact floating slot: only the fixed yellow live-recording pill ever floats. */
@Composable
private fun CompactPrimaryFab(state: RunNotePrimaryFabState) {
    if (state !is RunNotePrimaryFabState.RecordingInProgress) return
    // Fixed high-contrast yellow pill that never follows Material You dynamic color.
    ExtendedFloatingActionButton(
        onClick = state.onClick,
        containerColor = RunNoteTheme.fixed.recordingPill,
        contentColor = RunNoteTheme.fixed.onRecordingPill,
        shape = RunNoteTheme.androidShapes.full,
        elevation = FloatingActionButtonDefaults.elevation(
            defaultElevation = RunNoteTheme.androidElevation.level3,
        ),
        modifier = Modifier
            .defaultMinSize(
                minWidth = RunNoteTheme.dimens.fabSize,
                minHeight = RunNoteTheme.dimens.fabExtendedHeight,
            )
            .testTag("recording_return_strip"),
    ) {
        Text(
            text = state.text,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RailPrimaryAction(state: RunNotePrimaryFabState) {
    when (state) {
        RunNotePrimaryFabState.Hidden -> Unit
        is RunNotePrimaryFabState.StartRun -> {
            Surface(
                onClick = state.onClick,
                shape = RunNoteTheme.androidShapes.medium,
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .size(RunNoteTheme.dimens.fabSize)
                    .testTag("nav_record"),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_rn_play),
                        contentDescription = "开跑",
                        modifier = Modifier.size(RunNoteTheme.dimens.navigationIconSize),
                    )
                }
            }
        }
        is RunNotePrimaryFabState.RecordingInProgress -> {
            // Fixed high-contrast yellow pill that never follows Material You dynamic color.
            // Keep visual pill hidden from accessibility and place clickable+label on a single
            // leaf overlay so UIAutomator / TalkBack sees contentDescription + clickable on one node.
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = RunNoteTheme.androidSpacing.space1),
            ) {
                Surface(
                    shape = RunNoteTheme.androidShapes.medium,
                    color = RunNoteTheme.fixed.recordingPill,
                    contentColor = RunNoteTheme.fixed.onRecordingPill,
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = RunNoteTheme.dimens.fabSize,
                            minHeight = RunNoteTheme.dimens.fabSize,
                        )
                        .clearAndSetSemantics { hideFromAccessibility() },
                ) {
                    Column(
                        modifier = Modifier.padding(
                            horizontal = RunNoteTheme.androidSpacing.space2,
                            vertical = RunNoteTheme.androidSpacing.space2,
                        ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = state.railShortText,
                            style = MaterialTheme.typography.labelMedium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.clearAndSetSemantics { hideFromAccessibility() },
                        )
                    }
                }
                CompositionLocalProvider(LocalContentColor provides RunNoteTheme.fixed.onRecordingPill) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .clip(RunNoteTheme.androidShapes.medium)
                            .clickable(role = Role.Button, onClick = state.onClick)
                            .testTag("recording_return_strip")
                            .semantics {
                                contentDescription = state.text
                            },
                    )
                }
            }
        }
    }
}
