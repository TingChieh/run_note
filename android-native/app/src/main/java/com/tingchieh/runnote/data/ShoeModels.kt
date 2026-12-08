package com.tingchieh.runnote.data

import kotlinx.serialization.Serializable

@Serializable
enum class ShoeReminder(val wireValue: String) {
    NEAR("near"),
    DUE("due"),
    ;

    companion object {
        fun fromWire(value: String): ShoeReminder? =
            entries.firstOrNull { it.wireValue == value }
    }
}

@Serializable
data class ShoeRef(
    val id: String,
    val name: String,
    val retiredOn: String? = null,
) {
    val isRetired: Boolean
        get() = !retiredOn.isNullOrBlank()
}

@Serializable
data class ShoeBindingData(
    val shoe: ShoeRef? = null,
)

@Serializable
data class ShoeItem(
    val id: String,
    val name: String,
    val retiredOn: String? = null,
    val brand: String? = null,
    val model: String? = null,
    val notes: String? = null,
    val purchasedOn: String? = null,
    val initialDistanceM: Double,
    val replacementDistanceM: Double? = null,
    val activityDistanceM: Double,
    val totalDistanceM: Double,
    val activityCount: Int,
    val reminder: ShoeReminder? = null,
    val remainingDistanceM: Double? = null,
    val createdAt: String,
    val updatedAt: String,
) {
    val isRetired: Boolean
        get() = !retiredOn.isNullOrBlank()
}

@Serializable
data class ShoeListData(
    val items: List<ShoeItem>,
    val total: Int,
    val limit: Int,
    val offset: Int,
) {
    val hasMore: Boolean
        get() = offset + items.size < total
}

/** `status` filter of `GET /api/v1/me/shoes`. */
enum class ShoeStatus(val wireValue: String) {
    ACTIVE("active"),
    RETIRED("retired"),
}

/**
 * Every editable shoe field, as the backend takes them: distances are metre decimal strings and a
 * null optional field clears it.
 */
data class ShoeDraft(
    val name: String,
    val brand: String? = null,
    val model: String? = null,
    val notes: String? = null,
    val purchasedOn: String? = null,
    val initialDistanceM: String = "0",
    val replacementDistanceM: String? = null,
)
