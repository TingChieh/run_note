package com.tingchieh.runnote.ui.shoes

import com.tingchieh.runnote.data.CompanionFormatters
import com.tingchieh.runnote.data.ShoeDraft
import com.tingchieh.runnote.data.ShoeItem
import com.tingchieh.runnote.data.ShoeReminder
import java.math.BigDecimal
import java.time.LocalDate

enum class ShoeField { NAME, BRAND, MODEL, INITIAL_KM, REPLACEMENT_KM, NOTES }

/** What the form shows: distances in kilometres, blank for unset. */
data class ShoeForm(
    val name: String = "",
    val brand: String = "",
    val model: String = "",
    val purchasedOn: String = "",
    val initialKm: String = "",
    val replacementKm: String = "",
    val notes: String = "",
) {
    /** The limits of the backend `ShoeInput`; the server stays authoritative. */
    fun validate(): Map<ShoeField, String> = buildMap {
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) {
            put(ShoeField.NAME, "请填写名称")
        } else if (trimmedName.codePointLength() > MAX_NAME) {
            put(ShoeField.NAME, "名称不能超过 $MAX_NAME 个字符")
        }
        if (brand.trim().codePointLength() > MAX_LABEL) put(ShoeField.BRAND, "品牌不能超过 $MAX_LABEL 个字符")
        if (model.trim().codePointLength() > MAX_LABEL) put(ShoeField.MODEL, "型号不能超过 $MAX_LABEL 个字符")
        if (notes.trim().codePointLength() > MAX_NOTES) put(ShoeField.NOTES, "备注不能超过 $MAX_NOTES 个字符")
        if (initialKm.isNotBlank() && kilometersToMeters(initialKm) == null) {
            put(ShoeField.INITIAL_KM, "请输入小于 1000000 的公里数，最多 6 位小数")
        }
        if (replacementKm.isNotBlank() && kilometersToMeters(replacementKm).let { it == null || it == "0" }) {
            put(ShoeField.REPLACEMENT_KM, "请输入大于 0 且小于 1000000 的公里数")
        }
    }

    /** Call only when [validate] is empty. */
    fun toDraft(): ShoeDraft = ShoeDraft(
        name = name.trim(),
        brand = brand.trim().ifEmpty { null },
        model = model.trim().ifEmpty { null },
        notes = notes.trim().ifEmpty { null },
        purchasedOn = purchasedOn.ifEmpty { null },
        initialDistanceM = if (initialKm.isBlank()) "0" else requireNotNull(kilometersToMeters(initialKm)),
        replacementDistanceM = if (replacementKm.isBlank()) null else kilometersToMeters(replacementKm),
    )

    companion object {
        private const val MAX_NAME = 80
        private const val MAX_LABEL = 60
        private const val MAX_NOTES = 1000

        fun from(shoe: ShoeItem): ShoeForm = ShoeForm(
            name = shoe.name,
            brand = shoe.brand.orEmpty(),
            model = shoe.model.orEmpty(),
            purchasedOn = shoe.purchasedOn.orEmpty(),
            initialKm = metersToKilometers(shoe.initialDistanceM),
            replacementKm = shoe.replacementDistanceM?.let(::metersToKilometers).orEmpty(),
            notes = shoe.notes.orEmpty(),
        )
    }
}

private fun String.codePointLength(): Int = codePointCount(0, length)

private val KILOMETERS_PATTERN = Regex("""^[0-9]+(\.[0-9]{1,6})?$""")
private val METERS_LIMIT = BigDecimal("1000000000")

/** Exact decimal conversion to the backend's metre string; null when it would not be accepted. */
internal fun kilometersToMeters(input: String): String? {
    val text = input.trim()
    if (!KILOMETERS_PATTERN.matches(text)) return null
    val meters = BigDecimal(text).movePointRight(3)
    if (meters >= METERS_LIMIT) return null
    return meters.stripTrailingZeros().toPlainString()
}

internal fun metersToKilometers(meters: Double): String =
    BigDecimal.valueOf(meters).movePointLeft(3).stripTrailingZeros().toPlainString()

internal fun parseShoeDate(value: String): LocalDate? = runCatching { LocalDate.parse(value) }.getOrNull()

internal fun ShoeItem.brandModel(): String =
    listOfNotNull(brand?.takeIf { it.isNotBlank() }, model?.takeIf { it.isNotBlank() }).joinToString(" ")

/** Null when the server reports no reminder (no threshold, still far from it, or retired). */
internal fun ShoeItem.reminderText(): String? = when (reminder) {
    ShoeReminder.DUE -> "建议更换"
    ShoeReminder.NEAR -> {
        val remaining = remainingDistanceM
        when {
            remaining == null -> "临近更换"
            remaining < 100.0 -> "临近更换，剩余不足 0.1 km"
            else -> "临近更换，剩余 ${CompanionFormatters.formatDistanceKm(remaining)}"
        }
    }
    null -> null
}
