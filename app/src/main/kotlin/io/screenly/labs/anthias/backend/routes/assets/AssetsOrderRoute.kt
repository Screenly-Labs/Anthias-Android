package io.screenly.labs.anthias.backend.routes.assets

import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import io.screenly.labs.anthias.backend.openapi.EndpointSpec
import io.screenly.labs.anthias.backend.openapi.Operation
import io.screenly.labs.anthias.backend.openapi.badRequest
import io.screenly.labs.anthias.backend.openapi.jsonBody
import io.screenly.labs.anthias.backend.openapi.noContent
import io.screenly.labs.anthias.backend.routes.receiveJsonObject
import io.screenly.labs.anthias.backend.services.AssetService
import io.screenly.labs.anthias.backend.services.WebSocketService.broadcast
import io.screenly.labs.anthias.backend.validation.JsonFields

val assetsOrderSpec = EndpointSpec(
    path = "/api/v2/assets/order",
    method = "post",
    operation = Operation(
        summary = "Update playlist order",
        description = "`ids` is one comma-separated string of asset ids, in playing order.",
        operationId = "reorderAssets",
        tags = listOf("assets"),
        requestBody = jsonBody("AssetOrder"),
        responses = mapOf("204" to noContent(), "400" to badRequest()),
    ),
)

fun Route.assetsOrderRoute(service: AssetService) {
    post("/order") {
        val ids = JsonFields(call.receiveJsonObject()).string("ids", required = true, allowBlank = true)!!
        service.reorderAssets(ids)
        broadcast("asset_update", "*")
        call.respond(HttpStatusCode.NoContent)
    }
}
