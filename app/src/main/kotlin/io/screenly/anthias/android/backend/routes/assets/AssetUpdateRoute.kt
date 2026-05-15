package io.screenly.anthias.android.backend.routes.assets

import io.screenly.anthias.android.backend.dto.AssetRequest
import io.screenly.anthias.android.backend.dto.ErrorResponse
import io.screenly.anthias.android.backend.openapi.EndpointSpec
import io.screenly.anthias.android.backend.openapi.Operation
import io.screenly.anthias.android.backend.openapi.badRequest
import io.screenly.anthias.android.backend.openapi.jsonBody
import io.screenly.anthias.android.backend.openapi.notFound
import io.screenly.anthias.android.backend.openapi.okJson
import io.screenly.anthias.android.backend.openapi.pathParam
import io.screenly.anthias.android.backend.routes.localFileExists
import io.screenly.anthias.android.backend.routes.validAssetId
import io.screenly.anthias.android.backend.services.AssetService
import io.screenly.anthias.android.backend.services.WebSocketService.broadcast
import io.screenly.anthias.android.backend.validation.RequestValidators
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.put

val assetUpdateSpec = EndpointSpec(
    path = "/api/v1/assets/{assetId}",
    method = "put",
    operation = Operation(
        summary = "Replace an asset",
        operationId = "updateAsset",
        tags = listOf("assets"),
        parameters = listOf(pathParam("assetId")),
        requestBody = jsonBody("AssetRequest"),
        responses = mapOf(
            "200" to okJson("Asset"),
            "400" to badRequest(),
            "404" to notFound(),
        ),
    ),
)

fun Route.assetUpdateRoute(service: AssetService) {
    put("/{assetId}") {
        val id = call.validAssetId() ?: return@put
        val req = call.receive<AssetRequest>()
        if (!RequestValidators.areDatesOrdered(req.startDate, req.endDate))
            return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse("Start date must not be after end date"))
        if (!RequestValidators.isValidUri(req.uri, req.mimetype))
            return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse("URI scheme not allowed for this content type"))
        if (!localFileExists(req.uri))
            return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse("File does not exist on device"))
        val asset = service.updateAsset(id, req)
            ?: return@put call.respond(HttpStatusCode.NotFound, ErrorResponse("Asset not found"))

        broadcast("asset_update", asset.assetId)
        call.respond(asset)
    }
}
