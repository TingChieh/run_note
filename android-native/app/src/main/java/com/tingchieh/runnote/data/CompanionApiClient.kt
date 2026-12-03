package com.tingchieh.runnote.data

import com.tingchieh.runnote.auth.OkHttpMobileAuthApi
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.UUID

interface CompanionApi {
    suspend fun getSummary(
        serverUrl: String,
        accessToken: String,
        dateFrom: String? = null,
        dateTo: String? = null,
    ): SummaryData

    suspend fun getTrends(
        serverUrl: String,
        accessToken: String,
        dateFrom: String,
        dateTo: String,
        period: String = "month",
    ): TrendsData

    suspend fun getActivities(
        serverUrl: String,
        accessToken: String,
        limit: Int = 20,
        offset: Int = 0,
        category: String? = null,
    ): ActivityListData

    suspend fun getActivityCategories(
        serverUrl: String,
        accessToken: String,
    ): List<String>

    suspend fun getActivityDetail(
        serverUrl: String,
        accessToken: String,
        activityId: String,
    ): ActivityItem

    suspend fun getActivityRoute(
        serverUrl: String,
        accessToken: String,
        activityId: String,
    ): ActivityRouteData

    suspend fun getFootprints(
        serverUrl: String,
        accessToken: String,
        dateFrom: String,
        dateTo: String,
        mode: FootprintMode,
    ): FootprintCollectionData

    suspend fun getAllFootprints(
        serverUrl: String,
        accessToken: String,
        mode: FootprintMode,
    ): AllFootprintsData

    suspend fun getFootprintProvinces(
        serverUrl: String,
        accessToken: String,
        year: Int? = null,
    ): ProvinceSummaryData
}

class OkHttpCompanionApi(
    private val httpClient: OkHttpClient = OkHttpMobileAuthApi.defaultHttpClient(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : CompanionApi, ActivitySyncApi {

    private val json = Json {
        ignoreUnknownKeys = true
    }

    override suspend fun getSummary(
        serverUrl: String,
        accessToken: String,
        dateFrom: String?,
        dateTo: String?,
    ): SummaryData {
        val params = buildMap {
            if (dateFrom != null) put("date_from", dateFrom)
            if (dateTo != null) put("date_to", dateTo)
        }
        val data = getEnvelopeData(serverUrl, PATH_SUMMARY, params, accessToken)
        return parseSummary(data.requireObject())
    }

    override suspend fun getTrends(
        serverUrl: String,
        accessToken: String,
        dateFrom: String,
        dateTo: String,
        period: String,
    ): TrendsData {
        val data = getEnvelopeData(
            serverUrl = serverUrl,
            path = PATH_TRENDS,
            queryParams = mapOf(
                "date_from" to dateFrom,
                "date_to" to dateTo,
                "period" to period,
            ),
            accessToken = accessToken,
        )
        return parseTrends(data.requireObject())
    }

    override suspend fun getActivities(
        serverUrl: String,
        accessToken: String,
        limit: Int,
        offset: Int,
        category: String?,
    ): ActivityListData {
        val params = buildMap {
            put("limit", limit.toString())
            put("offset", offset.toString())
            if (category != null) put("category", category)
        }
        val data = getEnvelopeData(serverUrl, PATH_ACTIVITIES, params, accessToken)
        return parseActivityList(data.requireObject(), expectedLimit = limit, expectedOffset = offset)
    }

    override suspend fun getActivityCategories(
        serverUrl: String,
        accessToken: String,
    ): List<String> {
        val data = getEnvelopeData(serverUrl, PATH_ACTIVITY_CATEGORIES, emptyMap(), accessToken)
        val arr = data as? JsonArray ?: throw CompanionApiException.InvalidResponse()
        return arr.map { elem ->
            val prim = elem as? JsonPrimitive ?: throw CompanionApiException.InvalidResponse()
            if (!prim.isString) throw CompanionApiException.InvalidResponse()
            prim.content
        }
    }

    override suspend fun getActivityDetail(
        serverUrl: String,
        accessToken: String,
        activityId: String,
    ): ActivityItem {
        requireValidUuid(activityId)
        val data = getEnvelopeData(serverUrl, "$PATH_ACTIVITIES/$activityId", emptyMap(), accessToken)
        val parsed = parseActivity(data.requireObject())
        if (parsed.id != activityId) throw CompanionApiException.InvalidResponse()
        return parsed
    }

    override suspend fun getActivityRoute(
        serverUrl: String,
        accessToken: String,
        activityId: String,
    ): ActivityRouteData {
        requireValidUuid(activityId)
        val data = getEnvelopeData(serverUrl, "$PATH_ACTIVITIES/$activityId/route", emptyMap(), accessToken)
        return parseRoute(data.requireObject())
    }

    override suspend fun getFootprints(
        serverUrl: String,
        accessToken: String,
        dateFrom: String,
        dateTo: String,
        mode: FootprintMode,
    ): FootprintCollectionData {
        val data = getEnvelopeData(
            serverUrl = serverUrl,
            path = PATH_FOOTPRINTS,
            queryParams = mapOf(
                "date_from" to dateFrom,
                "date_to" to dateTo,
                "mode" to mode.wireValue,
            ),
            accessToken = accessToken,
        )
        return parseFootprintCollection(data.requireObject(), scopeLabel = dateFrom.take(4))
    }

    override suspend fun getAllFootprints(
        serverUrl: String,
        accessToken: String,
        mode: FootprintMode,
    ): AllFootprintsData {
        val data = getEnvelopeData(
            serverUrl = serverUrl,
            path = PATH_FOOTPRINTS_ALL,
            queryParams = mapOf("mode" to mode.wireValue),
            accessToken = accessToken,
        )
        return parseAllFootprints(data.requireObject())
    }

    override suspend fun getFootprintProvinces(
        serverUrl: String,
        accessToken: String,
        year: Int?,
    ): ProvinceSummaryData {
        val params = buildMap {
            if (year != null) put("year", year.toString())
        }
        val data = getEnvelopeData(serverUrl, PATH_FOOTPRINTS_PROVINCES, params, accessToken)
        return parseProvinceSummary(data.requireObject())
    }

    override suspend fun getActivitySync(
        serverUrl: String,
        accessToken: String,
        limit: Int,
        sinceVersion: Long?,
        updatedSince: String?,
        cursor: String?,
    ): ActivitySyncPage {
        val params = buildMap {
            put("limit", limit.toString())
            if (sinceVersion != null) put("since_version", sinceVersion.toString())
            if (updatedSince != null) put("updated_since", updatedSince)
            if (cursor != null) put("cursor", cursor)
        }
        val data = getEnvelopeData(serverUrl, PATH_ACTIVITY_SYNC, params, accessToken)
        return parseActivitySync(data.requireObject())
    }

    private suspend fun getEnvelopeData(
        serverUrl: String,
        path: String,
        queryParams: Map<String, String>,
        accessToken: String,
    ): JsonElement = withContext(ioDispatcher) {
        val baseUrl = "${serverUrl.trimEnd('/')}$path".toHttpUrlOrNull()
            ?: throw CompanionApiException.Validation(message = "服务器地址无效")
        val urlBuilder = baseUrl.newBuilder()
        for ((k, v) in queryParams) {
            urlBuilder.addQueryParameter(k, v)
        }
        val request = Request.Builder()
            .url(urlBuilder.build())
            .header("Accept", JSON_MEDIA_TYPE)
            .header("Cache-Control", "no-store")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        val response = try {
            httpClient.newCall(request).execute()
        } catch (ex: IOException) {
            throw CompanionApiException.NetworkError("无法连接服务器，请检查网络后重试", ex)
        }

        response.use { res ->
            val rawBody = try {
                res.body?.string().orEmpty()
            } catch (ex: IOException) {
                throw CompanionApiException.NetworkError("读取服务器响应失败，请重试", ex)
            }
            val retryAfter = res.header("Retry-After")?.trim()?.toIntOrNull()
            val rootObj = runCatching { json.parseToJsonElement(rawBody) as? JsonObject }.getOrNull()

            if (!res.isSuccessful) {
                throw mapHttpError(res.code, rootObj, retryAfter)
            }
            if (rootObj == null) {
                throw CompanionApiException.InvalidResponse()
            }
            val errorObj = rootObj["error"] as? JsonObject
            if (errorObj != null) {
                throw mapHttpError(res.code, rootObj, retryAfter)
            }
            val dataElem = rootObj["data"]
            if (dataElem == null || dataElem is JsonNull) {
                throw CompanionApiException.InvalidResponse()
            }
            dataElem
        }
    }

    private fun mapHttpError(
        statusCode: Int,
        rootObj: JsonObject?,
        retryAfterSeconds: Int?,
    ): CompanionApiException {
        val errObj = rootObj?.get("error") as? JsonObject
        val code = (errObj?.get("code") as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
        val message = (errObj?.get("message") as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }

        return when (statusCode) {
            401 -> CompanionApiException.Unauthorized(
                code = code ?: "AUTH_REQUIRED",
                message = message ?: "登录已过期，请重新登录",
            )
            404 -> CompanionApiException.NotFound(
                code = code ?: "RESOURCE_NOT_FOUND",
                message = message ?: "找不到对应的运动记录",
            )
            422 -> CompanionApiException.Validation(
                code = code ?: "VALIDATION_ERROR",
                message = message ?: "查询参数无效",
            )
            429 -> CompanionApiException.RateLimited(
                message = buildString {
                    append(message ?: "请求过于频繁，请稍后再试")
                    if (retryAfterSeconds != null && retryAfterSeconds > 0) {
                        append("（请在 $retryAfterSeconds 秒后重试）")
                    }
                },
                retryAfterSeconds = retryAfterSeconds,
            )
            else -> CompanionApiException.ServerError(
                statusCode = statusCode,
                code = code,
                message = message ?: "服务器暂时无法处理请求（HTTP $statusCode）",
            )
        }
    }

    private fun requireValidUuid(id: String) {
        try {
            UUID.fromString(id)
        } catch (_: IllegalArgumentException) {
            throw CompanionApiException.NotFound(message = "找不到对应的运动记录")
        }
    }

    internal fun parseSummary(obj: JsonObject): SummaryData = SummaryData(
        activityCount = obj.requireNonNegativeInt("activity_count"),
        distanceM = obj.requireNonNegativeMetric("distance_m"),
        activityDays = obj.requireNonNegativeInt("activity_days"),
        durationSumSeconds = obj.optionalNonNegativeMetric("duration_sum_seconds"),
        knownDurationCount = obj.requireNonNegativeInt("known_duration_count"),
        missingDurationCount = obj.requireNonNegativeInt("missing_duration_count"),
        paceEligibleCount = obj.requireNonNegativeInt("pace_eligible_count"),
        paceEligibleDistanceM = obj.requireNonNegativeMetric("pace_eligible_distance_m"),
        avgPaceSecondsPerKm = obj.optionalNonNegativeMetric("avg_pace_seconds_per_km"),
        qualityWarningCount = obj.requireNonNegativeInt("quality_warning_count"),
    )

    internal fun parseTrends(obj: JsonObject): TrendsData {
        val period = obj.requireString("period")
        val dateFrom = obj.requireIsoDate("date_from")
        val dateTo = obj.requireIsoDate("date_to")
        val arr = obj["buckets"] as? JsonArray ?: throw CompanionApiException.InvalidResponse()
        val buckets = arr.map { elem ->
            val b = elem.requireObject()
            TrendBucket(
                bucketStart = b.requireIsoDate("bucket_start"),
                bucketEnd = b.requireIsoDate("bucket_end"),
                isPartial = b.requireBoolean("is_partial"),
                activityCount = b.requireNonNegativeInt("activity_count"),
                distanceM = b.requireNonNegativeMetric("distance_m"),
                activityDays = b.requireNonNegativeInt("activity_days"),
                durationSumSeconds = b.optionalNonNegativeMetric("duration_sum_seconds"),
                knownDurationCount = b.requireNonNegativeInt("known_duration_count"),
                missingDurationCount = b.requireNonNegativeInt("missing_duration_count"),
                paceEligibleCount = b.requireNonNegativeInt("pace_eligible_count"),
                paceEligibleDistanceM = b.requireNonNegativeMetric("pace_eligible_distance_m"),
                avgPaceSecondsPerKm = b.optionalNonNegativeMetric("avg_pace_seconds_per_km"),
                qualityWarningCount = b.requireNonNegativeInt("quality_warning_count"),
            )
        }
        return TrendsData(
            period = period,
            dateFrom = dateFrom,
            dateTo = dateTo,
            buckets = buckets,
        )
    }

    internal fun parseActivityList(
        obj: JsonObject,
        expectedLimit: Int,
        expectedOffset: Int,
    ): ActivityListData {
        val arr = obj["items"] as? JsonArray ?: throw CompanionApiException.InvalidResponse()
        val total = obj.requireNonNegativeInt("total")
        val limit = obj.requireNonNegativeInt("limit")
        val offset = obj.requireNonNegativeInt("offset")
        if (limit != expectedLimit || offset != expectedOffset) {
            throw CompanionApiException.InvalidResponse()
        }
        return ActivityListData(
            items = arr.map { parseActivity(it.requireObject()) },
            total = total,
            limit = limit,
            offset = offset,
        )
    }

    internal fun parseActivity(obj: JsonObject): ActivityItem {
        val id = obj.requireString("id")
        runCatching { UUID.fromString(id) }.getOrElse { throw CompanionApiException.InvalidResponse() }
        val temporalQuality = TemporalQuality.fromWire(obj.requireString("temporal_quality"))
            ?: throw CompanionApiException.InvalidResponse()
        val visibility = ActivityVisibility.fromWire(obj.requireString("visibility"))
            ?: throw CompanionApiException.InvalidResponse()

        val tags = (obj["tags"] as? JsonArray)?.map { elem ->
            val p = elem as? JsonPrimitive ?: throw CompanionApiException.InvalidResponse()
            if (!p.isString) throw CompanionApiException.InvalidResponse()
            p.content
        } ?: emptyList()

        val qualityObj = obj["quality_summary"] as? JsonObject
            ?: throw CompanionApiException.InvalidResponse()
        val warnings = (qualityObj["warnings"] as? JsonArray)?.mapNotNull { elem ->
            (elem as? JsonPrimitive)?.takeIf { it.isString }?.content
        } ?: emptyList()
        val qualityDetails = qualityObj.entries
            .filter { (key, value) -> key != "warnings" && value !is JsonNull }
            .map { (key, value) ->
                val label = CompanionFormatters.qualityDetailLabel(key)
                val formatted = when (value) {
                    is JsonPrimitive -> CompanionFormatters.qualityDetailValue(value.content)
                    else -> value.toString()
                }
                label to formatted
            }

        return ActivityItem(
            id = id,
            title = obj.requireString("title"),
            notes = obj.optionalString("notes").orEmpty(),
            category = obj.optionalString("category").orEmpty(),
            tags = tags,
            activityDate = obj.requireIsoDate("activity_date"),
            timezone = obj.requireString("timezone"),
            startedAt = obj.optionalString("started_at"),
            endedAt = obj.optionalString("ended_at"),
            distanceM = obj.requireNonNegativeMetric("distance_m"),
            elapsedSeconds = obj.optionalNonNegativeMetric("elapsed_seconds"),
            timerSeconds = obj.optionalNonNegativeMetric("timer_seconds"),
            caloriesKcal = obj.optionalNonNegativeInt("calories_kcal"),
            steps = obj.optionalNonNegativeInt("steps"),
            avgHeartRateBpm = obj.optionalIntInRange("avg_heart_rate_bpm", 1, 300),
            maxHeartRateBpm = obj.optionalIntInRange("max_heart_rate_bpm", 1, 300),
            minHeartRateBpm = obj.optionalIntInRange("min_heart_rate_bpm", 1, 300),
            avgCadenceSpm = obj.optionalNonNegativeMetric("avg_cadence_spm"),
            maxCadenceSpm = obj.optionalNonNegativeMetric("max_cadence_spm"),
            avgPaceSecondsPerKm = obj.optionalNonNegativeMetric("avg_pace_seconds_per_km"),
            temporalQuality = temporalQuality,
            qualityWarnings = warnings,
            qualityDetails = qualityDetails,
            metricsVersion = obj.requireString("metrics_version"),
            visibility = visibility,
            allowSharedRoute = obj.requireBoolean("allow_shared_route"),
            hasRoute = obj.requireBoolean("has_route"),
            createdAt = obj.requireString("created_at"),
        )
    }

    internal fun parseActivitySync(obj: JsonObject): ActivitySyncPage {
        val items = obj["items"] as? JsonArray ?: throw CompanionApiException.InvalidResponse()
        val activeIds = obj["active_ids"]?.takeUnless { it is JsonNull }?.let { element ->
            val array = element as? JsonArray ?: throw CompanionApiException.InvalidResponse()
            array.map { entry ->
                val id = (entry as? JsonPrimitive)?.takeIf { it.isString }?.content
                    ?: throw CompanionApiException.InvalidResponse()
                runCatching { UUID.fromString(id) }.getOrElse { throw CompanionApiException.InvalidResponse() }
                id
            }
        }
        val dataVersion = (obj["data_version"] as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull
            ?.takeIf { it >= 0L }
            ?: throw CompanionApiException.InvalidResponse()
        return ActivitySyncPage(
            dataVersion = dataVersion,
            unchanged = obj.requireBoolean("unchanged"),
            serverTime = obj.requireTimestamp("server_time"),
            totalCount = obj.requireNonNegativeInt("total_count"),
            items = items.map { element ->
                val item = element.requireObject()
                SyncedActivity(item = parseActivity(item), updatedAt = item.requireTimestamp("updated_at"))
            },
            nextCursor = obj.optionalString("next_cursor"),
            hasMore = obj.requireBoolean("has_more"),
            activeIds = activeIds,
            fullResyncRequired = obj.requireBoolean("full_resync_required"),
        )
    }

    internal fun parseRoute(obj: JsonObject): ActivityRouteData {
        if (obj.requireString("type") != "FeatureCollection") {
            throw CompanionApiException.InvalidResponse()
        }
        val featuresArr = obj["features"] as? JsonArray ?: throw CompanionApiException.InvalidResponse()
        val segments = featuresArr.map { featElem ->
            val feat = featElem.requireObject()
            if (feat.requireString("type") != "Feature") {
                throw CompanionApiException.InvalidResponse()
            }
            val props = feat["properties"]?.requireObject()
                ?: throw CompanionApiException.InvalidResponse()
            val segmentIndex = props.requireNonNegativeInt("segment_index")
            val pointCount = props.requireNonNegativeInt("point_count")
            val geom = feat["geometry"]?.requireObject()
                ?: throw CompanionApiException.InvalidResponse()
            val points = when (geom.requireString("type")) {
                "Point" -> listOf(parseCoordinate(geom["coordinates"]))
                "LineString" -> parseCoordinateLine(geom["coordinates"])
                else -> throw CompanionApiException.InvalidResponse()
            }
            RouteSegmentData(
                segmentIndex = segmentIndex,
                pointCount = pointCount,
                points = points,
            )
        }
        val start = obj["start"]?.takeUnless { it is JsonNull }?.let { parseCoordinate(it) }
        val end = obj["end"]?.takeUnless { it is JsonNull }?.let { parseCoordinate(it) }
        return ActivityRouteData(
            segments = segments,
            start = start,
            end = end,
        )
    }

    internal fun parseAllFootprints(obj: JsonObject): AllFootprintsData {
        val status = AllFootprintStatus.fromWire(obj.requireString("status"))
            ?: throw CompanionApiException.InvalidResponse()
        val resultObj = obj["result"]?.takeUnless { it is JsonNull }?.requireObject()
        return AllFootprintsData(
            status = status,
            generatedAt = obj.optionalString("generated_at"),
            refreshing = obj.requireBoolean("refreshing"),
            refreshFailed = obj.requireBoolean("refresh_failed"),
            result = resultObj?.let { parseFootprintCollection(it, scopeLabel = "全部年份") },
        )
    }

    internal fun parseFootprintCollection(
        obj: JsonObject,
        scopeLabel: String,
    ): FootprintCollectionData {
        if (obj.requireString("type") != "FeatureCollection") {
            throw CompanionApiException.InvalidResponse()
        }
        val mode = when (obj.requireString("mode")) {
            "tracks" -> FootprintMode.TRACKS
            "heatmap" -> FootprintMode.HEATMAP
            else -> throw CompanionApiException.InvalidResponse()
        }
        val featuresArr = obj["features"] as? JsonArray ?: throw CompanionApiException.InvalidResponse()
        val tracks = mutableListOf<FootprintTrackFeature>()
        val cells = mutableListOf<FootprintHeatmapCell>()

        for (elem in featuresArr) {
            val feat = elem.requireObject()
            if (feat.requireString("type") != "Feature") continue
            val geom = feat["geometry"] as? JsonObject ?: continue
            val props = feat["properties"] as? JsonObject ?: JsonObject(emptyMap())
            when (mode) {
                FootprintMode.TRACKS -> {
                    val lines = extractTrackLines(geom)
                    if (lines.isNotEmpty()) {
                        tracks.add(
                            FootprintTrackFeature(
                                activityId = props.optionalString("activity_id").orEmpty(),
                                segmentIndex = props.optionalNonNegativeInt("segment_index") ?: 0,
                                title = props.optionalString("title").orEmpty(),
                                activityDate = props.optionalString("activity_date").orEmpty(),
                                lines = lines,
                            ),
                        )
                    }
                }
                FootprintMode.HEATMAP -> {
                    val ring = extractPolygonOuterRing(geom)
                    val count = props.optionalNonNegativeInt("count") ?: 0
                    if (ring != null && count > 0) {
                        cells.add(
                            FootprintHeatmapCell(
                                i = (props["i"] as? JsonPrimitive)?.intOrNull ?: 0,
                                j = (props["j"] as? JsonPrimitive)?.intOrNull ?: 0,
                                count = count,
                                ring = ring,
                            ),
                        )
                    }
                }
            }
        }

        return FootprintCollectionData(
            mode = mode,
            scopeLabel = scopeLabel,
            dateFrom = obj.optionalString("date_from"),
            dateTo = obj.optionalString("date_to"),
            activityCount = obj.requireNonNegativeInt("activity_count"),
            visibleActivityCount = obj.requireNonNegativeInt("visible_activity_count"),
            unsupportedSegmentCount = obj.requireNonNegativeInt("unsupported_segment_count"),
            gridSizeM = obj.optionalNonNegativeInt("grid_size_m") ?: 100,
            gridCrs = obj.optionalString("grid_crs") ?: "EPSG:3857",
            countBasis = obj.optionalString("count_basis") ?: "distinct_activity_per_cell",
            maxCount = obj.requireNonNegativeInt("max_count"),
            tracks = tracks,
            heatmapCells = cells,
        )
    }

    internal fun parseProvinceSummary(obj: JsonObject): ProvinceSummaryData {
        val arr = obj["provinces"] as? JsonArray ?: throw CompanionApiException.InvalidResponse()
        val provinces = arr.map { elem ->
            val p = elem.requireObject()
            ProvinceCountData(
                code = p.requireNonNegativeInt("code"),
                name = p.requireString("name"),
                activityCount = p.requireNonNegativeInt("activity_count"),
            )
        }
        return ProvinceSummaryData(
            year = obj.optionalNonNegativeInt("year"),
            total = obj.requireNonNegativeInt("total"),
            activityCount = obj.requireNonNegativeInt("activity_count"),
            locatedActivityCount = obj.requireNonNegativeInt("located_activity_count"),
            provinces = provinces,
        )
    }

    private fun extractTrackLines(geom: JsonObject): List<List<RoutePoint>> {
        return when (geom.optionalString("type")) {
            "LineString" -> {
                val line = runCatching { parseCoordinateLine(geom["coordinates"]) }.getOrNull()
                if (line != null && line.size >= 2) listOf(line) else emptyList()
            }
            "MultiLineString" -> {
                val arr = geom["coordinates"] as? JsonArray ?: return emptyList()
                arr.mapNotNull { lineElem ->
                    runCatching { parseCoordinateLine(lineElem) }.getOrNull()?.takeIf { it.size >= 2 }
                }
            }
            "Point" -> {
                val pt = runCatching { parseCoordinate(geom["coordinates"]) }.getOrNull()
                if (pt != null) listOf(listOf(pt)) else emptyList()
            }
            "GeometryCollection" -> {
                val geoms = geom["geometries"] as? JsonArray ?: return emptyList()
                geoms.flatMap { sub ->
                    val subObj = sub as? JsonObject ?: return@flatMap emptyList()
                    extractTrackLines(subObj)
                }
            }
            else -> emptyList()
        }
    }

    private fun extractPolygonOuterRing(geom: JsonObject): List<RoutePoint>? {
        if (geom.optionalString("type") != "Polygon") return null
        val rings = geom["coordinates"] as? JsonArray ?: return null
        val outer = rings.firstOrNull() ?: return null
        return runCatching { parseCoordinateLine(outer) }.getOrNull()?.takeIf { it.size >= 4 }
    }

    private fun parseCoordinate(elem: JsonElement?): RoutePoint {
        val arr = elem as? JsonArray ?: throw CompanionApiException.InvalidResponse()
        if (arr.size < 2) throw CompanionApiException.InvalidResponse()
        val lon = (arr[0] as? JsonPrimitive)?.doubleOrNull ?: throw CompanionApiException.InvalidResponse()
        val lat = (arr[1] as? JsonPrimitive)?.doubleOrNull ?: throw CompanionApiException.InvalidResponse()
        if (!lon.isFinite() || !lat.isFinite() || kotlin.math.abs(lon) > 181.0 || kotlin.math.abs(lat) > 90.0) {
            throw CompanionApiException.InvalidResponse()
        }
        return RoutePoint(lon = lon, lat = lat)
    }

    private fun parseCoordinateLine(elem: JsonElement?): List<RoutePoint> {
        val arr = elem as? JsonArray ?: throw CompanionApiException.InvalidResponse()
        if (arr.isEmpty()) throw CompanionApiException.InvalidResponse()
        return arr.map { parseCoordinate(it) }
    }

    private fun JsonElement.requireObject(): JsonObject =
        this as? JsonObject ?: throw CompanionApiException.InvalidResponse()

    private fun JsonObject.requireString(key: String): String {
        val prim = this[key] as? JsonPrimitive ?: throw CompanionApiException.InvalidResponse()
        if (!prim.isString) throw CompanionApiException.InvalidResponse()
        return prim.content
    }

    private fun JsonObject.optionalString(key: String): String? {
        val elem = this[key] ?: return null
        if (elem is JsonNull) return null
        val prim = elem as? JsonPrimitive ?: throw CompanionApiException.InvalidResponse()
        if (!prim.isString) throw CompanionApiException.InvalidResponse()
        return prim.content
    }

    private fun JsonObject.requireIsoDate(key: String): String {
        val raw = requireString(key)
        runCatching { LocalDate.parse(raw) }.getOrElse { throw CompanionApiException.InvalidResponse() }
        return raw
    }

    private fun JsonObject.requireTimestamp(key: String): String {
        val raw = requireString(key)
        runCatching { OffsetDateTime.parse(raw) }.getOrElse { throw CompanionApiException.InvalidResponse() }
        return raw
    }

    private fun JsonObject.requireBoolean(key: String): Boolean {
        val prim = this[key] as? JsonPrimitive ?: throw CompanionApiException.InvalidResponse()
        return prim.booleanOrNull ?: throw CompanionApiException.InvalidResponse()
    }

    private fun JsonObject.requireNonNegativeInt(key: String): Int {
        val prim = this[key] as? JsonPrimitive ?: throw CompanionApiException.InvalidResponse()
        if (prim.isString) throw CompanionApiException.InvalidResponse()
        val value = prim.intOrNull ?: throw CompanionApiException.InvalidResponse()
        if (value < 0) throw CompanionApiException.InvalidResponse()
        return value
    }

    private fun JsonObject.optionalNonNegativeInt(key: String): Int? {
        val elem = this[key] ?: return null
        if (elem is JsonNull) return null
        val prim = elem as? JsonPrimitive ?: throw CompanionApiException.InvalidResponse()
        if (prim.isString) throw CompanionApiException.InvalidResponse()
        val value = prim.intOrNull ?: throw CompanionApiException.InvalidResponse()
        if (value < 0) throw CompanionApiException.InvalidResponse()
        return value
    }

    private fun JsonObject.optionalIntInRange(key: String, min: Int, max: Int): Int? {
        val value = optionalNonNegativeInt(key) ?: return null
        if (value !in min..max) throw CompanionApiException.InvalidResponse()
        return value
    }

    private fun JsonObject.requireNonNegativeMetric(key: String): Double =
        optionalNonNegativeMetric(key) ?: throw CompanionApiException.InvalidResponse()

    private fun JsonObject.optionalNonNegativeMetric(key: String): Double? {
        val elem = this[key] ?: return null
        if (elem is JsonNull) return null
        val prim = elem as? JsonPrimitive ?: throw CompanionApiException.InvalidResponse()
        if (prim.booleanOrNull != null) throw CompanionApiException.InvalidResponse()
        val parsed = prim.doubleOrNull
            ?: prim.content.toDoubleOrNull()
            ?: throw CompanionApiException.InvalidResponse()
        if (!parsed.isFinite() || parsed < 0.0) throw CompanionApiException.InvalidResponse()
        return parsed
    }

    companion object {
        const val PATH_SUMMARY = "/api/v1/statistics/summary"
        const val PATH_TRENDS = "/api/v1/statistics/trends"
        const val PATH_ACTIVITIES = "/api/v1/activities"
        const val PATH_ACTIVITY_SYNC = "/api/v1/activities/sync"
        const val PATH_ACTIVITY_CATEGORIES = "/api/v1/activities/categories"
        const val PATH_FOOTPRINTS = "/api/v1/footprints"
        const val PATH_FOOTPRINTS_ALL = "/api/v1/footprints/all"
        const val PATH_FOOTPRINTS_PROVINCES = "/api/v1/footprints/provinces"

        private const val JSON_MEDIA_TYPE = "application/json"
    }
}
