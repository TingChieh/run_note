package com.tingchieh.runnote.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Typeface
import android.view.MotionEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tingchieh.runnote.R
import com.tingchieh.runnote.data.ActivityRouteData
import com.tingchieh.runnote.data.FootprintCollectionData
import com.tingchieh.runnote.data.FootprintMode
import com.tingchieh.runnote.data.RoutePoint
import com.tingchieh.runnote.ui.glass.GlassRecipe
import com.tingchieh.runnote.ui.glass.RunNoteGlassBackdropHost
import com.tingchieh.runnote.ui.glass.RunNoteGlassSurface
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.ui.theme.generated.RunNoteFixedColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import kotlin.math.PI
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tan

enum class MapRendererMode {
    MapLibreNative,
    LocalCanvasFallback,
}

enum class BasemapStatus {
    Loading,
    Ready,
    Failed,
}

data class RouteMapGestureConfig(
    val scrollEnabled: Boolean,
    val zoomEnabled: Boolean,
    val doubleTapZoomEnabled: Boolean,
    val quickZoomEnabled: Boolean,
    val rotateEnabled: Boolean,
    val tiltEnabled: Boolean,
    val disallowParentScrollIntercept: Boolean,
)

object RouteMapInteractionPolicy {
    fun gestureConfig(interactive: Boolean): RouteMapGestureConfig = RouteMapGestureConfig(
        scrollEnabled = interactive,
        zoomEnabled = interactive,
        doubleTapZoomEnabled = interactive,
        quickZoomEnabled = interactive,
        rotateEnabled = false,
        tiltEnabled = false,
        disallowParentScrollIntercept = interactive,
    )
}

val LocalMapRendererMode = staticCompositionLocalOf { MapRendererMode.MapLibreNative }

val LocalBasemapStyleFetcher = staticCompositionLocalOf<BasemapStyleFetcher> {
    OpenFreeMapStyleFetcher()
}

@Composable
fun RunNoteRouteMap(
    route: ActivityRouteData,
    modifier: Modifier = Modifier,
    darkTheme: Boolean = RunNoteTheme.isDark,
    initialBasemapStatus: BasemapStatus = BasemapStatus.Loading,
    interactive: Boolean = true,
    fullScreen: Boolean = false,
    mapHeight: Dp = RunNoteTheme.layout.mapHeightAppDetail,
    onOpenFullScreen: (() -> Unit)? = null,
) {
    val colors = RunNoteTheme.colors
    val fixed = RunNoteTheme.fixed
    val rendererMode = LocalMapRendererMode.current
    val basemapFetcher = LocalBasemapStyleFetcher.current

    var basemapStatus by remember(route) { mutableStateOf(initialBasemapStatus) }
    var retryToken by remember { mutableIntStateOf(0) }
    var mergedExternalStyle by remember(route, darkTheme, retryToken) { mutableStateOf<String?>(null) }
    var nativeInitFailed by remember { mutableStateOf(false) }

    val routeGeoJson = remember(route) { TrackGeometry.buildRouteGeoJson(route) }
    val endpointsGeoJson = remember(route) { TrackGeometry.buildRouteEndpointsGeoJson(route) }
    val bounds = remember(route) { TrackGeometry.routeBounds(route) }
    val localStyleJson = remember(fixed, darkTheme, routeGeoJson, endpointsGeoJson) {
        RunNoteMapStyle.buildLocalStyleJson(
            colors = fixed,
            darkTheme = darkTheme,
            routeGeoJson = routeGeoJson,
            endpointsGeoJson = endpointsGeoJson,
        )
    }

    LaunchedEffect(darkTheme, retryToken, route, rendererMode) {
        if (rendererMode == MapRendererMode.LocalCanvasFallback) {
            return@LaunchedEffect
        }
        basemapStatus = BasemapStatus.Loading
        val fetched = basemapFetcher.fetchStyleJson(BasemapStyle.forTheme(darkTheme))
        val merged = fetched?.let {
            RunNoteMapStyle.mergeExternalBasemapStyle(
                externalStyleJson = it,
                colors = fixed,
                darkTheme = darkTheme,
                routeGeoJson = routeGeoJson,
                endpointsGeoJson = endpointsGeoJson,
            )
        }
        if (merged != null) {
            mergedExternalStyle = merged
        } else {
            mergedExternalStyle = null
            basemapStatus = BasemapStatus.Failed
        }
    }

    val accessibilityLabel = remember(route, interactive, onOpenFullScreen) {
        val segs = route.segments.size
        val markers = buildList {
            if (route.start != null) add("起点")
            if (route.end != null) add("终点")
        }.joinToString("与")
        val base = if (markers.isNotEmpty()) {
            "有轨迹，运动轨迹地图，共 $segs 段轨迹，标注${markers}位置"
        } else {
            "有轨迹，运动轨迹地图，共 $segs 段轨迹"
        }
        if (!interactive && onOpenFullScreen != null) {
            "$base，点按可全屏交互查看"
        } else {
            base
        }
    }

    val onRetryBasemap: () -> Unit = {
        if (rendererMode == MapRendererMode.LocalCanvasFallback) {
            basemapStatus = BasemapStatus.Ready
        } else {
            retryToken += 1
        }
    }

    val mapBoxModifier = if (fullScreen) {
        Modifier
            .fillMaxSize()
            .background(fixed.mapLocalBackground)
            .semantics { contentDescription = accessibilityLabel }
            .testTag("route_map_container")
    } else {
        Modifier
            .fillMaxWidth()
            .height(mapHeight)
            .clip(RunNoteTheme.androidShapes.large)
            .background(fixed.mapLocalBackground)
            .border(
                width = RunNoteTheme.borders.hairline,
                color = colors.borderDefault,
                shape = RunNoteTheme.androidShapes.large,
            )
            .semantics { contentDescription = accessibilityLabel }
            .testTag("route_map_container")
    }

    val mapContent: @Composable () -> Unit = {
        if (rendererMode == MapRendererMode.MapLibreNative && !nativeInitFailed) {
            NativeMapLibreSurface(
                localStyleJson = localStyleJson,
                externalMergedStyleJson = mergedExternalStyle,
                bounds = bounds,
                colors = fixed,
                includeEndpointPins = true,
                interactive = interactive,
                onExternalReady = { basemapStatus = BasemapStatus.Ready },
                onExternalFailed = {
                    mergedExternalStyle = null
                    basemapStatus = BasemapStatus.Failed
                },
                onNativeUnavailable = {
                    nativeInitFailed = true
                    basemapStatus = BasemapStatus.Failed
                },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            LocalRouteCanvas(
                route = route,
                bounds = bounds,
                colors = fixed,
                showBottomBadges = !fullScreen,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("route_map_canvas_fallback"),
            )
        }
    }

    val mapSurface: @Composable () -> Unit = {
        if (fullScreen) {
            Box(modifier = mapBoxModifier) {
                mapContent()
                if (basemapStatus == BasemapStatus.Failed) {
                    RunNoteGlassSurface(
                        recipe = GlassRecipe.MapOverlay,
                        shape = RunNoteTheme.androidShapes.medium,
                        baseColor = colors.surfacePaper,
                        contentColor = colors.textDefault,
                        borderColor = colors.borderDefault,
                        shadowElevation = RunNoteTheme.androidElevation.level2,
                        cornerRadiusHint = RunNoteTheme.androidSpacing.space3,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .windowInsetsPadding(
                                WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                            )
                            .padding(
                                start = RunNoteTheme.androidSpacing.space4,
                                end = RunNoteTheme.androidSpacing.space4,
                                bottom = RunNoteTheme.androidSpacing.space12 + RunNoteTheme.androidSpacing.space6,
                            ),
                    ) {
                        BasemapFallbackNotice(
                            onRetry = onRetryBasemap,
                            modifier = Modifier.padding(horizontal = RunNoteTheme.androidSpacing.space3),
                        )
                    }
                }
            }
        } else {
            RunNoteGlassBackdropHost(
                modifier = mapBoxModifier,
                backdropContent = { mapContent() },
                overlayContent = {
                    if (!interactive && onOpenFullScreen != null) {
                        // Static hero overlay: captures taps to enter fullscreen without consuming vertical page scrolls.
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .clickable(
                                    role = Role.Button,
                                    onClickLabel = "全屏查看轨迹地图",
                                    onClick = onOpenFullScreen,
                                )
                                .testTag("route_map_static_overlay"),
                        )
                        RunNoteGlassSurface(
                            recipe = GlassRecipe.MapOverlay,
                            shape = RunNoteTheme.androidShapes.full,
                            baseColor = colors.surfacePaper,
                            contentColor = colors.textDefault,
                            borderColor = colors.borderDefault,
                            shadowElevation = RunNoteTheme.androidElevation.level2,
                            cornerRadiusHint = RunNoteTheme.dimens.touchMin,
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(RunNoteTheme.androidSpacing.space2),
                        ) {
                            Row(
                                modifier = Modifier
                                    .defaultMinSize(
                                        minWidth = RunNoteTheme.dimens.touchMin,
                                        minHeight = RunNoteTheme.dimens.touchMin,
                                    )
                                    .clickable(
                                        role = Role.Button,
                                        onClick = onOpenFullScreen,
                                    )
                                    .padding(
                                        horizontal = RunNoteTheme.androidSpacing.space3,
                                        vertical = RunNoteTheme.androidSpacing.space2,
                                    )
                                    .semantics(mergeDescendants = true) {
                                        contentDescription = "全屏查看轨迹地图"
                                    }
                                    .testTag("activity_detail_map_fullscreen_button"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_rn_fullscreen),
                                    contentDescription = null,
                                    tint = colors.textDefault,
                                    modifier = Modifier.size(RunNoteTheme.iconSizes.stepper),
                                )
                                Text(
                                    text = "全屏",
                                    style = RunNoteTheme.typography.labelSemibold,
                                    color = colors.textDefault,
                                )
                            }
                        }
                    }
                },
            )
        }
    }

    if (fullScreen) {
        Box(modifier = modifier.fillMaxSize()) {
            mapSurface()
        }
    } else {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space2),
        ) {
            mapSurface()
            if (basemapStatus == BasemapStatus.Failed) {
                BasemapFallbackNotice(onRetry = onRetryBasemap)
            }
        }
    }
}

private data class FootprintGeoJsonBundle(
    val tracksGeoJson: JsonObject? = null,
    val heatmapGeoJson: JsonObject? = null,
)

private data class FootprintStyleBundle(
    val localStyleJson: String? = null,
    val mergedExternalStyleJson: String? = null,
    val externalMergeFailed: Boolean = false,
)

/**
 * Full-bleed footprint map. It stays mounted while [collection] is loading, empty or replaced, so
 * [camera] survives mode and range switches; the camera only moves to the data the first time, or
 * when asked through [FootprintCameraState.request].
 *
 * GeoJSON/style serialization runs on [Dispatchers.Default], and [NativeMapLibreSurface] mounts
 * after the first painted frame + navigation transition so entering Footprints never freezes the
 * previous screen on the main thread while `libmaplibre` / EGL initializes.
 */
@Composable
fun RunNoteFootprintMap(
    collection: FootprintCollectionData?,
    camera: FootprintCameraState,
    modifier: Modifier = Modifier,
    contentPadding: MapEdgePadding = MapEdgePadding(),
    basemap: BasemapChoice = BasemapChoice.AUTO,
    darkTheme: Boolean = RunNoteTheme.isDark,
    basemapRetryToken: Int = 0,
    initialBasemapStatus: BasemapStatus = BasemapStatus.Loading,
    onBasemapStatusChange: (BasemapStatus) -> Unit = {},
) {
    val fixed = RunNoteTheme.fixed
    val rendererMode = LocalMapRendererMode.current
    val basemapFetcher = LocalBasemapStyleFetcher.current
    val basemapStyle = basemap.resolve(darkTheme)
    val reduceMotion = RunNoteTheme.reduceMotion

    var basemapStatus by remember { mutableStateOf(initialBasemapStatus) }
    var externalStyleJson by remember(basemapStyle, basemapRetryToken) { mutableStateOf<String?>(null) }
    var nativeInitFailed by remember { mutableStateOf(false) }
    var nativeMapReady by remember { mutableStateOf(false) }

    val transitionDelayMs = if (reduceMotion) 0L else RunNoteTheme.motion.containerTransformMs.toLong()
    var mountNativeMap by remember(rendererMode) {
        mutableStateOf(rendererMode != MapRendererMode.MapLibreNative)
    }
    LaunchedEffect(rendererMode, transitionDelayMs) {
        if (rendererMode == MapRendererMode.MapLibreNative && !mountNativeMap) {
            withFrameNanos { }
            if (transitionDelayMs > 0L) delay(transitionDelayMs)
            mountNativeMap = true
        }
    }

    val paletteHex = remember(fixed) { RunNoteMapStyle.footprintPaletteHex(fixed) }
    val bounds = remember(collection) {
        collection?.let { TrackGeometry.footprintBounds(it.tracks, it.heatmapCells) }
    }
    val emptyLocalStyleJson = remember(fixed, darkTheme) {
        RunNoteMapStyle.buildLocalStyleJson(colors = fixed, darkTheme = darkTheme)
    }
    // Simplify & serialize footprint GeoJSON on Dispatchers.Default once per collection so arriving
    // basemap styles never cancel or repeat track simplification on the main thread.
    val geoJsonBundle by produceState(
        initialValue = FootprintGeoJsonBundle(),
        keys = arrayOf(rendererMode, collection, paletteHex),
    ) {
        if (rendererMode != MapRendererMode.MapLibreNative || collection == null) {
            value = FootprintGeoJsonBundle()
            return@produceState
        }
        value = withContext(Dispatchers.Default) {
            val tracksGeoJson = collection.takeIf { it.mode == FootprintMode.TRACKS }
                ?.let { TrackGeometry.buildFootprintTracksGeoJson(it.tracks, paletteHex) }
            val heatmapGeoJson = collection.takeIf { it.mode == FootprintMode.HEATMAP }
                ?.let { TrackGeometry.buildFootprintHeatmapGeoJson(it.heatmapCells) }
            FootprintGeoJsonBundle(
                tracksGeoJson = tracksGeoJson,
                heatmapGeoJson = heatmapGeoJson,
            )
        }
    }
    val styleBundle by produceState(
        initialValue = FootprintStyleBundle(localStyleJson = emptyLocalStyleJson),
        keys = arrayOf(rendererMode, geoJsonBundle, fixed, darkTheme, externalStyleJson),
    ) {
        if (rendererMode != MapRendererMode.MapLibreNative) {
            value = FootprintStyleBundle()
            return@produceState
        }
        value = withContext(Dispatchers.Default) {
            val localStyle = RunNoteMapStyle.buildLocalStyleJson(
                colors = fixed,
                darkTheme = darkTheme,
                footprintTracksGeoJson = geoJsonBundle.tracksGeoJson,
                footprintHeatmapGeoJson = geoJsonBundle.heatmapGeoJson,
            )
            val mergedExternal = externalStyleJson?.let {
                RunNoteMapStyle.mergeExternalBasemapStyle(
                    externalStyleJson = it,
                    colors = fixed,
                    darkTheme = darkTheme,
                    footprintTracksGeoJson = geoJsonBundle.tracksGeoJson,
                    footprintHeatmapGeoJson = geoJsonBundle.heatmapGeoJson,
                )
            }
            FootprintStyleBundle(
                localStyleJson = localStyle,
                mergedExternalStyleJson = mergedExternal,
                externalMergeFailed = externalStyleJson != null && mergedExternal == null,
            )
        }
    }

    LaunchedEffect(basemapStyle, basemapRetryToken, rendererMode) {
        if (rendererMode == MapRendererMode.LocalCanvasFallback) {
            if (basemapRetryToken > 0) basemapStatus = BasemapStatus.Ready
            return@LaunchedEffect
        }
        basemapStatus = BasemapStatus.Loading
        val fetched = basemapFetcher.fetchStyleJson(basemapStyle)
        externalStyleJson = fetched
        if (fetched == null) basemapStatus = BasemapStatus.Failed
    }
    LaunchedEffect(styleBundle.externalMergeFailed) {
        if (styleBundle.externalMergeFailed) basemapStatus = BasemapStatus.Failed
    }
    val latestOnStatus by rememberUpdatedState(onBasemapStatusChange)
    LaunchedEffect(basemapStatus) { latestOnStatus(basemapStatus) }

    val accessibilityLabel = remember(collection) {
        when {
            collection == null || bounds == null -> "足迹地图，当前没有可显示的轨迹"
            collection.mode == FootprintMode.TRACKS ->
                "足迹轨迹叠加地图，共 ${collection.visibleActivityCount} 条活动路线"
            else -> "运动热力图，共 ${collection.heatmapCells.size} 个网格，最高 ${collection.maxCount} 次"
        }
    }

    val useNative = rendererMode == MapRendererMode.MapLibreNative && !nativeInitFailed
    val localStyleJson = styleBundle.localStyleJson ?: emptyLocalStyleJson

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(fixed.mapLocalBackground)
            .semantics { contentDescription = accessibilityLabel }
            .testTag("footprint_map_container"),
    ) {
        if (useNative) {
            if (mountNativeMap) {
                NativeMapLibreSurface(
                    localStyleJson = localStyleJson,
                    externalMergedStyleJson = styleBundle.mergedExternalStyleJson,
                    bounds = bounds,
                    colors = fixed,
                    includeEndpointPins = false,
                    camera = camera,
                    contentPadding = contentPadding,
                    onExternalReady = { basemapStatus = BasemapStatus.Ready },
                    onExternalFailed = {
                        externalStyleJson = null
                        basemapStatus = BasemapStatus.Failed
                    },
                    onNativeUnavailable = {
                        nativeInitFailed = true
                        nativeMapReady = false
                        basemapStatus = BasemapStatus.Failed
                    },
                    onFirstFrameRendered = { nativeMapReady = true },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            // Keep an opaque map-paper veil while MapLibre boots (without running the unsimplified
            // fallback Canvas on the UI thread or overwriting the hoisted MapLibre camera viewport).
            if (!mountNativeMap || !nativeMapReady) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(fixed.mapLocalBackground),
                )
            }
        } else {
            LocalFootprintCanvas(
                collection = collection,
                bounds = bounds,
                camera = camera,
                contentPadding = contentPadding,
                colors = fixed,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("footprint_map_canvas_fallback"),
            )
        }
    }
}

@Composable
internal fun BasemapFallbackNotice(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    message: String = "底图暂不可用，轨迹仍可查看。",
) {
    val colors = RunNoteTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
            .testTag("basemap_fallback_notice"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = message,
            style = RunNoteTheme.typography.label,
            color = colors.textMuted,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = onRetry,
            modifier = Modifier
                .defaultMinSize(
                    minWidth = RunNoteTheme.touchTargets.minAndroid,
                    minHeight = RunNoteTheme.touchTargets.minAndroid,
                )
                .testTag("retry_basemap_button"),
        ) {
            Text(
                text = "重试底图",
                style = RunNoteTheme.typography.labelSemibold,
                color = colors.brandPrimary,
            )
        }
    }
}

@Composable
private fun NativeMapLibreSurface(
    localStyleJson: String,
    externalMergedStyleJson: String?,
    bounds: GeoBounds?,
    colors: RunNoteFixedColors,
    includeEndpointPins: Boolean,
    onExternalReady: () -> Unit,
    onExternalFailed: () -> Unit,
    onNativeUnavailable: () -> Unit,
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
    camera: FootprintCameraState? = null,
    contentPadding: MapEdgePadding = MapEdgePadding(),
    onFirstFrameRendered: () -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current.density
    val gestureConfig = remember(interactive) { RouteMapInteractionPolicy.gestureConfig(interactive) }

    val mapView = remember(context) {
        runCatching {
            MapLibre.getInstance(context)
            // TextureView rendering: a SurfaceView-backed map keeps drawing at its first size when
            // Compose later grows it (the full-screen route map opens inside the bars, then the
            // bars go away), leaving the newly exposed strip black.
            MapView(context, MapLibreMapOptions.createFromAttributes(context).textureMode(true)).apply {
                onCreate(null)
            }
        }.getOrNull()
    }

    if (mapView == null) {
        LaunchedEffect(Unit) { onNativeUnavailable() }
        return
    }

    var mapLibreMap by remember(mapView) { mutableStateOf<MapLibreMap?>(null) }
    var fittedBounds by remember(mapView) { mutableStateOf<GeoBounds?>(null) }
    var appliedStyle by remember(mapView) { mutableStateOf<String?>(null) }
    val hasExternalStyle by rememberUpdatedState(externalMergedStyleJson != null)
    val latestOnExternalFailed by rememberUpdatedState(onExternalFailed)
    val latestBounds by rememberUpdatedState(bounds)
    val latestPadding by rememberUpdatedState(contentPadding)
    // With a hoisted camera, positions are only recorded once the map shows a meaningful one.
    var positioned by remember(mapView) { mutableStateOf(false) }

    fun frame(map: MapLibreMap, target: GeoBounds?) {
        if (camera == null) {
            if (target != null && fittedBounds != target) {
                fitCamera(map, target, density)
                fittedBounds = target
            }
            return
        }
        if (positioned) return
        val saved = camera.viewport
        if (saved != null) {
            map.moveCamera(
                CameraUpdateFactory.newLatLngZoom(LatLng(saved.latitude, saved.longitude), saved.zoom),
            )
            positioned = true
        } else if (target != null && fitCamera(map, target, density, latestPadding)) {
            positioned = true
            camera.viewport = map.currentViewport()
        }
    }

    LaunchedEffect(mapView, gestureConfig) {
        mapView.isClickable = gestureConfig.disallowParentScrollIntercept
        mapView.isFocusable = gestureConfig.disallowParentScrollIntercept
        if (gestureConfig.disallowParentScrollIntercept) {
            // Prevent vertical ScrollView/LazyColumn from intercepting interactive map pan/pinch gestures.
            mapView.setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE ->
                        view.parent?.requestDisallowInterceptTouchEvent(true)
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                        view.parent?.requestDisallowInterceptTouchEvent(false)
                }
                false
            }
        } else {
            mapView.setOnTouchListener(null)
        }
    }

    LaunchedEffect(mapLibreMap, gestureConfig) {
        val map = mapLibreMap ?: return@LaunchedEffect
        map.uiSettings.isScrollGesturesEnabled = gestureConfig.scrollEnabled
        map.uiSettings.isZoomGesturesEnabled = gestureConfig.zoomEnabled
        map.uiSettings.isDoubleTapGesturesEnabled = gestureConfig.doubleTapZoomEnabled
        map.uiSettings.isQuickZoomGesturesEnabled = gestureConfig.quickZoomEnabled
        map.uiSettings.isRotateGesturesEnabled = gestureConfig.rotateEnabled
        map.uiSettings.isTiltGesturesEnabled = gestureConfig.tiltEnabled
    }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        when {
            lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) -> {
                mapView.onStart()
                mapView.onResume()
            }
            lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) -> {
                mapView.onStart()
            }
        }
        mapView.addOnDidFailLoadingMapListener {
            if (hasExternalStyle) {
                latestOnExternalFailed()
            }
        }
        mapView.getMapAsync { map ->
            map.uiSettings.isScrollGesturesEnabled = gestureConfig.scrollEnabled
            map.uiSettings.isZoomGesturesEnabled = gestureConfig.zoomEnabled
            map.uiSettings.isDoubleTapGesturesEnabled = gestureConfig.doubleTapZoomEnabled
            map.uiSettings.isQuickZoomGesturesEnabled = gestureConfig.quickZoomEnabled
            map.uiSettings.isRotateGesturesEnabled = gestureConfig.rotateEnabled
            map.uiSettings.isTiltGesturesEnabled = gestureConfig.tiltEnabled
            if (camera != null) {
                map.addOnCameraIdleListener {
                    if (positioned) camera.viewport = map.currentViewport()
                }
            }
            mapLibreMap = map
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (camera != null && positioned) {
                // A fling may still be running, so the idle listener has not reported it yet.
                mapLibreMap?.currentViewport()?.let { camera.viewport = it }
            }
            runCatching {
                mapView.onPause()
                mapView.onStop()
                mapView.onDestroy()
            }
        }
    }

    val targetStyleJson = externalMergedStyleJson ?: localStyleJson
    val isExternal = externalMergedStyleJson != null

    LaunchedEffect(mapLibreMap, targetStyleJson, bounds, colors) {
        val map = mapLibreMap ?: return@LaunchedEffect
        if (appliedStyle == targetStyleJson) {
            frame(map, bounds)
            return@LaunchedEffect
        }
        appliedStyle = targetStyleJson
        map.setStyle(Style.Builder().fromJson(targetStyleJson)) { style ->
            if (includeEndpointPins) {
                style.addImage(
                    RunNoteMapStyle.ICON_START,
                    createEndpointMarkerBitmap(
                        label = "起",
                        fillColor = colors.mapRoute.toArgb(),
                        borderColor = colors.mapMarkerBorder.toArgb(),
                        textColor = colors.onBrand.toArgb(),
                        density = density,
                    ),
                )
                style.addImage(
                    RunNoteMapStyle.ICON_END,
                    createEndpointMarkerBitmap(
                        label = "终",
                        fillColor = colors.mapEndpointEnd.toArgb(),
                        borderColor = colors.mapMarkerBorder.toArgb(),
                        textColor = colors.mapMarkerBorder.toArgb(),
                        density = density,
                    ),
                )
            }
            frame(map, latestBounds)
            onFirstFrameRendered()
            if (isExternal) {
                onExternalReady()
            }
        }
    }

    if (camera != null) {
        val action = camera.pendingAction
        LaunchedEffect(mapLibreMap, action) {
            val map = mapLibreMap ?: return@LaunchedEffect
            when (action) {
                null -> return@LaunchedEffect
                MapCameraAction.FitAll -> latestBounds?.let {
                    if (fitCamera(map, it, density, latestPadding)) positioned = true
                }
                MapCameraAction.ZoomIn -> map.moveCamera(CameraUpdateFactory.zoomIn())
                MapCameraAction.ZoomOut -> map.moveCamera(CameraUpdateFactory.zoomOut())
            }
            if (positioned) camera.viewport = map.currentViewport()
            camera.consumeAction()
        }
        // The OpenStreetMap attribution and MapLibre logo must stay visible above the bottom sheet.
        LaunchedEffect(mapLibreMap, contentPadding.bottom) {
            val ui = mapLibreMap?.uiSettings ?: return@LaunchedEffect
            val bottom = ((contentPadding.bottom + 8f) * density).toInt()
            ui.setLogoMargins((8f * density).toInt(), 0, 0, bottom)
            ui.setAttributionMargins((100f * density).toInt(), 0, 0, bottom)
        }
    }

    AndroidView(
        factory = { mapView },
        modifier = modifier,
    )
}

/** Breathing room around fitted data, shared by the native map and the local canvas. */
private const val FIT_MARGIN_DP = 36f

private fun MapLibreMap.currentViewport(): MapViewport? {
    val position = cameraPosition
    val target = position.target ?: return null
    return MapViewport(latitude = target.latitude, longitude = target.longitude, zoom = position.zoom)
}

private fun fitCamera(
    map: MapLibreMap,
    bounds: GeoBounds,
    density: Float,
    insets: MapEdgePadding = MapEdgePadding(),
): Boolean {
    fun px(inset: Float) = ((FIT_MARGIN_DP + inset) * density).toInt()
    val latLngBounds = LatLngBounds.Builder()
        .include(LatLng(bounds.south, bounds.west))
        .include(LatLng(bounds.north, bounds.east))
        .build()
    return runCatching {
        map.moveCamera(
            CameraUpdateFactory.newLatLngBounds(
                latLngBounds,
                px(insets.left),
                px(insets.top),
                px(insets.right),
                px(insets.bottom),
            ),
        )
    }.isSuccess
}

private fun createEndpointMarkerBitmap(
    label: String,
    fillColor: Int,
    borderColor: Int,
    textColor: Int,
    density: Float,
): Bitmap {
    val sizePx = (28f * density).toInt().coerceAtLeast(28)
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    val cx = sizePx / 2f
    val cy = sizePx / 2f
    val borderWidth = 2f * density
    val radius = (sizePx / 2f) - borderWidth

    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = fillColor
        style = Paint.Style.FILL
    }
    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = borderColor
        style = Paint.Style.STROKE
        strokeWidth = borderWidth
    }
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = textColor
        textAlign = Paint.Align.CENTER
        textSize = 12f * density
        typeface = Typeface.DEFAULT_BOLD
    }

    canvas.drawCircle(cx, cy, radius, fillPaint)
    canvas.drawCircle(cx, cy, radius, strokePaint)
    val textY = cy - (textPaint.descent() + textPaint.ascent()) / 2f
    canvas.drawText(label, cx, textY, textPaint)
    return bitmap
}

/**
 * Pure Compose Web-Mercator fallback canvas used in JVM Robolectric tests and if
 * native GL initialization is unavailable on a device.
 */
@Composable
private fun LocalRouteCanvas(
    route: ActivityRouteData,
    bounds: GeoBounds?,
    colors: RunNoteFixedColors,
    modifier: Modifier = Modifier,
    showBottomBadges: Boolean = true,
) {
    val simplified = remember(route) { TrackGeometry.simplifyRoute(route) }
    val padding = RunNoteTheme.spacing.space8
    val strokeWidth = RunNoteTheme.spacing.space1
    val borderWidth = RunNoteTheme.borders.rule
    val markerSize = RunNoteTheme.iconSizes.goalRing

    Box(modifier = modifier.background(colors.mapLocalBackground)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (bounds == null) return@Canvas
            val padPx = padding.toPx()
            val projector = MercatorProjector(bounds, size.width, size.height, padPx)

            for (segment in simplified.segments) {
                val pts = segment.points
                if (pts.size == 1) {
                    drawCircle(
                        color = colors.mapRoute,
                        radius = strokeWidth.toPx(),
                        center = projector.project(pts.first()),
                    )
                } else if (pts.size >= 2) {
                    val path = Path()
                    val first = projector.project(pts.first())
                    path.moveTo(first.x, first.y)
                    for (i in 1 until pts.size) {
                        val pt = projector.project(pts[i])
                        path.lineTo(pt.x, pt.y)
                    }
                    drawPath(
                        path = path,
                        color = colors.mapRoute,
                        style = Stroke(
                            width = strokeWidth.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                }
            }

            val markerRadius = markerSize.toPx() / 2f
            route.start?.let { start ->
                val center = projector.project(start)
                drawCircle(color = colors.mapRoute, radius = markerRadius, center = center)
                drawCircle(
                    color = colors.mapMarkerBorder,
                    radius = markerRadius,
                    center = center,
                    style = Stroke(width = borderWidth.toPx()),
                )
            }
            route.end?.let { end ->
                val center = projector.project(end)
                drawCircle(color = colors.mapEndpointEnd, radius = markerRadius, center = center)
                drawCircle(
                    color = colors.mapMarkerBorder,
                    radius = markerRadius,
                    center = center,
                    style = Stroke(width = borderWidth.toPx()),
                )
            }
        }

        // Accessible text markers for start/end in fallback mode
        if (showBottomBadges) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(RunNoteTheme.spacing.space2),
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space2),
            ) {
                if (route.start != null) {
                    EndpointBadgePill(text = "起", bg = colors.mapRoute, fg = colors.onBrand)
                }
                if (route.end != null) {
                    EndpointBadgePill(text = "终", bg = colors.mapEndpointEnd, fg = colors.mapMarkerBorder)
                }
            }
        }
    }
}

@Composable
private fun EndpointBadgePill(text: String, bg: Color, fg: Color) {
    val currentDensity = LocalDensity.current
    val badgeDensity = Density(
        density = currentDensity.density,
        fontScale = currentDensity.fontScale.coerceAtMost(1.25f),
    )
    Box(
        modifier = Modifier
            .size(RunNoteTheme.iconSizes.goalRing)
            .clip(RunNoteTheme.shapes.pill)
            .background(bg)
            .border(RunNoteTheme.borders.rule, RunNoteTheme.fixed.mapMarkerBorder, RunNoteTheme.shapes.pill),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalDensity provides badgeDensity) {
            Text(
                text = text,
                style = RunNoteTheme.typography.caption,
                color = fg,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun LocalFootprintCanvas(
    collection: FootprintCollectionData?,
    bounds: GeoBounds?,
    camera: FootprintCameraState,
    contentPadding: MapEdgePadding,
    colors: RunNoteFixedColors,
    modifier: Modifier = Modifier,
) {
    val palette = remember(colors) {
        listOf(
            colors.mapFootprintRoute1,
            colors.mapFootprintRoute2,
            colors.mapFootprintRoute3,
            colors.mapFootprintRoute4,
            colors.mapFootprintRoute5,
            colors.mapFootprintRoute6,
        )
    }
    val lineStroke = RunNoteTheme.borders.statusStrip
    val density = LocalDensity.current.density
    var size by remember { mutableStateOf(IntSize.Zero) }
    val latestPadding by rememberUpdatedState(contentPadding)

    fun fitted(target: GeoBounds) = MapViewportMath.fit(
        bounds = target,
        widthDp = size.width / density,
        heightDp = size.height / density,
        padding = MapEdgePadding(
            left = latestPadding.left + FIT_MARGIN_DP,
            top = latestPadding.top + FIT_MARGIN_DP,
            right = latestPadding.right + FIT_MARGIN_DP,
            bottom = latestPadding.bottom + FIT_MARGIN_DP,
        ),
    )

    LaunchedEffect(bounds, size) {
        if (camera.viewport == null && bounds != null && size != IntSize.Zero) {
            camera.viewport = fitted(bounds)
        }
    }
    val action = camera.pendingAction
    LaunchedEffect(action, size) {
        if (action == null || size == IntSize.Zero) return@LaunchedEffect
        val current = camera.viewport
        when (action) {
            MapCameraAction.FitAll -> bounds?.let { camera.viewport = fitted(it) }
            MapCameraAction.ZoomIn -> current?.let { camera.viewport = MapViewportMath.zoomBy(it, 1.0) }
            MapCameraAction.ZoomOut -> current?.let { camera.viewport = MapViewportMath.zoomBy(it, -1.0) }
        }
        camera.consumeAction()
    }

    Canvas(
        modifier = modifier
            .background(colors.mapLocalBackground)
            .onSizeChanged { size = it }
            .pointerInput(camera) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val current = camera.viewport ?: return@detectTransformGestures
                    val moved = MapViewportMath.pan(current, pan.x / density, pan.y / density)
                    camera.viewport = MapViewportMath.zoomBy(moved, ln(zoom.toDouble()) / ln(2.0))
                }
            },
    ) {
        val viewport = camera.viewport ?: return@Canvas
        if (collection == null) return@Canvas
        val worldPx = MapViewportMath.worldSizeDp(viewport.zoom) * density
        val centerX = MapViewportMath.worldX(viewport.longitude)
        val centerY = MapViewportMath.worldY(viewport.latitude)
        fun project(point: RoutePoint) = Offset(
            (this.size.width / 2f + (MapViewportMath.worldX(point.lon) - centerX) * worldPx).toFloat(),
            (this.size.height / 2f + (MapViewportMath.worldY(point.lat) - centerY) * worldPx).toFloat(),
        )

        when (collection.mode) {
            FootprintMode.TRACKS -> {
                collection.tracks.forEachIndexed { idx, track ->
                    val color = palette[idx % palette.size].copy(alpha = 0.85f)
                    for (line in track.lines) {
                        if (line.size == 1) {
                            drawCircle(
                                color = color,
                                radius = lineStroke.toPx(),
                                center = project(line.first()),
                            )
                        } else if (line.size >= 2) {
                            val path = Path()
                            val p0 = project(line.first())
                            path.moveTo(p0.x, p0.y)
                            for (i in 1 until line.size) {
                                val pt = project(line[i])
                                path.lineTo(pt.x, pt.y)
                            }
                            drawPath(
                                path = path,
                                color = color,
                                style = Stroke(
                                    width = lineStroke.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round,
                                ),
                            )
                        }
                    }
                }
            }
            FootprintMode.HEATMAP -> {
                for (cell in collection.heatmapCells) {
                    if (cell.ring.size < 4) continue
                    val fillColor = when {
                        cell.count >= 16 -> colors.mapHeat16
                        cell.count >= 8 -> colors.mapHeat8
                        cell.count >= 4 -> colors.mapHeat4
                        cell.count >= 2 -> colors.mapHeat2
                        else -> colors.mapHeat1
                    }.copy(alpha = 0.8f)
                    val path = Path()
                    val first = project(cell.ring.first())
                    path.moveTo(first.x, first.y)
                    for (i in 1 until cell.ring.size) {
                        val pt = project(cell.ring[i])
                        path.lineTo(pt.x, pt.y)
                    }
                    path.close()
                    drawPath(path = path, color = fillColor, style = Fill)
                }
            }
        }
    }
}

private class MercatorProjector(
    bounds: GeoBounds,
    width: Float,
    height: Float,
    padding: Float,
) {
    private val minX = mercatorX(bounds.west)
    private val maxX = mercatorX(bounds.east)
    private val minY = mercatorY(bounds.north)
    private val maxY = mercatorY(bounds.south)
    private val scale: Float
    private val offsetX: Float
    private val offsetY: Float

    init {
        val usableW = max(1f, width - padding * 2f)
        val usableH = max(1f, height - padding * 2f)
        val spanX = max(1e-9, maxX - minX)
        val spanY = max(1e-9, maxY - minY)
        scale = min((usableW / spanX).toFloat(), (usableH / spanY).toFloat())
        val renderedW = (spanX * scale).toFloat()
        val renderedH = (spanY * scale).toFloat()
        offsetX = (width - renderedW) / 2f
        offsetY = (height - renderedH) / 2f
    }

    fun project(point: RoutePoint): Offset {
        val x = offsetX + ((mercatorX(point.lon) - minX) * scale).toFloat()
        val y = offsetY + ((mercatorY(point.lat) - minY) * scale).toFloat()
        return Offset(x, y)
    }

    private fun mercatorX(lon: Double): Double = (lon + 180.0) / 360.0

    private fun mercatorY(lat: Double): Double {
        val clamped = lat.coerceIn(-85.05112878, 85.05112878)
        val rad = clamped * PI / 180.0
        return (1.0 - ln(tan(rad) + 1.0 / kotlin.math.cos(rad)) / PI) / 2.0
    }
}
