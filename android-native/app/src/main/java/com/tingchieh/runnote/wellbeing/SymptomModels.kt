package com.tingchieh.runnote.wellbeing

import java.time.LocalDate
import java.time.OffsetDateTime

/** Bounds of `SymptomInput` / `SymptomView` (backend/app/modules/wellbeing/schema.py). */
object SymptomLimits {
    /** Code points, as Python's `len` counts them. */
    const val NAME_MAX = 40
    val SEVERITY = 0..10
    val DURATION_MINUTES = 1..10080
}

/**
 * `SymptomView`: one side effect noted on a day. [doseId] is the dose it was written with; old data
 * may have none. The dose editor only writes the name: severity, onset, duration and "affects daily
 * life" are shown nowhere on the device and are always sent as null.
 */
data class Symptom(
    val id: String,
    val entryDate: LocalDate,
    val doseId: String?,
    val symptom: String,
    val severity: Int?,
    val onsetAt: OffsetDateTime?,
    val durationMinutes: Int?,
    val affectsDailyLife: Boolean?,
)

/** `SymptomNameView`: a name the owner has logged before, offered as a one-tap choice. */
data class SymptomName(val id: String, val name: String, val eventCount: Int)

/** A validated `SymptomInput` for one dose: the only fields that are ever filled in. */
data class SymptomPayload(val entryDate: LocalDate, val doseId: String, val symptom: String)

/** The side effects to remove from a dose and the names to add to it. */
data class SideEffectPlan(val remove: List<Symptom>, val add: List<String>) {
    val isEmpty: Boolean get() = remove.isEmpty() && add.isEmpty()
}

/**
 * Side-effect names as the Web journal treats them (`WellbeingDayEditor.svelte`): the same name in
 * any case is one name, and the first spelling and order are kept.
 */
object SideEffects {
    fun same(a: String, b: String): Boolean = a.equals(b, ignoreCase = true)

    fun List<String>.containsName(name: String): Boolean = any { same(it, name) }

    fun distinct(names: List<String>): List<String> {
        val result = ArrayList<String>(names.size)
        names.forEach { if (!result.containsName(it)) result += it }
        return result
    }

    /**
     * The one-tap choices of the dose editor: the medicine's own side effects first, then the
     * built-in common ones, then the owner's earlier names, then whatever is already selected.
     */
    fun choices(medicine: List<String>, known: List<String>, selected: List<String>): List<String> =
        distinct(medicine + MedicationLimits.COMMON_SYMPTOMS + known + selected)

    /**
     * What a save changes on one dose: [current] rows whose name is no longer wanted go, [wanted]
     * names with no row yet are added. Rows whose name stays are not touched (a repeated old row
     * included), so saving twice never writes a name twice.
     */
    fun plan(current: List<Symptom>, wanted: List<String>): SideEffectPlan = SideEffectPlan(
        remove = current.filter { row -> !wanted.containsName(row.symptom) },
        add = distinct(wanted).filter { name -> current.none { same(it.symptom, name) } },
    )
}
