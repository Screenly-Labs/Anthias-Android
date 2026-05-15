package io.screenly.anthias.android.backend.routes.assets

import io.screenly.anthias.android.backend.dto.AssetPatchRequest
import io.screenly.anthias.android.backend.dto.ErrorResponse
import io.screenly.anthias.android.backend.openapi.EndpointSpec
import io.screenly.anthias.android.backend.openapi.Operation
import io.screenly.anthias.android.backend.openapi.badRequest
import io.screenly.anthias.android.backend.openapi.jsonBody
import io.screenly.anthias.android.backend.openapi.notFound
import io.screenly.anthias.android.backend.openapi.okJson
import io.screenly.anthias.android.backend.openapi.pathParam
import io.screenly.anthias.android.backend.routes.validAssetId
import io.screenly.anthias.android.backend.services.AssetService
import io.screenly.anthias.android.backend.services.WebSocketService.broadcast
import io.screenly.anthias.android.backend.validation.ValidationException
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.patch

val assetPatchSpec = EndpointSpec(
    path = "/api/v1/assets/{assetId}",
    method = "patch",
    operation = Operation(
        summary = "Partially update an asset",
        operationId = "patchAsset",
        tags = listOf("assets"),
        parameters = listOf(pathParam("assetId")),
        requestBody = jsonBody("AssetPatchRequest"),
        responses = mapOf(
            "200" to okJson("Asset"),
            "400" to badRequest(),
            "404" to notFound(),
        ),
    ),
)

fun Route.assetPatchRoute(service: AssetService) {
    patch("/{assetId}") {
        val id = call.validAssetId() ?: return@patch
        val req = call.receive<AssetPatchRequest>()
        val asset = try {
            service.patchAsset(id, req)
        } catch (e: ValidationException) {
            return@patch call.respond(HttpStatusCode.BadRequest, ErrorResponse(e.message ?: "Validation error"))
        } ?: return@patch call.respond(HttpStatusCode.NotFound, ErrorResponse("Asset not found"))

        broadcast("asset_update", asset.assetId)
        call.respond(asset)
    }
}
