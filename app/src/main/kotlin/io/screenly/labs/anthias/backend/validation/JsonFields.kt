package io.screenly.labs.anthias.backend.validation

import io.ktor.http.HttpStatusCode
import io.screenly.labs.anthias.backend.models.toEpochMicros
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeParseException

/**
 * Reads request fields the way Django REST Framework does, so clients
 * written against Anthias (its web UI, its controller) get the same
 * acceptance and the same errors here.
 */
class JsonFields(private val body: JsonObject) {

    fun has(name: String) = name in body

    /** Every missing field in one error, as DRF reports them. */
    fun requireAll(vararg names: String) {
        val missing = names.filter { it !in body }
        if (missing.isEmpty()) return
        throw ApiError(
            HttpStatusCode.BadRequest,
            buildJsonObject {
                missing.forEach { put(it, buildJsonArray { add(JsonPrimitive("This field is required.")) }) }
            }
        )
    }

    fun isNull(name: String) = body[name] is JsonNull

    /** The raw value, or null when the field is absent. */
    fun element(name: String): JsonElement? = body[name]

    private fun raw(name: String, required: Boolean): JsonElement? {
        val value = body[name]
        if (value == null) {
            if (required) throw ApiError.field(name, "This field is required.")
            return null
        }
        return value
    }

    @Suppress("ThrowsCount") // one throw per DRF error message
    fun string(name: String, required: Boolean = false, allowBlank: Boolean = false): String? {
        val value = raw(name, required) ?: return null
        if (value is JsonNull) throw ApiError.field(name, "This field may not be null.")
        val p = value as? JsonPrimitive ?: throw ApiError.field(name, "Not a valid string.")
        val s = p.contentOrNull?.trim() ?: throw ApiError.field(name, "Not a valid string.")
        if (!allowBlank && s.isEmpty()) throw ApiError.field(name, "This field may not be blank.")
        return s
    }

    fun boolean(name: String, required: Boolean = false): Boolean? {
        val value = raw(name, required) ?: return null
        val p = value as? JsonPrimitive ?: throw ApiError.field(name, "Must be a valid boolean.")
        p.booleanOrNull?.let { return it }
        return when (p.contentOrNull?.lowercase()) {
            "1", "true", "t", "yes", "y", "on" -> true
            "0", "false", "f", "no", "n", "off" -> false
            else -> throw ApiError.field(name, "Must be a valid boolean.")
        }
    }

    @Suppress("ThrowsCount") // one throw per DRF error message
    fun long(name: String, required: Boolean = false, min: Long? = null, max: Long? = null): Long? {
        val value = raw(name, required) ?: return null
        val p = value as? JsonPrimitive ?: throw ApiError.field(name, "A valid integer is required.")
        val n = p.longOrNull
            ?: p.contentOrNull?.trim()?.toDoubleOrNull()?.takeIf { it % 1.0 == 0.0 }?.toLong()
            ?: throw ApiError.field(name, "A valid integer is required.")
        if (min != null && n < min) throw ApiError.field(name, "Ensure this value is greater than or equal to $min.")
        if (max != null && n > max) throw ApiError.field(name, "Ensure this value is less than or equal to $max.")
        return n
    }

    /** ISO 8601, as epoch microseconds; a value without an offset is UTC, like DRF's `default_timezone=UTC`. */
    fun dateTime(name: String, required: Boolean = false): Long? {
        val s = string(name, required) ?: return null
        return parseDateTime(s) ?: throw ApiError.field(
            name,
            "Datetime has wrong format. Use one of these formats instead: " +
                "YYYY-MM-DDThh:mm[:ss[.uuuuuu]][+HH:MM|-HH:MM|Z].",
        )
    }

    fun array(name: String): JsonArray? {
        val value = raw(name, false) ?: return null
        return value as? JsonArray
            ?: throw ApiError.field(name, "Expected a list of items but got type \"${value::class.simpleName}\".")
    }

    fun obj(name: String): JsonObject? {
        val value = raw(name, false) ?: return null
        return value as? JsonObject ?: throw ApiError.field(name, "Expected a dictionary of items.")
    }

    companion object {
        /** Epoch microseconds; anything finer is dropped, as Python's datetime does. */
        fun parseDateTime(s: String): Long? = try {
            Instant.parse(s).toEpochMicros()
        } catch (_: DateTimeParseException) {
            try {
                OffsetDateTime.parse(s).toInstant().toEpochMicros()
            } catch (_: DateTimeParseException) {
                try {
                    LocalDateTime.parse(s).toInstant(ZoneOffset.UTC).toEpochMicros()
                } catch (_: DateTimeParseException) {
                    null
                }
            }
        }
    }
}
