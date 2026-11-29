package io.screenly.anthias.android.backend.routes.assets

import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.screenly.anthias.android.backend.openapi.EndpointSpec
import io.screenly.anthias.android.backend.openapi.Operation
import io.screenly.anthias.android.backend.openapi.noContent
import io.screenly.anthias.android.backend.openapi.notFound
import io.screenly.anthias.android.backend.openapi.pathParam
import io.screenly.anthias.android.backend.routes.assetIdParam
import io.screenly.anthias.android.backend.routes.assetNotFound
import io.screenly.anthias.android.backend.services.AssetService
import io.screenly.anthias.android.backend.services.WebSocketService.broadcast

val assetDeleteSpec = EndpointSpec(
    path = "/api/v2/assets/{assetId}",
    method = "delete",
    operation = Operation(
        summary = "Delete asset (and its uploaded file)",
        operationId = "deleteAsset",
        tags = listOf("assets"),
        parameters = listOf(pathParam("assetId")),
        responses = mapOf("204" to noContent(), "404" to notFound()),
    ),
)

fun Route.assetDeleteRoute(service: AssetService) {
    delete("/{assetId}") {
        if (!service.deleteAsset(call.assetIdParam())) throw assetNotFound()
        broadcast("asset_update", "*")
        call.respond(HttpStatusCode.NoContent)
    }
}
