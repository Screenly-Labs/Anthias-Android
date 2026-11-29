package io.screenly.anthias.android.backend.routes.assets

import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import io.screenly.anthias.android.backend.openapi.EndpointSpec
import io.screenly.anthias.android.backend.openapi.Operation
import io.screenly.anthias.android.backend.openapi.badRequest
import io.screenly.anthias.android.backend.openapi.jsonBody
import io.screenly.anthias.android.backend.openapi.okJson
import io.screenly.anthias.android.backend.routes.receiveJsonObject
import io.screenly.anthias.android.backend.services.AssetService
import io.screenly.anthias.android.backend.services.WebSocketService.broadcast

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
