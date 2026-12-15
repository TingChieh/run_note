package com.tingchieh.runnote.data

import kotlinx.serialization.Serializable

/**
 * Domain models for RunNote Android slice 2 (read-only Companion).
 *
 * All distance, duration, and pace metrics are authoritative values produced by the
 * FastAPI/PostGIS backend; the client validates and formats them without recomputation.
 */

@Serializable
data class SummaryData(
    val activityCount: Int,
    val distanceM: Double,
    val activityDays: Int,
    val durationSumSeconds: Double?,
    val knownDurationCount: Int,
    val missingDurationCount: Int,
    val paceEligibleCount: Int,
    val paceEligibleDistanceM: Double,
    val avgPaceSecondsPerKm: Double?,
    val qualityWarningCount: Int,
)

@Serializable
data class TrendBucket(
    val bucketStart: String,
    val bucketEnd: String,
    val isPartial: Boolean,
    val activityCount: Int,
    val distanceM: Double,
    val activityDays: Int,
    val durationSumSeconds: Double?,
    val knownDurationCount: Int,
    val missingDurationCount: Int,
    val paceEligibleCount: Int,
    val paceEligibleDistanceM: Double,
    val avgPaceSecondsPerKm: Double?,
    val qualityWarningCount: Int,
)

@Serializable
data class TrendsData(
    val period: String,
    val dateFrom: String,
    val dateTo: String,
    val buckets: List<TrendBucket>,
)

@Serializable
data class CalendarDayData(
    val date: String,
    val activityCount: Int,
    val distanceM: Double,
    val durationSumSeconds: Double?,
    val knownDurationCount: Int,
    val missingDurationCount: Int,
)

@Serializable
data class CalendarData(
    val year: Int,
    val metric: String,
    val days: List<CalendarDayData>,
    val activityCount: Int,
    val distanceM: Double,
)

@Serializable
data class StreakDayData(
    val date: String,
    val active: Boolean,
)

@Serializable
data class StreaksData(
    val today: String,
    val currentDays: Int,
    val longestDays: Int,
    val currentWeeks: Int,
    val longestWeeks: Int,
    val week: List<StreakDayData>,
)

@Serializable
data class RunningGoalsData(
    val week: Double? = null,
    val month: Double? = null,
    val year: Double? = null,
) {
    fun target(period: GoalPeriod): Double? = when (period) {
        GoalPeriod.WEEK -> week
        GoalPeriod.MONTH -> month
        GoalPeriod.YEAR -> year
    }

    fun with(period: GoalPeriod, targetKm: Double): RunningGoalsData = when (period) {
        GoalPeriod.WEEK -> copy(week = targetKm)
        GoalPeriod.MONTH -> copy(month = targetKm)
        GoalPeriod.YEAR -> copy(year = targetKm)
    }
}

enum class GoalPeriod(val wireValue: String) {
    WEEK("week"),
    MONTH("month"),
    YEAR("year"),
}

@Serializable
enum class TemporalQuality(val wireValue: String) {
    COMPLETE("complete"),
    INCOMPLETE("incomplete"),
    INVALID("invalid"),
    MANUAL("manual"),
    ;

    companion object {
        fun fromWire(value: String): TemporalQuality? =
            entries.firstOrNull { it.wireValue == value }
    }
}

@Serializable
enum class ActivityVisibility(val wireValue: String) {
    PRIVATE("private"),
    UNLISTED("unlisted"),
    PUBLIC("public"),
    ;

    companion object {
        fun fromWire(value: String): ActivityVisibility? =
            entries.firstOrNull { it.wireValue == value }
    }
}

@Serializable
data class ActivityItem(
    val id: String,
    val title: String,
    val notes: String = "",
    val category: String = "",
    val tags: List<String> = emptyList(),
    val activityDate: String,
    val timezone: String,
    val startedAt: String?,
    val endedAt: String?,
    val distanceM: Double,
    val elapsedSeconds: Double?,
    val timerSeconds: Double? = null,
    val caloriesKcal: Int? = null,
    val steps: Int? = null,
    val avgHeartRateBpm: Int? = null,
    val maxHeartRateBpm: Int? = null,
    val minHeartRateBpm: Int? = null,
    val avgCadenceSpm: Double? = null,
    val maxCadenceSpm: Double? = null,
    val avgPaceSecondsPerKm: Double?,
    val temporalQuality: TemporalQuality,
    val qualityWarnings: List<String> = emptyList(),
    val qualityDetails: List<Pair<String, String>> = emptyList(),
    val metricsVersion: String,
    val visibility: ActivityVisibility,
    val allowSharedRoute: Boolean,
    val hasRoute: Boolean,
    val createdAt: String,
    val activityMode: String? = null,
    val recordingMethod: String? = null,
    val inclinePct: Double? = null,
) {
    /** Mirrors Web `activityDuration`: prefer timer_seconds when present, else elapsed_seconds. */
    val primaryDurationSeconds: Double?
        get() = timerSeconds ?: elapsedSeconds

    val isTreadmill: Boolean
        get() = !hasRoute && (activityMode == "treadmill" || category == "跑步机")

    val isManualEditable: Boolean
        get() = !hasRoute && metricsVersion == "manual-v1"
}

data class ActivityUpdatePayload(
    val title: String? = null,
    val notes: String? = null,
    val category: String? = null,
    val tags: List<String>? = null,
    val visibility: ActivityVisibility? = null,
    val distanceM: Double? = null,
    val timerSeconds: Double? = null,
    val elapsedSeconds: Double? = null,
    val inclinePct: Double? = null,
    val clearInclinePct: Boolean = false,
) {
    val isEmpty: Boolean
        get() = title == null &&
            notes == null &&
            category == null &&
            tags == null &&
            visibility == null &&
            distanceM == null &&
            timerSeconds == null &&
            elapsedSeconds == null &&
            inclinePct == null &&
            !clearInclinePct
}

@Serializable
data class ActivityListData(
    val items: List<ActivityItem>,
    val total: Int,
    val limit: Int,
    val offset: Int,
) {
    val hasMore: Boolean
        get() = offset + items.size < total
}

@Serializable
data class RoutePoint(
    val lon: Double,
    val lat: Double,
)

data class RouteSegmentData(
    val segmentIndex: Int,
    val pointCount: Int,
    val points: List<RoutePoint>,
)

data class ActivityRouteData(
    val segments: List<RouteSegmentData>,
    val start: RoutePoint?,
    val end: RoutePoint?,
) {
    val isEmpty: Boolean
        get() = segments.isEmpty() || segments.all { it.points.isEmpty() }

    val totalPointCount: Int
        get() = segments.sumOf { it.points.size }
}

@Serializable
enum class FootprintMode(val wireValue: String) {
    TRACKS("tracks"),
    HEATMAP("heatmap"),
}

@Serializable
data class FootprintTrackFeature(
    val activityId: String,
    val segmentIndex: Int,
    val title: String,
    val activityDate: String,
    val lines: List<List<RoutePoint>>,
)

@Serializable
data class FootprintHeatmapCell(
    val i: Int,
    val j: Int,
    val count: Int,
    val ring: List<RoutePoint>,
)

@Serializable
data class FootprintCollectionData(
    val mode: FootprintMode,
    val scopeLabel: String,
    val dateFrom: String?,
    val dateTo: String?,
    val activityCount: Int,
    val visibleActivityCount: Int,
    val unsupportedSegmentCount: Int,
    val gridSizeM: Int,
    val gridCrs: String,
    val countBasis: String,
    val maxCount: Int,
    val tracks: List<FootprintTrackFeature>,
    val heatmapCells: List<FootprintHeatmapCell>,
    /** True when this came from the offline cache, which keeps counts but never track geometry. */
    val geometryOmitted: Boolean = false,
) {
    val isEmpty: Boolean
        get() = when {
            geometryOmitted -> activityCount == 0
            mode == FootprintMode.TRACKS -> tracks.isEmpty()
            else -> heatmapCells.isEmpty()
        }

    fun toMetadataOnly(): FootprintCollectionData =
        copy(tracks = emptyList(), heatmapCells = emptyList(), geometryOmitted = true)
}

@Serializable
enum class AllFootprintStatus(val wireValue: String) {
    PENDING("pending"),
    READY("ready"),
    FAILED("failed"),
    ;

    companion object {
        fun fromWire(value: String): AllFootprintStatus? =
            entries.firstOrNull { it.wireValue == value }
    }
}

@Serializable
data class AllFootprintsData(
    val status: AllFootprintStatus,
    val generatedAt: String?,
    val refreshing: Boolean,
    val refreshFailed: Boolean,
    val result: FootprintCollectionData?,
)

@Serializable
data class ProvinceCountData(
    val code: Int,
    val name: String,
    val activityCount: Int,
)

@Serializable
data class ProvinceSummaryData(
    val year: Int?,
    val total: Int,
    val activityCount: Int,
    val locatedActivityCount: Int,
    val provinces: List<ProvinceCountData>,
)

sealed class CompanionApiException(
    override val message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    class Unauthorized(
        val code: String = "AUTH_REQUIRED",
        message: String = "登录已过期，请重新登录",
    ) : CompanionApiException(message)

    class NotFound(
        val code: String = "RESOURCE_NOT_FOUND",
        message: String = "找不到对应记录",
    ) : CompanionApiException(message)

    class Validation(
        val code: String = "VALIDATION_ERROR",
        message: String,
    ) : CompanionApiException(message)

    class RateLimited(
        message: String,
        val retryAfterSeconds: Int? = null,
    ) : CompanionApiException(message)

    class ServerError(
        val statusCode: Int,
        val code: String?,
        message: String,
    ) : CompanionApiException(message)

    class NetworkError(
        message: String,
        cause: Throwable? = null,
    ) : CompanionApiException(message, cause)

    class InvalidResponse(
        message: String = "服务器返回了无法解析的数据，请刷新重试",
    ) : CompanionApiException(message)
}
