package io.screenly.anthias.android.backend.routes.assets

import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.patch
import io.screenly.anthias.android.backend.openapi.EndpointSpec
import io.screenly.anthias.android.backend.openapi.Operation
import io.screenly.anthias.android.backend.openapi.badRequest
import io.screenly.anthias.android.backend.openapi.jsonBody
import io.screenly.anthias.android.backend.openapi.notFound
import io.screenly.anthias.android.backend.openapi.okJson
import io.screenly.anthias.android.backend.openapi.pathParam
import io.screenly.anthias.android.backend.routes.assetIdParam
import io.screenly.anthias.android.backend.routes.assetNotFound
import io.screenly.anthias.android.backend.routes.receiveJsonObject
import io.screenly.anthias.android.backend.services.AssetService
import io.screenly.anthias.android.backend.services.WebSocketService.broadcast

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
