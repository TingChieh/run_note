package com.tingchieh.runnote.map

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.tan

/** Camera position, with MapLibre's zoom convention (a 512dp world at zoom 0). Never persisted. */
data class MapViewport(
    val latitude: Double,
    val longitude: Double,
    val zoom: Double,
)

/** Area of the map, in dp, covered by floating controls or a bottom sheet. */
data class MapEdgePadding(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 0f,
    val bottom: Float = 0f,
)

enum class MapCameraAction {
    FitAll,
    ZoomIn,
    ZoomOut,
}

/**
 * Hoisted camera of the footprint map. It outlives the map view, so switching mode or range, opening
 * an activity, or leaving the page and coming back keeps what the user was looking at.
 */
@Stable
class FootprintCameraState {
    var viewport by mutableStateOf<MapViewport?>(null)

    var pendingAction by mutableStateOf<MapCameraAction?>(null)
        private set

    fun request(action: MapCameraAction) {
        pendingAction = action
    }

    fun consumeAction() {
        pendingAction = null
    }
}

/** Web-Mercator arithmetic shared by the camera controls and the local canvas renderer. */
object MapViewportMath {
    private const val WORLD_SIZE_DP = 512.0
    private const val MIN_ZOOM = 0.0
    private const val MAX_ZOOM = 20.0

    /** A single point or a very short track would otherwise zoom to street furniture. */
    private const val MAX_FIT_ZOOM = 15.0
    private const val MAX_LATITUDE = 85.05112878

    fun worldX(longitude: Double): Double = (longitude + 180.0) / 360.0

    fun worldY(latitude: Double): Double {
        val rad = latitude.coerceIn(-MAX_LATITUDE, MAX_LATITUDE) * PI / 180.0
        return (1.0 - ln(tan(rad) + 1.0 / cos(rad)) / PI) / 2.0
    }

    private fun longitudeOf(x: Double): Double = x * 360.0 - 180.0

    private fun latitudeOf(y: Double): Double {
        val n = PI * (1.0 - 2.0 * y)
        return atan((exp(n) - exp(-n)) / 2.0) * 180.0 / PI
    }

    fun worldSizeDp(zoom: Double): Double = WORLD_SIZE_DP * 2.0.pow(zoom)

    /** Camera that shows [bounds] inside the part of a [widthDp] x [heightDp] map left by [padding]. */
    fun fit(bounds: GeoBounds, widthDp: Float, heightDp: Float, padding: MapEdgePadding): MapViewport {
        val left = worldX(bounds.west)
        val right = worldX(bounds.east)
        val top = worldY(bounds.north)
        val bottom = worldY(bounds.south)
        val usableW = max(1f, widthDp - padding.left - padding.right).toDouble()
        val usableH = max(1f, heightDp - padding.top - padding.bottom).toDouble()
        val scale = min(
            usableW / (max(1e-9, right - left) * WORLD_SIZE_DP),
            usableH / (max(1e-9, bottom - top) * WORLD_SIZE_DP),
        )
        val zoom = (ln(scale) / ln(2.0)).coerceIn(MIN_ZOOM, MAX_FIT_ZOOM)
        val size = worldSizeDp(zoom)
        val centerX = (left + right) / 2.0 - (padding.left - padding.right) / 2.0 / size
        val centerY = (top + bottom) / 2.0 - (padding.top - padding.bottom) / 2.0 / size
        return MapViewport(latitude = latitudeOf(centerY), longitude = longitudeOf(centerX), zoom = zoom)
    }

    /** Moves the camera as a finger dragging the map by ([dxDp], [dyDp]) would. */
    fun pan(viewport: MapViewport, dxDp: Float, dyDp: Float): MapViewport {
        val size = worldSizeDp(viewport.zoom)
        val x = (worldX(viewport.longitude) - dxDp / size).coerceIn(0.0, 1.0)
        val y = (worldY(viewport.latitude) - dyDp / size).coerceIn(0.0, 1.0)
        return viewport.copy(latitude = latitudeOf(y), longitude = longitudeOf(x))
    }

    fun zoomBy(viewport: MapViewport, delta: Double): MapViewport =
        viewport.copy(zoom = (viewport.zoom + delta).coerceIn(MIN_ZOOM, MAX_ZOOM))
}
