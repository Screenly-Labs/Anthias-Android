package io.screenly.anthias.android.backend.routes.assets

import io.screenly.anthias.android.backend.dto.ErrorResponse
import io.screenly.anthias.android.backend.openapi.EndpointSpec
import io.screenly.anthias.android.backend.openapi.Operation
import io.screenly.anthias.android.backend.openapi.notFound
import io.screenly.anthias.android.backend.openapi.okJson
import io.screenly.anthias.android.backend.openapi.pathParam
import io.screenly.anthias.android.backend.routes.validAssetId
import io.screenly.anthias.android.backend.services.AssetService
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get

val assetGetSpec = EndpointSpec(
    path = "/api/v1/assets/{assetId}",
    method = "get",
    operation = Operation(
        summary = "Get a single asset",
        operationId = "getAsset",
        tags = listOf("assets"),
        parameters = listOf(pathParam("assetId")),
        responses = mapOf(
            "200" to okJson("Asset"),
            "404" to notFound(),
        ),
    ),
)

fun Route.assetGetRoute(service: AssetService) {
    get("/{assetId}") {
        val id = call.validAssetId() ?: return@get
        val asset = service.getAsset(id)
            ?: return@get call.respond(HttpStatusCode.NotFound, ErrorResponse("Asset not found"))

        call.respond(asset)
    }
}
