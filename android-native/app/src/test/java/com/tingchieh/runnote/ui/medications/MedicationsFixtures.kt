package com.tingchieh.runnote.ui.medications

import com.tingchieh.runnote.testing.medication
import com.tingchieh.runnote.testing.recordId
import com.tingchieh.runnote.wellbeing.Dose
import com.tingchieh.runnote.wellbeing.MedicationStock
import com.tingchieh.runnote.wellbeing.RecentDoseDay
import com.tingchieh.runnote.wellbeing.Regimen
import com.tingchieh.runnote.wellbeing.Symptom
import com.tingchieh.runnote.wellbeing.SymptomName
import java.math.BigDecimal
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId

internal val fixtureToday: LocalDate = LocalDate.parse("2026-12-03")
internal val fixtureZone: ZoneId = ZoneId.of("Asia/Shanghai")

internal val fixtureMedA = medication(
    id = recordId(1),
    name = "合成药A",
    pillsPerBox = 28,
    defaultPills = BigDecimal("1.5"),
    strength = BigDecimal("12.5"),
    strengthUnit = "mg",
    sideEffects = listOf("头晕", "恶心"),
    doseCount = 12,
    lastTakenAt = OffsetDateTime.parse("2026-12-03T00:30:00Z"),
    stock = MedicationStock(
        pills = BigDecimal("40.5"),
        boxes = 1,
        loosePills = BigDecimal("12.5"),
        avgDailyPills = BigDecimal("1.5"),
        avgDays = 7,
        avgTotalPills = BigDecimal("10.5"),
        avgFrom = LocalDate.parse("2026-11-26"),
        avgTo = LocalDate.parse("2026-12-02"),
        recentDays = (0L..6L).map { RecentDoseDay(LocalDate.parse("2026-11-26").plusDays(it), BigDecimal("1.5")) },
        daysLeft = BigDecimal("27"),
    ),
)

/** Low stock, as needed, no box size: the warning and the box-free stock paths. */
internal val fixtureMedB = medication(
    id = recordId(2),
    name = "一个名字相当长的合成按需药物用来检查换行",
    countUnit = "片",
    pillsPerBox = null,
    defaultPills = null,
    regimen = Regimen.AS_NEEDED,
    stock = MedicationStock(BigDecimal("3"), null, null, BigDecimal("1"), 3, BigDecimal("3"), null, null, emptyList(), BigDecimal("3")),
)

internal val fixtureDose = Dose(
    id = recordId(50),
    entryDate = fixtureToday,
    medicationName = "合成药A",
    medicationId = recordId(1),
    pills = BigDecimal("1.5"),
    doseAmount = BigDecimal("18.75"),
    doseUnit = "mg",
    takenAt = OffsetDateTime.parse("2026-12-03T00:30:00Z"),
    regimen = Regimen.SCHEDULED,
    note = "饭后",
)

internal val fixtureAmountDose = Dose(
    id = recordId(51),
    entryDate = fixtureToday,
    medicationName = "合成药C",
    medicationId = null,
    pills = null,
    doseAmount = BigDecimal("10"),
    doseUnit = "mg",
    takenAt = OffsetDateTime.parse("2026-12-03T01:15:00Z"),
    regimen = Regimen.AS_NEEDED,
    note = null,
)

internal fun readyState(
    medications: MedicationListState = MedicationListState.Ready(listOf(fixtureMedA, fixtureMedB)),
    doses: DoseListState = DoseListState.Ready(listOf(fixtureDose, fixtureAmountDose)),
    editor: MedicationEditor? = null,
) = MedicationsUiState(
    date = fixtureToday,
    today = fixtureToday,
    zone = fixtureZone,
    medications = medications,
    doses = doses,
    editor = editor,
)

/** Side effects of [fixtureDose] (enough long names to need "+N" on a phone) and one old unlinked row. */
internal val fixtureSymptoms = listOf("头晕", "困倦、嗜睡", "一个相当长的自定义副作用名称用来检查折叠", "恶心", "食欲变化", "坐立不安")
    .mapIndexed { index, name -> Symptom(recordId(80 + index), fixtureToday, fixtureDose.id, name, null, null, null, null) } +
    Symptom(recordId(90), fixtureToday, null, "旧的未关联副作用", 3, null, null, null)

internal fun symptomState(editor: MedicationEditor? = null) = readyState(
    doses = DoseListState.Ready(listOf(fixtureDose, fixtureAmountDose), fixtureSymptoms),
    editor = editor,
).copy(symptomNames = listOf(SymptomName(recordId(95), "口干", 4), SymptomName(recordId(96), "头晕", 9)))
