package io.screenly.anthias.android.backend.routes.assets

import io.screenly.anthias.android.backend.dto.ErrorResponse
import io.screenly.anthias.android.backend.openapi.EndpointSpec
import io.screenly.anthias.android.backend.openapi.Operation
import io.screenly.anthias.android.backend.openapi.noContent
import io.screenly.anthias.android.backend.openapi.notFound
import io.screenly.anthias.android.backend.openapi.pathParam
import io.screenly.anthias.android.backend.routes.validAssetId
import io.screenly.anthias.android.backend.services.AssetService
import io.screenly.anthias.android.backend.services.WebSocketService.broadcast
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete

val assetDeleteSpec = EndpointSpec(
    path = "/api/v1/assets/{assetId}",
    method = "delete",
    operation = Operation(
        summary = "Delete an asset",
        operationId = "deleteAsset",
        tags = listOf("assets"),
        parameters = listOf(pathParam("assetId")),
        responses = mapOf(
            "204" to noContent(),
            "404" to notFound(),
        ),
    ),
)

fun Route.assetDeleteRoute(service: AssetService) {
    delete("/{assetId}") {
        val id = call.validAssetId() ?: return@delete

        if (!service.deleteAsset(id)) {
            call.respond(HttpStatusCode.NotFound, ErrorResponse("Asset not found"))
            return@delete
        }

        broadcast("asset_update", "*")
        call.respond(HttpStatusCode.NoContent)
    }
}
