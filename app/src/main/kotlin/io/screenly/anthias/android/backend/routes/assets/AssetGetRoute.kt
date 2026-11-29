package io.screenly.anthias.android.backend.routes.assets

import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.screenly.anthias.android.backend.openapi.EndpointSpec
import io.screenly.anthias.android.backend.openapi.Operation
import io.screenly.anthias.android.backend.openapi.notFound
import io.screenly.anthias.android.backend.openapi.okJson
import io.screenly.anthias.android.backend.openapi.pathParam
import io.screenly.anthias.android.backend.routes.assetIdParam
import io.screenly.anthias.android.backend.routes.assetNotFound
import io.screenly.anthias.android.backend.services.AssetService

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
