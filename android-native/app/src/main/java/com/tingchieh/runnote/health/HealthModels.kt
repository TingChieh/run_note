package com.tingchieh.runnote.health

import androidx.health.connect.client.permission.HealthPermission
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
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.reflect.KClass

/** The complete, approved allowlist of docs/108: twelve metrics, each with one READ permission. */
enum class HealthMetric(
    val id: String,
    val label: String,
    private val recordClass: KClass<out Record>,
) {
    STEPS("steps", "步数", StepsRecord::class),
    DISTANCE("distance", "距离", DistanceRecord::class),
    ACTIVE_CALORIES("active_calories", "活动热量", ActiveCaloriesBurnedRecord::class),
    HEART_RATE("heart_rate", "心率", HeartRateRecord::class),
    RESTING_HEART_RATE("resting_heart_rate", "静息心率", RestingHeartRateRecord::class),
    SLEEP("sleep", "睡眠", SleepSessionRecord::class),
    EXERCISE_SESSIONS("exercise_sessions", "运动记录", ExerciseSessionRecord::class),
    HEART_RATE_VARIABILITY("heart_rate_variability", "心率变异性 HRV", HeartRateVariabilityRmssdRecord::class),
    OXYGEN_SATURATION("oxygen_saturation", "血氧饱和度", OxygenSaturationRecord::class),
    VO2_MAX("vo2_max", "最大摄氧量", Vo2MaxRecord::class),
    WEIGHT("weight", "体重", WeightRecord::class),
    BODY_FAT("body_fat", "体脂率", BodyFatRecord::class),
    ;

    val permission: String get() = HealthPermission.getReadPermission(recordClass)

    companion object {
        val allPermissions: Set<String> get() = entries.mapTo(LinkedHashSet()) { it.permission }

        fun grantedFrom(permissions: Set<String>): Set<HealthMetric> =
            entries.filterTo(LinkedHashSet()) { it.permission in permissions }
    }
}

enum class HealthAvailability { AVAILABLE, PROVIDER_UPDATE_REQUIRED, UNSUPPORTED }

/** One local calendar day, clipped to "now" for today. */
data class HealthDayWindow(
    val date: LocalDate,
    val zone: ZoneId,
    val start: Instant,
    val end: Instant,
)

data class SleepStageInput(val start: Instant, val end: Instant, val stage: Int)

/** [source] is only used in memory to recognise the same night synced by two apps. */
data class SleepSessionInput(
    val start: Instant,
    val end: Instant,
    val stages: List<SleepStageInput> = emptyList(),
    val source: String? = null,
)

data class SleepDaySummary(
    val bedtime: Instant,
    val wakeTime: Instant,
    val inBedMinutes: Long,
    val asleepMinutes: Long,
    /** Null when the provider recorded no stage detail. */
    val stages: SleepStageMinutes?,
    /**
     * Mid-sleep awakening episodes counted from awake/out-of-bed stage segments strictly bounded by
     * asleep stages (excluding pre-sleep latency and final morning wake). Null when the provider
     * recorded no stage timeline.
     */
    val nightWakeups: Int? = null,
    /**
     * Reference 0–10 sleep quality score estimated from asleep duration, sleep efficiency,
     * deep/REM proportions (when available), and mid-sleep wakeups.
     */
    val estimatedQuality: Int? = null,
)

data class SleepStageMinutes(
    /** All awake stages, including [awakeInBed]. */
    val awake: Long,
    val light: Long,
    val deep: Long,
    val rem: Long,
    /** The part of [awake] the provider marked "awake in bed"; uploaded as its own aggregate field. */
    val awakeInBed: Long = 0,
)

enum class ExerciseKind(val label: String) {
    RUNNING("跑步"),
    TREADMILL("跑步机"),
    WALKING("步行"),
    HIKING("徒步"),
    OTHER("其他运动"),
}

data class ExerciseEntry(val kind: ExerciseKind, val minutes: Long)

/** A display-only reading. Never persisted, uploaded, logged or written back anywhere. */
sealed interface HealthReading {
    data class Steps(val count: Long) : HealthReading
    data class Distance(val meters: Double) : HealthReading
    data class ActiveCalories(val kcal: Double) : HealthReading
    data class HeartRate(val average: Long, val minimum: Long?, val maximum: Long?) : HealthReading
    data class RestingHeartRate(val bpm: Long) : HealthReading
    data class Sleep(val summary: SleepDaySummary) : HealthReading
    data class Exercise(val sessions: List<ExerciseEntry>) : HealthReading
    data class HeartRateVariability(val rmssdMs: Double) : HealthReading
    data class OxygenSaturation(val percent: Double) : HealthReading
    data class Vo2Max(val mlKgMin: Double) : HealthReading
    data class Weight(val kilograms: Double) : HealthReading
    data class BodyFat(val percent: Double) : HealthReading
}

/** Read-only access to the on-device health provider. There is intentionally no write method. */
interface HealthDataSource {
    fun availability(): HealthAvailability

    suspend fun grantedPermissions(): Set<String>

    /** Null means the provider has nothing for that day. Throws [SecurityException] if revoked. */
    suspend fun read(metric: HealthMetric, window: HealthDayWindow): HealthReading?
}
