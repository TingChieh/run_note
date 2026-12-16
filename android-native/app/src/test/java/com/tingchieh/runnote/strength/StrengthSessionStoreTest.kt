package com.tingchieh.runnote.strength

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate

class StrengthSessionStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val account = "https://run.example|user-1"
    private val other = "https://run.example|user-2"

    private fun snapshot(accountKey: String, ticked: Boolean = true): StrengthSessionSnapshot {
        var editor = StrengthEditor.new(LocalDate.of(2026, 12, 16), "00000001-0000-4000-8000-000000000000")
        editor = StrengthEditor.setName(editor, 0, "坐姿划船", emptyList())
        editor = StrengthEditor.updateSet(editor, 0, 0, SetInput(weight = "50", reps = "10", done = ticked))
        return StrengthSessionSnapshot.of(accountKey, editor, createdAtMs = 10, updatedAtMs = 20)
    }

    @Test
    fun aSavedWorkoutIsReadBackByANewStoreAsAfterAProcessRestart() {
        val file = File(folder.root, StrengthSessionStore.FILE_NAME)
        FileStrengthSessionStore(file).save(snapshot(account))
        val restored = FileStrengthSessionStore(file).load(account)
        assertEquals(snapshot(account), restored)
        assertEquals(snapshot(account).toEditor(), restored?.toEditor())
    }

    @Test
    fun eachAccountHasItsOwnWorkoutAndClearingOneKeepsTheOther() {
        val store = FileStrengthSessionStore(File(folder.root, StrengthSessionStore.FILE_NAME))
        store.save(snapshot(account))
        store.save(snapshot(other, ticked = false))
        assertEquals(true, store.load(account)?.exercises?.single()?.sets?.single()?.done)
        assertEquals(false, store.load(other)?.exercises?.single()?.sets?.single()?.done)
        store.clear(account)
        assertNull(store.load(account))
        assertEquals(snapshot(other, ticked = false), store.load(other))
    }

    @Test
    fun aCorruptFileIsSetAsideInsteadOfCrashing() {
        val file = File(folder.root, StrengthSessionStore.FILE_NAME).apply { writeText("{not json") }
        assertNull(FileStrengthSessionStore(file).load(account))
        assertTrue(File(folder.root, "${StrengthSessionStore.FILE_NAME}.corrupt").exists())
    }

    @Test
    fun clearingHistoryRemovesOnlyTheAffectedAccountAndExerciseOnDisk() {
        val file = File(folder.root, StrengthStore.FILE_NAME)
        val store = FileStrengthStore(file)
        val last = StrengthLastPerformance("2026-12-16", listOf(StrengthSetDraft(reps = 8)))
        store.saveLastPerformance(account, "bench", last)
        store.saveLastPerformance(account, "row", last)
        store.saveLastPerformance(other, "bench", last)
        store.saveLastPerformance(account, "bench", null)
        val restored = FileStrengthStore(file)
        assertEquals(mapOf("row" to last), restored.lastPerformance(account))
        assertEquals(mapOf("bench" to last), restored.lastPerformance(other))
    }

    @Test
    fun theCacheKeepsOnlyTheMostRecentLastPerformances() {
        val store = FileStrengthStore(File(folder.root, StrengthStore.FILE_NAME))
        repeat(StrengthStore.KEEP_LAST_PERFORMANCE + 5) { index ->
            store.saveLastPerformance(account, "e$index", StrengthLastPerformance("2026-12-16", listOf(StrengthSetDraft(reps = index))))
        }
        assertTrue("e4" !in store.lastPerformance(account))
        // Rewriting the oldest entry moves it to the newest end, so the next insert drops e6 instead.
        store.saveLastPerformance(account, "e5", StrengthLastPerformance("2026-12-17", listOf(StrengthSetDraft(reps = 1))))
        store.saveLastPerformance(account, "new", StrengthLastPerformance("2026-12-17", listOf(StrengthSetDraft(reps = 2))))
        val kept = FileStrengthStore(File(folder.root, StrengthStore.FILE_NAME)).lastPerformance(account)
        assertEquals(StrengthStore.KEEP_LAST_PERFORMANCE, kept.size)
        assertTrue("e5" in kept)
        assertTrue("e6" !in kept)
        assertTrue("new" in kept)
        assertEquals("2026-12-17", kept["e5"]?.workoutDate)
    }
}
