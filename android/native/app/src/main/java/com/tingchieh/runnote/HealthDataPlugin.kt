package com.tingchieh.runnote

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.result.ActivityResultLauncher
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.Vo2MaxRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.getcapacitor.JSArray
import com.getcapacitor.JSObject
import com.getcapacitor.Logger
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.CapacitorPlugin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.reflect.KClass

/**
 * Strictly read-only Android Health Connect bridge exposed as the platform-neutral `HealthData`
 * Capacitor plugin (future iOS HealthKit implements the same plugin contract).
 *
 * All reads execute strictly in the foreground on user/UI action; zero write permissions,
 * zero background reads, zero exercise route reads, and zero raw value logging.
 */
@CapacitorPlugin(name = "HealthData")
class HealthDataPlugin : Plugin() {

    private val pluginScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var permissionLauncher: ActivityResultLauncher<Set<String>>? = null

    @Volatile
    private var pendingPermissionCall: PluginCall? = null

    @Volatile
    private var pendingRequestedMetrics: List<String> = HealthConnectPolicy.SUPPORTED_METRICS

    override fun load() {
        super.load()
        val host = activity ?: return
        val contract = PermissionController.createRequestPermissionResultContract()
        permissionLauncher = host.registerForActivityResult(contract) { granted ->
            val call = pendingPermissionCall
            val requested = pendingRequestedMetrics
            pendingPermissionCall = null
            if (call == null) return@registerForActivityResult
            val eval = HealthConnectPolicy.evaluatePermissions(requested, granted)
            call.resolve(buildPermissionPayload(eval))
        }
    }

    override fun handleOnDestroy() {
        pendingPermissionCall = null
        pluginScope.cancel()
        super.handleOnDestroy()
    }

    @PluginMethod
    fun getAvailability(call: PluginCall) {
        val status = inspectSdkStatus()
        val spec = HealthConnectPolicy.classifyAvailability(status)
        val payload = JSObject().apply {
            put("available", spec.available)
            put("status", spec.status)
            put("platform", "android")
            put("providerPackage", HealthConnectPolicy.PROVIDER_PACKAGE_NAME)
            put("readOnly", true)
            put("supportedMetrics", toJsArray(HealthConnectPolicy.SUPPORTED_METRICS))
            if (spec.reason != null) {
                put("reason", spec.reason)
            }
        }
        call.resolve(payload)
    }

    @PluginMethod
    override fun checkPermissions(call: PluginCall) {
        val spec = HealthConnectPolicy.classifyAvailability(inspectSdkStatus())
        if (!spec.available) {
            call.resolve(
                JSObject().apply {
                    put("status", "unsupported")
                    put("granted", JSArray())
                    put("denied", toJsArray(parseRequestedMetrics(call)))
                    put("readOnly", true)
                }
            )
            return
        }
        val requested = parseRequestedMetrics(call)
        val client = createClientOrNull()
        if (client == null) {
            call.reject("Health Connect 客户端不可用", "UNAVAILABLE")
            return
        }
        pluginScope.launch {
            try {
                val granted = client.permissionController.getGrantedPermissions()
                val eval = HealthConnectPolicy.evaluatePermissions(requested, granted)
                call.resolve(buildPermissionPayload(eval))
            } catch (ex: Exception) {
                Logger.warn("RunNoteHealth", "Failed to check Health Connect permissions: ${ex.javaClass.simpleName}")
                call.reject("无法检查健康数据权限", "PERMISSION_CHECK_FAILED")
            }
        }
    }

    @PluginMethod
    override fun requestPermissions(call: PluginCall) {
        val spec = HealthConnectPolicy.classifyAvailability(inspectSdkStatus())
        if (!spec.available) {
            call.resolve(
                JSObject().apply {
                    put("status", "unsupported")
                    put("granted", JSArray())
                    put("denied", toJsArray(parseRequestedMetrics(call)))
                    put("readOnly", true)
                }
            )
            return
        }
        if (pendingPermissionCall != null) {
            call.reject("已有正在进行的健康数据授权请求", "REQUEST_IN_PROGRESS")
            return
        }
        val requested = parseRequestedMetrics(call)
        val permissions = HealthConnectPolicy.permissionsForMetrics(requested)
        if (permissions.isEmpty()) {
            call.reject("未选择有效的只读健康指标", "INVALID_METRICS")
            return
        }
        val launcher = permissionLauncher
        if (launcher == null) {
            call.reject("当前页面无法发起健康权限授权", "LAUNCHER_UNAVAILABLE")
            return
        }
        pendingPermissionCall = call
        pendingRequestedMetrics = requested
        activity?.runOnUiThread {
            try {
                launcher.launch(permissions)
            } catch (ex: Exception) {
                pendingPermissionCall = null
                Logger.warn("RunNoteHealth", "Failed to launch Health Connect permission sheet: ${ex.javaClass.simpleName}")
                call.reject("无法打开 Health Connect 授权页面", "PERMISSION_LAUNCH_FAILED")
            }
        } ?: run {
            pendingPermissionCall = null
            call.reject("当前页面不可用", "ACTIVITY_UNAVAILABLE")
        }
    }

    @PluginMethod
    fun readSummary(call: PluginCall) {
        val spec = HealthConnectPolicy.classifyAvailability(inspectSdkStatus())
        if (!spec.available) {
            call.resolve(
                JSObject().apply {
                    put("status", "unsupported")
                    put("readOnly", true)
                    put("grantedMetrics", JSArray())
                }
            )
            return
        }
        val requested = parseRequestedMetrics(call)
        val window = try {
            HealthConnectPolicy.resolveWindow(
                call.getString("startDate"),
                call.getString("endDate"),
                Instant.now()
            )
        } catch (_: IllegalArgumentException) {
            call.reject("查询时间范围无效", "INVALID_WINDOW")
            return
        }
        val client = createClientOrNull()
        if (client == null) {
            call.reject("Health Connect 客户端不可用", "UNAVAILABLE")
            return
        }
        pluginScope.launch {
            try {
                val grantedPerms = client.permissionController.getGrantedPermissions()
                val eval = HealthConnectPolicy.evaluatePermissions(requested, grantedPerms)
                if (eval.granted.isEmpty()) {
                    call.resolve(
                        JSObject().apply {
                            put("status", "denied")
                            put("windowStart", window.start.toString())
                            put("windowEnd", window.end.toString())
                            put("grantedMetrics", JSArray())
                            put("readOnly", true)
                        }
                    )
                    return@launch
                }

                val range = TimeRangeFilter.between(window.start, window.end)
                val grantedSet = eval.granted.toSet()

                var stepsTotal: Long? = null
                var distanceTotal: Double? = null
                var caloriesTotal: Double? = null
                val aggregateMetrics = buildSet {
                    if ("steps" in grantedSet) add(StepsRecord.COUNT_TOTAL)
                    if ("distance" in grantedSet) add(DistanceRecord.DISTANCE_TOTAL)
                    if ("active_calories" in grantedSet) add(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)
                }
                if (aggregateMetrics.isNotEmpty()) {
                    val agg = client.aggregate(AggregateRequest(aggregateMetrics, range))
                    if ("steps" in grantedSet) stepsTotal = agg[StepsRecord.COUNT_TOTAL]
                    if ("distance" in grantedSet) distanceTotal = agg[DistanceRecord.DISTANCE_TOTAL]?.inMeters
                    if ("active_calories" in grantedSet) {
                        caloriesTotal = agg[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories
                    }
                }

                val hrSamples = if ("heart_rate" in grantedSet) {
                    val result = readAllRecords(client, HeartRateRecord::class, range)
                    if (result.truncated) {
                        Logger.warn("RunNoteHealth", "HeartRateRecord pagination reached page limit")
                    }
                    result.records.flatMap { rec -> rec.samples.map { it.beatsPerMinute } }
                } else {
                    null
                }

                val restingSamples = if ("resting_heart_rate" in grantedSet) {
                    val result = readAllRecords(client, RestingHeartRateRecord::class, range)
                    if (result.truncated) {
                        Logger.warn("RunNoteHealth", "RestingHeartRateRecord pagination reached page limit")
                    }
                    result.records.map { it.beatsPerMinute }
                } else {
                    null
                }

                val sleepInputs = if ("sleep" in grantedSet) {
                    val result = readAllRecords(client, SleepSessionRecord::class, range)
                    if (result.truncated) {
                        Logger.warn("RunNoteHealth", "SleepSessionRecord pagination reached page limit")
                    }
                    result.records.map { rec ->
                        HealthConnectPolicy.SleepSessionInput(
                            startTime = rec.startTime,
                            endTime = rec.endTime,
                            stages = rec.stages.map { stage ->
                                HealthConnectPolicy.SleepStageInput(
                                    startTime = stage.startTime,
                                    endTime = stage.endTime,
                                    stage = stage.stage
                                )
                            },
                            sourcePackage = rec.metadata.dataOrigin.packageName
                        )
                    }
                } else {
                    null
                }

                val hrvSamples = if ("heart_rate_variability" in grantedSet) {
                    val result = readAllRecords(client, HeartRateVariabilityRmssdRecord::class, range)
                    if (result.truncated) {
                        Logger.warn("RunNoteHealth", "HeartRateVariabilityRmssdRecord pagination reached page limit")
                    }
                    result.records.map { it.heartRateVariabilityMillis }
                } else {
                    null
                }

                val spo2Samples = if ("oxygen_saturation" in grantedSet) {
                    val result = readAllRecords(client, OxygenSaturationRecord::class, range)
                    if (result.truncated) {
                        Logger.warn("RunNoteHealth", "OxygenSaturationRecord pagination reached page limit")
                    }
                    result.records.map { it.percentage.value }
                } else {
                    null
                }

                val vo2Samples = if ("vo2_max" in grantedSet) {
                    val result = readAllRecords(client, Vo2MaxRecord::class, range)
                    if (result.truncated) {
                        Logger.warn("RunNoteHealth", "Vo2MaxRecord pagination reached page limit")
                    }
                    result.records.map { HealthConnectPolicy.TimestampedValue(it.time, it.vo2MillilitersPerMinuteKilogram) }
                } else {
                    null
                }

                val weightSamples = if ("weight" in grantedSet) {
                    val result = readAllRecords(client, WeightRecord::class, range)
                    if (result.truncated) {
                        Logger.warn("RunNoteHealth", "WeightRecord pagination reached page limit")
                    }
                    result.records.map { HealthConnectPolicy.TimestampedValue(it.time, it.weight.inKilograms) }
                } else {
                    null
                }

                val bodyFatSamples = if ("body_fat" in grantedSet) {
                    val result = readAllRecords(client, BodyFatRecord::class, range)
                    if (result.truncated) {
                        Logger.warn("RunNoteHealth", "BodyFatRecord pagination reached page limit")
                    }
                    result.records.map { HealthConnectPolicy.TimestampedValue(it.time, it.percentage.value) }
                } else {
                    null
                }

                val exerciseCount = if ("exercise_sessions" in grantedSet) {
                    val result = readAllRecords(client, ExerciseSessionRecord::class, range)
                    if (result.truncated) {
                        Logger.warn("RunNoteHealth", "ExerciseSessionRecord pagination reached page limit")
                    }
                    result.records.size
                } else {
                    null
                }

                val summary = HealthConnectPolicy.aggregateSummary(
                    steps = stepsTotal,
                    distanceMeters = distanceTotal,
                    activeCaloriesKcal = caloriesTotal,
                    heartRateSamplesBpm = hrSamples,
                    restingHeartRateSamplesBpm = restingSamples,
                    sleepDurationsSeconds = null,
                    sleepSessionInputs = sleepInputs,
                    hrvSamplesMs = hrvSamples,
                    oxygenSaturationSamplesPct = spo2Samples,
                    vo2MaxSamples = vo2Samples,
                    weightSamplesKg = weightSamples,
                    bodyFatSamplesPct = bodyFatSamples,
                    exerciseSessionsCount = exerciseCount
                )

                val metricsJson = JSObject().apply {
                    summary.steps?.let { put("steps", it) }
                    summary.distanceMeters?.let { put("distanceMeters", it) }
                    summary.activeCaloriesKcal?.let { put("activeCaloriesKcal", it) }
                    summary.restingHeartRateBpm?.let { put("restingHeartRateBpm", it) }
                    summary.sleepMinutes?.let { put("sleepMinutes", it) }
                    summary.heartRate?.let { hr ->
                        put(
                            "heartRate",
                            JSObject().apply {
                                hr.avgBpm?.let { put("avgBpm", it) }
                                hr.minBpm?.let { put("minBpm", it) }
                                hr.maxBpm?.let { put("maxBpm", it) }
                                put("sampleCount", hr.sampleCount)
                            }
                        )
                    }
                    summary.sleepDetail?.let { put("sleepDetail", serializeSleepSession(it)) }
                    if (summary.sleepSessions.isNotEmpty()) {
                        val arr = JSArray()
                        for (session in summary.sleepSessions) arr.put(serializeSleepSession(session))
                        put("sleepSessions", arr)
                    }
                    summary.hrvRmssdMs?.let { put("hrvRmssdMs", it) }
                    summary.oxygenSaturationPct?.let { put("oxygenSaturationPct", it) }
                    summary.vo2MaxMlKgMin?.let { put("vo2MaxMlKgMin", it) }
                    summary.weightKg?.let { put("weightKg", it) }
                    summary.bodyFatPct?.let { put("bodyFatPct", it) }
                    summary.exerciseSessionsCount?.let { put("exerciseSessionsCount", it) }
                }

                call.resolve(
                    JSObject().apply {
                        put("status", if (summary.hasAnyData) "ok" else "empty")
                        put("windowStart", window.start.toString())
                        put("windowEnd", window.end.toString())
                        put("grantedMetrics", toJsArray(eval.granted))
                        put("metrics", metricsJson)
                        put("readOnly", true)
                    }
                )
            } catch (_: SecurityException) {
                Logger.warn("RunNoteHealth", "Health Connect permission revoked during read")
                call.resolve(
                    JSObject().apply {
                        put("status", "denied")
                        put("windowStart", window.start.toString())
                        put("windowEnd", window.end.toString())
                        put("grantedMetrics", JSArray())
                        put("readOnly", true)
                    }
                )
            } catch (ex: Exception) {
                Logger.warn("RunNoteHealth", "Failed to read Health Connect summary: ${ex.javaClass.simpleName}")
                call.reject("读取设备健康数据失败，请稍后重试", "READ_FAILED")
            }
        }
    }

    /**
     * Reads exercise sessions and optional exact-interval aggregate metrics for matching a RunNote
     * activity locally. Returns aggregate values only; never reads exercise routes or raw samples.
     */
    @PluginMethod
    fun readActivityWindow(call: PluginCall) {
        val spec = HealthConnectPolicy.classifyAvailability(inspectSdkStatus())
        if (!spec.available) {
            call.resolve(
                JSObject().apply {
                    put("status", "unsupported")
                    put("readOnly", true)
                    put("grantedMetrics", JSArray())
                    put("exerciseSessions", JSArray())
                }
            )
            return
        }
        val activityMetrics = listOf("exercise_sessions", "distance", "active_calories", "steps", "heart_rate")
        val now = Instant.now()
        val window = try {
            HealthConnectPolicy.resolveWindow(
                call.getString("startDate"),
                call.getString("endDate"),
                now,
                maxWindowDays = HealthConnectPolicy.MAX_ACTIVITY_WINDOW_DAYS,
                defaultWindowDays = 1L
            )
        } catch (_: IllegalArgumentException) {
            call.reject("查询时间范围无效", "INVALID_WINDOW")
            return
        }
        val activityStartIso = call.getString("activityStart")
        val activityEndIso = call.getString("activityEnd")
        val fallbackWindow = if (!activityStartIso.isNullOrBlank() && !activityEndIso.isNullOrBlank()) {
            try {
                HealthConnectPolicy.resolveWindow(
                    activityStartIso,
                    activityEndIso,
                    now,
                    maxWindowDays = 1L,
                    defaultWindowDays = 1L
                )
            } catch (_: IllegalArgumentException) {
                null
            }
        } else {
            null
        }

        val client = createClientOrNull()
        if (client == null) {
            call.reject("Health Connect 客户端不可用", "UNAVAILABLE")
            return
        }

        pluginScope.launch {
            try {
                val grantedPerms = client.permissionController.getGrantedPermissions()
                val eval = HealthConnectPolicy.evaluatePermissions(activityMetrics, grantedPerms)
                if (eval.granted.isEmpty()) {
                    call.resolve(
                        JSObject().apply {
                            put("status", "denied")
                            put("grantedMetrics", JSArray())
                            put("exerciseSessions", JSArray())
                            put("readOnly", true)
                        }
                    )
                    return@launch
                }

                val grantedSet = eval.granted.toSet()
                val range = TimeRangeFilter.between(window.start, window.end)
                val sessionsArray = JSArray()

                if ("exercise_sessions" in grantedSet) {
                    val result = readAllRecords(client, ExerciseSessionRecord::class, range)
                    val sorted = result.records
                        .sortedByDescending { it.startTime }
                        .take(HealthConnectPolicy.MAX_EXERCISE_SESSIONS_IN_WINDOW)
                    for (rec in sorted) {
                        val kind = HealthConnectPolicy.classifyExerciseType(rec.exerciseType)
                        if (kind == "excluded") continue
                        val sessionRange = TimeRangeFilter.between(rec.startTime, rec.endTime)
                        val aggObj = aggregateActivityInterval(client, sessionRange, grantedSet)
                        val sessionJson = JSObject().apply {
                            put("startTime", rec.startTime.toString())
                            put("endTime", rec.endTime.toString())
                            put("exerciseType", kind)
                            rec.title?.trim()?.takeIf { it.isNotEmpty() }?.let { put("title", it.take(120)) }
                            aggObj.distanceMeters?.let { put("distanceMeters", it) }
                            aggObj.activeCaloriesKcal?.let { put("activeCaloriesKcal", it) }
                            aggObj.steps?.let { put("steps", it) }
                            aggObj.avgHeartRateBpm?.let { put("avgHeartRateBpm", it) }
                            aggObj.maxHeartRateBpm?.let { put("maxHeartRateBpm", it) }
                        }
                        sessionsArray.put(sessionJson)
                    }
                }

                val fallbackJson = if (fallbackWindow != null) {
                    val fb = aggregateActivityInterval(
                        client,
                        TimeRangeFilter.between(fallbackWindow.start, fallbackWindow.end),
                        grantedSet
                    )
                    if (fb.hasAny) {
                        JSObject().apply {
                            put("startTime", fallbackWindow.start.toString())
                            put("endTime", fallbackWindow.end.toString())
                            fb.distanceMeters?.let { put("distanceMeters", it) }
                            fb.activeCaloriesKcal?.let { put("activeCaloriesKcal", it) }
                            fb.steps?.let { put("steps", it) }
                            fb.avgHeartRateBpm?.let { put("avgHeartRateBpm", it) }
                            fb.maxHeartRateBpm?.let { put("maxHeartRateBpm", it) }
                        }
                    } else {
                        null
                    }
                } else {
                    null
                }

                call.resolve(
                    JSObject().apply {
                        put("status", if (sessionsArray.length() > 0 || fallbackJson != null) "ok" else "empty")
                        put("grantedMetrics", toJsArray(eval.granted))
                        put("exerciseSessions", sessionsArray)
                        if (fallbackJson != null) put("windowFallback", fallbackJson)
                        put("readOnly", true)
                    }
                )
            } catch (_: SecurityException) {
                Logger.warn("RunNoteHealth", "Health Connect permission revoked during activity window read")
                call.resolve(
                    JSObject().apply {
                        put("status", "denied")
                        put("grantedMetrics", JSArray())
                        put("exerciseSessions", JSArray())
                        put("readOnly", true)
                    }
                )
            } catch (ex: Exception) {
                Logger.warn("RunNoteHealth", "Failed to read Health Connect activity window: ${ex.javaClass.simpleName}")
                call.reject("读取设备运动记录失败，请稍后重试", "READ_FAILED")
            }
        }
    }

    /**
     * Foreground-only read of per-local-day aggregated summaries for opt-in server sync.
     * Emits only approved daily aggregate fields; zero raw samples, zero GPS/routes,
     * zero exercise session payloads.
     */
    @PluginMethod
    fun readDailyAggregates(call: PluginCall) {
        val spec = HealthConnectPolicy.classifyAvailability(inspectSdkStatus())
        if (!spec.available) {
            call.resolve(
                JSObject().apply {
                    put("status", "unsupported")
                    put("readOnly", true)
                    put("grantedMetrics", JSArray())
                    put("days", JSArray())
                }
            )
            return
        }
        val zoneId = try {
            HealthConnectPolicy.resolveTimezone(call.getString("timezone"))
        } catch (_: IllegalArgumentException) {
            call.reject("时区参数无效", "INVALID_TIMEZONE")
            return
        }
        val now = Instant.now()
        val window = try {
            HealthConnectPolicy.resolveWindow(
                call.getString("startDate"),
                call.getString("endDate"),
                now
            )
        } catch (_: IllegalArgumentException) {
            call.reject("查询时间范围无效", "INVALID_WINDOW")
            return
        }
        val syncMetrics = HealthConnectPolicy.SUPPORTED_METRICS.filter { it != "exercise_sessions" }
        val requested = if (call.getArray("metrics") != null) {
            parseRequestedMetrics(call).filter { it != "exercise_sessions" }
        } else {
            syncMetrics
        }
        val client = createClientOrNull()
        if (client == null) {
            call.reject("Health Connect 客户端不可用", "UNAVAILABLE")
            return
        }

        pluginScope.launch {
            try {
                val grantedPerms = client.permissionController.getGrantedPermissions()
                val eval = HealthConnectPolicy.evaluatePermissions(requested, grantedPerms)
                if (eval.granted.isEmpty()) {
                    call.resolve(
                        JSObject().apply {
                            put("status", "denied")
                            put("timezone", zoneId.id)
                            put("grantedMetrics", JSArray())
                            put("days", JSArray())
                            put("readOnly", true)
                        }
                    )
                    return@launch
                }

                val grantedSet = eval.granted.toSet()
                val startDay = window.start.atZone(zoneId).toLocalDate()
                val endDay = window.end.atZone(zoneId).toLocalDate()
                val dates = mutableListOf<LocalDate>()
                var cursor = startDay
                while (!cursor.isAfter(endDay) && dates.size <= 31) {
                    dates.add(cursor)
                    cursor = cursor.plusDays(1)
                }

                val aggregateMetricSet = buildSet {
                    if ("steps" in grantedSet) add(StepsRecord.COUNT_TOTAL)
                    if ("distance" in grantedSet) add(DistanceRecord.DISTANCE_TOTAL)
                    if ("active_calories" in grantedSet) add(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)
                    if ("heart_rate" in grantedSet) {
                        add(HeartRateRecord.BPM_AVG)
                        add(HeartRateRecord.BPM_MIN)
                        add(HeartRateRecord.BPM_MAX)
                    }
                }

                val baseTotals = LinkedHashMap<LocalDate, HealthConnectPolicy.DailyBaseTotals>()
                if (aggregateMetricSet.isNotEmpty()) {
                    for (day in dates) {
                        val dayStart = day.atStartOfDay(zoneId).toInstant()
                        val dayEnd = day.plusDays(1).atStartOfDay(zoneId).toInstant().let {
                            if (it.isAfter(now)) now else it
                        }
                        if (!dayStart.isBefore(dayEnd)) continue
                        val agg = client.aggregate(
                            AggregateRequest(aggregateMetricSet, TimeRangeFilter.between(dayStart, dayEnd))
                        )
                        baseTotals[day] = HealthConnectPolicy.DailyBaseTotals(
                            steps = if ("steps" in grantedSet) agg[StepsRecord.COUNT_TOTAL] else null,
                            distanceMeters = if ("distance" in grantedSet) agg[DistanceRecord.DISTANCE_TOTAL]?.inMeters else null,
                            activeCaloriesKcal = if ("active_calories" in grantedSet) {
                                agg[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories
                            } else null,
                            avgHeartRateBpm = if ("heart_rate" in grantedSet) agg[HeartRateRecord.BPM_AVG] else null,
                            minHeartRateBpm = if ("heart_rate" in grantedSet) agg[HeartRateRecord.BPM_MIN] else null,
                            maxHeartRateBpm = if ("heart_rate" in grantedSet) agg[HeartRateRecord.BPM_MAX] else null
                        )
                    }
                }

                val fullStart = startDay.atStartOfDay(zoneId).toInstant()
                val fullEnd = endDay.plusDays(1).atStartOfDay(zoneId).toInstant().let {
                    if (it.isAfter(now)) now else it
                }
                val fullRange = TimeRangeFilter.between(fullStart, fullEnd)
                // Extend sleep query 12h before startDay so overnight sleep waking on startDay is included.
                val sleepRange = TimeRangeFilter.between(fullStart.minusSeconds(12 * 3600L), fullEnd)

                val resting = if ("resting_heart_rate" in grantedSet) {
                    readAllRecords(client, RestingHeartRateRecord::class, fullRange).records.map {
                        HealthConnectPolicy.TimestampedValue(it.time, it.beatsPerMinute.toDouble())
                    }
                } else emptyList()

                val sleepInputs = if ("sleep" in grantedSet) {
                    readAllRecords(client, SleepSessionRecord::class, sleepRange).records.map { rec ->
                        HealthConnectPolicy.SleepSessionInput(
                            startTime = rec.startTime,
                            endTime = rec.endTime,
                            stages = rec.stages.map { st ->
                                HealthConnectPolicy.SleepStageInput(st.startTime, st.endTime, st.stage)
                            },
                            sourcePackage = rec.metadata.dataOrigin.packageName
                        )
                    }
                } else emptyList()

                val hrv = if ("heart_rate_variability" in grantedSet) {
                    readAllRecords(client, HeartRateVariabilityRmssdRecord::class, fullRange).records.map {
                        HealthConnectPolicy.TimestampedValue(it.time, it.heartRateVariabilityMillis)
                    }
                } else emptyList()

                val spo2 = if ("oxygen_saturation" in grantedSet) {
                    readAllRecords(client, OxygenSaturationRecord::class, fullRange).records.map {
                        HealthConnectPolicy.TimestampedValue(it.time, it.percentage.value)
                    }
                } else emptyList()

                val vo2 = if ("vo2_max" in grantedSet) {
                    readAllRecords(client, Vo2MaxRecord::class, fullRange).records.map {
                        HealthConnectPolicy.TimestampedValue(it.time, it.vo2MillilitersPerMinuteKilogram)
                    }
                } else emptyList()

                val weight = if ("weight" in grantedSet) {
                    readAllRecords(client, WeightRecord::class, fullRange).records.map {
                        HealthConnectPolicy.TimestampedValue(it.time, it.weight.inKilograms)
                    }
                } else emptyList()

                val bodyFat = if ("body_fat" in grantedSet) {
                    readAllRecords(client, BodyFatRecord::class, fullRange).records.map {
                        HealthConnectPolicy.TimestampedValue(it.time, it.percentage.value)
                    }
                } else emptyList()

                val daily = HealthConnectPolicy.buildDailyAggregates(
                    dates = dates,
                    zoneId = zoneId,
                    baseTotalsByDate = baseTotals,
                    restingHrRecords = resting,
                    sleepSessions = sleepInputs,
                    hrvRecords = hrv,
                    spo2Records = spo2,
                    vo2MaxRecords = vo2,
                    weightRecords = weight,
                    bodyFatRecords = bodyFat
                )

                val daysJson = JSArray()
                for (row in daily) {
                    daysJson.put(serializeDailySummary(row))
                }

                call.resolve(
                    JSObject().apply {
                        put("status", if (daily.isNotEmpty()) "ok" else "empty")
                        put("timezone", zoneId.id)
                        put("grantedMetrics", toJsArray(eval.granted))
                        put("days", daysJson)
                        put("readOnly", true)
                    }
                )
            } catch (_: SecurityException) {
                Logger.warn("RunNoteHealth", "Health Connect permission revoked during daily aggregate read")
                call.resolve(
                    JSObject().apply {
                        put("status", "denied")
                        put("timezone", zoneId.id)
                        put("grantedMetrics", JSArray())
                        put("days", JSArray())
                        put("readOnly", true)
                    }
                )
            } catch (ex: Exception) {
                Logger.warn("RunNoteHealth", "Failed to read Health Connect daily aggregates: ${ex.javaClass.simpleName}")
                call.reject("读取每日健康汇总失败，请稍后重试", "READ_FAILED")
            }
        }
    }

    @PluginMethod
    fun openSettings(call: PluginCall) {
        val ctx = context
        val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            "android.health.connect.action.MANAGE_HEALTH_PERMISSIONS"
        } else {
            HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS
        }
        val intents = listOf(
            Intent(action).apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    putExtra(Intent.EXTRA_PACKAGE_NAME, ctx.packageName)
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            Intent(
                Intent.ACTION_VIEW,
                Uri.parse("market://details?id=${HealthConnectPolicy.PROVIDER_PACKAGE_NAME}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", ctx.packageName, null)
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
        for (intent in intents) {
            try {
                ctx.startActivity(intent)
                call.resolve(JSObject().put("opened", true))
                return
            } catch (_: ActivityNotFoundException) {
                // Try next fallback target.
            } catch (_: SecurityException) {
                // Some OEM ROMs guard MANAGE_HEALTH_PERMISSIONS; fall back cleanly.
            }
        }
        call.resolve(JSObject().put("opened", false))
    }

    private data class IntervalMetrics(
        val distanceMeters: Double?,
        val activeCaloriesKcal: Int?,
        val steps: Long?,
        val avgHeartRateBpm: Int?,
        val maxHeartRateBpm: Int?
    ) {
        val hasAny: Boolean
            get() = distanceMeters != null ||
                activeCaloriesKcal != null ||
                steps != null ||
                avgHeartRateBpm != null ||
                maxHeartRateBpm != null
    }

    private suspend fun aggregateActivityInterval(
        client: HealthConnectClient,
        range: TimeRangeFilter,
        grantedSet: Set<String>
    ): IntervalMetrics {
        val metrics = buildSet {
            if ("distance" in grantedSet) add(DistanceRecord.DISTANCE_TOTAL)
            if ("active_calories" in grantedSet) add(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)
            if ("steps" in grantedSet) add(StepsRecord.COUNT_TOTAL)
            if ("heart_rate" in grantedSet) {
                add(HeartRateRecord.BPM_AVG)
                add(HeartRateRecord.BPM_MAX)
            }
        }
        if (metrics.isEmpty()) {
            return IntervalMetrics(null, null, null, null, null)
        }
        val agg = client.aggregate(AggregateRequest(metrics, range))
        val dist = if ("distance" in grantedSet) {
            agg[DistanceRecord.DISTANCE_TOTAL]?.inMeters
                ?.takeIf { it.isFinite() && it > 0.0 }
                ?.let { (it * 10.0).roundToLong() / 10.0 }
        } else null
        val cal = if ("active_calories" in grantedSet) {
            agg[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories
                ?.takeIf { it.isFinite() && it > 0.0 }
                ?.roundToInt()
        } else null
        val steps = if ("steps" in grantedSet) {
            agg[StepsRecord.COUNT_TOTAL]?.takeIf { it > 0L }
        } else null
        val avgHr = if ("heart_rate" in grantedSet) {
            agg[HeartRateRecord.BPM_AVG]?.takeIf { it in 20L..260L }?.toInt()
        } else null
        val maxHr = if ("heart_rate" in grantedSet) {
            agg[HeartRateRecord.BPM_MAX]?.takeIf { it in 20L..260L }?.toInt()
        } else null
        return IntervalMetrics(dist, cal, steps, avgHr, maxHr)
    }

    private fun serializeSleepSession(session: HealthConnectPolicy.SleepSessionSummary): JSObject {
        return JSObject().apply {
            put("bedtime", session.bedtimeIso)
            put("wakeTime", session.wakeTimeIso)
            put("inBedMinutes", session.inBedMinutes)
            put("totalSleepMinutes", session.totalSleepMinutes)
            session.efficiencyPct?.let { put("efficiencyPct", it) }
            put("hasStages", session.hasStages)
            put(
                "stages",
                JSObject().apply {
                    put("awakeMinutes", session.stages.awakeMinutes)
                    put("awakeInBedMinutes", session.stages.awakeInBedMinutes)
                    put("lightMinutes", session.stages.lightMinutes)
                    put("deepMinutes", session.stages.deepMinutes)
                    put("remMinutes", session.stages.remMinutes)
                }
            )
        }
    }

    private fun serializeDailySummary(row: HealthConnectPolicy.DailyHealthSummary): JSObject {
        return JSObject().apply {
            put("summary_date", row.date)
            put("timezone", row.timezone)
            row.steps?.let { put("steps", it) }
            row.distanceMeters?.let { put("distance_m", it) }
            row.activeCaloriesKcal?.let { put("active_calories_kcal", it) }
            row.avgHeartRateBpm?.let { put("avg_heart_rate_bpm", it) }
            row.minHeartRateBpm?.let { put("min_heart_rate_bpm", it) }
            row.maxHeartRateBpm?.let { put("max_heart_rate_bpm", it) }
            row.restingHeartRateBpm?.let { put("resting_heart_rate_bpm", it) }
            row.sleepMinutes?.let { put("sleep_minutes", it) }
            row.sleepAwakeMinutes?.let { put("sleep_awake_minutes", it) }
            row.sleepAwakeInBedMinutes?.let { put("sleep_awake_in_bed_minutes", it) }
            row.sleepLightMinutes?.let { put("sleep_light_minutes", it) }
            row.sleepDeepMinutes?.let { put("sleep_deep_minutes", it) }
            row.sleepRemMinutes?.let { put("sleep_rem_minutes", it) }
            row.hrvRmssdMs?.let { put("hrv_rmssd_ms", it) }
            row.oxygenSaturationPct?.let { put("oxygen_saturation_pct", it) }
            row.vo2MaxMlKgMin?.let { put("vo2_max_ml_kg_min", it) }
            row.weightKg?.let { put("weight_kg", it) }
            row.bodyFatPct?.let { put("body_fat_pct", it) }
        }
    }

    private suspend fun <T : Record> readAllRecords(
        client: HealthConnectClient,
        recordType: KClass<T>,
        range: TimeRangeFilter
    ): HealthConnectPolicy.PaginatedResult<T> {
        return HealthConnectPolicy.collectPages(HealthConnectPolicy.MAX_READ_PAGES) { token ->
            val response = client.readRecords(
                ReadRecordsRequest(
                    recordType = recordType,
                    timeRangeFilter = range,
                    pageSize = HealthConnectPolicy.READ_PAGE_SIZE,
                    pageToken = token
                )
            )
            HealthConnectPolicy.RecordPage(response.records, response.pageToken)
        }
    }

    private fun inspectSdkStatus(): Int {
        return try {
            HealthConnectClient.getSdkStatus(context, HealthConnectPolicy.PROVIDER_PACKAGE_NAME)
        } catch (_: Throwable) {
            HealthConnectClient.SDK_UNAVAILABLE
        }
    }

    private fun createClientOrNull(): HealthConnectClient? {
        return try {
            HealthConnectClient.getOrCreate(context)
        } catch (_: Throwable) {
            null
        }
    }

    private fun parseRequestedMetrics(call: PluginCall): List<String> {
        val arr = call.getArray("metrics") ?: return HealthConnectPolicy.SUPPORTED_METRICS
        val list = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val value = arr.optString(i, "")
            if (value.isNotBlank()) list.add(value)
        }
        return HealthConnectPolicy.resolveRequestedMetrics(list)
    }

    private fun buildPermissionPayload(eval: HealthConnectPolicy.PermissionEvaluation): JSObject {
        return JSObject().apply {
            put("status", eval.status)
            put("granted", toJsArray(eval.granted))
            put("denied", toJsArray(eval.denied))
            put("readOnly", true)
        }
    }

    private fun toJsArray(values: List<String>): JSArray {
        val arr = JSArray()
        for (v in values) arr.put(v)
        return arr
    }
}
