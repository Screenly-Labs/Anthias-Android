package io.screenly.anthias.android.backend.routes

import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.routing.RoutingCall
import io.ktor.server.util.getOrFail
import io.screenly.anthias.android.backend.validation.ApiError
import io.screenly.anthias.android.backend.validation.RequestValidators
import kotlinx.serialization.json.JsonObject

/** The `{assetId}` path parameter; an id that can't exist is a 404, as in Anthias. */
fun RoutingCall.assetIdParam(): String {
    val id = parameters.getOrFail("assetId")
    if (!RequestValidators.isValidAssetId(
            id
        )
    ) {
        throw ApiError.detail("No Asset matches the given query.", HttpStatusCode.NotFound)
    }
    return id
}

fun assetNotFound() = ApiError.detail("No Asset matches the given query.", HttpStatusCode.NotFound)

suspend fun RoutingCall.receiveJsonObject(): JsonObject = try {
    receive<JsonObject>()
} catch (_: Exception) {
    throw ApiError.detail("JSON parse error: expected a JSON object.", HttpStatusCode.BadRequest)
}
