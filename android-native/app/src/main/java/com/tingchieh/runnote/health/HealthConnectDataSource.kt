package com.tingchieh.runnote.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.aggregate.AggregationResult
import androidx.health.connect.client.aggregate.AggregateMetric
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
import java.time.Duration
import kotlin.reflect.KClass

/**
 * Foreground, read-only Health Connect access. Exercise routes are never read, nothing is written,
 * and no value read here is logged or leaves the process.
 */
class HealthConnectDataSource(context: Context) : HealthDataSource {

    private val appContext = context.applicationContext
    private val client by lazy { HealthConnectClient.getOrCreate(appContext) }

    override fun availability(): HealthAvailability =
        availabilityFromSdkStatus(HealthConnectClient.getSdkStatus(appContext))

    override suspend fun grantedPermissions(): Set<String> =
        client.permissionController.getGrantedPermissions()

    override suspend fun read(metric: HealthMetric, window: HealthDayWindow): HealthReading? {
        // A day that has not started yet has no range to query.
        if (!window.end.isAfter(window.start)) return null
        val range = TimeRangeFilter.between(window.start, window.end)
        return when (metric) {
            HealthMetric.STEPS ->
                aggregate(range, StepsRecord.COUNT_TOTAL)[StepsRecord.COUNT_TOTAL]
                    ?.takeIf { it > 0 }
                    ?.let { HealthReading.Steps(it) }

            HealthMetric.DISTANCE ->
                aggregate(range, DistanceRecord.DISTANCE_TOTAL)[DistanceRecord.DISTANCE_TOTAL]
                    ?.inMeters
                    ?.takeIf { it > 0 }
                    ?.let { HealthReading.Distance(it) }

            HealthMetric.ACTIVE_CALORIES ->
                aggregate(range, ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)[
                    ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL,
                ]
                    ?.inKilocalories
                    ?.takeIf { it > 0 }
                    ?.let { HealthReading.ActiveCalories(it) }

            HealthMetric.HEART_RATE -> {
                val result = aggregate(
                    range,
                    HeartRateRecord.BPM_AVG,
                    HeartRateRecord.BPM_MIN,
                    HeartRateRecord.BPM_MAX,
                )
                result[HeartRateRecord.BPM_AVG]?.let {
                    HealthReading.HeartRate(it, result[HeartRateRecord.BPM_MIN], result[HeartRateRecord.BPM_MAX])
                }
            }

            HealthMetric.RESTING_HEART_RATE ->
                latest(RestingHeartRateRecord::class, range)
                    ?.let { HealthReading.RestingHeartRate(it.beatsPerMinute) }

            HealthMetric.SLEEP -> {
                // Reach back a day so a night that started yesterday evening is included.
                val sleepRange = TimeRangeFilter.between(window.start.minus(Duration.ofDays(1)), window.end)
                val sessions = readAll(SleepSessionRecord::class, sleepRange).map { record ->
                    SleepSessionInput(
                        start = record.startTime,
                        end = record.endTime,
                        stages = record.stages.map { SleepStageInput(it.startTime, it.endTime, it.stage) },
                        source = record.metadata.dataOrigin.packageName,
                    )
                }
                HealthPolicy.sleepForDay(sessions, window.date, window.zone)?.let { HealthReading.Sleep(it) }
            }

            HealthMetric.EXERCISE_SESSIONS -> {
                val sessions = readAll(ExerciseSessionRecord::class, range).map { record ->
                    ExerciseEntry(
                        kind = exerciseKind(record.exerciseType),
                        minutes = Duration.between(record.startTime, record.endTime).toMinutes(),
                    )
                }
                if (sessions.isEmpty()) null else HealthReading.Exercise(sessions)
            }

            HealthMetric.HEART_RATE_VARIABILITY ->
                latest(HeartRateVariabilityRmssdRecord::class, range)
                    ?.let { HealthReading.HeartRateVariability(it.heartRateVariabilityMillis) }

            HealthMetric.OXYGEN_SATURATION ->
                latest(OxygenSaturationRecord::class, range)
                    ?.let { HealthReading.OxygenSaturation(it.percentage.value) }

            HealthMetric.VO2_MAX ->
                latest(Vo2MaxRecord::class, range)
                    ?.let { HealthReading.Vo2Max(it.vo2MillilitersPerMinuteKilogram) }

            HealthMetric.WEIGHT ->
                latest(WeightRecord::class, range)
                    ?.let { HealthReading.Weight(it.weight.inKilograms) }

            HealthMetric.BODY_FAT ->
                latest(BodyFatRecord::class, range)
                    ?.let { HealthReading.BodyFat(it.percentage.value) }
        }
    }

    private suspend fun aggregate(
        range: TimeRangeFilter,
        vararg metrics: AggregateMetric<*>,
    ): AggregationResult = client.aggregate(AggregateRequest(metrics.toSet(), range))

    private suspend fun <T : Record> latest(type: KClass<T>, range: TimeRangeFilter): T? =
        client.readRecords(
            ReadRecordsRequest(recordType = type, timeRangeFilter = range, ascendingOrder = false, pageSize = 1),
        ).records.firstOrNull()

    private suspend fun <T : Record> readAll(type: KClass<T>, range: TimeRangeFilter): List<T> {
        val records = mutableListOf<T>()
        val seenTokens = HashSet<String>()
        var token: String? = null
        do {
            val page = client.readRecords(
                ReadRecordsRequest(recordType = type, timeRangeFilter = range, pageSize = PAGE_SIZE, pageToken = token),
            )
            records += page.records
            token = page.pageToken?.takeIf { it.isNotBlank() && seenTokens.add(it) }
        } while (token != null && seenTokens.size < MAX_PAGES)
        return records
    }

    companion object {
        private const val PAGE_SIZE = 200
        private const val MAX_PAGES = 10

        fun availabilityFromSdkStatus(status: Int): HealthAvailability = when (status) {
            HealthConnectClient.SDK_AVAILABLE -> HealthAvailability.AVAILABLE
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED ->
                HealthAvailability.PROVIDER_UPDATE_REQUIRED
            else -> HealthAvailability.UNSUPPORTED
        }

        fun exerciseKind(type: Int): ExerciseKind = when (type) {
            ExerciseSessionRecord.EXERCISE_TYPE_RUNNING -> ExerciseKind.RUNNING
            ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL -> ExerciseKind.TREADMILL
            ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> ExerciseKind.WALKING
            ExerciseSessionRecord.EXERCISE_TYPE_HIKING -> ExerciseKind.HIKING
            else -> ExerciseKind.OTHER
        }
    }
}
