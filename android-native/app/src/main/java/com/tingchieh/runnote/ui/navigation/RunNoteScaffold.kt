package com.tingchieh.runnote.ui.navigation

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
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
import androidx.compose.ui.unit.IntOffset
import com.tingchieh.runnote.R
import com.tingchieh.runnote.ui.components.RunNoteCardDefaults
import com.tingchieh.runnote.ui.components.RunNoteMotionSpecs
import com.tingchieh.runnote.ui.components.RunNoteMotionSpecs.readoutCrossfade
import com.tingchieh.runnote.ui.components.runNotePressScale
import com.tingchieh.runnote.ui.glass.GlassParentBackdropSlice
import com.tingchieh.runnote.ui.glass.GlassRecipe
import com.tingchieh.runnote.ui.glass.LocalGlassBackdropState
import com.tingchieh.runnote.ui.glass.RunNoteGlassBackdropHost
import com.tingchieh.runnote.ui.glass.RunNoteGlassSurface
import com.tingchieh.runnote.ui.glass.resolveSpec
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.ui.theme.generated.RunNoteAndroidRadius
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.tanh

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
 * Total bottom height occupied by the floating glass dock (dock capsule + bottom float offset +
 * system navigation bar inset) when Compact bottom navigation is visible; `0dp` otherwise.
 * Scrollable screens consume this via [runNoteScrollBottomPadding] so their last row scrolls
 * cleanly above the dock while mid-scroll content glides underneath the frosted glass.
 */
val LocalRunNoteFloatingDockInset = staticCompositionLocalOf { Dp(0f) }

/**
 * Latest [Scaffold] content padding observed while a shell top bar was mounted. Edge-to-edge
 * hosts (such as [CompanionShell]'s `NavHost`, which mixes barred tabs and full-screen routes
 * like Footprints) apply this per barred destination so exiting screens stay locked below the
 * status/top bar instead of jumping upward during transitions to edge-to-edge routes.
 */
val LocalRunNoteStandardContentPadding = compositionLocalOf { PaddingValues() }

/**
 * Bottom content padding for scrollable screens hosted inside [RunNoteScaffold], reserving
 * clearance for the floating glass bottom dock and, when active, the Compact recording pill.
 */
@Composable
fun runNoteScrollBottomPadding(): Dp {
    val dockInset = LocalRunNoteFloatingDockInset.current
    val base = dockInset + RunNoteTheme.spacing.space4
    return if (LocalRunNoteCompactFabVisible.current) {
        if (dockInset > RunNoteTheme.androidElevation.level0) {
            base + RunNoteTheme.androidSpacing.space2 + RunNoteTheme.dimens.fabExtendedHeight
        } else {
            base + RunNoteTheme.dimens.fabExtendedHeight + RunNoteTheme.androidSpacing.space6
        }
    } else {
        base
    }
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
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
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
            showBottomBar -> WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
            else -> WindowInsets.safeDrawing
        }
        var measuredDockHeightPx by remember { mutableIntStateOf(0) }
        val safeBottomDp = with(density) { WindowInsets.safeDrawing.getBottom(density).toDp() }
        val dockHeightDp = if (measuredDockHeightPx > 0) {
            with(density) { measuredDockHeightPx.toDp() }
        } else {
            RunNoteTheme.dimens.glassDockHeight
        }
        val floatingDockInset = if (showBottomBar) {
            dockHeightDp + RunNoteTheme.dimens.glassDockBottomOffset + safeBottomDp
        } else {
            RunNoteTheme.androidElevation.level0
        }
        val bottomObstructionDp = when {
            showBottomBar && showScaffoldFab ->
                floatingDockInset + RunNoteTheme.androidSpacing.space2 +
                    RunNoteTheme.dimens.fabExtendedHeight + RunNoteTheme.androidSpacing.space2
            showBottomBar ->
                floatingDockInset + RunNoteTheme.androidSpacing.space2
            showScaffoldFab ->
                RunNoteTheme.dimens.fabExtendedHeight + RunNoteTheme.androidSpacing.space6
            else -> RunNoteTheme.androidElevation.level0
        }
        val bottomObstructionPx = with(density) { bottomObstructionDp.toPx() }
        val defaultBringIntoViewSpec = LocalBringIntoViewSpec.current
        val bringIntoViewSpec = remember(bottomObstructionPx, defaultBringIntoViewSpec) {
            if (bottomObstructionPx > 0f) {
                FloatingDockBringIntoViewSpec(bottomObstructionPx)
            } else {
                defaultBringIntoViewSpec
            }
        }

        CompositionLocalProvider(
            LocalRunNoteWindowWidthClass provides widthClass,
            LocalRunNoteCompactFabVisible provides showScaffoldFab,
            LocalRunNoteFloatingDockInset provides floatingDockInset,
            LocalBringIntoViewSpec provides bringIntoViewSpec,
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
                            .fillMaxSize()
                            .nestedScroll(scrollBehavior.nestedScrollConnection)
                    } else {
                        Modifier.fillMaxSize()
                    }
                    val showTopBar = topBar != null && !fullScreenContent
                    var lastTopBarConfig by remember { mutableStateOf(topBar) }
                    if (topBar != null) {
                        lastTopBarConfig = topBar
                    }
                    val lastStandardPadding = remember { mutableStateOf<PaddingValues?>(null) }
                    val topBarFadeSpec = if (RunNoteTheme.reduceMotion) {
                        EnterTransition.None to ExitTransition.None
                    } else {
                        fadeIn(tween(RunNoteTheme.motion.chartSelectionMs)) to
                            fadeOut(tween(RunNoteTheme.motion.chartSelectionMs))
                    }
                    RunNoteGlassBackdropHost(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        invalidationSignal = { scrollBehavior.state.contentOffset },
                        backdropContent = {
                            Scaffold(
                                modifier = scaffoldModifier,
                                containerColor = MaterialTheme.colorScheme.surface,
                                contentWindowInsets = scaffoldContentInsets,
                                topBar = {
                                    androidx.compose.animation.AnimatedVisibility(
                                        visible = showTopBar,
                                        enter = topBarFadeSpec.first,
                                        exit = topBarFadeSpec.second,
                                    ) {
                                        val activeConfig = topBar ?: lastTopBarConfig
                                        if (activeConfig != null) {
                                            RunNoteTopAppBar(
                                                config = activeConfig,
                                                windowInsets = topBarInsets,
                                                scrollBehavior = scrollBehavior,
                                                startRun = topBarStartRun,
                                                roomy = roomyTopBar,
                                            )
                                        }
                                    }
                                },
                            ) { innerPadding ->
                                // Freeze the last padding observed while a top bar was mounted so
                                // exiting barred routes never jump into the status bar during the
                                // transition to an edge-to-edge or full-screen destination.
                                val standardPadding = if (showTopBar) {
                                    innerPadding
                                } else {
                                    lastStandardPadding.value ?: innerPadding
                                }
                                SideEffect {
                                    if (showTopBar) {
                                        lastStandardPadding.value = innerPadding
                                    }
                                }
                                CompositionLocalProvider(LocalRunNoteStandardContentPadding provides standardPadding) {
                                    // Edge-to-edge pages draw under the system bars and apply the insets
                                    // themselves; Compact top-level tabs extend behind the floating glass
                                    // dock so scrolled cards blur & refract beneath it.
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
                        },
                        overlayContent = {
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                if (!fullScreenContent) {
                                    RunNoteGlassSnackbarHost(
                                        hostState = snackbarHostState,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = RunNoteTheme.androidSpacing.space4)
                                            .let { base ->
                                                if (!showBottomBar && !showScaffoldFab) {
                                                    base
                                                        .windowInsetsPadding(
                                                            WindowInsets.safeDrawing.only(
                                                                WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal,
                                                            ),
                                                        )
                                                        .padding(bottom = RunNoteTheme.androidSpacing.space4)
                                                } else {
                                                    base.padding(bottom = RunNoteTheme.androidSpacing.space2)
                                                }
                                            },
                                    )
                                }
                                val reduceMotion = RunNoteTheme.reduceMotion
                                AnimatedVisibility(
                                    visible = showScaffoldFab,
                                    enter = RunNoteMotionSpecs.floatingChromeEnter(reduceMotion),
                                    exit = RunNoteMotionSpecs.floatingChromeExit(reduceMotion),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .let { base ->
                                                if (showBottomBar) {
                                                    base.padding(
                                                        end = RunNoteTheme.androidSpacing.space4,
                                                        bottom = RunNoteTheme.androidSpacing.space2,
                                                    )
                                                } else {
                                                    base
                                                        .windowInsetsPadding(
                                                            WindowInsets.safeDrawing.only(
                                                                WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal,
                                                            ),
                                                        )
                                                        .padding(
                                                            end = RunNoteTheme.androidSpacing.space4,
                                                            bottom = RunNoteTheme.androidSpacing.space4,
                                                        )
                                                }
                                            },
                                        contentAlignment = Alignment.CenterEnd,
                                    ) {
                                        CompactPrimaryFab(state = primaryFab)
                                    }
                                }
                                AnimatedVisibility(
                                    visible = showBottomBar,
                                    enter = if (reduceMotion) {
                                        EnterTransition.None
                                    } else {
                                        slideInVertically(
                                            animationSpec = spring(
                                                dampingRatio = RunNoteTheme.motion.fabExpressiveDampingRatio,
                                                stiffness = RunNoteTheme.motion.fabExpressiveStiffness,
                                            ),
                                        ) { it } + fadeIn(tween(RunNoteTheme.motion.destinationFadeMs))
                                    },
                                    exit = if (reduceMotion) {
                                        ExitTransition.None
                                    } else {
                                        slideOutVertically(
                                            animationSpec = tween(
                                                durationMillis = RunNoteTheme.motion.chartSelectionMs,
                                                easing = RunNoteMotionSpecs.emphasizedAccelerate,
                                            ),
                                        ) { it } + fadeOut(tween(RunNoteTheme.motion.chartSelectionMs))
                                    },
                                ) {
                                    RunNoteBottomNavigationBar(
                                        destinations = destinations,
                                        currentRoute = currentRoute,
                                        onSelectDestination = onSelectDestination,
                                        compactMargins = !roomyTopBar,
                                        onDockHeightChanged = { measuredDockHeightPx = it },
                                    )
                                }
                            }
                        },
                    )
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
    val isDark = RunNoteTheme.isDark
    val glassTier = RunNoteTheme.glassTier
    val glassTokens = RunNoteTheme.glass
    val reduceMotion = RunNoteTheme.reduceMotion
    // Keeps the warm paper surface while scrolled; smoothly fades in a specular bevel + hairline at bottom.
    val scrolled by remember(scrollBehavior) {
        derivedStateOf { scrollBehavior.state.overlappedFraction > 0.01f }
    }
    val specularBottomAlpha = if (isDark) glassTokens.rimMidAlphaDark else glassTokens.rimMidAlphaLight
    val dividerColor by animateColorAsState(
        targetValue = if (scrolled) scheme.outlineVariant else Color.Transparent,
        animationSpec = if (reduceMotion) snap() else tween(RunNoteTheme.motion.chartSelectionMs),
        label = "top_bar_divider_color",
    )
    val specularColor by animateColorAsState(
        targetValue = if (scrolled && glassTier.isGlassActive) Color.White.copy(alpha = specularBottomAlpha) else Color.Transparent,
        animationSpec = if (reduceMotion) snap() else tween(RunNoteTheme.motion.chartSelectionMs),
        label = "top_bar_specular_color",
    )

    Column(
        modifier = Modifier
            .background(scheme.surface)
            .testTag("shell_top_bar"),
    ) {
        TopAppBar(
            title = {
                val subtitle = config.subtitle?.takeIf { it.isNotBlank() }
                AnimatedContent(
                    targetState = config.title to subtitle,
                    transitionSpec = { readoutCrossfade(reduceMotion = reduceMotion) },
                    label = "top_bar_title_transition",
                ) { (title, sub) ->
                    val titleText: @Composable () -> Unit = {
                        Text(
                            text = title,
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
                    if (sub == null) {
                        titleText()
                    } else if (density.fontScale > RunNoteTheme.androidTypography.METRIC_MAX_FONT_SCALE) {
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                        ) {
                            titleText()
                            subtitleText(sub)
                        }
                    } else {
                        Column {
                            titleText()
                            subtitleText(sub)
                        }
                    }
                }
            },
            navigationIcon = {
                val onBack = config.onNavigateBack
                if (onBack != null) {
                    RunNoteTopBarGlassIconButton(
                        iconRes = R.drawable.ic_rn_chevron_left,
                        contentDescription = "返回",
                        onClick = onBack,
                        modifier = Modifier
                            .padding(start = RunNoteTheme.androidSpacing.space1)
                            .let { base ->
                                if (config.navigationBackTag != null) base.testTag(config.navigationBackTag) else base
                            },
                    )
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
                AnimatedVisibility(
                    visible = startRun != null,
                    enter = if (reduceMotion) {
                        EnterTransition.None
                    } else {
                        scaleIn(
                            initialScale = 0.86f,
                            animationSpec = spring(
                                dampingRatio = RunNoteTheme.motion.fabExpressiveDampingRatio,
                                stiffness = RunNoteTheme.motion.fabExpressiveStiffness,
                            ),
                        ) + fadeIn(tween(RunNoteTheme.motion.chartSelectionMs))
                    },
                    exit = if (reduceMotion) {
                        ExitTransition.None
                    } else {
                        scaleOut(
                            targetScale = 0.86f,
                            animationSpec = tween(RunNoteTheme.motion.chartSelectionMs),
                        ) + fadeOut(tween(RunNoteTheme.motion.chartSelectionMs))
                    },
                ) {
                    if (startRun != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TopBarStartRunPill(state = startRun, showLabel = roomy)
                            Spacer(modifier = Modifier.width(RunNoteTheme.androidSpacing.space2))
                        }
                    }
                }
                if (startRun == null && (config.actions.isNotEmpty() || config.overflowMenu != null)) {
                    Spacer(modifier = Modifier.width(RunNoteTheme.androidSpacing.space1))
                }
            },
            windowInsets = windowInsets,
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent,
                scrolledContainerColor = Color.Transparent,
                titleContentColor = scheme.onSurface,
                navigationIconContentColor = scheme.onSurface,
                actionIconContentColor = scheme.onSurfaceVariant,
            ),
            scrollBehavior = scrollBehavior,
            modifier = Modifier.defaultMinSize(minHeight = RunNoteTheme.dimens.topAppBarSmallHeight),
        )
        if (specularColor.alpha > 0.001f) {
            HorizontalDivider(
                thickness = RunNoteTheme.borders.hairline,
                color = specularColor,
            )
        }
        HorizontalDivider(
            thickness = RunNoteTheme.borders.hairline,
            color = dividerColor,
            modifier = Modifier.testTag("shell_top_bar_divider"),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
private class FloatingDockBringIntoViewSpec(
    private val bottomClearancePx: Float,
) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val visibleEnd = (containerSize - bottomClearancePx).coerceAtLeast(1f)
        val trailingEdge = offset + size
        return when {
            offset >= 0f && trailingEdge <= visibleEnd -> 0f
            offset <= 0f && trailingEdge >= visibleEnd -> 0f
            size > visibleEnd -> offset
            abs(offset) < abs(trailingEdge - visibleEnd) -> offset
            else -> trailingEdge - visibleEnd
        }
    }
}

@Composable
private fun TopBarActionIcon(action: RunNoteTopBarAction, contentDescription: String?) {
    Icon(
        painter = painterResource(id = action.iconRes),
        contentDescription = contentDescription,
        tint = LocalContentColor.current,
        modifier = Modifier.size(RunNoteTheme.iconSizes.nav),
    )
}

@Composable
private fun TopBarActionBadge(action: RunNoteTopBarAction) {
    Badge(
        containerColor = MaterialTheme.colorScheme.primary,
        modifier = Modifier.testTag("${action.testTag}_badge"),
    )
}

/**
 * 48dp touch node hosting a crisp flat 36dp tonal capsule or circle for top-bar actions
 * and toolbar buttons. Uses borderless Editorial Bento tonal fill (no fake glass shadows over
 * solid paper) with full 48dp touch bounds, elastic press scale, and shape-clipped ripple.
 */
@Composable
private fun TopBarTonalPillTarget(
    onClick: () -> Unit,
    enabled: Boolean,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RunNoteTheme.androidShapes.full
    val resolvedContent = if (enabled) contentColor else contentColor.copy(alpha = 0.38f)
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
            color = containerColor,
            contentColor = resolvedContent,
            tonalElevation = RunNoteTheme.androidElevation.level0,
            shadowElevation = RunNoteTheme.androidElevation.level0,
            modifier = Modifier
                .runNotePressScale(interactionSource = interactionSource, enabled = enabled, pressedScale = 0.94f),
        ) {
            Box(
                modifier = Modifier
                    .clip(shape)
                    .indication(interactionSource, ripple()),
                contentAlignment = Alignment.Center,
                content = content,
            )
        }
    }
}

/** Circular 36dp flat tonal top-bar icon button inside a 48dp touch target. */
@Composable
fun RunNoteTopBarGlassIconButton(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    emphasized: Boolean = false,
    tint: Color? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val containerColor = if (emphasized) scheme.primaryContainer else RunNoteCardDefaults.wellColor()
    val contentColor = tint ?: if (emphasized) scheme.onPrimaryContainer else scheme.onSurface
    TopBarTonalPillTarget(
        onClick = onClick,
        enabled = enabled,
        containerColor = containerColor,
        contentColor = contentColor,
        modifier = modifier.semantics { this.contentDescription = contentDescription },
    ) {
        Box(
            modifier = Modifier.size(RunNoteTheme.dimens.topBarPillHeight),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                tint = LocalContentColor.current,
                modifier = Modifier.size(RunNoteTheme.iconSizes.nav),
            )
        }
    }
}

@Composable
private fun TopBarIconAction(action: RunNoteTopBarAction) {
    val scheme = MaterialTheme.colorScheme
    val containerColor = if (action.emphasized) scheme.primaryContainer else RunNoteCardDefaults.wellColor()
    val baseContent = action.tint ?: if (action.emphasized) {
        scheme.onPrimaryContainer
    } else {
        scheme.onSurface
    }
    TopBarTonalPillTarget(
        onClick = action.onClick,
        enabled = action.enabled,
        containerColor = containerColor,
        contentColor = baseContent,
        modifier = Modifier
            .semantics {
                contentDescription = action.contentDescription
                action.liveRegion?.let { liveRegion = it }
            }
            .testTag(action.testTag),
    ) {
        Box(
            modifier = Modifier.size(RunNoteTheme.dimens.topBarPillHeight),
            contentAlignment = Alignment.Center,
        ) {
            if (action.showBadge) {
                BadgedBox(badge = { TopBarActionBadge(action) }) {
                    TopBarActionIcon(action, null)
                }
            } else {
                TopBarActionIcon(action, null)
            }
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
    shadowElevation: Dp = RunNoteTheme.androidElevation.level0,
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
            shadowElevation = shadowElevation,
            border = border,
            modifier = Modifier
                .runNotePressScale(interactionSource = interactionSource, enabled = enabled, pressedScale = 0.94f),
        ) {
            Box(
                modifier = Modifier
                    .clip(shape)
                    .indication(interactionSource, ripple()),
                contentAlignment = Alignment.Center,
            ) {
                content()
            }
        }
    }
}

/** Crisp flat tonal pill button (36dp visual, 48dp touch) used for plain-language bar actions. */
@Composable
private fun TopBarLabeledAction(action: RunNoteTopBarAction, label: String) {
    val scheme = MaterialTheme.colorScheme
    val containerColor = if (action.emphasized) scheme.primaryContainer else RunNoteCardDefaults.wellColor()
    val content = action.tint ?: if (action.emphasized) scheme.onPrimaryContainer else scheme.onSurface
    TopBarTonalPillTarget(
        onClick = action.onClick,
        enabled = action.enabled,
        containerColor = containerColor,
        contentColor = content,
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
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1 + RunNoteTheme.borders.rule),
        ) {
            Icon(
                painter = painterResource(id = action.iconRes),
                contentDescription = null,
                tint = LocalContentColor.current,
                modifier = Modifier.size(RunNoteTheme.iconSizes.stepper),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = LocalContentColor.current,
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
 * Compact-only StartRun entry: a dynamic-primary pill at the end of the top app bar with a subtle
 * top specular edge when Liquid Glass is active. Collapses to an icon-only pill at large font
 * scales or narrow widths so the bar never wraps.
 */
@Composable
private fun TopBarStartRunPill(state: RunNotePrimaryFabState.StartRun, showLabel: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val glassActive = RunNoteTheme.glassTier.isGlassActive
    val rimAlpha = if (RunNoteTheme.isDark) {
        RunNoteTheme.glass.rimMidAlphaDark
    } else {
        RunNoteTheme.glass.rimTopAlphaDark
    }
    val rimBorder = if (glassActive) {
        BorderStroke(
            width = RunNoteTheme.borders.hairline,
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = rimAlpha),
                    Color.Transparent,
                ),
            ),
        )
    } else {
        null
    }
    TopBarPillTarget(
        onClick = state.onClick,
        enabled = true,
        shape = RunNoteTheme.androidShapes.full,
        color = scheme.primary,
        contentColor = scheme.onPrimary,
        border = rimBorder,
        shadowElevation = RunNoteTheme.androidElevation.level0,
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
 * Floating Liquid Glass bottom dock: hovers above the bottom safe-drawing inset so scrolling cards
 * blur and refract behind it. Active selection rests inside a spring-animated [GlassRecipe.Lens]
 * capsule carrying the editorial 20×2dp primary micro-bar + SemiBold label (high recognition even
 * on monochrome dynamic wallpapers).
 *
 * Pressing and holding or dragging horizontally across the dock lifts a crystal-clear optical
 * [GlassRecipe.Loupe] over the tabs that smoothly follows the finger, refracts and magnifies the
 * tab icons/labels and underlying page in real time, stretches with horizontal velocity, ticks
 * haptically across tab boundaries, and settles back into the resting [GlassRecipe.Lens] on release.
 */
@Composable
private fun RunNoteBottomNavigationBar(
    destinations: List<RunNoteNavDestination>,
    currentRoute: String?,
    onSelectDestination: (RunNoteNavDestination) -> Unit,
    compactMargins: Boolean,
    onDockHeightChanged: (Int) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val viewConfig = LocalViewConfiguration.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val glassTier = RunNoteTheme.glassTier
    val reduceMotion = RunNoteTheme.reduceMotion
    val pageBackdrop = LocalGlassBackdropState.current

    val horizontalInset = if (compactMargins) {
        RunNoteTheme.dimens.glassDockHorizontalInsetCompact
    } else {
        RunNoteTheme.dimens.glassDockHorizontalInset
    }
    val topBleed = RunNoteTheme.androidSpacing.space3
    val topBleedPx = with(density) { topBleed.roundToPx() }
    val maxVerticalGivePx = with(density) { RunNoteTheme.androidSpacing.space1.toPx() }
    val count = destinations.size.coerceAtLeast(1)
    val selectedIndex = destinations.indexOfFirst { it.route == currentRoute }

    var isPressing by remember { mutableStateOf(false) }
    var isScrubbing by remember { mutableStateOf(false) }
    var hoveredIndex by remember { mutableIntStateOf(selectedIndex.coerceAtLeast(0)) }
    var dragVelocityPxPerSec by remember { mutableFloatStateOf(0f) }
    var dragVerticalTargetPx by remember { mutableFloatStateOf(0f) }
    var lastMoveTimeMs by remember { mutableLongStateOf(0L) }
    var innerHostPosInWindow by remember { mutableStateOf(Offset.Zero) }
    var slotAreaPosInWindow by remember { mutableStateOf(Offset.Zero) }
    var slotAreaWidthPx by remember { mutableFloatStateOf(0f) }
    var slotAreaHeightPx by remember { mutableFloatStateOf(0f) }

    val latestDestinations by rememberUpdatedState(destinations)
    val latestOnSelect by rememberUpdatedState(onSelectDestination)
    val latestReduceMotion by rememberUpdatedState(reduceMotion)
    val latestSelectedIndex by rememberUpdatedState(selectedIndex)
    val indexAnim = remember { Animatable(selectedIndex.coerceAtLeast(0).toFloat()) }

    // Settle or glide smoothly whenever the selected route changes from tapping, back-stack, or release.
    LaunchedEffect(selectedIndex, reduceMotion) {
        if (!isPressing && !isScrubbing && selectedIndex >= 0) {
            hoveredIndex = selectedIndex
            val target = selectedIndex.toFloat()
            if (reduceMotion) {
                indexAnim.snapTo(target)
            } else if (abs(indexAnim.value - target) > 0.001f || abs(indexAnim.velocity) > 0.01f) {
                indexAnim.animateTo(
                    targetValue = target,
                    animationSpec = spring(
                        dampingRatio = 0.68f,
                        stiffness = 360f,
                    ),
                )
            }
        }
    }

    // Relax velocity stretch smoothly back to a plump rounded glass bubble when thumb pauses mid-drag.
    LaunchedEffect(isScrubbing, lastMoveTimeMs) {
        if (isScrubbing && abs(dragVelocityPxPerSec) > 1f) {
            delay(65L)
            dragVelocityPxPerSec = 0f
        }
    }

    val animatedIndex = indexAnim.value
    val slotSpeed = abs(indexAnim.velocity)
    val remainingDistance = if (selectedIndex >= 0) abs(animatedIndex - selectedIndex.toFloat()) else 0f
    // Lifting mid-flight during a tap jump lets the glass bubble visibly refract intermediate tabs.
    val flightLoupeTarget = if (
        !reduceMotion &&
        glassTier.usesLiveBackdrop &&
        !isPressing &&
        !isScrubbing &&
        selectedIndex >= 0 &&
        (slotSpeed > 0.85f || remainingDistance > 0.14f)
    ) {
        maxOf((slotSpeed / 6.5f), (remainingDistance * 0.9f)).coerceIn(0f, 0.72f)
    } else {
        0f
    }

    val pressLoupeTarget = if (!reduceMotion && glassTier.isGlassActive && (isPressing || isScrubbing) && selectedIndex >= 0) {
        1f
    } else {
        0f
    }
    val pressLoupeProgress by animateFloatAsState(
        targetValue = pressLoupeTarget,
        animationSpec = if (reduceMotion) {
            snap()
        } else if (pressLoupeTarget > 0.5f) {
            // Juicy under-damped liquid bloom when thumb presses into glass.
            spring(dampingRatio = 0.58f, stiffness = 420f)
        } else {
            // Soft settled recoil when lifting thumb back into resting lens.
            spring(dampingRatio = 0.74f, stiffness = 360f)
        },
        label = "glass_dock_loupe_progress",
    )
    val flightLoupeProgress by animateFloatAsState(
        targetValue = flightLoupeTarget,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.76f, stiffness = 460f),
        label = "glass_dock_flight_loupe",
    )
    val effectiveLoupe = maxOf(pressLoupeProgress, flightLoupeProgress).coerceIn(0f, 1.12f)

    val animatedVerticalGivePx by animateFloatAsState(
        targetValue = if (reduceMotion) 0f else dragVerticalTargetPx,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.58f, stiffness = 420f),
        label = "glass_dock_vertical_give",
    )

    val velocityNormalized = if (reduceMotion) {
        0f
    } else {
        val dragVelTerm = (abs(dragVelocityPxPerSec) / 2200f).coerceIn(0f, 1f)
        val springVelTerm = (slotSpeed / 7.5f).coerceIn(0f, 1f)
        maxOf(dragVelTerm, springVelTerm)
    }
    val stretchAmount by animateFloatAsState(
        targetValue = velocityNormalized,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.52f, stiffness = 380f),
        label = "glass_dock_stretch",
    )

    val signedVelocity = if (isScrubbing && slotAreaWidthPx > 1f) {
        dragVelocityPxPerSec / (slotAreaWidthPx / count)
    } else {
        indexAnim.velocity
    }
    val positionNorm = ((animatedIndex / (count - 1).coerceAtLeast(1).toFloat()) - 0.5f) * 2f
    val dynamicLightShiftTarget = if (reduceMotion) {
        0f
    } else {
        (positionNorm * 0.18f + (signedVelocity / 9f).coerceIn(-1f, 1f) * 0.24f).coerceIn(-0.42f, 0.42f)
    }
    val dynamicLightShift by animateFloatAsState(
        targetValue = dynamicLightShiftTarget,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.75f, stiffness = 300f),
        label = "glass_dock_light_shift",
    )

    val visualSelectedIndex = if (isPressing || isScrubbing) hoveredIndex else selectedIndex
    val captureLoupeBackdrop = glassTier.usesLiveBackdrop &&
        !reduceMotion &&
        (isPressing || isScrubbing || effectiveLoupe > 0.008f)
    val showLiveLoupe = glassTier.usesLiveBackdrop && !reduceMotion && effectiveLoupe > 0.008f

    RunNoteGlassBackdropHost(
        captureEnabled = captureLoupeBackdrop,
        invalidationSignal = {
            Triple(pageBackdrop?.readInvalidation(), visualSelectedIndex, animatedIndex)
        },
        modifier = Modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val loose = constraints.copy(
                    maxHeight = if (constraints.hasBoundedHeight) {
                        constraints.maxHeight + topBleedPx
                    } else {
                        constraints.maxHeight
                    },
                )
                val placeable = measurable.measure(loose)
                layout(placeable.width, (placeable.height - topBleedPx).coerceAtLeast(0)) {
                    placeable.place(0, -topBleedPx)
                }
            }
            .onGloballyPositioned { coords ->
                innerHostPosInWindow = coords.positionInWindow()
            },
        backdropContent = {
            // Paint real scrolling page pixels behind the bleed margin so the overhanging Loupe
            // never sees transparent gaps outside the 62dp dock pill.
            if (captureLoupeBackdrop) {
                GlassParentBackdropSlice(
                    parentBackdrop = pageBackdrop,
                    modifier = Modifier.matchParentSize(),
                )
            }
            CompositionLocalProvider(LocalGlassBackdropState provides pageBackdrop) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                        )
                        .padding(
                            top = topBleed,
                            start = horizontalInset,
                            end = horizontalInset,
                            bottom = RunNoteTheme.dimens.glassDockBottomOffset,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    val dockHeightModifier = if (density.fontScale < RunNoteTheme.androidTypography.METRIC_MAX_FONT_SCALE) {
                        Modifier.height(RunNoteTheme.dimens.glassDockHeight)
                    } else {
                        Modifier.defaultMinSize(minHeight = RunNoteTheme.dimens.glassDockHeight)
                    }
                    RunNoteGlassSurface(
                        recipe = GlassRecipe.Dock,
                        shape = RunNoteTheme.androidShapes.full,
                        shadowElevation = RunNoteTheme.androidElevation.level3,
                        cornerRadiusHint = RunNoteTheme.dimens.glassDockHeight,
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(dockHeightModifier)
                            .onSizeChanged { onDockHeightChanged(it.height) }
                            .semantics { contentDescription = "主导航" }
                            .testTag("companion_bottom_nav"),
                    ) {
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    horizontal = RunNoteTheme.androidSpacing.space1,
                                    vertical = RunNoteTheme.androidSpacing.space1,
                                )
                                .onGloballyPositioned { coords ->
                                    slotAreaPosInWindow = coords.positionInWindow()
                                    slotAreaWidthPx = coords.size.width.toFloat()
                                    slotAreaHeightPx = coords.size.height.toFloat()
                                }
                                .pointerInput(count) {
                                    val dragSlopPx = (viewConfig.touchSlop * 0.55f).coerceAtLeast(1f)
                                    awaitEachGesture {
                                        val down = awaitFirstDown(
                                            requireUnconsumed = false,
                                            pass = PointerEventPass.Initial,
                                        )
                                        val totalW = size.width.toFloat()
                                        if (totalW <= 1f || count <= 0) return@awaitEachGesture
                                        val slotW = totalW / count
                                        val downX = down.position.x
                                        val downY = down.position.y
                                        val downTime = down.uptimeMillis
                                        var prevX = downX
                                        var prevTime = downTime
                                        val startIdx = (downX / slotW).toInt().coerceIn(0, count - 1)
                                        val grabOffsetIdx = ((downX / slotW) - 0.5f - startIdx.toFloat())
                                            .coerceIn(-0.35f, 0.35f)
                                        var latestRawIdx = startIdx.toFloat()
                                        isPressing = true
                                        isScrubbing = false
                                        hoveredIndex = startIdx
                                        dragVelocityPxPerSec = 0f
                                        dragVerticalTargetPx = 0f
                                        scope.launch {
                                            if (latestReduceMotion) {
                                                indexAnim.snapTo(startIdx.toFloat())
                                            } else {
                                                indexAnim.animateTo(
                                                    targetValue = startIdx.toFloat(),
                                                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 540f),
                                                )
                                            }
                                        }

                                        while (true) {
                                            val event = awaitPointerEvent(PointerEventPass.Initial)
                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                            if (!change.pressed) {
                                                val released = event.type == PointerEventType.Release && !change.isConsumed
                                                val heldLong = (change.uptimeMillis - downTime) >= 180L
                                                val releaseVelSlots = (dragVelocityPxPerSec / slotW).coerceIn(-12f, 12f)
                                                val finalIdx = if (isScrubbing && abs(releaseVelSlots) > 3.2f) {
                                                    (latestRawIdx + releaseVelSlots * 0.055f)
                                                        .roundToInt()
                                                        .coerceIn(0, count - 1)
                                                } else {
                                                    hoveredIndex
                                                }
                                                if (released && (isScrubbing || heldLong)) {
                                                    change.consume()
                                                    hoveredIndex = finalIdx
                                                    latestDestinations.getOrNull(finalIdx)?.let(latestOnSelect)
                                                }
                                                isPressing = false
                                                isScrubbing = false
                                                dragVelocityPxPerSec = 0f
                                                dragVerticalTargetPx = 0f
                                                if (!released) {
                                                    val restIdx = latestSelectedIndex.coerceAtLeast(0)
                                                    scope.launch {
                                                        if (latestReduceMotion) {
                                                            indexAnim.snapTo(restIdx.toFloat())
                                                        } else {
                                                            indexAnim.animateTo(
                                                                targetValue = restIdx.toFloat(),
                                                                animationSpec = spring(
                                                                    dampingRatio = 0.72f,
                                                                    stiffness = 380f,
                                                                ),
                                                            )
                                                        }
                                                    }
                                                } else if (isScrubbing || heldLong) {
                                                    scope.launch {
                                                        if (latestReduceMotion) {
                                                            indexAnim.snapTo(finalIdx.toFloat())
                                                        } else {
                                                            indexAnim.animateTo(
                                                                targetValue = finalIdx.toFloat(),
                                                                initialVelocity = releaseVelSlots,
                                                                animationSpec = spring(
                                                                    dampingRatio = 0.66f,
                                                                    stiffness = 360f,
                                                                ),
                                                            )
                                                        }
                                                    }
                                                }
                                                break
                                            }
                                            val curX = change.position.x
                                            val curY = change.position.y
                                            val curTime = change.uptimeMillis
                                            val movedX = abs(curX - downX)
                                            if (!isScrubbing && movedX > dragSlopPx) {
                                                isScrubbing = true
                                            }
                                            // Subtle 2D elastic vertical give while holding or scrubbing.
                                            val dy = curY - downY
                                            dragVerticalTargetPx = tanh((dy / (maxVerticalGivePx * 8f)).toDouble())
                                                .toFloat() * maxVerticalGivePx
                                            if (isScrubbing) {
                                                change.consume()
                                                val dtSec = ((curTime - prevTime).coerceAtLeast(1L)) / 1000f
                                                val instantVx = (curX - prevX) / dtSec
                                                dragVelocityPxPerSec = dragVelocityPxPerSec * 0.60f + instantVx * 0.40f
                                                lastMoveTimeMs = curTime
                                                val rawIdx = (curX / slotW) - 0.5f
                                                // Smoothly absorb initial off-center finger offset over first ~45% slot drag.
                                                val blend = (movedX / (slotW * 0.45f)).coerceIn(0f, 1f)
                                                val adjustedIdx = rawIdx - grabOffsetIdx * (1f - blend)
                                                latestRawIdx = adjustedIdx
                                                val maxIdx = (count - 1).toFloat()
                                                val targetIdx = when {
                                                    adjustedIdx < 0f -> adjustedIdx * 0.22f
                                                    adjustedIdx > maxIdx -> maxIdx + (adjustedIdx - maxIdx) * 0.22f
                                                    else -> adjustedIdx
                                                }.coerceIn(-0.15f, maxIdx + 0.15f)
                                                scope.launch {
                                                    if (latestReduceMotion) {
                                                        indexAnim.snapTo(targetIdx)
                                                    } else {
                                                        indexAnim.animateTo(
                                                            targetValue = targetIdx,
                                                            animationSpec = spring(dampingRatio = 0.84f, stiffness = 1400f),
                                                        )
                                                    }
                                                }
                                                val nextHover = (curX / slotW).toInt().coerceIn(0, count - 1)
                                                if (nextHover != hoveredIndex) {
                                                    hoveredIndex = nextHover
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                }
                                            }
                                            prevX = curX
                                            prevTime = curTime
                                        }
                                    }
                                },
                        ) {
                            val slotWidth = maxWidth / count
                            val clampedIndex = animatedIndex.coerceIn(-0.15f, (count - 1).toFloat() + 0.15f)
                            val restingLensAlpha = if (showLiveLoupe) {
                                (1f - effectiveLoupe * 2.2f).coerceIn(0f, 1f)
                            } else {
                                1f
                            }

                            if (selectedIndex >= 0 && restingLensAlpha > 0.01f) {
                                val stretchScaleX = if (reduceMotion) 1f else 1f + stretchAmount * 0.14f
                                val stretchScaleY = if (reduceMotion) 1f else 1f - stretchAmount * 0.05f
                                Box(modifier = Modifier.matchParentSize()) {
                                    RunNoteGlassSurface(
                                        recipe = GlassRecipe.Lens,
                                        shape = RunNoteTheme.androidShapes.full,
                                        tintAccent = scheme.primary,
                                        lightShift = dynamicLightShift,
                                        cornerRadiusHint = RunNoteTheme.dimens.glassLensHeight,
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .width(slotWidth)
                                            .offset {
                                                IntOffset(
                                                    x = (slotWidth.toPx() * clampedIndex).roundToInt(),
                                                    y = 0,
                                                )
                                            }
                                            .graphicsLayer {
                                                alpha = restingLensAlpha
                                                scaleX = stretchScaleX
                                                scaleY = stretchScaleY
                                            },
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopCenter)
                                                .padding(top = RunNoteTheme.borders.hairline)
                                                .size(
                                                    width = RunNoteTheme.dimens.glassLensIndicatorWidth,
                                                    height = RunNoteTheme.borders.rule,
                                                )
                                                .background(scheme.primary, RunNoteTheme.androidShapes.full),
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = RunNoteTheme.dimens.glassLensHeight)
                                    .selectableGroup(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                destinations.forEachIndexed { index, dest ->
                                    val selected = index == visualSelectedIndex
                                    val underActiveLoupe = selected && (isPressing || isScrubbing) && !reduceMotion
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(
                                                minWidth = RunNoteTheme.dimens.touchMin,
                                                minHeight = RunNoteTheme.dimens.glassLensHeight,
                                            )
                                            .clip(RunNoteTheme.androidShapes.full)
                                            .selectable(
                                                selected = currentRoute == dest.route,
                                                role = Role.Tab,
                                                onClick = { onSelectDestination(dest) },
                                            )
                                            .testTag(dest.testTag),
                                    ) {
                                        NavItemContent(
                                            dest = dest,
                                            selected = selected,
                                            inDock = true,
                                            emphasizedUnderLoupe = underActiveLoupe,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        overlayContent = {
            if (showLiveLoupe && slotAreaWidthPx > 1f && slotAreaHeightPx > 1f) {
                val slotW = slotAreaWidthPx / count
                val slotOriginX = slotAreaPosInWindow.x - innerHostPosInWindow.x
                val slotOriginY = slotAreaPosInWindow.y - innerHostPosInWindow.y
                val clampedIndex = animatedIndex.coerceIn(-0.15f, (count - 1).toFloat() + 0.15f)
                // Volume-conserving liquid jelly expansion + velocity stretch.
                val loupeW = (slotW * (1f + 0.14f * effectiveLoupe + 0.20f * stretchAmount))
                    .coerceAtLeast(slotW * 0.90f)
                val loupeH = (slotAreaHeightPx * (1f + 0.28f * effectiveLoupe - 0.08f * stretchAmount))
                    .coerceAtLeast(slotAreaHeightPx)
                val centerX = slotOriginX + (clampedIndex + 0.5f) * slotW
                val centerY = slotOriginY + slotAreaHeightPx * 0.5f + animatedVerticalGivePx
                val loupeLeft = (centerX - loupeW * 0.5f).roundToInt()
                val loupeTop = (centerY - loupeH * 0.5f).roundToInt()
                val loupeWidthDp = with(density) { loupeW.toDp() }
                val loupeHeightDp = with(density) { loupeH.toDp() }

                RunNoteGlassSurface(
                    recipe = GlassRecipe.Loupe,
                    shape = RunNoteTheme.androidShapes.full,
                    tintAccent = scheme.primary,
                    shadowElevation = RunNoteTheme.androidElevation.level3,
                    cornerRadiusHint = loupeHeightDp * 0.5f,
                    opticalStrength = effectiveLoupe,
                    lightShift = dynamicLightShift,
                    modifier = Modifier
                        .offset { IntOffset(x = loupeLeft, y = loupeTop) }
                        .size(width = loupeWidthDp, height = loupeHeightDp)
                        .graphicsLayer {
                            // Continuous optical morph via opticalStrength avoids double-vision; fade only at the bottom tail.
                            alpha = (effectiveLoupe / 0.14f).coerceIn(0f, 1f)
                        }
                        .testTag("companion_bottom_nav_loupe"),
                ) {}
            }
        },
    )
}

@Composable
private fun NavItemContent(
    dest: RunNoteNavDestination,
    selected: Boolean,
    inDock: Boolean = false,
    emphasizedUnderLoupe: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val reduceMotion = RunNoteTheme.reduceMotion
    val targetTint = if (selected) scheme.primary else scheme.onSurfaceVariant
    val tint by animateColorAsState(
        targetValue = targetTint,
        animationSpec = if (reduceMotion) snap() else tween(durationMillis = 130),
        label = "nav_item_tint",
    )
    val iconScale by animateFloatAsState(
        targetValue = if (emphasizedUnderLoupe && !reduceMotion) 1.08f else 1f,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.52f, stiffness = 480f),
        label = "nav_item_icon_scale",
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(
            if (inDock) RunNoteTheme.borders.rule else RunNoteTheme.androidSpacing.space1,
        ),
        modifier = if (inDock) {
            Modifier.padding(
                top = RunNoteTheme.androidSpacing.space1 + RunNoteTheme.borders.rule,
                bottom = RunNoteTheme.androidSpacing.space1,
                start = RunNoteTheme.androidSpacing.space1,
                end = RunNoteTheme.androidSpacing.space1,
            )
        } else {
            Modifier.padding(vertical = RunNoteTheme.androidSpacing.space2)
        },
    ) {
        Icon(
            painter = painterResource(id = dest.iconRes),
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .size(RunNoteTheme.dimens.navigationIconSize)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                },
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

@Composable
private fun RunNoteGlassSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    SnackbarHost(
        hostState = hostState,
        modifier = modifier.testTag("shell_snackbar_host"),
    ) { data ->
        RunNoteGlassSurface(
            recipe = GlassRecipe.Chrome,
            shape = RunNoteTheme.androidShapes.large,
            shadowElevation = RunNoteTheme.androidElevation.level3,
            cornerRadiusHint = RunNoteAndroidRadius.large,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = RunNoteTheme.dimens.contentMaxWidthSingle),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = RunNoteTheme.androidSpacing.space4,
                        vertical = RunNoteTheme.androidSpacing.space3,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
            ) {
                Text(
                    text = data.visuals.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                val actionLabel = data.visuals.actionLabel
                if (actionLabel != null) {
                    TextButton(onClick = { data.performAction() }) {
                        Text(
                            text = actionLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = scheme.primary,
                        )
                    }
                }
                if (data.visuals.withDismissAction) {
                    IconButton(
                        onClick = { data.dismiss() },
                        modifier = Modifier.defaultMinSize(
                            minWidth = RunNoteTheme.dimens.touchMin,
                            minHeight = RunNoteTheme.dimens.touchMin,
                        ),
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_rn_close),
                            contentDescription = "关闭提示",
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(RunNoteTheme.iconSizes.control),
                        )
                    }
                }
            }
        }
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
                        RunNoteGlassSurface(
                            recipe = GlassRecipe.Lens,
                            shape = RunNoteTheme.androidShapes.medium,
                            tintAccent = scheme.primary,
                            cornerRadiusHint = RunNoteTheme.androidSpacing.space3,
                            modifier = Modifier
                                .matchParentSize()
                                .padding(
                                    horizontal = RunNoteTheme.androidSpacing.space2,
                                    vertical = RunNoteTheme.androidSpacing.space1,
                                ),
                        ) {}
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
    val interactionSource = remember { MutableInteractionSource() }
    // Fixed high-contrast yellow pill that never follows Material You dynamic color.
    ExtendedFloatingActionButton(
        onClick = state.onClick,
        interactionSource = interactionSource,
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
            .runNotePressScale(interactionSource = interactionSource, pressedScale = 0.96f)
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
