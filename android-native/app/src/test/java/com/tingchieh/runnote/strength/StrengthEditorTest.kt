package com.tingchieh.runnote.strength

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class StrengthEditorTest {
    private val today = LocalDate.of(2026, 12, 16)
    private val library = listOf(
        StrengthExerciseOption("坐姿划船", StrengthMeasure.WEIGHT_REPS, "back"),
        StrengthExerciseOption("引体向上", StrengthMeasure.REPS, "back"),
        StrengthExerciseOption("平板支撑", StrengthMeasure.DURATION, "core"),
        StrengthExerciseOption("高位下拉", StrengthMeasure.WEIGHT_REPS, "back"),
    )
    private val key = "00000001-0000-4000-8000-000000000000"

    private fun first(state: StrengthEditorState) = state.exercises.first()

    @Test
    fun aLibraryNameLocksItsMeasureAndClearsFieldsThatNoLongerApply() {
        var state = StrengthEditor.new(today)
        state = StrengthEditor.updateSet(state, 0, 0, SetInput(weight = "20", reps = "8"))
        state = StrengthEditor.setName(state, 0, "引体向上", library)
        assertEquals(StrengthMeasure.REPS, first(state).measure)
        assertTrue(first(state).measureLocked)
        assertEquals(SetInput(reps = "8"), first(state).sets[0])
        // A locked measure cannot be switched; the server would reject sets that disagree with it.
        state = StrengthEditor.setMeasure(state, 0, StrengthMeasure.WEIGHT_REPS)
        assertEquals(StrengthMeasure.REPS, first(state).measure)
        state = StrengthEditor.setName(state, 0, "单腿硬拉", library)
        assertFalse(first(state).measureLocked)
        state = StrengthEditor.setMeasure(state, 0, StrengthMeasure.DURATION)
        assertEquals(StrengthMeasure.DURATION, first(state).measure)
    }

    @Test
    fun nameMatchingIgnoresCaseAndSurroundingSpaces() {
        val lib = listOf(StrengthExerciseOption("Face Pull", StrengthMeasure.WEIGHT_REPS))
        val state = StrengthEditor.setName(StrengthEditor.new(today), 0, " face pull ", lib)
        assertTrue(first(state).measureLocked)
    }

    @Test
    fun aNewSetCopiesThePreviousOneUpToTheServerLimit() {
        var state = StrengthEditor.updateSet(StrengthEditor.new(today), 0, 0, SetInput(weight = "45", reps = "10"))
        state = StrengthEditor.addSet(state, 0)
        assertEquals(listOf(SetInput("45", "10"), SetInput("45", "10")), first(state).sets)
        repeat(40) { state = StrengthEditor.addSet(state, 0) }
        assertEquals(StrengthMath.MAX_SETS_PER_EXERCISE, first(state).sets.size)
    }

    @Test
    fun removingTheLastSetOrExerciseLeavesOneBlankRow() {
        var state = StrengthEditor.updateSet(StrengthEditor.new(today), 0, 0, SetInput(reps = "5"))
        state = StrengthEditor.removeSet(state, 0, 0)
        assertEquals(listOf(SetInput()), first(state).sets)
        state = StrengthEditor.removeExercise(state, 0)
        assertEquals(1, state.exercises.size)
        assertTrue(first(state).isBlank)
    }

    @Test
    fun theDateCannotMovePastToday() {
        var state = StrengthEditor.setDate(StrengthEditor.new(today), today.plusDays(1), today)
        assertEquals(today, state.date)
        state = StrengthEditor.setDate(state, today.minusDays(3), today)
        assertEquals(today.minusDays(3), state.date)
    }

    @Test
    fun draftSkipsBlankRowsAndKeepsMeasureSpecificFields() {
        var state = StrengthEditor.new(today)
        state = StrengthEditor.setName(state, 0, "坐姿划船", library)
        state = StrengthEditor.updateSet(state, 0, 0, SetInput(weight = "52.5", reps = "10"))
        state = StrengthEditor.addSet(state, 0)
        state = StrengthEditor.addSet(state, 0)
        state = StrengthEditor.updateSet(state, 0, 2, SetInput())
        state = StrengthEditor.addExercise(state)
        state = StrengthEditor.setName(state, 1, "平板支撑", library)
        state = StrengthEditor.updateSet(state, 1, 0, SetInput(duration = "60"))
        state = StrengthEditor.addExercise(state)

        val draft = StrengthEditor.toDraft(state, key, "Asia/Shanghai").getOrThrow()
        assertEquals("2026-12-16", draft.workoutDate)
        assertEquals(2, draft.exercises.size)
        assertEquals(List(2) { StrengthSetDraft(weightKg = 52.5, reps = 10) }, draft.exercises[0].sets)
        assertEquals(listOf(StrengthSetDraft(durationSeconds = 60)), draft.exercises[1].sets)
        assertEquals(1050.0, draft.volumeKg, 0.0)
    }

    @Test
    fun aBlankWeightIsSentAsNoWeight() {
        var state = StrengthEditor.setName(StrengthEditor.new(today), 0, "坐姿划船", library)
        state = StrengthEditor.updateSet(state, 0, 0, SetInput(reps = "12"))
        val set = StrengthEditor.toDraft(state, key, "UTC").getOrThrow().exercises[0].sets[0]
        assertNull(set.weightKg)
        assertEquals(12, set.reps)
    }

    @Test
    fun everyProblemIsReportedAtOnce() {
        var state = StrengthEditor.new(today)
        state = StrengthEditor.updateSet(state, 0, 0, SetInput(weight = "20.125", reps = "8"))
        state = StrengthEditor.addExercise(state)
        state = StrengthEditor.setName(state, 1, "引体向上", library)
        state = StrengthEditor.addExercise(state)
        state = StrengthEditor.setName(state, 2, "高位下拉", library)
        state = StrengthEditor.updateSet(state, 2, 0, SetInput(weight = "40"))

        val error = StrengthEditor.toDraft(state, key, "UTC").exceptionOrNull() as StrengthFormException
        assertEquals("请填写动作名称", error.fieldErrors[StrengthEditor.nameKey(0)])
        assertEquals("重量最多两位小数", error.fieldErrors[StrengthEditor.setKey(0, 0)])
        assertEquals("至少填写一组", error.fieldErrors[StrengthEditor.setKey(1, 0)])
        assertEquals("需要填写次数", error.fieldErrors[StrengthEditor.setKey(2, 0)])
        assertEquals("有 4 处需要修改", error.message)

        // Editing a field clears only that field's error.
        state = StrengthEditor.withErrors(state, error)
        state = StrengthEditor.setName(state, 0, "哑铃弯举", library)
        assertNull(state.errors[StrengthEditor.nameKey(0)])
        assertEquals(3, state.errors.size)
    }

    @Test
    fun anEmptyFormAsksForAnExercise() {
        val error = StrengthEditor.toDraft(StrengthEditor.new(today), key, "UTC").exceptionOrNull()
        assertEquals("至少记录一个动作", error?.message)
    }

    @Test
    fun suggestionsFilterByTextAndSkipNamesAlreadyInTheWorkout() {
        assertEquals(
            listOf("坐姿划船", "高位下拉"),
            StrengthEditor.suggestions(library, "", setOf("引体向上", "平板支撑")).map { it.name },
        )
        assertEquals(listOf("坐姿划船"), StrengthEditor.suggestions(library, "划", emptySet()).map { it.name })
        assertTrue(StrengthEditor.suggestions(library, "坐姿划船", emptySet()).isEmpty())
    }

    @Test
    fun weightsAndCountsAreParsedLikeTheServerChecksThem() {
        assertEquals(62.5, StrengthMath.parseWeight("62，5").getOrThrow()!!, 0.0)
        assertNull(StrengthMath.parseWeight(" ").getOrThrow())
        assertTrue(StrengthMath.parseWeight("1000.01").isFailure)
        assertTrue(StrengthMath.parseWeight("-1").isFailure)
        assertTrue(StrengthMath.parseCount("1001", StrengthMath.MAX_REPS, "次数").isFailure)
        assertEquals("1,240 kg", StrengthMath.formatVolume(1240.0))
        assertEquals("62.5 kg", StrengthMath.formatVolume(62.5))
        assertEquals("12.3 t", StrengthMath.formatVolume(12_345.0))
    }

    @Test
    fun archivedOwnExerciseLocksMeasureButIsHiddenFromSuggestionsAndPresetsStayEditable() {
        val mixed = listOf(
            StrengthExerciseOption("归档平板", StrengthMeasure.DURATION, "core", fromOwnLibrary = true, archived = true),
            StrengthExerciseOption("内置引体", StrengthMeasure.REPS, "back", fromOwnLibrary = false, archived = false),
        )
        assertEquals(listOf("内置引体"), StrengthEditor.suggestions(mixed, "", emptySet()).map { it.name })

        var state = StrengthEditor.setName(StrengthEditor.new(today), 0, "归档平板", mixed)
        assertEquals(StrengthMeasure.DURATION, first(state).measure)
        assertTrue(first(state).measureLocked)

        state = StrengthEditor.setName(StrengthEditor.new(today), 0, "内置引体", mixed)
        assertEquals(StrengthMeasure.REPS, first(state).measure)
        assertFalse(first(state).measureLocked)
        state = StrengthEditor.setMeasure(state, 0, StrengthMeasure.WEIGHT_REPS)
        assertEquals(StrengthMeasure.WEIGHT_REPS, first(state).measure)
    }

    @Test
    fun changingMeasureClearsStaleSetErrorsAndNameClipPreservesSurrogatePairs() {
        var state = StrengthEditor.new(today)
        state = StrengthEditor.setName(state, 0, "自定义动作", emptyList())
        state = StrengthEditor.updateSet(state, 0, 0, SetInput(weight = "20.125", reps = "8"))
        val err = StrengthEditor.toDraft(state, key, "UTC").exceptionOrNull() as StrengthFormException
        state = StrengthEditor.withErrors(state, err)
        assertTrue(StrengthEditor.setKey(0, 0) in state.errors)

        state = StrengthEditor.setMeasure(state, 0, StrengthMeasure.DURATION)
        assertFalse(StrengthEditor.setKey(0, 0) in state.errors)

        val emojiName = "a".repeat(59) + "💪" + "b"
        val clipped = first(StrengthEditor.setName(StrengthEditor.new(today), 0, emojiName, emptyList())).name
        assertFalse(Character.isHighSurrogate(clipped.last()))
        assertEquals(60, clipped.codePointCount(0, clipped.length))
    }
}
