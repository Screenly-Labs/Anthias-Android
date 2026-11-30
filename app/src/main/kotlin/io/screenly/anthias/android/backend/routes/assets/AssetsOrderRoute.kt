package io.screenly.anthias.android.backend.routes.assets

import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import io.screenly.anthias.android.backend.openapi.EndpointSpec
import io.screenly.anthias.android.backend.openapi.Operation
import io.screenly.anthias.android.backend.openapi.badRequest
import io.screenly.anthias.android.backend.openapi.jsonBody
import io.screenly.anthias.android.backend.openapi.noContent
import io.screenly.anthias.android.backend.routes.receiveJsonObject
import io.screenly.anthias.android.backend.services.AssetService
import io.screenly.anthias.android.backend.services.WebSocketService.broadcast
import io.screenly.anthias.android.backend.validation.JsonFields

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
