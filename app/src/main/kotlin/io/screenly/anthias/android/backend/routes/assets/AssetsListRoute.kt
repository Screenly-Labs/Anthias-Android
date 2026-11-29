package io.screenly.anthias.android.backend.routes.assets

import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.screenly.anthias.android.backend.openapi.EndpointSpec
import io.screenly.anthias.android.backend.openapi.Operation
import io.screenly.anthias.android.backend.openapi.okJsonArray
import io.screenly.anthias.android.backend.services.AssetService

val assetsListSpec = EndpointSpec(
    path = "/api/v2/assets",
    method = "get",
    operation = Operation(
        summary = "List assets",
        operationId = "listAssets",
        tags = listOf("assets"),
        responses = mapOf("200" to okJsonArray("Asset")),
    ),
)

fun Route.assetsListRoute(service: AssetService) {
    get {
        call.respond(service.listAssets())
    }
}
