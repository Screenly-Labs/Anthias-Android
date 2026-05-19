package io.screenly.anthias.android.backend.routes.assets

import io.screenly.anthias.android.backend.dto.AssetOrderRequest
import io.screenly.anthias.android.backend.openapi.EndpointSpec
import io.screenly.anthias.android.backend.openapi.Operation
import io.screenly.anthias.android.backend.openapi.jsonBody
import io.screenly.anthias.android.backend.openapi.noContent
import io.screenly.anthias.android.backend.services.AssetService
import io.screenly.anthias.android.backend.services.WebSocketService.broadcast
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post

val assetsOrderSpec = EndpointSpec(
    path = "/api/v1/assets/order",
    method = "post",
    operation = Operation(
        summary = "Set the playback order of assets",
        operationId = "reorderAssets",
        tags = listOf("assets"),
        requestBody = jsonBody("AssetOrderRequest"),
        responses = mapOf(
            "204" to noContent(),
        ),
    ),
)

fun Route.assetsOrderRoute(service: AssetService) {
    post("/order") {
        val req = call.receive<AssetOrderRequest>()
        service.reorderAssets(req.ids)
        broadcast("asset_update", "*")
        call.respond(HttpStatusCode.NoContent)
    }
}
