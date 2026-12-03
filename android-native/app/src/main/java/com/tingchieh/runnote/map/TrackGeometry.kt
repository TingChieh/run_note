package com.tingchieh.runnote.map

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.tingchieh.runnote.data.ActivityRouteData
import com.tingchieh.runnote.data.FootprintHeatmapCell
import com.tingchieh.runnote.data.FootprintTrackFeature
import com.tingchieh.runnote.data.RoutePoint
import com.tingchieh.runnote.data.RouteSegmentData
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

data class GeoBounds(
    val west: Double,
    val south: Double,
    val east: Double,
    val north: Double,
) {
    val centerLon: Double get() = (west + east) / 2.0
    val centerLat: Double get() = (south + north) / 2.0

    fun ensureMinimumSpan(minSpanDeg: Double = 0.002): GeoBounds {
        val lonSpan = east - west
        val latSpan = north - south
        val halfLon = max(lonSpan / 2.0, minSpanDeg / 2.0)
        val halfLat = max(latSpan / 2.0, minSpanDeg / 2.0)
        return GeoBounds(
            west = (centerLon - halfLon).coerceAtLeast(-180.0),
            south = (centerLat - halfLat).coerceAtLeast(-85.0),
            east = (centerLon + halfLon).coerceAtMost(180.0),
            north = (centerLat + halfLat).coerceAtMost(85.0),
        )
    }
}

object TrackGeometry {
    const val DEFAULT_ROUTE_MAX_POINTS = 4_000
    const val DEFAULT_FOOTPRINT_MAX_POINTS = 12_000

    fun colorToCssHex(color: Color): String {
        val argb = color.toArgb()
        val rgb = argb and 0x00FFFFFF
        return "#%06x".format(Locale.ROOT, rgb)
    }

    fun computeBounds(points: Iterable<RoutePoint>): GeoBounds? {
        var minLon = Double.POSITIVE_INFINITY
        var maxLon = Double.NEGATIVE_INFINITY
        var minLat = Double.POSITIVE_INFINITY
        var maxLat = Double.NEGATIVE_INFINITY
        var found = false

        for (pt in points) {
            if (!isValidPoint(pt)) continue
            found = true
            minLon = min(minLon, pt.lon)
            maxLon = max(maxLon, pt.lon)
            minLat = min(minLat, pt.lat)
            maxLat = max(maxLat, pt.lat)
        }
        if (!found) return null
        return GeoBounds(
            west = minLon.coerceIn(-180.0, 180.0),
            south = minLat.coerceIn(-85.0, 85.0),
            east = maxLon.coerceIn(-180.0, 180.0),
            north = maxLat.coerceIn(-85.0, 85.0),
        ).ensureMinimumSpan()
    }

    fun routeBounds(route: ActivityRouteData): GeoBounds? {
        val all = buildList {
            for (segment in route.segments) addAll(segment.points)
            if (route.start != null) add(route.start)
            if (route.end != null) add(route.end)
        }
        return computeBounds(all)
    }

    fun footprintBounds(
        tracks: List<FootprintTrackFeature>,
        cells: List<FootprintHeatmapCell>,
    ): GeoBounds? {
        val all = buildList {
            for (track in tracks) {
                for (line in track.lines) addAll(line)
            }
            for (cell in cells) addAll(cell.ring)
        }
        return computeBounds(all)
    }

    fun simplifyRoute(
        route: ActivityRouteData,
        maxTotalPoints: Int = DEFAULT_ROUTE_MAX_POINTS,
    ): ActivityRouteData {
        val total = route.totalPointCount
        if (total <= maxTotalPoints || route.segments.isEmpty()) return route

        val segments = route.segments.map { seg ->
            if (seg.points.size <= 2) {
                seg
            } else {
                val share = max(2, ((seg.points.size.toDouble() / total) * maxTotalPoints).toInt())
                seg.copy(points = simplifyPolyline(seg.points, share))
            }
        }
        return route.copy(segments = segments)
    }

    fun simplifyFootprintTracks(
        tracks: List<FootprintTrackFeature>,
        maxTotalPoints: Int = DEFAULT_FOOTPRINT_MAX_POINTS,
    ): List<FootprintTrackFeature> {
        val total = tracks.sumOf { t -> t.lines.sumOf { it.size } }
        if (total <= maxTotalPoints || tracks.isEmpty()) return tracks

        return tracks.map { track ->
            val simplifiedLines = track.lines.map { line ->
                if (line.size <= 2) {
                    line
                } else {
                    val share = max(2, ((line.size.toDouble() / total) * maxTotalPoints).toInt())
                    simplifyPolyline(line, share)
                }
            }
            track.copy(lines = simplifiedLines)
        }
    }

    /**
     * Iterative Douglas-Peucker simplification that caps points near [maxPoints] while
     * always preserving the first and last coordinates of each polyline.
     */
    fun simplifyPolyline(points: List<RoutePoint>, maxPoints: Int): List<RoutePoint> {
        val valid = points.filter(::isValidPoint)
        if (valid.size <= maxPoints || valid.size <= 2 || maxPoints < 2) return valid

        val bounds = computeBounds(valid) ?: return valid
        val diagSpan = hypot(bounds.east - bounds.west, bounds.north - bounds.south)
        if (diagSpan <= 0.0) return listOf(valid.first(), valid.last())

        var low = 0.0
        var high = diagSpan
        var best = valid

        repeat(16) {
            val mid = (low + high) / 2.0
            val candidate = douglasPeucker(valid, mid)
            if (candidate.size <= maxPoints) {
                best = candidate
                high = mid
            } else {
                low = mid
            }
        }
        return best
    }

    private fun douglasPeucker(points: List<RoutePoint>, epsilon: Double): List<RoutePoint> {
        if (points.size <= 2) return points
        val keep = BooleanArray(points.size)
        keep[0] = true
        keep[points.lastIndex] = true

        val stack = ArrayDeque<Pair<Int, Int>>()
        stack.addLast(0 to points.lastIndex)

        while (stack.isNotEmpty()) {
            val (startIdx, endIdx) = stack.removeLast()
            var maxDist = -1.0
            var maxIdx = -1
            val a = points[startIdx]
            val b = points[endIdx]

            for (i in (startIdx + 1) until endIdx) {
                val dist = pointToSegmentDistance(points[i], a, b)
                if (dist > maxDist) {
                    maxDist = dist
                    maxIdx = i
                }
            }
            if (maxDist > epsilon && maxIdx > 0) {
                keep[maxIdx] = true
                stack.addLast(startIdx to maxIdx)
                stack.addLast(maxIdx to endIdx)
            }
        }

        val result = ArrayList<RoutePoint>(points.size)
        for (i in points.indices) {
            if (keep[i]) result.add(points[i])
        }
        return result
    }

    // Distance from point [p] to finite segment [a]..[b] (projection clamped to [0, 1]) so
    // collinear out-and-back routes retain their turnaround error instead of collapsing to zero.
    private fun pointToSegmentDistance(p: RoutePoint, a: RoutePoint, b: RoutePoint): Double {
        val dx = b.lon - a.lon
        val dy = b.lat - a.lat
        val lenSq = dx * dx + dy * dy
        if (lenSq == 0.0) {
            return hypot(p.lon - a.lon, p.lat - a.lat)
        }
        val t = (((p.lon - a.lon) * dx + (p.lat - a.lat) * dy) / lenSq).coerceIn(0.0, 1.0)
        val projLon = a.lon + t * dx
        val projLat = a.lat + t * dy
        return hypot(p.lon - projLon, p.lat - projLat)
    }

    fun buildRouteGeoJson(route: ActivityRouteData): JsonObject {
        val simplified = simplifyRoute(route)
        return buildJsonObject {
            put("type", "FeatureCollection")
            put(
                "features",
                buildJsonArray {
                    for (seg in simplified.segments) {
                        val validPts = seg.points.filter(::isValidPoint)
                        if (validPts.isEmpty()) continue
                        add(
                            buildJsonObject {
                                put("type", "Feature")
                                put(
                                    "properties",
                                    buildJsonObject {
                                        put("segment_index", seg.segmentIndex)
                                        put("point_count", validPts.size)
                                    },
                                )
                                put(
                                    "geometry",
                                    if (validPts.size == 1) {
                                        buildJsonObject {
                                            put("type", "Point")
                                            put("coordinates", coordArray(validPts.first()))
                                        }
                                    } else {
                                        buildJsonObject {
                                            put("type", "LineString")
                                            put(
                                                "coordinates",
                                                buildJsonArray {
                                                    for (pt in validPts) add(coordArray(pt))
                                                },
                                            )
                                        }
                                    },
                                )
                            },
                        )
                    }
                },
            )
        }
    }

    fun buildRouteEndpointsGeoJson(route: ActivityRouteData): JsonObject {
        return buildJsonObject {
            put("type", "FeatureCollection")
            put(
                "features",
                buildJsonArray {
                    route.start?.takeIf(::isValidPoint)?.let { start ->
                        add(endpointFeature("start", start))
                    }
                    route.end?.takeIf(::isValidPoint)?.let { end ->
                        add(endpointFeature("end", end))
                    }
                },
            )
        }
    }

    fun buildFootprintTracksGeoJson(
        tracks: List<FootprintTrackFeature>,
        paletteHex: List<String>,
    ): JsonObject {
        val simplified = simplifyFootprintTracks(tracks)
        val activityColorMap = LinkedHashMap<String, String>()
        var nextIndex = 0
        fun colorFor(activityId: String): String {
            require(paletteHex.isNotEmpty()) { "Footprint palette must not be empty" }
            return activityColorMap.getOrPut(activityId) {
                val color = paletteHex[nextIndex % paletteHex.size]
                nextIndex += 1
                color
            }
        }

        return buildJsonObject {
            put("type", "FeatureCollection")
            put(
                "features",
                buildJsonArray {
                    for (track in simplified) {
                        val hex = colorFor(track.activityId.ifBlank { "${track.activityDate}-${track.segmentIndex}" })
                        for (line in track.lines) {
                            val valid = line.filter(::isValidPoint)
                            if (valid.isEmpty()) continue
                            add(
                                buildJsonObject {
                                    put("type", "Feature")
                                    put(
                                        "properties",
                                        buildJsonObject {
                                            put("activity_id", track.activityId)
                                            put("color", hex)
                                        },
                                    )
                                    put(
                                        "geometry",
                                        if (valid.size == 1) {
                                            buildJsonObject {
                                                put("type", "Point")
                                                put("coordinates", coordArray(valid.first()))
                                            }
                                        } else {
                                            buildJsonObject {
                                                put("type", "LineString")
                                                put(
                                                    "coordinates",
                                                    buildJsonArray {
                                                        for (pt in valid) add(coordArray(pt))
                                                    },
                                                )
                                            }
                                        },
                                    )
                                },
                            )
                        }
                    }
                },
            )
        }
    }

    fun buildFootprintHeatmapGeoJson(cells: List<FootprintHeatmapCell>): JsonObject {
        return buildJsonObject {
            put("type", "FeatureCollection")
            put(
                "features",
                buildJsonArray {
                    for (cell in cells) {
                        val validRing = cell.ring.filter(::isValidPoint)
                        if (validRing.size < 4) continue
                        add(
                            buildJsonObject {
                                put("type", "Feature")
                                put(
                                    "properties",
                                    buildJsonObject {
                                        put("count", cell.count)
                                    },
                                )
                                put(
                                    "geometry",
                                    buildJsonObject {
                                        put("type", "Polygon")
                                        put(
                                            "coordinates",
                                            buildJsonArray {
                                                add(
                                                    buildJsonArray {
                                                        for (pt in validRing) add(coordArray(pt))
                                                    },
                                                )
                                            },
                                        )
                                    },
                                )
                            },
                        )
                    }
                },
            )
        }
    }

    private fun endpointFeature(kind: String, point: RoutePoint): JsonObject = buildJsonObject {
        put("type", "Feature")
        put(
            "properties",
            buildJsonObject {
                put("kind", kind)
            },
        )
        put(
            "geometry",
            buildJsonObject {
                put("type", "Point")
                put("coordinates", coordArray(point))
            },
        )
    }

    private fun coordArray(point: RoutePoint): JsonArray = buildJsonArray {
        add(JsonPrimitive(point.lon))
        add(JsonPrimitive(point.lat))
    }

    internal fun isValidPoint(point: RoutePoint): Boolean =
        point.lon.isFinite() &&
            point.lat.isFinite() &&
            abs(point.lon) <= 180.0 &&
            abs(point.lat) <= 90.0
}
