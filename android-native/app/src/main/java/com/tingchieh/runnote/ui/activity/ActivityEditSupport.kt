package com.tingchieh.runnote.ui.activity

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import com.tingchieh.runnote.data.ActivityItem
import com.tingchieh.runnote.data.ActivityUpdatePayload
import com.tingchieh.runnote.data.ActivityVisibility

data class ActivityEditFormState(
    val title: String,
    val category: String,
    val notes: String,
    val tagsInput: String,
    val visibility: ActivityVisibility,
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
            )
        }
    },
)

data class ActivityEditValidation(
    val titleError: String? = null,
    val categoryError: String? = null,
    val notesError: String? = null,
    val tagsError: String? = null,
) {
    val isValid: Boolean
        get() = titleError == null && categoryError == null && notesError == null && tagsError == null
}

object ActivityEditSupport {
    const val MAX_TITLE_LENGTH = 120
    const val MAX_CATEGORY_LENGTH = 30
    const val MAX_NOTES_LENGTH = 5000
    const val MAX_TAGS_COUNT = 10
    const val MAX_TAG_LENGTH = 30

    val DEFAULT_CATEGORY_SUGGESTIONS: List<String> = listOf(
        "有氧",
        "长距离",
        "节奏",
        "间歇",
        "恢复",
        "比赛",
    )

    private val TAG_SEPARATORS = Regex("[,，、\\n]+")

    fun fromActivity(activity: ActivityItem): ActivityEditFormState = ActivityEditFormState(
        title = activity.title,
        category = activity.category,
        notes = activity.notes,
        tagsInput = activity.tags.joinToString("，"),
        visibility = activity.visibility,
    )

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

        return ActivityEditValidation(
            titleError = titleError,
            categoryError = categoryError,
            notesError = notesError,
            tagsError = tagsError,
        )
    }

    fun buildPatch(
        original: ActivityItem,
        form: ActivityEditFormState,
    ): ActivityUpdatePayload {
        val trimmedTitle = form.title.trim()
        val trimmedCategory = form.category.trim()
        val parsedTags = parseTags(form.tagsInput)
        return ActivityUpdatePayload(
            title = trimmedTitle.takeIf { it != original.title },
            category = trimmedCategory.takeIf { it != original.category },
            notes = form.notes.takeIf { it != original.notes },
            tags = parsedTags.takeIf { it != original.tags },
            visibility = form.visibility.takeIf { it != original.visibility },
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
