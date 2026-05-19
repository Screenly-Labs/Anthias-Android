package io.screenly.anthias.android.backend.routes

import io.screenly.anthias.android.backend.dto.ErrorResponse
import io.screenly.anthias.android.backend.validation.RequestValidators
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.RoutingCall
import io.ktor.server.util.getOrFail
import java.io.File

fun localFileExists(uri: String?): Boolean {
    if (uri.isNullOrBlank()) return true
    if (!uri.startsWith("/") && !uri.startsWith("file://")) return true
    return File(uri.removePrefix("file://")).exists()
}

suspend fun RoutingCall.validAssetId(): String? {
    val id = parameters.getOrFail("assetId")
    if (!RequestValidators.isValidAssetId(id)) {
        respond(HttpStatusCode.BadRequest, ErrorResponse("Invalid asset ID"))
        return null
    }
    return id
}
