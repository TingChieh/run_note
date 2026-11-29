package com.tingchieh.runnote

import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.Vo2MaxRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.DateTimeException
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeParseException
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Pure policy & aggregation logic for RunNote's read-only Health Connect bridge.
 *
 * Security & privacy invariants:
 * - Strictly read-only: write permissions are never mapped, requested, or accepted.
 * - Minimal 12-metric allowlist aligned with RunNote running, alignment, and recovery fields.
 * - Never requests background read, exercise routes, blood pressure, or temperature permissions.
 * - No raw samples or personal identifiers are logged.
 */
object HealthConnectPolicy {

    const val PROVIDER_PACKAGE_NAME = "com.google.android.apps.healthdata"
    const val DEFAULT_WINDOW_DAYS = 7L
    const val MAX_WINDOW_DAYS = 30L
    const val MAX_ACTIVITY_WINDOW_DAYS = 3L
    const val READ_PAGE_SIZE = 1000
    const val MAX_READ_PAGES = 50
    const val MAX_EXERCISE_SESSIONS_IN_WINDOW = 25

    @JvmField
    val SUPPORTED_METRICS: List<String> = listOf(
        "steps",
        "distance",
        "active_calories",
        "heart_rate",
        "resting_heart_rate",
        "sleep",
        "exercise_sessions",
        "heart_rate_variability",
        "oxygen_saturation",
        "vo2_max",
        "weight",
        "body_fat"
    )

    private val PERMISSION_BY_METRIC: Map<String, String> = linkedMapOf(
        "steps" to HealthPermission.getReadPermission(StepsRecord::class),
        "distance" to HealthPermission.getReadPermission(DistanceRecord::class),
        "active_calories" to HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
        "heart_rate" to HealthPermission.getReadPermission(HeartRateRecord::class),
        "resting_heart_rate" to HealthPermission.getReadPermission(RestingHeartRateRecord::class),
        "sleep" to HealthPermission.getReadPermission(SleepSessionRecord::class),
        "exercise_sessions" to HealthPermission.getReadPermission(ExerciseSessionRecord::class),
        "heart_rate_variability" to HealthPermission.getReadPermission(HeartRateVariabilityRmssdRecord::class),
        "oxygen_saturation" to HealthPermission.getReadPermission(OxygenSaturationRecord::class),
        "vo2_max" to HealthPermission.getReadPermission(Vo2MaxRecord::class),
        "weight" to HealthPermission.getReadPermission(WeightRecord::class),
        "body_fat" to HealthPermission.getReadPermission(BodyFatRecord::class)
    )

    private val ALLOWED_READ_PERMISSIONS: Set<String> = PERMISSION_BY_METRIC.values.toSet()

    data class AvailabilitySpec(
        @JvmField val available: Boolean,
        @JvmField val status: String,
        @JvmField val reason: String?
    )

    data class PermissionEvaluation(
        @JvmField val status: String,
        @JvmField val granted: List<String>,
        @JvmField val denied: List<String>
    )

    data class QueryWindow(
        @JvmField val start: Instant,
        @JvmField val end: Instant
    )

    data class HeartRateSummary(
        @JvmField val avgBpm: Int?,
        @JvmField val minBpm: Int?,
        @JvmField val maxBpm: Int?,
        @JvmField val sampleCount: Int
    )

    data class SleepStageInput(
        @JvmField val startTime: Instant,
        @JvmField val endTime: Instant,
        @JvmField val stage: Int
    )

    data class SleepSessionInput @JvmOverloads constructor(
        @JvmField val startTime: Instant,
        @JvmField val endTime: Instant,
        @JvmField val stages: List<SleepStageInput>,
        @JvmField val sourcePackage: String? = null
    )

    data class SleepStageBreakdown(
        @JvmField val awakeMinutes: Int,
        @JvmField val awakeInBedMinutes: Int,
        @JvmField val lightMinutes: Int,
        @JvmField val deepMinutes: Int,
        @JvmField val remMinutes: Int
    )

    data class SleepSessionSummary(
        @JvmField val bedtimeIso: String,
        @JvmField val wakeTimeIso: String,
        @JvmField val inBedMinutes: Int,
        @JvmField val totalSleepMinutes: Int,
        @JvmField val efficiencyPct: Double?,
        @JvmField val hasStages: Boolean,
        @JvmField val stages: SleepStageBreakdown
    )

    data class TimestampedValue(
        @JvmField val time: Instant,
        @JvmField val value: Double
    )

    data class SummaryResult(
        @JvmField val steps: Long?,
        @JvmField val distanceMeters: Double?,
        @JvmField val activeCaloriesKcal: Int?,
        @JvmField val heartRate: HeartRateSummary?,
        @JvmField val restingHeartRateBpm: Int?,
        @JvmField val sleepMinutes: Int?,
        @JvmField val sleepDetail: SleepSessionSummary?,
        @JvmField val sleepSessions: List<SleepSessionSummary>,
        @JvmField val hrvRmssdMs: Double?,
        @JvmField val oxygenSaturationPct: Double?,
        @JvmField val vo2MaxMlKgMin: Double?,
        @JvmField val weightKg: Double?,
        @JvmField val bodyFatPct: Double?,
        @JvmField val exerciseSessionsCount: Int?,
        @JvmField val hasAnyData: Boolean
    )

    data class DailyBaseTotals(
        @JvmField val steps: Long? = null,
        @JvmField val distanceMeters: Double? = null,
        @JvmField val activeCaloriesKcal: Double? = null,
        @JvmField val avgHeartRateBpm: Long? = null,
        @JvmField val minHeartRateBpm: Long? = null,
        @JvmField val maxHeartRateBpm: Long? = null
    )

    data class DailyHealthSummary(
        @JvmField val date: String,
        @JvmField val timezone: String,
        @JvmField val steps: Long?,
        @JvmField val distanceMeters: Double?,
        @JvmField val activeCaloriesKcal: Int?,
        @JvmField val avgHeartRateBpm: Int?,
        @JvmField val minHeartRateBpm: Int?,
        @JvmField val maxHeartRateBpm: Int?,
        @JvmField val restingHeartRateBpm: Int?,
        @JvmField val sleepMinutes: Int?,
        @JvmField val sleepAwakeMinutes: Int?,
        @JvmField val sleepAwakeInBedMinutes: Int?,
        @JvmField val sleepLightMinutes: Int?,
        @JvmField val sleepDeepMinutes: Int?,
        @JvmField val sleepRemMinutes: Int?,
        @JvmField val hrvRmssdMs: Double?,
        @JvmField val oxygenSaturationPct: Double?,
        @JvmField val vo2MaxMlKgMin: Double?,
        @JvmField val weightKg: Double?,
        @JvmField val bodyFatPct: Double?,
        @JvmField val hasAnyData: Boolean
    )

    data class RecordPage<T>(
        @JvmField val records: List<T>,
        @JvmField val nextPageToken: String?
    )

    data class PaginatedResult<T>(
        @JvmField val records: List<T>,
        @JvmField val pagesFetched: Int,
        @JvmField val truncated: Boolean
    )

    fun interface PageFetcher<T> {
        fun fetch(pageToken: String?): RecordPage<T>
    }

    /**
     * Traverses Health Connect record pages via `pageToken` until exhaustion, stopping safely
     * if a malformed provider repeats a token or exceeds `maxPages`.
     */
    inline fun <T> collectPages(
        maxPages: Int = MAX_READ_PAGES,
        fetchPage: (pageToken: String?) -> RecordPage<T>
    ): PaginatedResult<T> {
        val all = mutableListOf<T>()
        val seenTokens = HashSet<String>()
        val effectiveMaxPages = maxPages.coerceAtLeast(1)
        var token: String? = null
        var pagesFetched = 0
        var truncated = false

        while (true) {
            val page = fetchPage(token)
            all.addAll(page.records)
            pagesFetched += 1
            val next = page.nextPageToken?.takeIf { it.isNotBlank() } ?: break
            if (!seenTokens.add(next) || pagesFetched >= effectiveMaxPages) {
                truncated = true
                break
            }
            token = next
        }

        return PaginatedResult(records = all, pagesFetched = pagesFetched, truncated = truncated)
    }

    @JvmStatic
    fun <T> collectPagesBlocking(maxPages: Int, fetcher: PageFetcher<T>): PaginatedResult<T> {
        return collectPages(maxPages) { token -> fetcher.fetch(token) }
    }

    @JvmStatic
    fun isReadOnlyPermission(permission: String?): Boolean {
        if (permission.isNullOrBlank()) return false
        if (permission.contains(".WRITE_", ignoreCase = true)) return false
        return ALLOWED_READ_PERMISSIONS.contains(permission)
    }

    @JvmStatic
    fun allReadPermissions(): Set<String> = LinkedHashSet(ALLOWED_READ_PERMISSIONS)

    @JvmStatic
    fun permissionForMetric(metric: String): String? = PERMISSION_BY_METRIC[metric]

    @JvmStatic
    fun resolveRequestedMetrics(rawMetrics: List<String>?): List<String> {
        if (rawMetrics.isNullOrEmpty()) {
            return SUPPORTED_METRICS
        }
        val normalized = LinkedHashSet<String>()
        for (raw in rawMetrics) {
            val trimmed = raw.trim()
            if (PERMISSION_BY_METRIC.containsKey(trimmed)) {
                normalized.add(trimmed)
            }
        }
        return normalized.toList()
    }

    @JvmStatic
    fun permissionsForMetrics(metrics: List<String>): Set<String> {
        val result = LinkedHashSet<String>()
        for (metric in metrics) {
            val permission = PERMISSION_BY_METRIC[metric]
            if (permission != null && isReadOnlyPermission(permission)) {
                result.add(permission)
            }
        }
        return result
    }

    @JvmStatic
    fun classifyAvailability(sdkStatus: Int): AvailabilitySpec {
        return when (sdkStatus) {
            HealthConnectClient.SDK_AVAILABLE -> AvailabilitySpec(
                available = true,
                status = "available",
                reason = null
            )
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> AvailabilitySpec(
                available = false,
                status = "provider_update_required",
                reason = "Health Connect 需要安装或更新后才能读取健康数据"
            )
            else -> AvailabilitySpec(
                available = false,
                status = "unsupported",
                reason = "当前设备或系统版本不支持 Health Connect"
            )
        }
    }

    @JvmStatic
    fun evaluatePermissions(
        requestedMetrics: List<String>,
        grantedPermissions: Set<String>
    ): PermissionEvaluation {
        val validRequested = resolveRequestedMetrics(requestedMetrics)
        val safeGrantedPermissions = grantedPermissions.filter { isReadOnlyPermission(it) }.toSet()
        val granted = mutableListOf<String>()
        val denied = mutableListOf<String>()
        for (metric in validRequested) {
            val permission = PERMISSION_BY_METRIC[metric]
            if (permission != null && safeGrantedPermissions.contains(permission)) {
                granted.add(metric)
            } else {
                denied.add(metric)
            }
        }
        val status = when {
            granted.isEmpty() -> "denied"
            denied.isEmpty() -> "granted"
            else -> "partial"
        }
        return PermissionEvaluation(status = status, granted = granted, denied = denied)
    }

    @JvmStatic
    fun resolveWindow(
        startIso: String?,
        endIso: String?,
        now: Instant,
        maxWindowDays: Long = MAX_WINDOW_DAYS,
        defaultWindowDays: Long = DEFAULT_WINDOW_DAYS
    ): QueryWindow {
        val parsedEnd = parseOptionalInstant(endIso) ?: now
        val clampedEnd = if (parsedEnd.isAfter(now)) now else parsedEnd
        val defaultStart = clampedEnd.minus(Duration.ofDays(defaultWindowDays))
        val parsedStart = parseOptionalInstant(startIso) ?: defaultStart
        require(parsedStart.isBefore(clampedEnd)) { "startDate must be strictly before endDate" }
        val earliestAllowed = clampedEnd.minus(Duration.ofDays(maxWindowDays))
        val clampedStart = if (parsedStart.isBefore(earliestAllowed)) earliestAllowed else parsedStart
        return QueryWindow(start = clampedStart, end = clampedEnd)
    }

    @JvmStatic
    fun resolveTimezone(raw: String?): ZoneId {
        if (raw.isNullOrBlank()) return ZoneId.systemDefault()
        return try {
            ZoneId.of(raw.trim())
        } catch (ex: DateTimeException) {
            throw IllegalArgumentException("Invalid IANA timezone", ex)
        }
    }

    private fun parseOptionalInstant(raw: String?): Instant? {
        if (raw.isNullOrBlank()) return null
        return try {
            Instant.parse(raw.trim())
        } catch (ex: DateTimeParseException) {
            throw IllegalArgumentException("Invalid ISO-8601 timestamp", ex)
        }
    }

    @JvmStatic
    fun classifyExerciseType(exerciseType: Int): String {
        return when (exerciseType) {
            ExerciseSessionRecord.EXERCISE_TYPE_RUNNING -> "running"
            ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL -> "running_treadmill"
            ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> "walking"
            ExerciseSessionRecord.EXERCISE_TYPE_HIKING -> "hiking"
            ExerciseSessionRecord.EXERCISE_TYPE_OTHER_WORKOUT -> "other"
            else -> "excluded"
        }
    }

    data class ExerciseSessionSourceInput(
        @JvmField val startTime: Instant,
        @JvmField val endTime: Instant,
        @JvmField val exerciseType: Int,
        @JvmField val title: String?,
        @JvmField val dataOriginPackage: String
    )

    data class RawIntervalAggregate(
        @JvmField val distanceMeters: Double? = null,
        @JvmField val activeCaloriesKcal: Double? = null,
        @JvmField val steps: Long? = null,
        @JvmField val avgHeartRateBpm: Long? = null,
        @JvmField val maxHeartRateBpm: Long? = null
    )

    data class NormalizedIntervalMetrics(
        @JvmField val distanceMeters: Double? = null,
        @JvmField val activeCaloriesKcal: Int? = null,
        @JvmField val steps: Long? = null,
        @JvmField val avgHeartRateBpm: Int? = null,
        @JvmField val maxHeartRateBpm: Int? = null
    ) {
        val hasAny: Boolean
            get() = distanceMeters != null ||
                activeCaloriesKcal != null ||
                steps != null ||
                avgHeartRateBpm != null ||
                maxHeartRateBpm != null
    }

    data class ResolvedExerciseSession(
        @JvmField val startTime: Instant,
        @JvmField val endTime: Instant,
        @JvmField val exerciseType: String,
        @JvmField val title: String?,
        @JvmField val metrics: NormalizedIntervalMetrics
    )

    @JvmStatic
    fun normalizeIntervalMetrics(raw: RawIntervalAggregate, grantedSet: Set<String>): NormalizedIntervalMetrics {
        val dist = if ("distance" in grantedSet) {
            raw.distanceMeters
                ?.takeIf { it.isFinite() && it > 0.0 }
                ?.let { (it * 10.0).roundToLong() / 10.0 }
        } else null
        val cal = if ("active_calories" in grantedSet) {
            raw.activeCaloriesKcal
                ?.takeIf { it.isFinite() && it > 0.0 }
                ?.roundToInt()
        } else null
        val steps = if ("steps" in grantedSet) {
            raw.steps?.takeIf { it > 0L }
        } else null
        val avgHr = if ("heart_rate" in grantedSet) {
            raw.avgHeartRateBpm?.takeIf { it in 20L..260L }?.toInt()
        } else null
        val maxHr = if ("heart_rate" in grantedSet) {
            raw.maxHeartRateBpm?.takeIf { it in 20L..260L }?.toInt()
        } else null
        return NormalizedIntervalMetrics(dist, cal, steps, avgHr, maxHr)
    }

    /**
     * Builds an [AggregateRequest] for activity interval metrics.
     *
     * When [dataOriginPackage] is non-null, strictly scopes aggregation to that single
     * [DataOrigin] so another overlapping app cannot contribute values to a named exercise session.
     * Pass `null` ONLY for explicit cross-source activity-window fallback candidates.
     */
    @JvmStatic
    fun buildActivityAggregateRequest(
        range: TimeRangeFilter,
        grantedSet: Set<String>,
        dataOriginPackage: String?
    ): AggregateRequest? {
        val metrics = buildSet {
            if ("distance" in grantedSet) add(DistanceRecord.DISTANCE_TOTAL)
            if ("active_calories" in grantedSet) add(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)
            if ("steps" in grantedSet) add(StepsRecord.COUNT_TOTAL)
            if ("heart_rate" in grantedSet) {
                add(HeartRateRecord.BPM_AVG)
                add(HeartRateRecord.BPM_MAX)
            }
        }
        if (metrics.isEmpty()) return null
        val filter = if (dataOriginPackage != null) {
            val trimmed = dataOriginPackage.trim()
            if (trimmed.isEmpty()) return null
            setOf(DataOrigin(trimmed))
        } else {
            emptySet()
        }
        return AggregateRequest(
            metrics = metrics,
            timeRangeFilter = range,
            dataOriginFilter = filter
        )
    }

    /**
     * Resolves exercise session candidates with strictly per-session origin-filtered aggregation.
     * If the selected session's origin lacks samples or permissions for a metric, that field stays
     * null instead of pulling data from a different overlapping source.
     */
    suspend fun resolveExerciseSessionCandidates(
        sessions: List<ExerciseSessionSourceInput>,
        grantedSet: Set<String>,
        aggregateProvider: suspend (AggregateRequest) -> RawIntervalAggregate
    ): List<ResolvedExerciseSession> {
        val out = mutableListOf<ResolvedExerciseSession>()
        val sorted = sessions
            .sortedByDescending { it.startTime }
            .take(MAX_EXERCISE_SESSIONS_IN_WINDOW)
        for (rec in sorted) {
            val kind = classifyExerciseType(rec.exerciseType)
            if (kind == "excluded") continue
            val req = buildActivityAggregateRequest(
                range = TimeRangeFilter.between(rec.startTime, rec.endTime),
                grantedSet = grantedSet,
                dataOriginPackage = rec.dataOriginPackage
            )
            val metrics = if (req != null) {
                normalizeIntervalMetrics(aggregateProvider(req), grantedSet)
            } else {
                NormalizedIntervalMetrics()
            }
            out.add(
                ResolvedExerciseSession(
                    startTime = rec.startTime,
                    endTime = rec.endTime,
                    exerciseType = kind,
                    title = rec.title?.trim()?.takeIf { it.isNotEmpty() }?.take(120),
                    metrics = metrics
                )
            )
        }
        return out
    }

    /**
     * Parses a SleepSessionRecord into bedtime/wake, total sleep duration, stage breakdown
     * (awake, awake-in-bed, light, deep, REM), and sleep efficiency.
     *
     * Stage intervals are clamped to the parent session bounds so malformed provider ranges
     * cannot produce negative durations or >100% efficiency.
     */
    @JvmStatic
    fun summarizeSleepSession(input: SleepSessionInput): SleepSessionSummary? {
        val spanSeconds = Duration.between(input.startTime, input.endTime).seconds
        if (spanSeconds <= 0L) return null
        val inBedMinutes = (spanSeconds / 60.0).roundToInt().coerceAtLeast(1)

        var awakeSec = 0L
        var awakeInBedSec = 0L
        var outOfBedSec = 0L
        var lightSec = 0L
        var deepSec = 0L
        var remSec = 0L
        var sleepingGenericSec = 0L
        var recognizedStageCount = 0

        for (stage in input.stages) {
            val sStart = if (stage.startTime.isBefore(input.startTime)) input.startTime else stage.startTime
            val sEnd = if (stage.endTime.isAfter(input.endTime)) input.endTime else stage.endTime
            val sec = Duration.between(sStart, sEnd).seconds
            if (sec <= 0L) continue
            when (stage.stage) {
                SleepSessionRecord.STAGE_TYPE_AWAKE -> {
                    awakeSec += sec
                    recognizedStageCount += 1
                }
                SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED -> {
                    awakeInBedSec += sec
                    recognizedStageCount += 1
                }
                SleepSessionRecord.STAGE_TYPE_OUT_OF_BED -> {
                    outOfBedSec += sec
                    recognizedStageCount += 1
                }
                SleepSessionRecord.STAGE_TYPE_LIGHT -> {
                    lightSec += sec
                    recognizedStageCount += 1
                }
                SleepSessionRecord.STAGE_TYPE_DEEP -> {
                    deepSec += sec
                    recognizedStageCount += 1
                }
                SleepSessionRecord.STAGE_TYPE_REM -> {
                    remSec += sec
                    recognizedStageCount += 1
                }
                SleepSessionRecord.STAGE_TYPE_SLEEPING -> {
                    sleepingGenericSec += sec
                    recognizedStageCount += 1
                }
            }
        }

        val hasDetailedStages = (awakeSec + awakeInBedSec + lightSec + deepSec + remSec) > 0L
        val hasStages = recognizedStageCount > 0 && hasDetailedStages

        val awakeMin = (awakeSec / 60.0).roundToInt()
        val awakeInBedMin = (awakeInBedSec / 60.0).roundToInt()
        val lightMin = (lightSec / 60.0).roundToInt()
        val deepMin = (deepSec / 60.0).roundToInt()
        val remMin = (remSec / 60.0).roundToInt()

        val asleepSec = when {
            (lightSec + deepSec + remSec + sleepingGenericSec) > 0L ->
                (lightSec + deepSec + remSec + sleepingGenericSec).coerceAtMost(spanSeconds)
            hasDetailedStages ->
                (spanSeconds - awakeSec - awakeInBedSec - outOfBedSec).coerceAtLeast(0L)
            else -> spanSeconds
        }
        val totalSleepMinutes = (asleepSec / 60.0).roundToInt().coerceIn(0, inBedMinutes)

        val efficiencyPct = if (hasStages && spanSeconds > 0L) {
            val rawPct = (asleepSec.toDouble() / spanSeconds.toDouble()) * 100.0
            ((rawPct.coerceIn(0.0, 100.0)) * 10.0).roundToLong() / 10.0
        } else {
            null
        }

        return SleepSessionSummary(
            bedtimeIso = input.startTime.toString(),
            wakeTimeIso = input.endTime.toString(),
            inBedMinutes = inBedMinutes,
            totalSleepMinutes = totalSleepMinutes,
            efficiencyPct = efficiencyPct,
            hasStages = hasStages,
            stages = SleepStageBreakdown(
                awakeMinutes = awakeMin,
                awakeInBedMinutes = awakeInBedMin,
                lightMinutes = lightMin,
                deepMinutes = deepMin,
                remMinutes = remMin
            )
        )
    }

    const val SUBSTANTIAL_SLEEP_OVERLAP_RATIO = 0.5
    const val MIN_REMAINDER_SLEEP_SECONDS = 60L

    private fun subtractIntervals(
        start: Instant,
        end: Instant,
        blocked: List<Pair<Instant, Instant>>
    ): List<Pair<Instant, Instant>> {
        var segments = listOf(start to end)
        for ((bStart, bEnd) in blocked) {
            val next = mutableListOf<Pair<Instant, Instant>>()
            for ((sStart, sEnd) in segments) {
                if (!sStart.isBefore(bEnd) || !bStart.isBefore(sEnd)) {
                    next.add(sStart to sEnd)
                } else {
                    if (sStart.isBefore(bStart)) next.add(sStart to bStart)
                    if (bEnd.isBefore(sEnd)) next.add(bEnd to sEnd)
                }
            }
            segments = next
            if (segments.isEmpty()) break
        }
        return segments
    }

    private fun trimSessionToInterval(
        input: SleepSessionInput,
        segStart: Instant,
        segEnd: Instant
    ): SleepSessionInput {
        val clampedStages = input.stages.mapNotNull { st ->
            val stStart = if (st.startTime.isBefore(segStart)) segStart else st.startTime
            val stEnd = if (st.endTime.isAfter(segEnd)) segEnd else st.endTime
            if (stEnd.isAfter(stStart)) {
                SleepStageInput(stStart, stEnd, st.stage)
            } else {
                null
            }
        }
        return SleepSessionInput(
            startTime = segStart,
            endTime = segEnd,
            stages = clampedStages,
            sourcePackage = input.sourcePackage
        )
    }

    /**
     * Resolves overlapping sleep sessions (e.g., the same night synced from two Health Connect
     * data sources) into a deterministic set of non-overlapping sessions so daily sleep and stage
     * totals are never double-counted, while preserving unique non-overlapping tail/nap intervals
     * on minor boundary overlaps.
     *
     * Rules:
     * 1. Priority order: sessions with detailed stage records > longer span > later wake time >
     *    earlier start time > source package.
     * 2. Substantial duplicate check: a candidate is dropped as a duplicate of the same sleep
     *    episode when >= 50% of its span is already covered by kept sessions, OR when it comes
     *    from a different source package and overlaps a kept session by >= 50% of the shorter
     *    span while not substantially longer than that kept session (<= 1.25x).
     * 3. Minor/partial overlap: when a candidate overlaps kept sessions below the duplicate
     *    threshold (e.g., 1 minute boundary overlap between an 8h night and a 61m follow-up sleep),
     *    kept intervals are subtracted and any unique remainder >= 60s is preserved with its stages
     *    clamped to the unique interval.
     * 4. Disjoint sessions (such as an overnight sleep plus an afternoon nap) are kept intact.
     */
    @JvmStatic
    fun deduplicateSleepSessions(sessions: List<SleepSessionInput>): List<SleepSessionInput> {
        data class Candidate(
            val input: SleepSessionInput,
            val summary: SleepSessionSummary,
            val spanSeconds: Long
        )

        val candidates = sessions
            .mapNotNull { input ->
                val spanSeconds = Duration.between(input.startTime, input.endTime).seconds
                if (spanSeconds <= 0L) return@mapNotNull null
                val summary = summarizeSleepSession(input) ?: return@mapNotNull null
                Candidate(input, summary, spanSeconds)
            }
            .sortedWith(
                compareByDescending<Candidate> { it.summary.hasStages }
                    .thenByDescending { it.spanSeconds }
                    .thenByDescending { it.input.endTime }
                    .thenBy { it.input.startTime }
                    .thenBy { it.input.sourcePackage ?: "" }
            )

        val kept = mutableListOf<SleepSessionInput>()
        for (candidate in candidates) {
            val cStart = candidate.input.startTime
            val cEnd = candidate.input.endTime
            val overlapping = kept.filter { existing ->
                cStart.isBefore(existing.endTime) && existing.startTime.isBefore(cEnd)
            }
            if (overlapping.isEmpty()) {
                kept.add(candidate.input)
                continue
            }

            val remainders = subtractIntervals(cStart, cEnd, overlapping.map { it.startTime to it.endTime })
            val remainingSec = remainders.sumOf { (s, e) -> Duration.between(s, e).seconds }
            val coveredSec = (candidate.spanSeconds - remainingSec).coerceAtLeast(0L)
            val coveredRatio = coveredSec.toDouble() / candidate.spanSeconds.toDouble()

            val isCrossSourceDuplicate = overlapping.any { existing ->
                val differentSource = candidate.input.sourcePackage != null &&
                    existing.sourcePackage != null &&
                    candidate.input.sourcePackage != existing.sourcePackage
                if (!differentSource) return@any false
                val overlapStart = if (cStart.isAfter(existing.startTime)) cStart else existing.startTime
                val overlapEnd = if (cEnd.isBefore(existing.endTime)) cEnd else existing.endTime
                val overlapSec = Duration.between(overlapStart, overlapEnd).seconds.coerceAtLeast(0L)
                val existingSpan = Duration.between(existing.startTime, existing.endTime).seconds.coerceAtLeast(1L)
                val shorterSpan = minOf(candidate.spanSeconds, existingSpan)
                val shorterRatio = overlapSec.toDouble() / shorterSpan.toDouble()
                shorterRatio >= SUBSTANTIAL_SLEEP_OVERLAP_RATIO &&
                    candidate.spanSeconds.toDouble() <= existingSpan.toDouble() * 1.25
            }

            if (coveredRatio >= SUBSTANTIAL_SLEEP_OVERLAP_RATIO || isCrossSourceDuplicate) {
                continue
            }

            for ((segStart, segEnd) in remainders) {
                if (Duration.between(segStart, segEnd).seconds >= MIN_REMAINDER_SLEEP_SECONDS) {
                    kept.add(trimSessionToInterval(candidate.input, segStart, segEnd))
                }
            }
        }
        return kept.sortedByDescending { it.endTime }
    }

    private fun round1(value: Double): Double = (value * 10.0).roundToLong() / 10.0

    private fun round2(value: Double): Double = (value * 100.0).roundToLong() / 100.0

    private fun averageValid(values: List<Double>?, min: Double, max: Double): Double? {
        val valid = values?.filter { it.isFinite() && it in min..max } ?: emptyList()
        if (valid.isEmpty()) return null
        return round1(valid.average())
    }

    private fun latestValid(values: List<TimestampedValue>?, min: Double, max: Double): Double? {
        val latest = values
            ?.filter { it.value.isFinite() && it.value in min..max }
            ?.maxByOrNull { it.time }
            ?: return null
        return round1(latest.value)
    }

    @JvmStatic
    @JvmOverloads
    fun aggregateSummary(
        steps: Long?,
        distanceMeters: Double?,
        activeCaloriesKcal: Double?,
        heartRateSamplesBpm: List<Long>?,
        restingHeartRateSamplesBpm: List<Long>?,
        sleepDurationsSeconds: List<Long>?,
        sleepSessionInputs: List<SleepSessionInput>? = null,
        hrvSamplesMs: List<Double>? = null,
        oxygenSaturationSamplesPct: List<Double>? = null,
        vo2MaxSamples: List<TimestampedValue>? = null,
        weightSamplesKg: List<TimestampedValue>? = null,
        bodyFatSamplesPct: List<TimestampedValue>? = null,
        exerciseSessionsCount: Int? = null
    ): SummaryResult {
        val cleanSteps = steps?.takeIf { it > 0L }
        val cleanDistance = distanceMeters
            ?.takeIf { it.isFinite() && it > 0.0 }
            ?.let { round1(it) }
        val cleanCalories = activeCaloriesKcal
            ?.takeIf { it.isFinite() && it > 0.0 }
            ?.roundToInt()

        val validHr = heartRateSamplesBpm?.filter { it in 20L..260L } ?: emptyList()
        val hrSummary = if (validHr.isNotEmpty()) {
            HeartRateSummary(
                avgBpm = validHr.average().roundToInt(),
                minBpm = validHr.min().toInt(),
                maxBpm = validHr.max().toInt(),
                sampleCount = validHr.size
            )
        } else {
            null
        }

        val validResting = restingHeartRateSamplesBpm?.filter { it in 20L..220L } ?: emptyList()
        val restingAvg = if (validResting.isNotEmpty()) validResting.average().roundToInt() else null

        val parsedSessions = deduplicateSleepSessions(sleepSessionInputs ?: emptyList())
            .mapNotNull { summarizeSleepSession(it) }
        val sleepDetail = parsedSessions.firstOrNull()

        val totalSleepMinutesFromSessions = if (parsedSessions.isNotEmpty()) {
            parsedSessions.sumOf { it.totalSleepMinutes }.takeIf { it > 0 }
        } else {
            null
        }
        val totalSleepSecondsLegacy = sleepDurationsSeconds?.filter { it > 0L }?.sum() ?: 0L
        val cleanSleepMinutes = totalSleepMinutesFromSessions
            ?: if (totalSleepSecondsLegacy > 0L) (totalSleepSecondsLegacy / 60.0).roundToInt() else null

        val cleanHrv = averageValid(hrvSamplesMs, 1.0, 500.0)
        val cleanSpo2 = averageValid(oxygenSaturationSamplesPct, 50.0, 100.0)
        val cleanVo2 = latestValid(vo2MaxSamples, 10.0, 120.0)
        val cleanWeight = latestValid(weightSamplesKg, 20.0, 300.0)
        val cleanBodyFat = latestValid(bodyFatSamplesPct, 1.0, 80.0)
        val cleanExerciseCount = exerciseSessionsCount?.takeIf { it > 0 }

        val hasAny = cleanSteps != null ||
            cleanDistance != null ||
            cleanCalories != null ||
            hrSummary != null ||
            restingAvg != null ||
            cleanSleepMinutes != null ||
            sleepDetail != null ||
            cleanHrv != null ||
            cleanSpo2 != null ||
            cleanVo2 != null ||
            cleanWeight != null ||
            cleanBodyFat != null ||
            cleanExerciseCount != null

        return SummaryResult(
            steps = cleanSteps,
            distanceMeters = cleanDistance,
            activeCaloriesKcal = cleanCalories,
            heartRate = hrSummary,
            restingHeartRateBpm = restingAvg,
            sleepMinutes = cleanSleepMinutes,
            sleepDetail = sleepDetail,
            sleepSessions = parsedSessions.take(7),
            hrvRmssdMs = cleanHrv,
            oxygenSaturationPct = cleanSpo2,
            vo2MaxMlKgMin = cleanVo2,
            weightKg = cleanWeight,
            bodyFatPct = cleanBodyFat,
            exerciseSessionsCount = cleanExerciseCount,
            hasAnyData = hasAny
        )
    }

    /**
     * Produces per-local-day aggregated summaries over [dates] in [zoneId].
     * Sleep sessions are attributed to their wake-up local date (standard morning recovery bucket);
     * instantaneous/point metrics are attributed to their timestamp's local date.
     */
    @JvmStatic
    fun buildDailyAggregates(
        dates: List<LocalDate>,
        zoneId: ZoneId,
        baseTotalsByDate: Map<LocalDate, DailyBaseTotals>,
        restingHrRecords: List<TimestampedValue>,
        sleepSessions: List<SleepSessionInput>,
        hrvRecords: List<TimestampedValue>,
        spo2Records: List<TimestampedValue>,
        vo2MaxRecords: List<TimestampedValue>,
        weightRecords: List<TimestampedValue>,
        bodyFatRecords: List<TimestampedValue>
    ): List<DailyHealthSummary> {
        val restingByDate = restingHrRecords
            .filter { it.value.isFinite() && it.value in 20.0..220.0 }
            .groupBy { it.time.atZone(zoneId).toLocalDate() }
        // Deduplicate overlapping multi-source sleep sessions before bucketing to wake-up calendar date.
        val sleepByDate = deduplicateSleepSessions(sleepSessions)
            .groupBy { it.endTime.atZone(zoneId).toLocalDate() }
        val hrvByDate = hrvRecords
            .filter { it.value.isFinite() && it.value in 1.0..500.0 }
            .groupBy { it.time.atZone(zoneId).toLocalDate() }
        val spo2ByDate = spo2Records
            .filter { it.value.isFinite() && it.value in 50.0..100.0 }
            .groupBy { it.time.atZone(zoneId).toLocalDate() }
        val vo2ByDate = vo2MaxRecords
            .filter { it.value.isFinite() && it.value in 10.0..120.0 }
            .groupBy { it.time.atZone(zoneId).toLocalDate() }
        val weightByDate = weightRecords
            .filter { it.value.isFinite() && it.value in 20.0..300.0 }
            .groupBy { it.time.atZone(zoneId).toLocalDate() }
        val bodyFatByDate = bodyFatRecords
            .filter { it.value.isFinite() && it.value in 1.0..80.0 }
            .groupBy { it.time.atZone(zoneId).toLocalDate() }

        val tzName = zoneId.id
        return dates.mapNotNull { day ->
            val base = baseTotalsByDate[day]
            val steps = base?.steps?.takeIf { it > 0L }
            val distance = base?.distanceMeters?.takeIf { it.isFinite() && it > 0.0 }?.let { round1(it) }
            val calories = base?.activeCaloriesKcal?.takeIf { it.isFinite() && it > 0.0 }?.roundToInt()

            var avgHr = base?.avgHeartRateBpm?.takeIf { it in 20L..260L }?.toInt()
            var minHr = base?.minHeartRateBpm?.takeIf { it in 20L..260L }?.toInt()
            var maxHr = base?.maxHeartRateBpm?.takeIf { it in 20L..260L }?.toInt()
            if (minHr != null && avgHr != null && minHr > avgHr) minHr = avgHr
            if (maxHr != null && avgHr != null && maxHr < avgHr) maxHr = avgHr
            if (minHr != null && maxHr != null && minHr > maxHr) {
                minHr = null
                maxHr = null
            }

            val resting = restingByDate[day]?.map { it.value }?.takeIf { it.isNotEmpty() }?.average()?.roundToInt()

            val daySleep = sleepByDate[day]?.mapNotNull { summarizeSleepSession(it) } ?: emptyList()
            val sleepTotal = daySleep.sumOf { it.totalSleepMinutes }.takeIf { it > 0 }?.coerceAtMost(1440)
            val hasStageData = daySleep.any { it.hasStages }
            val sleepAwake = if (hasStageData) daySleep.sumOf { it.stages.awakeMinutes }.coerceAtMost(1440) else null
            val sleepAwakeInBed = if (hasStageData) daySleep.sumOf { it.stages.awakeInBedMinutes }.coerceAtMost(1440) else null
            val sleepLight = if (hasStageData) daySleep.sumOf { it.stages.lightMinutes }.coerceAtMost(1440) else null
            val sleepDeep = if (hasStageData) daySleep.sumOf { it.stages.deepMinutes }.coerceAtMost(1440) else null
            val sleepRem = if (hasStageData) daySleep.sumOf { it.stages.remMinutes }.coerceAtMost(1440) else null

            val hrv = hrvByDate[day]?.map { it.value }?.takeIf { it.isNotEmpty() }?.average()?.let { round2(it) }
            val spo2 = spo2ByDate[day]?.map { it.value }?.takeIf { it.isNotEmpty() }?.average()?.let { round2(it) }
            val vo2 = vo2ByDate[day]?.maxByOrNull { it.time }?.value?.let { round2(it) }
            val weight = weightByDate[day]?.maxByOrNull { it.time }?.value?.let { round2(it) }
            val bodyFat = bodyFatByDate[day]?.maxByOrNull { it.time }?.value?.let { round2(it) }

            val hasAny = steps != null ||
                distance != null ||
                calories != null ||
                avgHr != null ||
                minHr != null ||
                maxHr != null ||
                resting != null ||
                sleepTotal != null ||
                hrv != null ||
                spo2 != null ||
                vo2 != null ||
                weight != null ||
                bodyFat != null

            if (!hasAny) {
                null
            } else {
                DailyHealthSummary(
                    date = day.toString(),
                    timezone = tzName,
                    steps = steps,
                    distanceMeters = distance,
                    activeCaloriesKcal = calories,
                    avgHeartRateBpm = avgHr,
                    minHeartRateBpm = minHr,
                    maxHeartRateBpm = maxHr,
                    restingHeartRateBpm = resting,
                    sleepMinutes = sleepTotal,
                    sleepAwakeMinutes = sleepAwake,
                    sleepAwakeInBedMinutes = sleepAwakeInBed,
                    sleepLightMinutes = sleepLight,
                    sleepDeepMinutes = sleepDeep,
                    sleepRemMinutes = sleepRem,
                    hrvRmssdMs = hrv,
                    oxygenSaturationPct = spo2,
                    vo2MaxMlKgMin = vo2,
                    weightKg = weight,
                    bodyFatPct = bodyFat,
                    hasAnyData = true
                )
            }
        }
    }
}
