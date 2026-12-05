package com.tingchieh.runnote.wellbeing

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.temporal.ChronoUnit

/** Range modes offered on the wellbeing report screen. */
enum class WellbeingReportRangeMode(val days: Int?, val label: String) {
    SEVEN(7, "近 7 天"),
    FOURTEEN(14, "近 14 天"),
    THIRTY(30, "近 30 天"),
    CUSTOM(null, "自定义"),
}

/** Supported CSV export kinds of `GET /api/v1/me/wellbeing/report.csv`. */
enum class WellbeingCsvKind(
    val wire: String,
    val label: String,
    val buttonLabel: String,
    val description: String,
) {
    ENTRIES(
        wire = "entries",
        label = "记录 CSV",
        buttonLabel = "导出记录 CSV",
        description = "每天一行：各项评分、睡眠时长、夜间醒来与备注。",
    ),
    DOSES(
        wire = "doses",
        label = "服药 CSV",
        buttonLabel = "导出服药 CSV",
        description = "每次服药一行：日期、时间、药物、颗数/剂量、类型与备注。",
    ),
    SYMPTOMS(
        wire = "symptoms",
        label = "副作用 CSV",
        buttonLabel = "导出副作用 CSV",
        description = "每条副作用一行：日期、名称、严重程度、出现时间与此前最近服药。",
    ),
}

/** Bounds of `Report` and CSV export (`backend/app/modules/wellbeing/report.py` & `service.py`). */
object WellbeingReportLimits {
    const val MAX_RANGE_DAYS = 366
    val MIN_DATE: LocalDate = MedicationLimits.EARLIEST
    const val MAX_MINUTES_BEFORE = 1440
    const val MAX_PILLS_TOTAL = 1_000_000.0
    const val MAX_CSV_BYTES = 10 * 1024 * 1024
    const val CSV_TIMEOUT_SECONDS = 15L
    const val CSV_CACHE_DIR = "wellbeing-exports"
}

enum class DoseChangeKind(val wire: String) {
    FIRST_IN_RANGE("first_in_range"),
    CHANGED("changed"),
    ;

    companion object {
        fun fromWire(value: String): DoseChangeKind? = entries.firstOrNull { it.wire == value }
    }
}

data class ReportRatingStat(
    val key: WellbeingRating,
    val answeredDays: Int,
    val mean: Double?,
    val min: Int?,
    val max: Int?,
    val first: Int?,
    val last: Int?,
)

data class ReportWeekStat(
    val weekStart: LocalDate,
    val entries: Int,
    val moodMean: Double?,
    val anxietyMean: Double?,
)

data class ReportSleepStat(
    val answeredDays: Int,
    val meanHours: Double?,
    val minHours: Double?,
    val maxHours: Double?,
    val qualityAnsweredDays: Int,
    val meanQuality: Double?,
    val wakeupsAnsweredDays: Int,
    val meanWakeups: Double?,
)

data class ReportDoseChange(
    val date: LocalDate,
    val takenAt: OffsetDateTime,
    val pills: Double?,
    val doseAmount: Double?,
    val doseUnit: String?,
    val kind: DoseChangeKind,
)

data class ReportMedicationStat(
    val name: String,
    val doseCount: Int,
    val scheduledCount: Int,
    val asNeededCount: Int,
    val totalPills: Double,
    val firstTakenAt: OffsetDateTime,
    val lastTakenAt: OffsetDateTime,
    val timeline: List<ReportDoseChange>,
)

data class PrecedingDose(
    val medicationName: String,
    val minutesBefore: Int,
)

data class ReportSymptomEvent(
    val symptom: Symptom,
    val precedingDose: PrecedingDose?,
)

data class ReportNote(
    val date: LocalDate,
    val note: String,
)

data class ReportCoverage(
    val daysInRange: Int,
    val daysWithEntry: Int,
    val daysWithoutEntry: Int,
    val missingDates: List<LocalDate>,
    val unanswered: Map<String, Int>,
)

/** Private owner wellbeing summary report returned by `GET /api/v1/me/wellbeing/report`. */
data class WellbeingReport(
    val start: LocalDate,
    val end: LocalDate,
    val timezone: String,
    val generatedOn: LocalDate,
    val coverage: ReportCoverage,
    val series: List<TrendDay>,
    val ratings: List<ReportRatingStat>,
    val weekly: List<ReportWeekStat>,
    val sleep: ReportSleepStat,
    val medications: List<ReportMedicationStat>,
    val doses: List<Dose>,
    val symptoms: List<SymptomStat>,
    val symptomEvents: List<ReportSymptomEvent>,
    val notes: List<ReportNote>,
) {
    fun ratingStat(rating: WellbeingRating): ReportRatingStat? = ratings.firstOrNull { it.key == rating }
}

/** Downloaded CSV payload kept only in memory until written to app cache for sharing. */
data class WellbeingCsvExport(
    val kind: WellbeingCsvKind,
    val start: LocalDate,
    val end: LocalDate,
    val suggestedFilename: String,
    val bytes: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is WellbeingCsvExport) return false
        return kind == other.kind &&
            start == other.start &&
            end == other.end &&
            suggestedFilename == other.suggestedFilename &&
            bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        var result = kind.hashCode()
        result = 31 * result + start.hashCode()
        result = 31 * result + end.hashCode()
        result = 31 * result + suggestedFilename.hashCode()
        result = 31 * result + bytes.contentHashCode()
        return result
    }
}

sealed interface CustomRangeValidation {
    data class Valid(val start: LocalDate, val end: LocalDate) : CustomRangeValidation
    data class Invalid(
        val startError: String? = null,
        val endError: String? = null,
        val rangeError: String? = null,
    ) : CustomRangeValidation
}

/** Pure helpers for report date ranges, comparison deltas, formatting, and CSV filenames. */
object WellbeingReportMath {
    private val STRICT_FILENAME = Regex(
        "^wellbeing-(entries|doses|symptoms)-\\d{4}-\\d{2}-\\d{2}_\\d{4}-\\d{2}-\\d{2}\\.csv$",
    )
    private val CONTENT_DISPOSITION_FILENAME = Regex("""filename="?([^";\r\n]+)"?""", RegexOption.IGNORE_CASE)

    fun spanDays(start: LocalDate, end: LocalDate): Long = ChronoUnit.DAYS.between(start, end) + 1

    fun previousRange(start: LocalDate, end: LocalDate): Pair<LocalDate, LocalDate> {
        val days = spanDays(start, end)
        return start.minusDays(days) to start.minusDays(1)
    }

    fun validateCustomRange(startText: String, endText: String, today: LocalDate): CustomRangeValidation {
        val trimmedStart = startText.trim()
        val trimmedEnd = endText.trim()
        var startError: String? = null
        var endError: String? = null

        val parsedStart = runCatching { LocalDate.parse(trimmedStart) }.getOrNull()
        val parsedEnd = runCatching { LocalDate.parse(trimmedEnd) }.getOrNull()

        when {
            trimmedStart.isEmpty() -> startError = "请填写开始日期（YYYY-MM-DD）"
            parsedStart == null -> startError = "开始日期格式无效，请使用 YYYY-MM-DD"
            parsedStart.isBefore(WellbeingReportLimits.MIN_DATE) ->
                startError = "开始日期不能早于 ${WellbeingReportLimits.MIN_DATE}"
            parsedStart.isAfter(today) -> startError = "开始日期不能晚于今天（$today）"
        }

        when {
            trimmedEnd.isEmpty() -> endError = "请填写结束日期（YYYY-MM-DD）"
            parsedEnd == null -> endError = "结束日期格式无效，请使用 YYYY-MM-DD"
            parsedEnd.isBefore(WellbeingReportLimits.MIN_DATE) ->
                endError = "结束日期不能早于 ${WellbeingReportLimits.MIN_DATE}"
            parsedEnd.isAfter(today) -> endError = "结束日期不能晚于今天（$today）"
        }

        if (startError != null || endError != null || parsedStart == null || parsedEnd == null) {
            return CustomRangeValidation.Invalid(startError = startError, endError = endError)
        }

        if (parsedStart.isAfter(parsedEnd)) {
            return CustomRangeValidation.Invalid(rangeError = "开始日期不能晚于结束日期")
        }

        val days = spanDays(parsedStart, parsedEnd)
        if (days > WellbeingReportLimits.MAX_RANGE_DAYS) {
            return CustomRangeValidation.Invalid(
                rangeError = "日期范围最多 ${WellbeingReportLimits.MAX_RANGE_DAYS} 天（当前选择了 $days 天）",
            )
        }

        return CustomRangeValidation.Valid(parsedStart, parsedEnd)
    }

    fun deltaDouble(current: Double?, previous: Double?): Double? {
        if (current == null || previous == null || !current.isFinite() || !previous.isFinite()) return null
        return BigDecimal.valueOf(current)
            .subtract(BigDecimal.valueOf(previous))
            .setScale(1, RoundingMode.HALF_UP)
            .toDouble()
    }

    fun deltaInt(current: Int?, previous: Int?): Int? =
        if (current == null || previous == null) null else current - previous

    fun formatDecimal(value: Double, maxDigits: Int = 1): String {
        val rounded = BigDecimal.valueOf(value)
            .setScale(maxDigits, RoundingMode.HALF_UP)
            .stripTrailingZeros()
        return if (rounded.signum() == 0) "0" else rounded.toPlainString()
    }

    fun deltaText(delta: Double?): String {
        if (delta == null) return ""
        if (delta == 0.0) return "持平"
        val absText = formatDecimal(kotlin.math.abs(delta), 1)
        return if (delta > 0.0) "↑ $absText" else "↓ $absText"
    }

    fun deltaText(delta: Int?): String {
        if (delta == null) return ""
        if (delta == 0) return "持平"
        return if (delta > 0) "↑ $delta" else "↓ ${kotlin.math.abs(delta)}"
    }

    fun deltaSpoken(delta: Double?, unit: String = ""): String {
        if (delta == null) return ""
        if (delta == 0.0) return "与上一段相同"
        val absText = formatDecimal(kotlin.math.abs(delta), 1)
        return "比上一段${if (delta > 0.0) "高" else "低"} $absText$unit"
    }

    fun deltaSpoken(delta: Int?, unit: String = "", moreLess: Boolean = false): String {
        if (delta == null) return ""
        if (delta == 0) return "与上一段相同"
        val word = when {
            moreLess && delta > 0 -> "多"
            moreLess -> "少"
            delta > 0 -> "高"
            else -> "低"
        }
        return "比上一段$word ${kotlin.math.abs(delta)}$unit"
    }

    fun isWorseDirection(rating: WellbeingRating): Boolean = rating == WellbeingRating.ANXIETY

    fun directionLabel(rating: WellbeingRating): String =
        if (isWorseDirection(rating)) "越高越严重" else "越高越好"

    fun sanitizeCsvFilename(
        kind: WellbeingCsvKind,
        start: LocalDate,
        end: LocalDate,
        contentDisposition: String? = null,
    ): String {
        val canonical = "wellbeing-${kind.wire}-${start}_$end.csv"
        val raw = contentDisposition
            ?.let { CONTENT_DISPOSITION_FILENAME.find(it)?.groupValues?.getOrNull(1) }
            ?.trim()
            ?: return canonical
        if (raw.contains('/') || raw.contains('\\') || raw.contains("..")) return canonical
        val cleaned = raw.replace(Regex("[^A-Za-z0-9._-]"), "")
        return if (STRICT_FILENAME.matches(cleaned) && cleaned == canonical) cleaned else canonical
    }
}
