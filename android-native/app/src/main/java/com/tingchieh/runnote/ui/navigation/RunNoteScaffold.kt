package com.tingchieh.runnote.ui.navigation

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.tingchieh.runnote.R
import com.tingchieh.runnote.ui.theme.RunNoteTheme

/**
 * Window width breakpoints matching design/specs/android/design-system.md §5
 * and design/tokens/android/android.tokens.json:
 * - Compact: width < 600dp (bottom NavigationBar + FAB)
 * - Medium: 600dp <= width < 840dp (NavigationRail with labels + header FAB)
 * - Expanded: width >= 840dp (permanent NavigationRail with labels + header FAB)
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
 * True when [RunNoteScaffold] displays a bottom-right floating action button or recording pill in
 * the [Scaffold] slot (Compact top-level tabs, or pushed screens such as Footprints when the
 * NavigationRail is hidden and a live recording pill remains visible). Scrollable screens add
 * bottom clearance so scrolled-to-bottom content never stays obscured beneath the FAB/pill.
 */
val LocalRunNoteCompactFabVisible = staticCompositionLocalOf { false }

/**
 * Bottom content padding for scrollable screens hosted inside [RunNoteScaffold], reserving
 * clearance below the final item when the Compact primary Extended FAB is present.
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

@Immutable
data class RunNoteTopBarAction(
    @DrawableRes val iconRes: Int,
    val contentDescription: String,
    val testTag: String,
    val onClick: () -> Unit,
    val tint: Color? = null,
    val enabled: Boolean = true,
    val liveRegion: LiveRegionMode? = null,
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
        val showScaffoldFab = !fullScreenContent && !showRail &&
            primaryFab !is RunNotePrimaryFabState.Hidden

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
    scrollBehavior: androidx.compose.material3.TopAppBarScrollBehavior,
) {
    val density = LocalDensity.current
    TopAppBar(
        title = {
            val subtitle = config.subtitle?.takeIf { it.isNotBlank() }
            if (subtitle == null) {
                Text(
                    text = config.title,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .semantics { heading() }
                        .testTag("shell_top_bar_title"),
                )
            } else if (density.fontScale > RunNoteTheme.androidTypography.METRIC_MAX_FONT_SCALE) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                ) {
                    Text(
                        text = config.title,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .semantics { heading() }
                            .testTag("shell_top_bar_title"),
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("shell_top_bar_subtitle"),
                    )
                }
            } else {
                Column {
                    Text(
                        text = config.title,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .semantics { heading() }
                            .testTag("shell_top_bar_title"),
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("shell_top_bar_subtitle"),
                    )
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
                IconButton(
                    onClick = action.onClick,
                    enabled = action.enabled,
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
                    Icon(
                        painter = painterResource(id = action.iconRes),
                        contentDescription = action.contentDescription,
                        tint = action.tint ?: LocalContentColor.current,
                        modifier = Modifier.size(RunNoteTheme.dimens.navigationIconSize),
                    )
                }
            }
            config.overflowMenu?.invoke()
        },
        windowInsets = windowInsets,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
            scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
            actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        scrollBehavior = scrollBehavior,
        modifier = Modifier
            .defaultMinSize(minHeight = RunNoteTheme.dimens.topAppBarSmallHeight)
            .testTag("shell_top_bar"),
    )
}

@Composable
private fun RunNoteBottomNavigationBar(
    destinations: List<RunNoteNavDestination>,
    currentRoute: String?,
    onSelectDestination: (RunNoteNavDestination) -> Unit,
) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = RunNoteTheme.androidElevation.level0,
        windowInsets = WindowInsets.safeDrawing.only(
            WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal,
        ),
        modifier = Modifier
            .defaultMinSize(minHeight = RunNoteTheme.dimens.navigationBarHeight)
            .semantics { contentDescription = "主导航" }
            .testTag("companion_bottom_nav"),
    ) {
        destinations.forEach { dest ->
            val selected = currentRoute == dest.route
            NavigationBarItem(
                selected = selected,
                onClick = { onSelectDestination(dest) },
                icon = {
                    Icon(
                        painter = painterResource(id = dest.iconRes),
                        contentDescription = null,
                        modifier = Modifier.size(RunNoteTheme.dimens.navigationIconSize),
                    )
                },
                label = {
                    Text(
                        text = dest.label,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                alwaysShowLabel = true,
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                    indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                modifier = Modifier
                    .defaultMinSize(
                        minWidth = RunNoteTheme.dimens.touchMin,
                        minHeight = RunNoteTheme.dimens.touchMin,
                    )
                    .testTag(dest.testTag),
            )
        }
    }
}

@Composable
private fun RunNoteNavigationRail(
    destinations: List<RunNoteNavDestination>,
    currentRoute: String?,
    onSelectDestination: (RunNoteNavDestination) -> Unit,
    primaryFab: RunNotePrimaryFabState,
) {
    NavigationRail(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        windowInsets = WindowInsets.safeDrawing.only(
            WindowInsetsSides.Vertical + WindowInsetsSides.Start,
        ),
        header = {
            if (primaryFab !is RunNotePrimaryFabState.Hidden) {
                Spacer(modifier = Modifier.height(RunNoteTheme.androidSpacing.space2))
                RailPrimaryAction(state = primaryFab)
                Spacer(modifier = Modifier.height(RunNoteTheme.androidSpacing.space4))
            }
        },
        modifier = Modifier
            .widthIn(min = RunNoteTheme.dimens.navigationRailWidth)
            .semantics { contentDescription = "主导航" }
            .testTag("companion_nav_rail"),
    ) {
        destinations.forEach { dest ->
            val selected = currentRoute == dest.route
            NavigationRailItem(
                selected = selected,
                onClick = { onSelectDestination(dest) },
                icon = {
                    Icon(
                        painter = painterResource(id = dest.iconRes),
                        contentDescription = null,
                        modifier = Modifier.size(RunNoteTheme.dimens.navigationIconSize),
                    )
                },
                label = {
                    Text(
                        text = dest.label,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                alwaysShowLabel = true,
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                    indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                modifier = Modifier
                    .defaultMinSize(
                        minWidth = RunNoteTheme.dimens.touchMin,
                        minHeight = RunNoteTheme.dimens.touchMin,
                    )
                    .testTag(dest.testTag),
            )
        }
    }
}

@Composable
private fun CompactPrimaryFab(state: RunNotePrimaryFabState) {
    when (state) {
        RunNotePrimaryFabState.Hidden -> Unit
        is RunNotePrimaryFabState.StartRun -> {
            ExtendedFloatingActionButton(
                onClick = state.onClick,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RunNoteTheme.androidShapes.large,
                elevation = FloatingActionButtonDefaults.elevation(
                    defaultElevation = RunNoteTheme.androidElevation.level3,
                ),
                icon = {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_rn_play),
                        contentDescription = null,
                        modifier = Modifier.size(RunNoteTheme.dimens.navigationIconSize),
                    )
                },
                text = {
                    Text(
                        text = "开跑",
                        style = MaterialTheme.typography.labelLarge,
                    )
                },
                modifier = Modifier
                    .defaultMinSize(
                        minWidth = RunNoteTheme.dimens.fabSize,
                        minHeight = RunNoteTheme.dimens.fabExtendedHeight,
                    )
                    .testTag("nav_record"),
            )
        }
        is RunNotePrimaryFabState.RecordingInProgress -> {
            // Fixed high-contrast yellow pill that never follows Material You dynamic color.
            ExtendedFloatingActionButton(
                onClick = state.onClick,
                containerColor = RunNoteTheme.fixed.recordingPill,
                contentColor = RunNoteTheme.fixed.onRecordingPill,
                shape = RunNoteTheme.androidShapes.large,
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
    }
}

@Composable
private fun RailPrimaryAction(state: RunNotePrimaryFabState) {
    when (state) {
        RunNotePrimaryFabState.Hidden -> Unit
        is RunNotePrimaryFabState.StartRun -> {
            FloatingActionButton(
                onClick = state.onClick,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RunNoteTheme.androidShapes.large,
                elevation = FloatingActionButtonDefaults.elevation(
                    defaultElevation = RunNoteTheme.androidElevation.level3,
                ),
                modifier = Modifier
                    .size(RunNoteTheme.dimens.fabSize)
                    .testTag("nav_record"),
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_rn_play),
                    contentDescription = "开跑",
                    modifier = Modifier.size(RunNoteTheme.dimens.navigationIconSize),
                )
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
                    shape = RunNoteTheme.androidShapes.large,
                    color = RunNoteTheme.fixed.recordingPill,
                    contentColor = RunNoteTheme.fixed.onRecordingPill,
                    shadowElevation = RunNoteTheme.androidElevation.level3,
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
                            .clip(RunNoteTheme.androidShapes.large)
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
