package com.tingchieh.runnote.strength

import java.time.LocalDate
import java.util.Locale

data class SetInput(val weight: String = "", val reps: String = "", val duration: String = "") {
    val isBlank: Boolean get() = weight.isBlank() && reps.isBlank() && duration.isBlank()
}

data class ExerciseInput(
    val key: Long,
    val name: String = "",
    val measure: StrengthMeasure = StrengthMeasure.WEIGHT_REPS,
    /** True when the name is already in the library, whose measure the server will use. */
    val measureLocked: Boolean = false,
    val sets: List<SetInput> = listOf(SetInput()),
) {
    val isBlank: Boolean get() = name.isBlank() && sets.all { it.isBlank }
}

data class StrengthEditorState(
    val date: LocalDate,
    val exercises: List<ExerciseInput>,
    val nextKey: Long,
    /** Field errors keyed by [StrengthEditor.nameKey] / [StrengthEditor.setKey]. */
    val errors: Map<String, String> = emptyMap(),
    val formError: String? = null,
) {
    val isDirty: Boolean get() = exercises.any { !it.isBlank }
    val canAddExercise: Boolean get() = exercises.size < StrengthMath.MAX_EXERCISES
}

/** Pure editing rules for the quick-entry form; the screen only renders and forwards input. */
object StrengthEditor {
    const val SUGGESTION_COUNT = 6

    fun nameKey(exerciseKey: Long) = "e$exerciseKey.name"
    fun setKey(exerciseKey: Long, index: Int) = "e$exerciseKey.s$index"

    fun new(today: LocalDate) = StrengthEditorState(date = today, exercises = listOf(ExerciseInput(key = 0)), nextKey = 1)

    fun setDate(state: StrengthEditorState, date: LocalDate, today: LocalDate) =
        state.copy(date = minOf(date, today))

    fun addExercise(state: StrengthEditorState): StrengthEditorState {
        if (!state.canAddExercise) return state
        return state.copy(exercises = state.exercises + ExerciseInput(key = state.nextKey), nextKey = state.nextKey + 1)
    }

    fun removeExercise(state: StrengthEditorState, key: Long): StrengthEditorState {
        val remaining = state.exercises.filterNot { it.key == key }
        if (remaining.isNotEmpty()) return state.copy(exercises = remaining, errors = state.errors.withoutExercise(key))
        return state.copy(
            exercises = listOf(ExerciseInput(key = state.nextKey)),
            nextKey = state.nextKey + 1,
            errors = emptyMap(),
        )
    }

    fun setName(
        state: StrengthEditorState,
        key: Long,
        name: String,
        library: List<StrengthExerciseOption>,
    ): StrengthEditorState {
        var measureChanged = false
        val updated = state.updateExercise(key) { exercise ->
            val clipped = clipCodePoints(name, StrengthMath.MAX_NAME_CHARS)
            val match = findOption(library, clipped)
            if (match != null) {
                measureChanged = exercise.measure != match.measure
                exercise.copy(
                    name = clipped,
                    measure = match.measure,
                    measureLocked = match.fromOwnLibrary,
                    sets = exercise.sets.fitTo(match.measure),
                )
            } else {
                exercise.copy(name = clipped, measureLocked = false)
            }
        }
        return if (measureChanged) {
            updated.copy(errors = updated.errors.withoutExercise(key))
        } else {
            updated.clearing(nameKey(key))
        }
    }

    fun setMeasure(state: StrengthEditorState, key: Long, measure: StrengthMeasure): StrengthEditorState {
        var changed = false
        val updated = state.updateExercise(key) { exercise ->
            if (exercise.measureLocked || exercise.measure == measure) {
                exercise
            } else {
                changed = true
                exercise.copy(measure = measure, sets = exercise.sets.fitTo(measure))
            }
        }
        return if (changed) {
            updated.copy(errors = updated.errors.withoutSets(key))
        } else {
            updated
        }
    }

    /** A new set starts as a copy of the last one: most sets repeat the previous weight and reps. */
    fun addSet(state: StrengthEditorState, key: Long): StrengthEditorState = state.updateExercise(key) { exercise ->
        if (exercise.sets.size >= StrengthMath.MAX_SETS_PER_EXERCISE) exercise
        else exercise.copy(sets = exercise.sets + (exercise.sets.lastOrNull() ?: SetInput()))
    }

    fun updateSet(state: StrengthEditorState, key: Long, index: Int, input: SetInput): StrengthEditorState =
        state.updateExercise(key) { exercise ->
            if (index !in exercise.sets.indices) exercise
            else exercise.copy(sets = exercise.sets.toMutableList().also { it[index] = input })
        }.clearing(setKey(key, index))

    fun removeSet(state: StrengthEditorState, key: Long, index: Int): StrengthEditorState =
        state.updateExercise(key) { exercise ->
            if (index !in exercise.sets.indices) return@updateExercise exercise
            val sets = exercise.sets.toMutableList().also { it.removeAt(index) }
            exercise.copy(sets = sets.ifEmpty { listOf(SetInput()) })
        }.let { it.copy(errors = it.errors.withoutExercise(key)) }

    fun suggestions(library: List<StrengthExerciseOption>, query: String, exclude: Set<String>): List<StrengthExerciseOption> {
        val needle = query.trim().lowercase(Locale.ROOT)
        val taken = exclude.mapTo(mutableSetOf()) { it.trim().lowercase(Locale.ROOT) }
        return library.asSequence()
            .filterNot { it.archived }
            .filter { it.name.lowercase(Locale.ROOT) !in taken }
            .filter { needle.isEmpty() || needle in it.name.lowercase(Locale.ROOT) }
            .filter { it.name.lowercase(Locale.ROOT) != needle }
            .take(SUGGESTION_COUNT)
            .toList()
    }

    /**
     * Validates and builds the upload draft. Wholly blank exercises and blank set rows are skipped;
     * every error is reported at once so the form can mark each field.
     */
    fun toDraft(state: StrengthEditorState, idempotencyKey: String, timezone: String): Result<StrengthWorkoutDraft> {
        val errors = linkedMapOf<String, String>()
        val exercises = mutableListOf<StrengthExerciseDraft>()
        for (exercise in state.exercises) {
            if (exercise.isBlank) continue
            val name = exercise.name.trim()
            if (name.isEmpty()) errors[nameKey(exercise.key)] = "请填写动作名称"
            val sets = mutableListOf<StrengthSetDraft>()
            exercise.sets.forEachIndexed { index, input ->
                if (input.isBlank) return@forEachIndexed
                parseSet(exercise.measure, input).fold(
                    onSuccess = { sets += it },
                    onFailure = { errors[setKey(exercise.key, index)] = it.message ?: "这一组填写有误" },
                )
            }
            if (sets.isEmpty() && errors.keys.none { it.startsWith("e${exercise.key}.s") }) {
                errors[setKey(exercise.key, 0)] = "至少填写一组"
            }
            if (name.isNotEmpty()) exercises += StrengthExerciseDraft(name, exercise.measure, sets)
        }
        val formError = when {
            errors.isNotEmpty() -> "有 ${errors.size} 处需要修改"
            exercises.isEmpty() -> "至少记录一个动作"
            exercises.sumOf { it.sets.size } > StrengthMath.MAX_SETS -> "单次训练最多 ${StrengthMath.MAX_SETS} 组"
            else -> null
        }
        if (formError != null) return Result.failure(StrengthFormException(errors, formError))
        return Result.success(
            StrengthWorkoutDraft(
                idempotencyKey = idempotencyKey,
                workoutDate = state.date.toString(),
                timezone = timezone,
                exercises = exercises,
            ),
        )
    }

    fun withErrors(state: StrengthEditorState, error: StrengthFormException) =
        state.copy(errors = error.fieldErrors, formError = error.message)

    private fun parseSet(measure: StrengthMeasure, input: SetInput): Result<StrengthSetDraft> = runCatching {
        when (measure) {
            StrengthMeasure.WEIGHT_REPS -> {
                val weight = StrengthMath.parseWeight(input.weight).getOrThrow()
                val reps = StrengthMath.parseCount(input.reps, StrengthMath.MAX_REPS, "次数").getOrThrow()
                    ?: throw IllegalArgumentException("需要填写次数")
                StrengthSetDraft(weightKg = weight, reps = reps)
            }
            StrengthMeasure.REPS -> StrengthSetDraft(
                reps = StrengthMath.parseCount(input.reps, StrengthMath.MAX_REPS, "次数").getOrThrow()
                    ?: throw IllegalArgumentException("需要填写次数"),
            )
            StrengthMeasure.DURATION -> StrengthSetDraft(
                durationSeconds = StrengthMath.parseCount(input.duration, StrengthMath.MAX_DURATION_SECONDS, "时长").getOrThrow()
                    ?: throw IllegalArgumentException("需要填写时长"),
            )
        }
    }

    fun findOption(library: List<StrengthExerciseOption>, name: String): StrengthExerciseOption? {
        val needle = name.trim().lowercase(Locale.ROOT)
        if (needle.isEmpty()) return null
        return library.firstOrNull { it.name.lowercase(Locale.ROOT) == needle }
    }

    private fun clipCodePoints(text: String, maxCodePoints: Int): String {
        if (text.length <= maxCodePoints) return text
        var index = 0
        var count = 0
        while (index < text.length && count < maxCodePoints) {
            index += Character.charCount(text.codePointAt(index))
            count++
        }
        return text.substring(0, index)
    }

    private fun List<SetInput>.fitTo(measure: StrengthMeasure): List<SetInput> = map { set ->
        when (measure) {
            StrengthMeasure.WEIGHT_REPS -> set.copy(duration = "")
            StrengthMeasure.REPS -> set.copy(weight = "", duration = "")
            StrengthMeasure.DURATION -> set.copy(weight = "", reps = "")
        }
    }

    private inline fun StrengthEditorState.updateExercise(
        key: Long,
        transform: (ExerciseInput) -> ExerciseInput,
    ) = copy(exercises = exercises.map { if (it.key == key) transform(it) else it }, formError = null)

    private fun StrengthEditorState.clearing(errorKey: String) =
        if (errorKey in errors) copy(errors = errors - errorKey) else this

    private fun Map<String, String>.withoutExercise(key: Long) = filterKeys { !it.startsWith("e$key.") }
    private fun Map<String, String>.withoutSets(key: Long) = filterKeys { !it.startsWith("e$key.s") }
}

class StrengthFormException(val fieldErrors: Map<String, String>, message: String) : IllegalArgumentException(message)
