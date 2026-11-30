package io.screenly.labs.anthias.backend.routes.assets

import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.screenly.labs.anthias.backend.openapi.EndpointSpec
import io.screenly.labs.anthias.backend.openapi.Operation
import io.screenly.labs.anthias.backend.openapi.notFound
import io.screenly.labs.anthias.backend.openapi.okJson
import io.screenly.labs.anthias.backend.openapi.pathParam
import io.screenly.labs.anthias.backend.routes.assetIdParam
import io.screenly.labs.anthias.backend.routes.assetNotFound
import io.screenly.labs.anthias.backend.services.AssetService

val assetGetSpec = EndpointSpec(
    path = "/api/v2/assets/{assetId}",
    method = "get",
    operation = Operation(
        summary = "Get asset",
        operationId = "getAsset",
        tags = listOf("assets"),
        parameters = listOf(pathParam("assetId")),
        responses = mapOf("200" to okJson("Asset"), "404" to notFound()),
    ),
)

fun Route.assetGetRoute(service: AssetService) {
    get("/{assetId}") {
        call.respond(service.getAsset(call.assetIdParam()) ?: throw assetNotFound())
    }
}
