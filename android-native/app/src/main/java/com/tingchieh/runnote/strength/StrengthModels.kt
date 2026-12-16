package com.tingchieh.runnote.strength

import com.tingchieh.runnote.recording.UploadStatus
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

/** How an exercise's sets are measured; the server keeps one per exercise in the owner's library. */
@Serializable
enum class StrengthMeasure(val wire: String, val label: String) {
    @SerialName("weight_reps")
    WEIGHT_REPS("weight_reps", "负重×次数"),

    @SerialName("reps")
    REPS("reps", "次数"),

    @SerialName("duration")
    DURATION("duration", "时长"),
    ;

    companion object {
        fun fromWire(value: String?): StrengthMeasure? = entries.firstOrNull { it.wire == value }
    }
}

@Serializable
data class StrengthSetDraft(
    val weightKg: Double? = null,
    val reps: Int? = null,
    val durationSeconds: Int? = null,
)

@Serializable
data class StrengthExerciseDraft(
    val name: String,
    val measure: StrengthMeasure,
    val sets: List<StrengthSetDraft>,
)

/** A workout saved on the phone, sent once with its idempotency key and retried until accepted. */
@Serializable
data class StrengthWorkoutDraft(
    val idempotencyKey: String,
    val workoutDate: String,
    val timezone: String,
    val exercises: List<StrengthExerciseDraft>,
) {
    val setCount: Int get() = exercises.sumOf { it.sets.size }
    val volumeKg: Double get() = StrengthMath.volumeKg(exercises)
}

@Serializable
data class StrengthUploadItem(
    val accountKey: String,
    val idempotencyKey: String,
    val draft: StrengthWorkoutDraft,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val status: UploadStatus = UploadStatus.PENDING,
    val attemptCount: Int = 0,
    val nextRetryAtMs: Long? = null,
    val lastError: String? = null,
    val permanentError: Boolean = false,
    val uploadedWorkoutId: String? = null,
)

/** An exercise the picker can offer: the owner's own library first, then built-in names. */
@Serializable
data class StrengthExerciseOption(
    val name: String,
    val measure: StrengthMeasure,
    val muscleGroup: String = "other",
    val fromOwnLibrary: Boolean = true,
    val archived: Boolean = false,
)

/**
 * Returns [zone]'s ID only if it is an IANA zone Python's `ZoneInfo` accepts; fixed offsets such
 * as `+08:00` or `GMT+08:00` fall back to [fallback] (the server-validated account timezone).
 */
fun resolveIanaTimezone(zone: ZoneId, fallback: String): String {
    val id = zone.id
    if (zone is ZoneOffset || id.startsWith("GMT") || id.startsWith("UTC") || id.startsWith("UT")) {
        return fallback.ifBlank { "UTC" }
    }
    return if (id in ZoneId.getAvailableZoneIds()) id else fallback.ifBlank { "UTC" }
}

data class StrengthUploadResult(val workoutId: String, val replayed: Boolean)

data class StrengthWorkoutSummary(
    val id: String,
    val title: String,
    val workoutDate: LocalDate,
    val exerciseCount: Int,
    val workingSetCount: Int,
    val volumeKg: Double,
    val exerciseNames: List<String>,
)

/** Limits and arithmetic shared with the server (`backend/app/modules/strength/schema.py`). */
object StrengthMath {
    const val MAX_EXERCISES = 30
    const val MAX_SETS_PER_EXERCISE = 30
    const val MAX_SETS = 200
    const val MAX_NAME_CHARS = 60
    const val MAX_REPS = 1000
    const val MAX_DURATION_SECONDS = 86_400
    private val MAX_WEIGHT = BigDecimal("1000")

    /** Same rule as the server: sum of weight × reps over sets that have both. */
    fun volumeKg(exercises: List<StrengthExerciseDraft>): Double = exercises.sumOf { exercise ->
        exercise.sets.sumOf { set ->
            val weight = set.weightKg ?: return@sumOf 0.0
            val reps = set.reps ?: return@sumOf 0.0
            weight * reps
        }
    }

    /** Kilograms with up to two decimals; the server rejects finer steps. Blank means none. */
    fun parseWeight(text: String): Result<Double?> {
        val trimmed = text.trim().replace('，', '.').replace(',', '.')
        if (trimmed.isEmpty()) return Result.success(null)
        val value = trimmed.toBigDecimalOrNull() ?: return Result.failure(IllegalArgumentException("重量需为数字"))
        if (value.signum() < 0 || value > MAX_WEIGHT) return Result.failure(IllegalArgumentException("重量需在 0–1000 kg"))
        if (value.stripTrailingZeros().scale() > 2) return Result.failure(IllegalArgumentException("重量最多两位小数"))
        return Result.success(value.toDouble())
    }

    fun parseCount(text: String, max: Int, label: String): Result<Int?> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return Result.success(null)
        val value = trimmed.toIntOrNull() ?: return Result.failure(IllegalArgumentException("${label}需为整数"))
        if (value < 0 || value > max) return Result.failure(IllegalArgumentException("${label}需在 0–$max"))
        return Result.success(value)
    }

    fun formatWeight(kg: Double): String =
        BigDecimal.valueOf(kg).stripTrailingZeros().toPlainString()

    fun formatVolume(kg: Double): String = when {
        kg >= 10_000 -> String.format(Locale.ROOT, "%.1f t", kg / 1000)
        else -> "${DecimalFormat("#,##0.#", DecimalFormatSymbols(Locale.ROOT)).format(kg)} kg"
    }

    fun formatSet(measure: StrengthMeasure, set: StrengthSetDraft): String = when (measure) {
        StrengthMeasure.WEIGHT_REPS -> "${set.weightKg?.let(::formatWeight) ?: "0"} kg × ${set.reps ?: 0}"
        StrengthMeasure.REPS -> "${set.reps ?: 0} 次"
        StrengthMeasure.DURATION -> "${set.durationSeconds ?: 0} 秒"
    }
}
