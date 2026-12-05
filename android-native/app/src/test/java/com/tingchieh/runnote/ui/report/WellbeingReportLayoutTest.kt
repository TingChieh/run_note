package com.tingchieh.runnote.ui.report

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.tingchieh.runnote.testing.ScreenshotBaselineSupport
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.wellbeing.Dose
import com.tingchieh.runnote.wellbeing.DoseChangeKind
import com.tingchieh.runnote.wellbeing.PrecedingDose
import com.tingchieh.runnote.wellbeing.Regimen
import com.tingchieh.runnote.wellbeing.ReportCoverage
import com.tingchieh.runnote.wellbeing.ReportDoseChange
import com.tingchieh.runnote.wellbeing.ReportMedicationStat
import com.tingchieh.runnote.wellbeing.ReportNote
import com.tingchieh.runnote.wellbeing.ReportRatingStat
import com.tingchieh.runnote.wellbeing.ReportSleepStat
import com.tingchieh.runnote.wellbeing.ReportSymptomEvent
import com.tingchieh.runnote.wellbeing.ReportWeekStat
import com.tingchieh.runnote.wellbeing.Symptom
import com.tingchieh.runnote.wellbeing.SymptomStat
import com.tingchieh.runnote.wellbeing.TrendDay
import com.tingchieh.runnote.wellbeing.WellbeingRating
import com.tingchieh.runnote.wellbeing.WellbeingReport
import com.tingchieh.runnote.wellbeing.WellbeingReportRangeMode
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId

/**
 * Verifies the wellbeing report & CSV export screen across 390×844, 768×1024 and 1440×900 in
 * light and dark themes with zero horizontal overflow and zero-width interactive controls.
 * Robolectric renders go to `build/outputs/compose-screenshots/report/` and are not checked-in baselines.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WellbeingReportLayoutTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val outDir = File("build/outputs/compose-screenshots/report").apply { mkdirs() }
    private val darkTheme = mutableStateOf(false)
    private val screenState = mutableStateOf(readyState(7))
    private var mounted = false

    private fun readyState(days: Int): WellbeingReportUiState {
        val end = LocalDate.parse("2026-12-03")
        val start = end.minusDays((days - 1).toLong())
        val t1 = OffsetDateTime.parse("${start}T08:00:00+08:00")
        val t2 = OffsetDateTime.parse("${end}T20:00:00+08:00")
        val series = (0 until days).map { idx ->
            val d = start.plusDays(idx.toLong())
            val hasData = idx % 2 == 0
            TrendDay(
                date = d,
                ratings = if (hasData) {
                    mapOf(
                        WellbeingRating.MOOD to 5 + (idx % 5),
                        WellbeingRating.ANXIETY to 2 + (idx % 4),
                        WellbeingRating.ENERGY to 6,
                        WellbeingRating.FOCUS to 7,
                        WellbeingRating.FUNCTIONING to 7,
                        WellbeingRating.SLEEP_QUALITY to 8,
                    )
                } else {
                    emptyMap()
                },
                sleepHours = if (hasData) BigDecimal("7.50") else null,
                sleepWakeups = if (hasData) idx % 3 else null,
                doseCount = if (hasData) 1 else 0,
                symptomCount = if (idx == 0) 1 else 0,
                symptomMaxSeverity = if (idx == 0) 4 else null,
            )
        }
        val doseId = "11111111-1111-4111-8111-111111111111"
        val report = WellbeingReport(
            start = start,
            end = end,
            timezone = "Asia/Shanghai",
            generatedOn = end,
            coverage = ReportCoverage(days, series.count { it.ratings.isNotEmpty() }, series.count { it.ratings.isEmpty() }, emptyList(), emptyMap()),
            series = series,
            ratings = listOf(
                ReportRatingStat(WellbeingRating.MOOD, 4, 7.0, 5, 9, 5, 8),
                ReportRatingStat(WellbeingRating.ANXIETY, 4, 3.0, 2, 5, 2, 3),
                ReportRatingStat(WellbeingRating.ENERGY, 4, 6.0, 6, 6, 6, 6),
                ReportRatingStat(WellbeingRating.FOCUS, 4, 7.0, 7, 7, 7, 7),
                ReportRatingStat(WellbeingRating.FUNCTIONING, 4, 7.0, 7, 7, 7, 7),
                ReportRatingStat(WellbeingRating.SLEEP_QUALITY, 4, 8.0, 8, 8, 8, 8),
            ),
            weekly = listOf(ReportWeekStat(start, 4, 7.0, 3.0)),
            sleep = ReportSleepStat(4, 7.5, 7.0, 8.0, 4, 8.0, 4, 1.0),
            medications = listOf(
                ReportMedicationStat(
                    name = "示例药物甲",
                    doseCount = 4,
                    scheduledCount = 3,
                    asNeededCount = 1,
                    totalPills = 5.0,
                    firstTakenAt = t1,
                    lastTakenAt = t2,
                    timeline = listOf(
                        ReportDoseChange(start, t1, 1.0, 10.0, "mg", DoseChangeKind.FIRST_IN_RANGE),
                        ReportDoseChange(end, t2, 2.0, 20.0, "mg", DoseChangeKind.CHANGED),
                    ),
                ),
            ),
            doses = listOf(
                Dose(doseId, start, "示例药物甲", null, BigDecimal("1.0"), BigDecimal("10.0"), "mg", t1, Regimen.SCHEDULED, null),
            ),
            symptoms = listOf(SymptomStat("头晕", 1, 1, 4.0, 4, 1)),
            symptomEvents = listOf(
                ReportSymptomEvent(
                    Symptom("22222222-2222-4222-8222-222222222222", start, doseId, "头晕", 4, t1.plusMinutes(60), 30, true),
                    PrecedingDose("示例药物甲", 60),
                ),
            ),
            notes = listOf(ReportNote(end, "今天整体状态不错，晚上睡得比较沉。")),
        )
        return WellbeingReportUiState(
            selectedMode = if (days == 7) WellbeingReportRangeMode.SEVEN else WellbeingReportRangeMode.CUSTOM,
            today = end,
            zone = ZoneId.of("Asia/Shanghai"),
            customStartText = start.toString(),
            customEndText = end.toString(),
            requestedStart = start,
            requestedEnd = end,
            loading = false,
            report = report,
            previousReport = report,
        )
    }

    private fun show(state: WellbeingReportUiState, dark: Boolean) {
        darkTheme.value = dark
        screenState.value = state
        if (!mounted) {
            mounted = true
            compose.setContent {
                RunNoteTheme(darkTheme = darkTheme.value) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        WellbeingReportScreen(state = screenState.value, actions = WellbeingReportActions())
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun save(name: String) {
        val bitmap = ScreenshotBaselineSupport.captureComposeBitmap(compose)
        FileOutputStream(File(outDir, "$name.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun bounds(tag: String) = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot()

    private fun assertNothingOverflows() {
        val root = compose.onRoot().fetchSemanticsNode()
        val width = root.size.width.toFloat()
        fun visit(node: SemanticsNode) {
            val left = node.positionInRoot.x
            val right = left + node.size.width
            val label = node.config.getOrNull(SemanticsProperties.TestTag)
                ?: node.config.getOrNull(SemanticsProperties.Text)?.joinToString()
                ?: node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
            assertTrue("$label overflows: $left..$right (window $width)", left >= -0.5f && right <= width + 0.5f)
            if (SemanticsActions.OnClick in node.config && node.size.width <= 0) {
                fail("$label: a control was squeezed to zero width")
            }
            node.children.forEach(::visit)
        }
        visit(root)
    }

    private fun assertSingleColumn() {
        val mood = bounds("report_measure_mood")
        val anxiety = bounds("report_measure_anxiety")
        assertTrue("anxiety sits below mood", anxiety.top >= mood.bottom)
        assertTrue("single column max width", mood.right - mood.left <= 640.dp)
    }

    private fun both(state: WellbeingReportUiState, name: String, check: () -> Unit) {
        show(state, dark = false)
        check()
        assertNothingOverflows()
        save("${name}_light")
        show(state, dark = true)
        check()
        assertNothingOverflows()
        save("${name}_dark")
    }

    @Test
    @Config(sdk = [35], qualifiers = "w390dp-h844dp-mdpi")
    fun phone390x844SingleColumnAndCustomMode() {
        both(readyState(7), "report_390x844_7d") {
            assertSingleColumn()
        }
        both(readyState(30), "report_390x844_custom") {
            assertSingleColumn()
        }
    }

    @Test
    @Config(sdk = [35], qualifiers = "w768dp-h1024dp-mdpi")
    fun tablet768x1024SingleColumnCentered() {
        both(readyState(7), "report_768x1024_7d") {
            assertSingleColumn()
            val mood = bounds("report_measure_mood")
            assertTrue("centered column", mood.left > 0.dp)
        }
    }

    @Test
    @Config(sdk = [35], qualifiers = "w1440dp-h900dp-mdpi")
    fun desktop1440x900MultiColumn() {
        both(readyState(30), "report_1440x900_30d") {
            val days = bounds("report_stat_days")
            val doses = bounds("report_stat_doses")
            assertTrue("overview tiles side-by-side", doses.left >= days.right)
            val mood = bounds("report_measure_mood")
            val anxiety = bounds("report_measure_anxiety")
            assertTrue("rating cards two columns", anxiety.left >= mood.right)
            assertTrue("rating row shares top", anxiety.top < mood.bottom)
            val symptoms = bounds("report_symptoms_card")
            val notes = bounds("report_notes_card")
            assertTrue("notes beside symptoms", notes.left >= symptoms.right)
        }
    }
}
