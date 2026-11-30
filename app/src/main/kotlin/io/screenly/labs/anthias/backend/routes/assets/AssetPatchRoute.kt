package io.screenly.labs.anthias.backend.routes.assets

import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.patch
import io.screenly.labs.anthias.backend.openapi.EndpointSpec
import io.screenly.labs.anthias.backend.openapi.Operation
import io.screenly.labs.anthias.backend.openapi.badRequest
import io.screenly.labs.anthias.backend.openapi.jsonBody
import io.screenly.labs.anthias.backend.openapi.notFound
import io.screenly.labs.anthias.backend.openapi.okJson
import io.screenly.labs.anthias.backend.openapi.pathParam
import io.screenly.labs.anthias.backend.routes.assetIdParam
import io.screenly.labs.anthias.backend.routes.assetNotFound
import io.screenly.labs.anthias.backend.routes.receiveJsonObject
import io.screenly.labs.anthias.backend.services.AssetService
import io.screenly.labs.anthias.backend.services.WebSocketService.broadcast

val assetPatchSpec = EndpointSpec(
    path = "/api/v2/assets/{assetId}",
    method = "patch",
    operation = Operation(
        summary = "Partially update asset",
        description = "The URI and type of an asset can't be changed. " +
            "A video's duration is measured and can't be overridden.",
        operationId = "patchAsset",
        tags = listOf("assets"),
        parameters = listOf(pathParam("assetId")),
        requestBody = jsonBody("AssetUpdate"),
        responses = mapOf("200" to okJson("Asset"), "400" to badRequest(), "404" to notFound()),
    ),
)

fun Route.assetPatchRoute(service: AssetService) {
    patch("/{assetId}") {
        val id = call.assetIdParam()
        val asset = service.updateAsset(id, call.receiveJsonObject(), partial = true) ?: throw assetNotFound()
        broadcast("asset_update", asset.assetId)
        call.respond(asset)
    }
}
