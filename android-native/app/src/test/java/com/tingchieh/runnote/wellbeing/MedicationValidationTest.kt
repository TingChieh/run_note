package com.tingchieh.runnote.wellbeing

import com.tingchieh.runnote.testing.medication
import com.tingchieh.runnote.testing.recordId
import com.tingchieh.runnote.testing.stock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId

class MedicationValidationTest {

    private val shanghai = ZoneId.of("Asia/Shanghai")
    private val today = LocalDate.parse("2026-12-03")
    private val now = Instant.parse("2026-12-03T02:00:00Z") // 10:00 in Shanghai

    private fun <T, F> FormCheck<T, F>.valid(): T = (this as? FormCheck.Valid)?.value ?: error("expected valid, got $this")

    private fun <T, F> FormCheck<T, F>.errors(): Map<F, String> = (this as? FormCheck.Invalid)?.errors ?: error("expected invalid, got $this")

    @Test
    fun timesCanBeTypedOnADigitsOnlyKeypad() {
        val expected = LocalTime.of(8, 30)
        listOf("08:30", "8:30", "08：30", "8.30", "0830", "830", " 0830 ").forEach {
            assertEquals(it, expected, MedicationValidation.clock(it))
        }
        assertEquals(LocalTime.of(23, 5), MedicationValidation.clock("2305"))
        listOf("", "8", "83", "2460", "0860", "12345", "8:3", "ab:cd").forEach {
            assertNull(it, MedicationValidation.clock(it))
        }
        val batch = MedicationValidation.validateBatch(BatchForm("2026-12-01", "2026-12-02", listOf("0800", "08:00")), medication(), today)
        assertEquals("时间点不能重复", batch.errors()[BatchField.TIMES])
    }

    // region Medicines

    @Test
    fun aNewMedicineMatchesTheServerBounds() {
        val ok = MedicationValidation.validateNew(
            MedicationForm(name = "  合成药A ", pillsPerBox = "28", strength = "12.50", strengthUnit = "mg", defaultPills = "1.5", initialBoxes = "1", initialLoose = "3"),
        ).valid()
        assertEquals("合成药A", ok.payload.name)
        assertEquals(28, ok.payload.pillsPerBox)
        assertEquals("12.5", ok.payload.strengthAmount!!.toPlainString())
        assertEquals(StockPayload(1, BigDecimal(3)), ok.initialStock)

        val bad = MedicationValidation.validateNew(
            MedicationForm(name = "", pillsPerBox = "0", strength = "1.2345", defaultPills = "1001", countUnit = "很长很长很长很长的单位"),
        ).errors()
        assertEquals(
            setOf(MedicationField.NAME, MedicationField.PILLS_PER_BOX, MedicationField.STRENGTH, MedicationField.DEFAULT_PILLS, MedicationField.COUNT_UNIT),
            bad.keys,
        )
    }

    @Test
    fun namesRefuseControlCharactersLineBreaksAndOverlength() {
        listOf("合成\u0000药", "合成\n药", "a".repeat(81)).forEach { name ->
            assertTrue(name, MedicationField.NAME in MedicationValidation.validateNew(MedicationForm(name = name)).errors())
        }
        // 80 characters that are each two UTF-16 units still count as 80, as Python's len does.
        val emoji = "💊".repeat(80)
        assertEquals(emoji, MedicationValidation.validateNew(MedicationForm(name = emoji)).valid().payload.name)
    }

    @Test
    fun strengthNeedsBothAmountAndUnitAndBlankClearsBoth() {
        assertTrue(MedicationField.STRENGTH in MedicationValidation.validateNew(MedicationForm(name = "A", strength = "5", strengthUnit = " ")).errors())
        val cleared = MedicationValidation.validateNew(MedicationForm(name = "A", strength = "", strengthUnit = "mg")).valid().payload
        assertNull(cleared.strengthAmount)
        assertNull(cleared.strengthUnit)
    }

    @Test
    fun sideEffectsAreDistinctIgnoringCaseAndCapped() {
        var form = MedicationForm(name = "A")
        listOf("Nausea", "nausea", " 头晕 ").forEach { form = MedicationValidation.addSideEffect(form, it).first }
        assertEquals(listOf("Nausea", "头晕"), form.sideEffects)

        val full = MedicationForm(name = "A", sideEffects = (1..20).map { "s$it" })
        assertEquals("每种药最多 20 个副作用", MedicationValidation.addSideEffect(full, "s21").second)
        assertEquals("副作用名称最多 40 字", MedicationValidation.addSideEffect(form, "x".repeat(41)).second)
        // A typed but not yet added side effect is saved with the medicine.
        val pending = MedicationValidation.validateNew(form.copy(sideEffectText = "失眠")).valid()
        assertEquals(listOf("Nausea", "头晕", "失眠"), pending.payload.sideEffects)
    }

    @Test
    fun initialBoxesNeedABoxSize() {
        val errors = MedicationValidation.validateNew(MedicationForm(name = "A", initialBoxes = "2")).errors()
        assertTrue(errors.getValue(MedicationField.INITIAL_STOCK).contains("每盒几颗"))
        assertNull(MedicationValidation.validateNew(MedicationForm(name = "A", pillsPerBox = "10", initialBoxes = "0")).valid().initialStock)
    }

    @Test
    fun anEditSendsOnlyWhatChanged() {
        val med = medication(pillsPerBox = 28, defaultPills = BigDecimal("1.50"), strength = BigDecimal("12.5"), strengthUnit = "mg", sideEffects = listOf("头晕"))
        val unchanged = MedicationValidation.validateEdit(MedicationForm.of(med), med).valid()
        assertTrue(unchanged.isEmpty)

        val patch = MedicationValidation.validateEdit(MedicationForm.of(med).copy(pillsPerBox = "", strength = "", regimen = Regimen.AS_NEEDED), med).valid()
        assertEquals(MedicationPatch(pillsPerBox = Change(null), strength = Change(null), regimen = Regimen.AS_NEEDED), patch)
    }

    // endregion

    // region Stock

    @Test
    fun stockFollowsTheBoxRuleAndNeverGoesNegative() {
        val noBox = medication(pillsPerBox = null)
        assertTrue(
            MedicationValidation.validateStock(StockForm(boxes = "1"), StockAction.RESTOCK, noBox).errors()
                .getValue(StockField.BOXES).contains("每盒几颗"),
        )
        assertEquals(StockField.PILLS, MedicationValidation.validateStock(StockForm(), StockAction.RESTOCK, noBox).errors().keys.single())
        assertTrue(StockField.PILLS in MedicationValidation.validateStock(StockForm(pills = "-3"), StockAction.COUNT, noBox).errors())
        assertTrue(StockField.PILLS in MedicationValidation.validateStock(StockForm(pills = "1.234"), StockAction.COUNT, noBox).errors())
        assertTrue(StockField.BOXES in MedicationValidation.validateStock(StockForm(boxes = "1.5"), StockAction.COUNT, medication()).errors())
        // A stocktake of nothing is allowed (it records "none left").
        assertEquals(StockPayload(0, BigDecimal.ZERO), MedicationValidation.validateStock(StockForm(), StockAction.COUNT, noBox).valid())
        assertEquals(StockPayload(2, BigDecimal("0.5")), MedicationValidation.validateStock(StockForm("2", "0.5"), StockAction.RESTOCK, medication()).valid())
    }

    // endregion

    // region Doses

    @Test
    fun aDoseHasExactlyOneQuantityAndAnAwareTime() {
        val pills = MedicationValidation.validateNewDose(
            DoseForm(medicationId = recordId(1), name = "合成药A", pills = "1.5", amount = "10", time = "08:30"),
            today, shanghai, now, "颗",
        ).valid()
        assertEquals(DoseQuantity.Pills(BigDecimal("1.5")), pills.quantity)
        assertEquals(OffsetDateTime.parse("2026-12-03T08:30+08:00"), pills.takenAt)
        assertEquals(recordId(1), pills.medicationId)

        val amount = MedicationValidation.validateNewDose(
            DoseForm(name = "合成药B", custom = true, medicationId = recordId(1), mode = QuantityMode.AMOUNT, pills = "2", amount = "12.5", amountUnit = "mg", time = "7：05"),
            today, shanghai, now, "颗",
        ).valid()
        assertEquals(DoseQuantity.Amount(BigDecimal("12.5"), "mg"), amount.quantity)
        assertNull("a typed name is not linked to the chosen chip", amount.medicationId)
    }

    @Test
    fun doseBoundsMatchTheServer() {
        fun errors(form: DoseForm) = MedicationValidation.validateNewDose(form, today, shanghai, now, "颗").errors()
        val base = DoseForm(name = "A", pills = "1", time = "08:00")
        assertTrue(DoseField.QUANTITY in errors(base.copy(pills = "0")))
        assertTrue(DoseField.QUANTITY in errors(base.copy(pills = "1000.01")))
        assertTrue(DoseField.QUANTITY in errors(base.copy(pills = "1.005")))
        assertTrue(DoseField.QUANTITY in errors(base.copy(mode = QuantityMode.AMOUNT, amount = "100001", amountUnit = "mg")))
        assertTrue(DoseField.QUANTITY in errors(base.copy(mode = QuantityMode.AMOUNT, amount = "5", amountUnit = "")))
        assertTrue(DoseField.TIME in errors(base.copy(time = "25:00")))
        assertTrue(DoseField.TIME in errors(base.copy(time = "8")))
        assertEquals("服药时间不能晚于现在", errors(base.copy(time = "10:01")).getValue(DoseField.TIME))
        assertTrue(DoseField.NOTE in errors(base.copy(note = "x".repeat(501))))
        assertTrue(DoseField.NOTE in errors(base.copy(note = "a\u0007b")))
        assertTrue(DoseField.MEDICATION in errors(base.copy(name = " ")))
        // Notes may span lines, and an empty note is sent as null.
        assertEquals("饭后\n服用", MedicationValidation.validateNewDose(base.copy(note = " 饭后\n服用 "), today, shanghai, now, "颗").valid().note)
        assertNull(MedicationValidation.validateNewDose(base.copy(note = "  "), today, shanghai, now, "颗").valid().note)
    }

    @Test
    fun aDoseEditSendsOnlyWhatChangedAndKeepsSeconds() {
        val original = Dose(
            id = recordId(9),
            entryDate = today,
            medicationName = "合成药A",
            medicationId = recordId(1),
            pills = BigDecimal("1.00"),
            doseAmount = null,
            doseUnit = null,
            takenAt = OffsetDateTime.parse("2026-12-03T00:30:42Z"),
            regimen = Regimen.SCHEDULED,
            note = null,
        )
        val form = DoseForm(medicationId = recordId(1), name = "合成药A", pills = "1", time = "08:30")
        assertTrue(MedicationValidation.validateDoseEdit(form, original, shanghai, now, "颗").valid().isEmpty)

        val patch = MedicationValidation.validateDoseEdit(form.copy(pills = "2", time = "09:00", note = "补记"), original, shanghai, now, "颗").valid()
        assertEquals(DoseQuantity.Pills(BigDecimal(2)), patch.quantity)
        assertEquals(OffsetDateTime.parse("2026-12-03T09:00+08:00"), patch.takenAt)
        assertEquals(Change("补记"), patch.note)
        assertNull(patch.medicationName)
        assertNull(patch.regimen)
    }

    @Test
    fun anUnchangedTimeSavedSlightlyAheadStaysValid() {
        val ahead = Dose(recordId(9), today, "A", null, BigDecimal.ONE, null, null, OffsetDateTime.parse("2026-12-03T02:05:00Z"), Regimen.SCHEDULED, null)
        val form = DoseForm(name = "A", custom = true, pills = "2", time = "10:05")
        assertEquals(DoseQuantity.Pills(BigDecimal(2)), MedicationValidation.validateDoseEdit(form, ahead, shanghai, now, "颗").valid().quantity)
    }

    // endregion

    // region Batch

    @Test
    fun batchRangeIsOrderedNotInTheFutureAndTimesDistinct() {
        val med = medication(defaultPills = null)
        fun errors(form: BatchForm) = MedicationValidation.validateBatch(form, med, today).errors()
        val base = BatchForm(start = "2026-11-27", end = "2026-12-03", perDose = "1")
        assertTrue(errors(base.copy(start = "2026-12-04", end = "2026-12-03")).getValue(BatchField.DATES).contains("早于"))
        assertTrue(errors(base.copy(end = "2026-12-04")).getValue(BatchField.DATES).contains("晚于今天"))
        assertTrue(errors(base.copy(start = "2026/11/27")).containsKey(BatchField.DATES))
        assertEquals("时间点不能重复", errors(base.copy(times = listOf("08:00", "8:00"))).getValue(BatchField.TIMES))
        assertTrue(errors(base.copy(times = emptyList())).containsKey(BatchField.TIMES))
        assertTrue(errors(base.copy(times = (0..6).map { "0$it:00" })).containsKey(BatchField.TIMES))
        assertTrue(errors(base.copy(start = "2025-12-01")).getValue(BatchField.DATES).contains("366"))
        assertTrue(errors(base.copy(start = "2025-12-03", times = listOf("08:00", "12:00", "20:00"))).getValue(BatchField.DATES).contains("1000"))
        assertEquals("请填写每次几颗", errors(base.copy(perDose = "")).getValue(BatchField.PILLS))

        val ok = MedicationValidation.validateBatch(base.copy(times = listOf("20:00", "08:00")), med, today).valid()
        assertEquals(listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)), ok.times)
        assertEquals(7L to 2, MedicationValidation.preview(base))
    }

    @Test
    fun batchUsesTheUsualCountWhenLeftBlank() {
        val payload = MedicationValidation.validateBatch(BatchForm("2026-12-01", "2026-12-03"), medication(defaultPills = BigDecimal.ONE), today).valid()
        assertNull(payload.pills)
    }

    // endregion

    @Test
    fun stockTextReadsLikeTheWebJournal() {
        assertEquals("还没有记录库存", MedicationText.stock(medication()))
        assertEquals("已用完（0 颗）", MedicationText.stock(medication(stock = stock("0", 0, "0"))))
        assertEquals("库存不足：记录的比盘点的多 2 颗，请盘点", MedicationText.stock(medication(stock = stock("-2"))))
        assertEquals("1 盒 2 颗（共 30 颗）", MedicationText.stock(medication(stock = stock("30", 1, "2"))))
        assertTrue(MedicationText.isLow(medication(stock = stock("5", average = "1", daysLeft = "5"))))
        assertEquals("每盒 28 颗 · 每次 1 颗", MedicationText.spec(medication()))
    }
}
