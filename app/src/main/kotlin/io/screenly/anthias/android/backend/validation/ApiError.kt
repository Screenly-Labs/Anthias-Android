package io.screenly.anthias.android.backend.validation

import io.ktor.http.HttpStatusCode
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject

/**
 * An error answered with Anthias's shapes: `{"<field>": ["message"]}` for a
 * field (DRF validation errors), `{"error": "message"}` otherwise. Thrown
 * by services and rendered by StatusPages.
 */
class ApiError(val status: HttpStatusCode, val body: JsonElement) : RuntimeException(body.toString()) {
    companion object {
        fun field(field: String, message: String, status: HttpStatusCode = HttpStatusCode.BadRequest) =
            ApiError(status, buildJsonObject { put(field, buildJsonArray { add(JsonPrimitive(message)) }) })

        fun error(message: String, status: HttpStatusCode = HttpStatusCode.BadRequest) =
            ApiError(status, buildJsonObject { put("error", JsonPrimitive(message)) })

        fun detail(message: String, status: HttpStatusCode) =
            ApiError(status, buildJsonObject { put("detail", JsonPrimitive(message)) })
    }
}
