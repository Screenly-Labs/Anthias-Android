package io.screenly.anthias.android.backend.routes.assets

import io.screenly.anthias.android.backend.dto.AssetRequest
import io.screenly.anthias.android.backend.dto.ErrorResponse
import io.screenly.anthias.android.backend.openapi.EndpointSpec
import io.screenly.anthias.android.backend.openapi.Operation
import io.screenly.anthias.android.backend.openapi.badRequest
import io.screenly.anthias.android.backend.openapi.jsonBody
import io.screenly.anthias.android.backend.openapi.okJson
import io.screenly.anthias.android.backend.routes.localFileExists
import io.screenly.anthias.android.backend.services.AssetService
import io.screenly.anthias.android.backend.services.WebSocketService.broadcast
import io.screenly.anthias.android.backend.validation.RequestValidators
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post

val assetsCreateSpec = EndpointSpec(
    path = "/api/v1/assets",
    method = "post",
    operation = Operation(
        summary = "Create a new asset",
        operationId = "createAsset",
        tags = listOf("assets"),
        requestBody = jsonBody("AssetRequest"),
        responses = mapOf(
            "201" to okJson("Asset"),
            "400" to badRequest(),
        ),
    ),
)

fun Route.assetsCreateRoute(service: AssetService) {
    post {
        val req = call.receive<AssetRequest>()
        if (!RequestValidators.areDatesOrdered(req.startDate, req.endDate))
            return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Start date must not be after end date"))
        if (!RequestValidators.isValidUri(req.uri, req.mimetype))
            return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("URI scheme not allowed for this content type"))
        if (!localFileExists(req.uri))
            return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("File does not exist on device"))
        val asset = service.createAsset(req)
        broadcast("asset_update", asset.assetId)
        call.respond(HttpStatusCode.Created, asset)
    }
}
