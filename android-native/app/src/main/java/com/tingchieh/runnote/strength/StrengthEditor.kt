package com.tingchieh.runnote.strength

import kotlinx.serialization.Serializable
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.util.Locale

/** One set as typed. [done] is the check-off: only ticked sets are saved, the rest are the plan. */
@Serializable
data class SetInput(
    val weight: String = "",
    val reps: String = "",
    val duration: String = "",
    val warmup: Boolean = false,
    val done: Boolean = false,
) {
    val isBlank: Boolean get() = weight.isBlank() && reps.isBlank() && duration.isBlank()
}

@Serializable
data class ExerciseInput(
    val key: Long,
    val name: String = "",
    val measure: StrengthMeasure = StrengthMeasure.WEIGHT_REPS,
    /** True when the name is already in the library, whose measure the server will use. */
    val measureLocked: Boolean = false,
    /** Library id when known, used to look up last time's sets. */
    val exerciseId: String? = null,
    /** Came from a template: the name is fixed and shown as the card's title instead of a field. */
    val fromTemplate: Boolean = false,
    val sets: List<SetInput> = listOf(SetInput()),
) {
    val isBlank: Boolean get() = name.isBlank() && sets.all { it.isBlank && !it.done }
    val setsBlank: Boolean get() = sets.all { it.isBlank }

    /** The first set not ticked yet: the one being worked on. */
    val currentSetIndex: Int get() = sets.indexOfFirst { !it.done }
}

/** Which number of a set a step or drag changes. */
enum class SetField { WEIGHT, REPS, DURATION }

data class StrengthEditorState(
    val date: LocalDate,
    val exercises: List<ExerciseInput>,
    val nextKey: Long,
    /** Made when the workout starts and kept with the draft, so a repeated save never files it twice. */
    val idempotencyKey: String,
    val templateId: String? = null,
    val templateName: String? = null,
    val effort: Int? = null,
    /** Field errors keyed by [StrengthEditor.nameKey] / [StrengthEditor.setKey]. */
    val errors: Map<String, String> = emptyMap(),
    val formError: String? = null,
) {
    /** Worth keeping on disk and worth asking before it is replaced. */
    val hasContent: Boolean get() = templateId != null || effort != null || exercises.any { !it.isBlank }
    val canAddExercise: Boolean get() = exercises.size < StrengthMath.MAX_EXERCISES
    val totalSets: Int get() = exercises.sumOf { it.sets.size }
    val doneSets: Int get() = exercises.sumOf { exercise -> exercise.sets.count { it.done } }
    val doneWarmups: Int get() = exercises.sumOf { exercise -> exercise.sets.count { it.done && it.warmup } }
    val canFinish: Boolean get() = doneSets > 0
}

/** Pure editing rules for the workout form; the screen only renders and forwards input. */
object StrengthEditor {
    const val SUGGESTION_COUNT = 6
    private val WEIGHT_STEP = BigDecimal("2.5")
    private const val REPS_STEP = 1
    private const val DURATION_STEP = 5

    fun nameKey(exerciseKey: Long) = "e$exerciseKey.name"
    fun setKey(exerciseKey: Long, index: Int) = "e$exerciseKey.s$index"

    fun new(today: LocalDate, idempotencyKey: String) = StrengthEditorState(
        date = today,
        exercises = listOf(ExerciseInput(key = 0)),
        nextKey = 1,
        idempotencyKey = idempotencyKey,
    )

    /** The template's exercises and planned sets, none ticked; the workout takes the template's name. */
    fun fromTemplate(today: LocalDate, idempotencyKey: String, template: StrengthTemplate): StrengthEditorState {
        val exercises = template.exercises.take(StrengthMath.MAX_EXERCISES).mapIndexed { index, exercise ->
            ExerciseInput(
                key = index.toLong(),
                name = exercise.name,
                measure = exercise.measure,
                measureLocked = true,
                exerciseId = exercise.exerciseId,
                fromTemplate = true,
                sets = exercise.sets.take(StrengthMath.MAX_SETS_PER_EXERCISE)
                    .map { it.toInput(exercise.measure) }
                    .ifEmpty { listOf(SetInput()) },
            )
        }
        if (exercises.isEmpty()) return new(today, idempotencyKey).copy(templateId = template.id, templateName = template.name)
        return StrengthEditorState(
            date = today,
            exercises = exercises,
            nextKey = exercises.size.toLong(),
            idempotencyKey = idempotencyKey,
            templateId = template.id,
            templateName = template.name,
        )
    }

    fun setDate(state: StrengthEditorState, date: LocalDate, today: LocalDate) =
        state.copy(date = minOf(date, today))

    fun setEffort(state: StrengthEditorState, effort: Int?) =
        state.copy(effort = effort?.coerceIn(StrengthEffort.MIN, StrengthEffort.MAX))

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

    fun moveExercise(state: StrengthEditorState, key: Long, delta: Int): StrengthEditorState {
        val from = state.exercises.indexOfFirst { it.key == key }
        val to = from + delta
        if (from < 0 || to !in state.exercises.indices) return state
        val list = state.exercises.toMutableList()
        list.add(to, list.removeAt(from))
        return state.copy(exercises = list)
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
                    exerciseId = match.id,
                    sets = exercise.sets.fitTo(match.measure),
                )
            } else if (exercise.exerciseId != null && sameName(exercise.name, clipped)) {
                // A template exercise not in the cached library yet keeps its id while only the case changes.
                exercise.copy(name = clipped)
            } else {
                exercise.copy(name = clipped, measureLocked = false, exerciseId = null)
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

    /** A new set repeats the last one's numbers, not ticked and not a warm-up, like the Web form. */
    fun addSet(state: StrengthEditorState, key: Long): StrengthEditorState = state.updateExercise(key) { exercise ->
        if (exercise.sets.size >= StrengthMath.MAX_SETS_PER_EXERCISE) {
            exercise
        } else {
            val last = exercise.sets.lastOrNull() ?: SetInput()
            exercise.copy(sets = exercise.sets + last.copy(warmup = false, done = false))
        }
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

    fun toggleDone(state: StrengthEditorState, key: Long, index: Int): StrengthEditorState =
        state.updateExercise(key) { exercise ->
            if (index !in exercise.sets.indices) exercise
            else exercise.copy(sets = exercise.sets.toMutableList().also { it[index] = it[index].copy(done = !it[index].done) })
        }.clearing(setKey(key, index))

    fun toggleWarmup(state: StrengthEditorState, key: Long, index: Int): StrengthEditorState =
        state.updateExercise(key) { exercise ->
            if (index !in exercise.sets.indices) exercise
            else exercise.copy(sets = exercise.sets.toMutableList().also { it[index] = it[index].copy(warmup = !it[index].warmup) })
        }

    /**
     * Moves one number by whole steps (2.5 kg, 1 rep, 5 s), clamped to the server's range. An empty field
     * starts from the set above, as on the Web, so the first drag on a new row continues from there.
     */
    fun step(state: StrengthEditorState, key: Long, index: Int, field: SetField, steps: Int): StrengthEditorState {
        if (steps == 0) return state
        val exercise = state.exercises.firstOrNull { it.key == key } ?: return state
        val set = exercise.sets.getOrNull(index) ?: return state
        val above = exercise.sets.getOrNull(index - 1)
        val next = when (field) {
            SetField.WEIGHT -> set.copy(weight = stepWeight(set.weight, above?.weight, steps))
            SetField.REPS -> set.copy(reps = stepCount(set.reps, above?.reps, steps * REPS_STEP, StrengthMath.MAX_REPS))
            SetField.DURATION ->
                set.copy(duration = stepCount(set.duration, above?.duration, steps * DURATION_STEP, StrengthMath.MAX_DURATION_SECONDS))
        }
        return updateSet(state, key, index, next)
    }

    /** Last time's sets as this workout's plan; only offered while the exercise has no numbers yet. */
    fun fillFromLast(state: StrengthEditorState, key: Long, last: StrengthLastPerformance): StrengthEditorState =
        state.updateExercise(key) { exercise ->
            if (!exercise.setsBlank || last.sets.isEmpty()) exercise
            else exercise.copy(sets = last.sets.take(StrengthMath.MAX_SETS_PER_EXERCISE).map { it.toInput(exercise.measure) })
        }.let { it.copy(errors = it.errors.withoutSets(key)) }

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
     * Validates and builds the upload draft from the ticked sets only. Exercises with nothing ticked are
     * skipped; a ticked set with a bad number is reported, as is every other error, all at once.
     */
    fun toDraft(state: StrengthEditorState, timezone: String): Result<StrengthWorkoutDraft> {
        val errors = linkedMapOf<String, String>()
        val exercises = mutableListOf<StrengthExerciseDraft>()
        for (exercise in state.exercises) {
            if (exercise.sets.none { it.done }) continue
            val name = exercise.name.trim()
            if (name.isEmpty()) errors[nameKey(exercise.key)] = "请填写动作名称"
            val sets = mutableListOf<StrengthSetDraft>()
            exercise.sets.forEachIndexed { index, input ->
                if (!input.done) return@forEachIndexed
                parseSet(exercise.measure, input).fold(
                    onSuccess = { sets += it },
                    onFailure = { errors[setKey(exercise.key, index)] = it.message ?: "这一组填写有误" },
                )
            }
            if (name.isNotEmpty()) exercises += StrengthExerciseDraft(name, exercise.measure, sets)
        }
        val formError = when {
            errors.isNotEmpty() -> "有 ${errors.size} 处需要修改"
            exercises.isEmpty() -> "还没有打勾完成的组"
            exercises.sumOf { it.sets.size } > StrengthMath.MAX_SETS -> "单次训练最多 ${StrengthMath.MAX_SETS} 组"
            else -> null
        }
        if (formError != null) return Result.failure(StrengthFormException(errors, formError))
        return Result.success(
            StrengthWorkoutDraft(
                idempotencyKey = state.idempotencyKey,
                workoutDate = state.date.toString(),
                timezone = timezone,
                exercises = exercises,
                title = state.templateName?.trim()?.takeIf { it.isNotEmpty() },
                perceivedEffort = state.effort,
            ),
        )
    }

    /** The ticked sets that parse, as the server will store them. */
    fun doneSets(exercise: ExerciseInput): List<StrengthSetDraft> =
        exercise.sets.filter { it.done }.mapNotNull { parseSet(exercise.measure, it).getOrNull() }

    fun withErrors(state: StrengthEditorState, error: StrengthFormException) =
        state.copy(errors = error.fieldErrors, formError = error.message)

    private fun parseSet(measure: StrengthMeasure, input: SetInput): Result<StrengthSetDraft> = runCatching {
        when (measure) {
            StrengthMeasure.WEIGHT_REPS -> {
                val weight = StrengthMath.parseWeight(input.weight).getOrThrow()
                val reps = StrengthMath.parseCount(input.reps, StrengthMath.MAX_REPS, "次数").getOrThrow()
                    ?: throw IllegalArgumentException("需要填写次数")
                StrengthSetDraft(weightKg = weight, reps = reps, isWarmup = input.warmup)
            }
            StrengthMeasure.REPS -> StrengthSetDraft(
                reps = StrengthMath.parseCount(input.reps, StrengthMath.MAX_REPS, "次数").getOrThrow()
                    ?: throw IllegalArgumentException("需要填写次数"),
                isWarmup = input.warmup,
            )
            StrengthMeasure.DURATION -> StrengthSetDraft(
                weightKg = StrengthMath.parseWeight(input.weight).getOrThrow(),
                durationSeconds = StrengthMath.parseCount(input.duration, StrengthMath.MAX_DURATION_SECONDS, "时长").getOrThrow()
                    ?: throw IllegalArgumentException("需要填写时长"),
                isWarmup = input.warmup,
            )
        }
    }

    fun findOption(library: List<StrengthExerciseOption>, name: String): StrengthExerciseOption? {
        val needle = name.trim().lowercase(Locale.ROOT)
        if (needle.isEmpty()) return null
        return library.firstOrNull { it.name.lowercase(Locale.ROOT) == needle }
    }

    private fun sameName(a: String, b: String) = a.trim().lowercase(Locale.ROOT) == b.trim().lowercase(Locale.ROOT)

    private fun stepWeight(current: String, above: String?, steps: Int): String {
        val start = decimalOrNull(current) ?: above?.let(::decimalOrNull) ?: BigDecimal.ZERO
        val moved = start.add(WEIGHT_STEP.multiply(BigDecimal(steps)))
            .max(BigDecimal.ZERO)
            .min(BigDecimal(1000))
            .setScale(2, RoundingMode.HALF_UP)
        return moved.stripTrailingZeros().toPlainString()
    }

    private fun stepCount(current: String, above: String?, delta: Int, max: Int): String {
        val start = current.trim().toIntOrNull() ?: above?.trim()?.toIntOrNull() ?: 0
        return (start.toLong() + delta).coerceIn(0, max.toLong()).toString()
    }

    private fun decimalOrNull(text: String): BigDecimal? =
        text.trim().replace('，', '.').replace(',', '.').toBigDecimalOrNull()?.takeIf { it.signum() >= 0 }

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

    private fun StrengthSetDraft.toInput(measure: StrengthMeasure) = SetInput(
        weight = if (measure != StrengthMeasure.REPS) weightKg?.let(StrengthMath::formatWeight).orEmpty() else "",
        reps = if (measure != StrengthMeasure.DURATION) reps?.toString().orEmpty() else "",
        duration = if (measure == StrengthMeasure.DURATION) durationSeconds?.toString().orEmpty() else "",
        warmup = isWarmup,
        done = false,
    )

    private fun List<SetInput>.fitTo(measure: StrengthMeasure): List<SetInput> = map { set ->
        when (measure) {
            StrengthMeasure.WEIGHT_REPS -> set.copy(duration = "")
            StrengthMeasure.REPS -> set.copy(weight = "", duration = "")
            StrengthMeasure.DURATION -> set.copy(reps = "")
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
