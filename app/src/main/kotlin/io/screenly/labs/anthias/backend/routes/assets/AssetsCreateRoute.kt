package io.screenly.labs.anthias.backend.routes.assets

import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import io.screenly.labs.anthias.backend.openapi.EndpointSpec
import io.screenly.labs.anthias.backend.openapi.Operation
import io.screenly.labs.anthias.backend.openapi.badRequest
import io.screenly.labs.anthias.backend.openapi.jsonBody
import io.screenly.labs.anthias.backend.openapi.okJson
import io.screenly.labs.anthias.backend.routes.receiveJsonObject
import io.screenly.labs.anthias.backend.services.AssetService
import io.screenly.labs.anthias.backend.services.WebSocketService.broadcast

val assetsCreateSpec = EndpointSpec(
    path = "/api/v2/assets",
    method = "post",
    operation = Operation(
        summary = "Create asset",
        description = "A local file is first uploaded with POST /api/v2/file_asset; pass its `uri` and `ext` here. " +
            "Videos must be sent with `duration: 0`; the device measures them. Names are made unique (`name-1`).",
        operationId = "createAsset",
        tags = listOf("assets"),
        requestBody = jsonBody("AssetCreate"),
        responses = mapOf("201" to okJson("Asset"), "400" to badRequest()),
    ),
)

fun Route.assetsCreateRoute(service: AssetService) {
    post {
        val asset = service.createAsset(call.receiveJsonObject())
        broadcast("asset_update", asset.assetId)
        call.respond(HttpStatusCode.Created, asset)
    }
}
