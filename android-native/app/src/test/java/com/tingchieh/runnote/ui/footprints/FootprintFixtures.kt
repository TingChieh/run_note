package com.tingchieh.runnote.ui.footprints

import com.tingchieh.runnote.data.FootprintCollectionData
import com.tingchieh.runnote.data.FootprintHeatmapCell
import com.tingchieh.runnote.data.FootprintMode
import com.tingchieh.runnote.data.FootprintTrackFeature
import com.tingchieh.runnote.data.ProvinceCountData
import com.tingchieh.runnote.data.ProvinceSummaryData
import com.tingchieh.runnote.data.RoutePoint
import com.tingchieh.runnote.ui.companion.FootprintScope
import com.tingchieh.runnote.ui.companion.FootprintsContentState
import com.tingchieh.runnote.ui.companion.FootprintsUiState
import com.tingchieh.runnote.ui.companion.Loadable
import kotlin.math.cos
import kotlin.math.sin

/** Synthetic loops around a made-up centre; no real track is ever used in tests or screenshots. */
private fun loop(lon: Double, lat: Double, radius: Double): List<RoutePoint> =
    (0..24).map { step ->
        val angle = step / 24.0 * 2 * Math.PI
        RoutePoint(lon + radius * cos(angle) * (1 + 0.25 * sin(3 * angle)), lat + radius * sin(angle))
    }

internal fun footprintCollection(
    mode: FootprintMode = FootprintMode.TRACKS,
    unsupportedSegmentCount: Int = 0,
    empty: Boolean = false,
    shift: Double = 0.0,
): FootprintCollectionData = FootprintCollectionData(
    mode = mode,
    scopeLabel = "全部年份",
    dateFrom = null,
    dateTo = null,
    activityCount = if (empty) 0 else 12,
    visibleActivityCount = if (empty) 0 else 11,
    unsupportedSegmentCount = unsupportedSegmentCount,
    gridSizeM = 100,
    gridCrs = "EPSG:3857",
    countBasis = "distinct_activity_per_cell",
    maxCount = if (empty || mode == FootprintMode.TRACKS) 0 else 18,
    tracks = if (empty || mode != FootprintMode.TRACKS) {
        emptyList()
    } else {
        listOf("晨跑环线", "河畔长距离", "夜跑").mapIndexed { index, title ->
            FootprintTrackFeature(
                activityId = "act-0${index + 1}",
                segmentIndex = 0,
                title = title,
                activityDate = "2026-10-1${3 - index}",
                lines = listOf(loop(121.47 + shift + index * 0.012, 31.23 + index * 0.006, 0.012)),
            )
        }
    },
    heatmapCells = if (empty || mode != FootprintMode.HEATMAP) {
        emptyList()
    } else {
        listOf(1, 2, 4, 8, 18, 4, 2, 1, 8).mapIndexed { index, count ->
            val lon = 121.46 + shift + (index % 3) * 0.008
            val lat = 31.22 + (index / 3) * 0.007
            FootprintHeatmapCell(
                i = index,
                j = 0,
                count = count,
                ring = listOf(
                    RoutePoint(lon, lat),
                    RoutePoint(lon + 0.0075, lat),
                    RoutePoint(lon + 0.0075, lat + 0.0065),
                    RoutePoint(lon, lat + 0.0065),
                    RoutePoint(lon, lat),
                ),
            )
        }
    },
)

internal val footprintProvinces = ProvinceSummaryData(
    year = null,
    total = 34,
    activityCount = 12,
    locatedActivityCount = 11,
    provinces = listOf(
        ProvinceCountData(310000, "上海市", 8),
        ProvinceCountData(330000, "浙江省", 2),
        ProvinceCountData(320000, "江苏省", 1),
    ),
)

internal fun footprintState(
    content: FootprintsContentState = FootprintsContentState.Content(
        collection = footprintCollection(),
        generatedAt = "2026-10-20T00:00:00Z",
    ),
    mode: FootprintMode = FootprintMode.TRACKS,
    scope: FootprintScope = FootprintScope.All,
): FootprintsUiState = FootprintsUiState(
    mode = mode,
    scope = scope,
    selectedYear = 2026,
    content = content,
    provinces = Loadable.Content(footprintProvinces),
)
