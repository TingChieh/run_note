package com.tingchieh.runnote.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull
import java.math.BigDecimal
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.UUID

/**
 * Strict readers for owner responses: a field of the wrong type or outside the server's own bounds
 * makes the whole response invalid rather than showing a wrong value.
 */
internal object StrictJson {
    private fun invalid(): Nothing = throw CompanionApiException.InvalidResponse()

    fun JsonElement.obj(): JsonObject = this as? JsonObject ?: invalid()

    fun JsonObject.array(key: String): JsonArray = this[key] as? JsonArray ?: invalid()

    fun JsonObject.string(key: String): String = optionalString(key) ?: invalid()

    fun JsonObject.optionalString(key: String): String? {
        val element = this[key] ?: return null
        if (element is JsonNull) return null
        val primitive = element as? JsonPrimitive ?: invalid()
        if (!primitive.isString) invalid()
        return primitive.content
    }

    fun JsonObject.date(key: String): LocalDate = optionalDate(key) ?: invalid()

    fun JsonObject.optionalDate(key: String): LocalDate? =
        optionalString(key)?.let { runCatching { LocalDate.parse(it) }.getOrElse { invalid() } }

    /** Kept as the server wrote it: write guards compare it byte for byte after a round trip. */
    fun JsonObject.timestamp(key: String): String = optionalTimestamp(key) ?: invalid()

    fun JsonObject.optionalTimestamp(key: String): String? =
        optionalString(key)?.also { runCatching { OffsetDateTime.parse(it) }.getOrElse { invalid() } }

    fun JsonObject.uuid(key: String): String =
        string(key).also { runCatching { UUID.fromString(it) }.getOrElse { invalid() } }

    fun JsonObject.boolean(key: String): Boolean {
        val primitive = this[key] as? JsonPrimitive ?: invalid()
        if (primitive.isString) invalid()
        return primitive.booleanOrNull ?: invalid()
    }

    fun JsonObject.long(key: String, range: LongRange): Long = optionalLong(key, range) ?: invalid()

    fun JsonObject.optionalLong(key: String, range: LongRange): Long? {
        val element = this[key] ?: return null
        if (element is JsonNull) return null
        val primitive = element as? JsonPrimitive ?: invalid()
        if (primitive.isString) invalid()
        val value = primitive.longOrNull ?: invalid()
        if (value !in range) invalid()
        return value
    }

    fun JsonObject.optionalInt(key: String, range: IntRange): Int? =
        optionalLong(key, range.first.toLong()..range.last.toLong())?.toInt()

    /** JSON numbers, or decimal strings (the server serializes `Decimal` columns as strings). */
    fun JsonObject.optionalDecimal(key: String, min: BigDecimal, max: BigDecimal): BigDecimal? {
        val element = this[key] ?: return null
        if (element is JsonNull) return null
        val primitive = element as? JsonPrimitive ?: invalid()
        if (primitive.booleanOrNull != null && !primitive.isString) invalid()
        val value = runCatching { BigDecimal(primitive.content) }.getOrElse { invalid() }
        if (value < min || value > max) invalid()
        return value
    }
}
