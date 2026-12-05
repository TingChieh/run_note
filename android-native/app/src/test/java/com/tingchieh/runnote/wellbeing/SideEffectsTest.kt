package com.tingchieh.runnote.wellbeing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SideEffectsTest {

    private val day = LocalDate.parse("2026-12-03")
    private fun row(id: String, name: String) = Symptom(id, day, "dose", name, null, null, null, null)

    @Test
    fun choicesFollowTheWebOrderOnceEachInAnyCase() {
        val choices = SideEffects.choices(
            medicine = listOf("Tremor", "头晕"),
            known = listOf("tremor", "口干", "恶心"),
            selected = listOf("口干", "Rash"),
        )
        assertEquals(
            listOf("Tremor", "头晕", "困倦、嗜睡", "恶心", "头痛", "心悸", "出汗", "失眠", "食欲变化", "坐立不安", "口干", "Rash"),
            choices,
        )
    }

    @Test
    fun withoutAMedicineTheNineCommonOnesLead() {
        assertEquals(MedicationLimits.COMMON_SYMPTOMS, SideEffects.choices(emptyList(), emptyList(), emptyList()))
        assertEquals(listOf("困倦、嗜睡", "头晕", "恶心", "头痛", "心悸", "出汗", "失眠", "食欲变化", "坐立不安"), MedicationLimits.COMMON_SYMPTOMS)
    }

    @Test
    fun planRemovesUntickedAddsNewAndLeavesTheRest() {
        val current = listOf(row("a", "头晕"), row("b", "Nausea"), row("c", "头晕"))
        val plan = SideEffects.plan(current, listOf("nausea", "失眠", "失眠", "SLEEPY", "sleepy"))
        assertEquals(listOf(row("a", "头晕"), row("c", "头晕")), plan.remove)
        assertEquals(listOf("失眠", "SLEEPY"), plan.add)
        assertTrue(SideEffects.plan(current, listOf("头晕", "NAUSEA")).isEmpty)
    }

    @Test
    fun theTypedNameJoinsTheTickedOnesTrimmedAndOnce() {
        val form = DoseForm(effects = listOf("头晕"), otherEffect = "  手抖  ")
        assertEquals(FormCheck.Valid(listOf("头晕", "手抖")), MedicationValidation.validateEffects(form))
        assertEquals(FormCheck.Valid(listOf("Tremor")), MedicationValidation.validateEffects(DoseForm(effects = listOf("Tremor"), otherEffect = "tremor")))
        assertEquals(FormCheck.Valid(listOf("头晕")), MedicationValidation.validateEffects(DoseForm(effects = listOf("头晕"), otherEffect = "   ")))
    }

    @Test
    fun aTooLongOrMultiLineTypedNameIsRefused() {
        val forty = "😀".repeat(40)
        assertEquals(FormCheck.Valid(listOf(forty)), MedicationValidation.validateEffects(DoseForm(otherEffect = forty)))
        listOf("😀".repeat(41), "a\nb", "a\u0000b").forEach { text ->
            val check = MedicationValidation.validateEffects(DoseForm(otherEffect = text))
            assertTrue(text, check is FormCheck.Invalid && DoseField.EFFECTS in check.errors)
        }
        assertEquals("副作用名称最多 40 字", (MedicationValidation.validateEffects(DoseForm(otherEffect = "长".repeat(41))) as FormCheck.Invalid).errors[DoseField.EFFECTS])
    }

    @Test
    fun doneMovesTheTypedNameIntoTheTickedOnes() {
        val (form, problem) = MedicationValidation.addOtherEffect(DoseForm(effects = listOf("头晕"), otherEffect = " 手抖"))
        assertEquals(null, problem)
        assertEquals(listOf("头晕", "手抖"), form.effects)
        assertEquals("", form.otherEffect)
        val (kept, refused) = MedicationValidation.addOtherEffect(DoseForm(otherEffect = "长".repeat(41)))
        assertEquals("长".repeat(41), kept.otherEffect)
        assertFalse(refused.isNullOrEmpty())
    }

    @Test
    fun serverNamesMustBeOneTrimmedLine() {
        assertTrue(MedicationValidation.isSymptomName("头晕"))
        assertFalse(MedicationValidation.isSymptomName(""))
        assertFalse(MedicationValidation.isSymptomName(" 头晕"))
        assertFalse(MedicationValidation.isSymptomName("头\t晕"))
        assertFalse(MedicationValidation.isSymptomName("\u007f"))
    }
}
