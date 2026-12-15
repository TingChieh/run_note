package com.tingchieh.runnote.ui.activity

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import com.tingchieh.runnote.data.ActivityItem
import com.tingchieh.runnote.data.ActivityUpdatePayload
import com.tingchieh.runnote.data.ActivityVisibility
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class ActivityEditFormState(
    val title: String,
    val category: String,
    val notes: String,
    val tagsInput: String,
    val visibility: ActivityVisibility,
    val metricsEditable: Boolean = false,
    val distanceKmInput: String = "",
    val durationMinutesInput: String = "",
    val durationSecondsInput: String = "",
    val inclineInput: String = "",
)

val ActivityEditFormStateSaver: Saver<ActivityEditFormState?, Any> = listSaver(
    save = { form ->
        if (form == null) {
            emptyList()
        } else {
            listOf(
                form.title,
                form.category,
                form.notes,
                form.tagsInput,
                form.visibility.wireValue,
                form.metricsEditable,
                form.distanceKmInput,
                form.durationMinutesInput,
                form.durationSecondsInput,
                form.inclineInput,
            )
        }
    },
    restore = { saved ->
        if (saved.size < 5) {
            null
        } else {
            ActivityEditFormState(
                title = saved[0] as String,
                category = saved[1] as String,
                notes = saved[2] as String,
                tagsInput = saved[3] as String,
                visibility = ActivityVisibility.fromWire(saved[4] as String)
                    ?: ActivityVisibility.PRIVATE,
                metricsEditable = saved.getOrNull(5) as? Boolean ?: false,
                distanceKmInput = saved.getOrNull(6) as? String ?: "",
                durationMinutesInput = saved.getOrNull(7) as? String ?: "",
                durationSecondsInput = saved.getOrNull(8) as? String ?: "",
                inclineInput = saved.getOrNull(9) as? String ?: "",
            )
        }
    },
)

data class ActivityEditValidation(
    val titleError: String? = null,
    val categoryError: String? = null,
    val notesError: String? = null,
    val tagsError: String? = null,
    val distanceError: String? = null,
    val durationError: String? = null,
    val inclineError: String? = null,
) {
    val isValid: Boolean
        get() = titleError == null &&
            categoryError == null &&
            notesError == null &&
            tagsError == null &&
            distanceError == null &&
            durationError == null &&
            inclineError == null
}

object ActivityEditSupport {
    const val MAX_TITLE_LENGTH = 120
    const val MAX_CATEGORY_LENGTH = 30
    const val MAX_NOTES_LENGTH = 5000
    const val MAX_TAGS_COUNT = 10
    const val MAX_TAG_LENGTH = 30

    val DEFAULT_CATEGORY_SUGGESTIONS: List<String> = listOf(
        "跑步机",
        "有氧",
        "长距离",
        "节奏",
        "间歇",
        "恢复",
        "比赛",
    )

    private val TAG_SEPARATORS = Regex("[,，、\\n]+")

    fun fromActivity(activity: ActivityItem): ActivityEditFormState {
        val totalSec = activity.primaryDurationSeconds?.roundToInt()?.coerceAtLeast(0)
        return ActivityEditFormState(
            title = activity.title,
            category = activity.category,
            notes = activity.notes,
            tagsInput = activity.tags.joinToString("，"),
            visibility = activity.visibility,
            metricsEditable = activity.isManualEditable,
            distanceKmInput = if (activity.isManualEditable) {
                String.format(Locale.ROOT, "%.2f", activity.distanceM / 1000.0)
            } else {
                ""
            },
            durationMinutesInput = if (activity.isManualEditable && totalSec != null) {
                (totalSec / 60).toString()
            } else {
                ""
            },
            durationSecondsInput = if (activity.isManualEditable && totalSec != null) {
                (totalSec % 60).toString()
            } else {
                ""
            },
            inclineInput = if (activity.isManualEditable && activity.inclinePct != null) {
                String.format(Locale.ROOT, "%.1f", activity.inclinePct)
            } else {
                ""
            },
        )
    }

    fun parseTags(input: String): List<String> {
        if (input.isBlank()) return emptyList()
        return input
            .split(TAG_SEPARATORS)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
    }

    fun codePointLength(value: String): Int = value.codePointCount(0, value.length)

    fun validate(form: ActivityEditFormState): ActivityEditValidation {
        val trimmedTitle = form.title.trim()
        val titleCodePoints = codePointLength(trimmedTitle)
        val titleError = when {
            titleCodePoints == 0 -> "请输入活动标题"
            titleCodePoints > MAX_TITLE_LENGTH -> "标题不能超过 $MAX_TITLE_LENGTH 个字符"
            else -> null
        }

        val trimmedCategory = form.category.trim()
        val categoryError = if (codePointLength(trimmedCategory) > MAX_CATEGORY_LENGTH) {
            "分类不能超过 $MAX_CATEGORY_LENGTH 个字符"
        } else {
            null
        }

        val notesError = if (codePointLength(form.notes) > MAX_NOTES_LENGTH) {
            "备注不能超过 $MAX_NOTES_LENGTH 个字符"
        } else {
            null
        }

        val parsedTags = parseTags(form.tagsInput)
        val tagsError = when {
            parsedTags.size > MAX_TAGS_COUNT -> "标签最多 $MAX_TAGS_COUNT 个"
            parsedTags.any { codePointLength(it) > MAX_TAG_LENGTH } -> "单个标签不能超过 $MAX_TAG_LENGTH 个字符"
            else -> null
        }

        var distanceError: String? = null
        var durationError: String? = null
        var inclineError: String? = null
        if (form.metricsEditable) {
            val km = form.distanceKmInput.trim().toDoubleOrNull()
            if (km == null || !km.isFinite() || km < 0.01 || km > 200.0) {
                distanceError = "请输入 0.01–200 km 之间的距离"
            }
            val m = form.durationMinutesInput.trim().ifEmpty { "0" }.toIntOrNull()
            val s = form.durationSecondsInput.trim().ifEmpty { "0" }.toIntOrNull()
            val totalSec = if (m != null && s != null && m >= 0 && s in 0..59) m * 60 + s else -1
            if (totalSec < 1 || totalSec > 86_400) {
                durationError = "请输入有效用时（秒为 0–59）"
            }
            val incRaw = form.inclineInput.trim()
            if (incRaw.isNotEmpty()) {
                val inc = incRaw.toDoubleOrNull()
                if (inc == null || !inc.isFinite() || inc < -10.0 || inc > 40.0) {
                    inclineError = "坡度需在 -10.0% 到 40.0% 之间"
                }
            }
        }

        return ActivityEditValidation(
            titleError = titleError,
            categoryError = categoryError,
            notesError = notesError,
            tagsError = tagsError,
            distanceError = distanceError,
            durationError = durationError,
            inclineError = inclineError,
        )
    }

    fun buildPatch(
        original: ActivityItem,
        form: ActivityEditFormState,
    ): ActivityUpdatePayload {
        val trimmedTitle = form.title.trim()
        val trimmedCategory = form.category.trim()
        val parsedTags = parseTags(form.tagsInput)
        var nextDistanceM: Double? = null
        var nextTimerSec: Double? = null
        var nextIncline: Double? = null
        var clearIncline = false
        if (form.metricsEditable && original.isManualEditable) {
            // Compare against the initial formatted inputs so untouched fields with sub-display
            // precision (e.g. 5244 m formatted as "5.24" km) are not silently rounded on save.
            val initialForm = fromActivity(original)
            if (form.distanceKmInput.trim() != initialForm.distanceKmInput) {
                val parsedKm = form.distanceKmInput.trim().toDoubleOrNull()
                if (parsedKm != null && parsedKm.isFinite() && parsedKm > 0.0) {
                    val meters = (parsedKm * 1000.0 * 1000.0).roundToInt() / 1000.0
                    if (abs(meters - original.distanceM) >= 0.5) nextDistanceM = meters
                }
            }
            if (
                form.durationMinutesInput.trim() != initialForm.durationMinutesInput ||
                form.durationSecondsInput.trim() != initialForm.durationSecondsInput
            ) {
                val m = form.durationMinutesInput.trim().ifEmpty { "0" }.toIntOrNull()
                val s = form.durationSecondsInput.trim().ifEmpty { "0" }.toIntOrNull()
                if (m != null && s != null && m >= 0 && s in 0..59) {
                    val totalSec = (m * 60 + s).toDouble()
                    val origSec = original.primaryDurationSeconds
                    if (totalSec > 0.0 && (origSec == null || abs(totalSec - origSec) >= 0.5)) {
                        nextTimerSec = totalSec
                    }
                }
            }
            if (form.inclineInput.trim() != initialForm.inclineInput) {
                val incRaw = form.inclineInput.trim()
                if (incRaw.isEmpty()) {
                    if (original.inclinePct != null) clearIncline = true
                } else {
                    val inc = incRaw.toDoubleOrNull()
                    if (inc != null && inc.isFinite()) {
                        val rounded = (inc * 10.0).roundToInt() / 10.0
                        val orig = original.inclinePct
                        if (orig == null || abs(rounded - orig) >= 0.05) nextIncline = rounded
                    }
                }
            }
        }
        return ActivityUpdatePayload(
            title = trimmedTitle.takeIf { it != original.title },
            category = trimmedCategory.takeIf { it != original.category },
            notes = form.notes.takeIf { it != original.notes },
            tags = parsedTags.takeIf { it != original.tags },
            visibility = form.visibility.takeIf { it != original.visibility },
            distanceM = nextDistanceM,
            timerSeconds = nextTimerSec,
            inclinePct = nextIncline,
            clearInclinePct = clearIncline,
        )
    }

    fun hasUnsavedChanges(
        original: ActivityItem,
        form: ActivityEditFormState,
    ): Boolean = !buildPatch(original, form).isEmpty

    fun categorySuggestions(
        existingCategories: List<String>,
        currentCategory: String,
    ): List<String> {
        val result = LinkedHashSet<String>()
        existingCategories.forEach { raw ->
            val trimmed = raw.trim()
            if (trimmed.isNotEmpty()) result.add(trimmed)
        }
        val currentTrimmed = currentCategory.trim()
        if (currentTrimmed.isNotEmpty()) result.add(currentTrimmed)
        DEFAULT_CATEGORY_SUGGESTIONS.forEach { result.add(it) }
        return result.toList()
    }
}
