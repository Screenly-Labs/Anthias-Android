package io.screenly.anthias.android.backend.routes.assets

import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.put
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

val assetUpdateSpec = EndpointSpec(
    path = "/api/v2/assets/{assetId}",
    method = "put",
    operation = Operation(
        summary = "Update asset (all of name, start_date, end_date, duration and is_enabled are required)",
        description = "The URI and type of an asset can't be changed. A video's duration is measured and can't be overridden.",
        operationId = "putAsset",
        tags = listOf("assets"),
        parameters = listOf(pathParam("assetId")),
        requestBody = jsonBody("AssetUpdate"),
        responses = mapOf("200" to okJson("Asset"), "400" to badRequest(), "404" to notFound()),
    ),
)

fun Route.assetUpdateRoute(service: AssetService) {
    put("/{assetId}") {
        val id = call.assetIdParam()
        val asset = service.updateAsset(id, call.receiveJsonObject(), partial = false) ?: throw assetNotFound()
        broadcast("asset_update", asset.assetId)
        call.respond(asset)
    }
}
