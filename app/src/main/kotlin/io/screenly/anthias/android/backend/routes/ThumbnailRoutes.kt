package io.screenly.anthias.android.backend.routes

import io.screenly.anthias.android.backend.dto.ErrorResponse
import io.screenly.anthias.android.backend.services.AssetService
import io.screenly.anthias.android.backend.services.ThumbnailService
import io.screenly.anthias.android.backend.validation.RequestValidators
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.response.respondFile
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import io.ktor.server.util.getOrFail

fun Route.thumbnailRoutes(service: AssetService, thumbnailService: ThumbnailService) {
    route("/assets") {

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
}
