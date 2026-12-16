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
        StrengthExerciseOption("坐姿划船", StrengthMeasure.WEIGHT_REPS, "back", id = "00000000-0000-4000-8000-0000000000a1"),
        StrengthExerciseOption("引体向上", StrengthMeasure.REPS, "back"),
        StrengthExerciseOption("平板支撑", StrengthMeasure.DURATION, "core"),
        StrengthExerciseOption("高位下拉", StrengthMeasure.WEIGHT_REPS, "back"),
    )
    private val key = "00000001-0000-4000-8000-000000000000"
    private val template = StrengthTemplate(
        id = "00000000-0000-4000-8000-0000000000c1",
        name = "推日",
        exercises = listOf(
            StrengthTemplateExercise(
                exerciseId = "00000000-0000-4000-8000-0000000000b1",
                name = "杠铃卧推",
                measure = StrengthMeasure.WEIGHT_REPS,
                sets = listOf(
                    StrengthSetDraft(weightKg = 40.0, reps = 10, isWarmup = true),
                    StrengthSetDraft(weightKg = 60.0, reps = 8),
                    StrengthSetDraft(weightKg = 60.0, reps = 8),
                ),
            ),
            StrengthTemplateExercise(
                exerciseId = "00000000-0000-4000-8000-0000000000b2",
                name = "平板支撑",
                measure = StrengthMeasure.DURATION,
                sets = listOf(StrengthSetDraft(durationSeconds = 60)),
            ),
        ),
    )

    private fun new() = StrengthEditor.new(today, key)
    private fun first(state: StrengthEditorState) = state.exercises.first()
    private fun SetInput.ticked() = copy(done = true)

    @Test
    fun aLibraryNameLocksItsMeasureAndClearsFieldsThatNoLongerApply() {
        var state = new()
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
    fun aLibraryNameCarriesItsIdForLastTimeLookups() {
        var state = StrengthEditor.setName(new(), 0, "坐姿划船", library)
        assertEquals("00000000-0000-4000-8000-0000000000a1", first(state).exerciseId)
        state = StrengthEditor.setName(state, 0, "坐姿划船2", library)
        assertNull(first(state).exerciseId)
    }

    @Test
    fun nameMatchingIgnoresCaseAndSurroundingSpaces() {
        val lib = listOf(StrengthExerciseOption("Face Pull", StrengthMeasure.WEIGHT_REPS))
        val state = StrengthEditor.setName(new(), 0, " face pull ", lib)
        assertTrue(first(state).measureLocked)
    }

    @Test
    fun aNewSetCopiesTheNumbersButIsNeitherTickedNorAWarmUp() {
        var state = StrengthEditor.updateSet(new(), 0, 0, SetInput(weight = "45", reps = "10", warmup = true, done = true))
        state = StrengthEditor.addSet(state, 0)
        assertEquals(SetInput("45", "10"), first(state).sets[1])
        repeat(40) { state = StrengthEditor.addSet(state, 0) }
        assertEquals(StrengthMath.MAX_SETS_PER_EXERCISE, first(state).sets.size)
    }

    @Test
    fun removingTheLastSetOrExerciseLeavesOneBlankRow() {
        var state = StrengthEditor.updateSet(new(), 0, 0, SetInput(reps = "5"))
        state = StrengthEditor.removeSet(state, 0, 0)
        assertEquals(listOf(SetInput()), first(state).sets)
        state = StrengthEditor.removeExercise(state, 0)
        assertEquals(1, state.exercises.size)
        assertTrue(first(state).isBlank)
    }

    @Test
    fun theDateCannotMovePastToday() {
        var state = StrengthEditor.setDate(new(), today.plusDays(1), today)
        assertEquals(today, state.date)
        state = StrengthEditor.setDate(state, today.minusDays(3), today)
        assertEquals(today.minusDays(3), state.date)
    }

    @Test
    fun onlyTickedSetsAreSavedAndExercisesWithoutAnyAreSkipped() {
        var state = new()
        state = StrengthEditor.setName(state, 0, "坐姿划船", library)
        state = StrengthEditor.updateSet(state, 0, 0, SetInput(weight = "52.5", reps = "10"))
        state = StrengthEditor.addSet(state, 0)
        state = StrengthEditor.addSet(state, 0)
        state = StrengthEditor.toggleDone(state, 0, 0)
        state = StrengthEditor.toggleDone(state, 0, 1)
        // The third set is still the plan: not ticked, so not saved, even with a bad number.
        state = StrengthEditor.updateSet(state, 0, 2, SetInput(weight = "abc", reps = "10"))
        state = StrengthEditor.addExercise(state)
        state = StrengthEditor.setName(state, 1, "平板支撑", library)
        state = StrengthEditor.updateSet(state, 1, 0, SetInput(duration = "60").ticked())
        state = StrengthEditor.addExercise(state)
        state = StrengthEditor.setName(state, 2, "高位下拉", library)
        state = StrengthEditor.updateSet(state, 2, 0, SetInput(weight = "40", reps = "12"))

        assertEquals("已完成 3/5 组", "已完成 ${state.doneSets}/${state.totalSets} 组")
        val draft = StrengthEditor.toDraft(state, "Asia/Shanghai").getOrThrow()
        assertEquals(key, draft.idempotencyKey)
        assertEquals("2026-12-16", draft.workoutDate)
        assertEquals(listOf("坐姿划船", "平板支撑"), draft.exercises.map { it.name })
        assertEquals(List(2) { StrengthSetDraft(weightKg = 52.5, reps = 10) }, draft.exercises[0].sets)
        assertEquals(listOf(StrengthSetDraft(durationSeconds = 60)), draft.exercises[1].sets)
        assertEquals(1050.0, draft.volumeKg, 0.0)
        assertNull("a blank workout is named by the server", draft.title)
        assertNull(draft.perceivedEffort)
    }

    @Test
    fun warmUpSetsAreSentAsSuchAndLeftOutOfTheVolume() {
        var state = StrengthEditor.setName(new(), 0, "坐姿划船", library)
        state = StrengthEditor.updateSet(state, 0, 0, SetInput(weight = "20", reps = "10").ticked())
        state = StrengthEditor.toggleWarmup(state, 0, 0)
        state = StrengthEditor.addSet(state, 0)
        state = StrengthEditor.updateSet(state, 0, 1, SetInput(weight = "50", reps = "8").ticked())
        val draft = StrengthEditor.toDraft(state, "UTC").getOrThrow()
        assertEquals(
            listOf(StrengthSetDraft(20.0, 10, isWarmup = true), StrengthSetDraft(50.0, 8)),
            draft.exercises.single().sets,
        )
        assertEquals(400.0, draft.volumeKg, 0.0)
        assertEquals(1, state.doneWarmups)
    }

    @Test
    fun aBlankWeightIsSentAsNoWeight() {
        var state = StrengthEditor.setName(new(), 0, "坐姿划船", library)
        state = StrengthEditor.updateSet(state, 0, 0, SetInput(reps = "12").ticked())
        val set = StrengthEditor.toDraft(state, "UTC").getOrThrow().exercises[0].sets[0]
        assertNull(set.weightKg)
        assertEquals(12, set.reps)
    }

    @Test
    fun everyProblemInTickedSetsIsReportedAtOnce() {
        var state = new()
        state = StrengthEditor.updateSet(state, 0, 0, SetInput(weight = "20.125", reps = "8").ticked())
        state = StrengthEditor.addExercise(state)
        state = StrengthEditor.setName(state, 1, "引体向上", library)
        state = StrengthEditor.updateSet(state, 1, 0, SetInput().ticked())
        state = StrengthEditor.addExercise(state)
        state = StrengthEditor.setName(state, 2, "高位下拉", library)
        state = StrengthEditor.updateSet(state, 2, 0, SetInput(weight = "40").ticked())

        val error = StrengthEditor.toDraft(state, "UTC").exceptionOrNull() as StrengthFormException
        assertEquals("请填写动作名称", error.fieldErrors[StrengthEditor.nameKey(0)])
        assertEquals("重量最多两位小数", error.fieldErrors[StrengthEditor.setKey(0, 0)])
        assertEquals("需要填写次数", error.fieldErrors[StrengthEditor.setKey(1, 0)])
        assertEquals("需要填写次数", error.fieldErrors[StrengthEditor.setKey(2, 0)])
        assertEquals("有 4 处需要修改", error.message)

        // Editing a field clears only that field's error.
        state = StrengthEditor.withErrors(state, error)
        state = StrengthEditor.setName(state, 0, "哑铃弯举", library)
        assertNull(state.errors[StrengthEditor.nameKey(0)])
        assertEquals(3, state.errors.size)
    }

    @Test
    fun nothingTickedAsksForATick() {
        var state = StrengthEditor.setName(new(), 0, "坐姿划船", library)
        state = StrengthEditor.updateSet(state, 0, 0, SetInput(weight = "50", reps = "8"))
        assertFalse(state.canFinish)
        assertEquals("还没有打勾完成的组", StrengthEditor.toDraft(state, "UTC").exceptionOrNull()?.message)
    }

    @Test
    fun aTemplateBecomesThePlanWithNothingTickedAndNamesTheWorkout() {
        var state = StrengthEditor.fromTemplate(today, key, template)
        assertEquals(listOf("杠铃卧推", "平板支撑"), state.exercises.map { it.name })
        assertTrue(state.exercises.all { it.fromTemplate && it.measureLocked && it.exerciseId != null })
        assertEquals(SetInput(weight = "40", reps = "10", warmup = true), first(state).sets[0])
        assertEquals(SetInput(duration = "60"), state.exercises[1].sets[0])
        assertEquals(0, state.doneSets)
        assertTrue("a template workout is worth keeping before any tick", state.hasContent)

        state = StrengthEditor.toggleDone(state, 0, 1)
        state = StrengthEditor.setEffort(state, 7)
        val draft = StrengthEditor.toDraft(state, "UTC").getOrThrow()
        assertEquals("推日", draft.title)
        assertEquals(7, draft.perceivedEffort)
        assertEquals(listOf(StrengthSetDraft(60.0, 8)), draft.exercises.single().sets)
    }

    @Test
    fun stepsMoveByTheWebIncrementsWithinTheServerRange() {
        var state = StrengthEditor.updateSet(new(), 0, 0, SetInput(weight = "60", reps = "8"))
        state = StrengthEditor.step(state, 0, 0, SetField.WEIGHT, 1)
        assertEquals("62.5", first(state).sets[0].weight)
        state = StrengthEditor.step(state, 0, 0, SetField.WEIGHT, -3)
        assertEquals("55", first(state).sets[0].weight)
        state = StrengthEditor.step(state, 0, 0, SetField.REPS, -20)
        assertEquals("0", first(state).sets[0].reps)
        state = StrengthEditor.step(state, 0, 0, SetField.WEIGHT, 1000)
        assertEquals("1000", first(state).sets[0].weight)
        state = StrengthEditor.updateSet(state, 0, 0, SetInput(duration = "86398"))
        state = StrengthEditor.step(state, 0, 0, SetField.DURATION, 1)
        assertEquals("86400", first(state).sets[0].duration)
    }

    @Test
    fun anEmptyNumberStepsOnFromTheSetAbove() {
        var state = StrengthEditor.updateSet(new(), 0, 0, SetInput(weight = "42.5", reps = "8"))
        state = StrengthEditor.addSet(state, 0)
        state = StrengthEditor.updateSet(state, 0, 1, SetInput())
        state = StrengthEditor.step(state, 0, 1, SetField.WEIGHT, 1)
        assertEquals("45", first(state).sets[1].weight)
        state = StrengthEditor.step(new(), 0, 0, SetField.REPS, 1)
        assertEquals("1", first(state).sets[0].reps)
    }

    @Test
    fun lastTimeFillsOnlyAnEmptyExercise() {
        val last = StrengthLastPerformance(
            workoutDate = "2026-12-14",
            sets = listOf(StrengthSetDraft(40.0, 10, isWarmup = true), StrengthSetDraft(60.0, 8)),
        )
        var state = StrengthEditor.setName(new(), 0, "坐姿划船", library)
        state = StrengthEditor.fillFromLast(state, 0, last)
        assertEquals(
            listOf(SetInput(weight = "40", reps = "10", warmup = true), SetInput(weight = "60", reps = "8")),
            first(state).sets,
        )
        state = StrengthEditor.updateSet(state, 0, 1, SetInput(weight = "65", reps = "8"))
        assertEquals(state, StrengthEditor.fillFromLast(state, 0, last))
    }

    @Test
    fun exercisesReorderWithinBounds() {
        var state = StrengthEditor.fromTemplate(today, key, template)
        state = StrengthEditor.moveExercise(state, state.exercises[1].key, -1)
        assertEquals(listOf("平板支撑", "杠铃卧推"), state.exercises.map { it.name })
        assertEquals(state, StrengthEditor.moveExercise(state, state.exercises[0].key, -1))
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

        var state = StrengthEditor.setName(new(), 0, "归档平板", mixed)
        assertEquals(StrengthMeasure.DURATION, first(state).measure)
        assertTrue(first(state).measureLocked)

        state = StrengthEditor.setName(new(), 0, "内置引体", mixed)
        assertEquals(StrengthMeasure.REPS, first(state).measure)
        assertFalse(first(state).measureLocked)
        state = StrengthEditor.setMeasure(state, 0, StrengthMeasure.WEIGHT_REPS)
        assertEquals(StrengthMeasure.WEIGHT_REPS, first(state).measure)
    }

    @Test
    fun changingMeasureClearsStaleSetErrorsAndNameClipPreservesSurrogatePairs() {
        var state = new()
        state = StrengthEditor.setName(state, 0, "自定义动作", emptyList())
        state = StrengthEditor.updateSet(state, 0, 0, SetInput(weight = "20.125", reps = "8").ticked())
        val err = StrengthEditor.toDraft(state, "UTC").exceptionOrNull() as StrengthFormException
        state = StrengthEditor.withErrors(state, err)
        assertTrue(StrengthEditor.setKey(0, 0) in state.errors)

        state = StrengthEditor.setMeasure(state, 0, StrengthMeasure.DURATION)
        assertFalse(StrengthEditor.setKey(0, 0) in state.errors)

        val emojiName = "a".repeat(59) + "💪" + "b"
        val clipped = first(StrengthEditor.setName(new(), 0, emojiName, emptyList())).name
        assertFalse(Character.isHighSurrogate(clipped.last()))
        assertEquals(60, clipped.codePointCount(0, clipped.length))
    }

    @Test
    fun theSessionSnapshotRoundTripsTheEditor() {
        var state = StrengthEditor.fromTemplate(today, key, template)
        state = StrengthEditor.toggleDone(state, 0, 0)
        state = StrengthEditor.setEffort(state, 6)
        val restored = StrengthSessionSnapshot.of("acct", state, createdAtMs = 1, updatedAtMs = 2).toEditor()
        assertEquals(state, restored)
    }
}
