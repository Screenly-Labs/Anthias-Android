package io.screenly.anthias.android.backend.routes.assets

import io.screenly.anthias.android.backend.dto.ErrorResponse
import io.screenly.anthias.android.backend.openapi.ApiResponse
import io.screenly.anthias.android.backend.openapi.EndpointSpec
import io.screenly.anthias.android.backend.openapi.MediaType
import io.screenly.anthias.android.backend.openapi.Operation
import io.screenly.anthias.android.backend.openapi.notFound
import io.screenly.anthias.android.backend.openapi.pathParam
import io.screenly.anthias.android.backend.services.AssetService
import io.screenly.anthias.android.backend.services.ThumbnailService
import io.screenly.anthias.android.backend.validation.RequestValidators
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.response.respondFile
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.util.getOrFail
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

val assetThumbnailSpec = EndpointSpec(
    path = "/api/v1/assets/{assetId}/thumbnail",
    method = "get",
    operation = Operation(
        summary = "Get or generate asset thumbnail image",
        operationId = "getAssetThumbnail",
        tags = listOf("assets"),
        parameters = listOf(pathParam("assetId")),
        responses = mapOf(
            "200" to ApiResponse(
                "Thumbnail image",
                content = mapOf(
                    "image/jpeg" to MediaType(
                        buildJsonObject {
                            put("type", "string")
                            put("format", "binary")
                        }
                    )
                )
            ),
            "404" to notFound(),
        ),
    ),
)

fun Route.assetThumbnailRoute(service: AssetService, thumbnailService: ThumbnailService) {
    get("/{assetId}/thumbnail") {
        val id = call.parameters.getOrFail("assetId")
        if (!RequestValidators.isValidAssetId(id)) {
            return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Invalid asset ID"))
        }

        val asset = service.getAsset(id)
            ?: return@get call.respond(
                HttpStatusCode.NotFound,
                ErrorResponse("Asset not found")
            )

        var thumbnailFile = thumbnailService.getThumbnailFile(id)

        if (!thumbnailFile.exists()) {
            thumbnailFile = thumbnailService.generateThumbnailSync(asset)
        }

        if (thumbnailFile.exists()) {
            call.respondFile(thumbnailFile)
        } else {
            call.respond(
                HttpStatusCode.InternalServerError,
                ErrorResponse("Failed to provide thumbnail")
            )
        }
    }
}
