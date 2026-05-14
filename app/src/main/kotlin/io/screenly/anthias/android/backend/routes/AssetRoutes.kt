package io.screenly.anthias.android.backend.routes

import io.screenly.anthias.android.backend.dto.AssetOrderRequest
import io.screenly.anthias.android.backend.dto.AssetPatchRequest
import io.screenly.anthias.android.backend.dto.AssetRequest
import io.screenly.anthias.android.backend.dto.ErrorResponse
import io.screenly.anthias.android.backend.services.AssetService
import io.screenly.anthias.android.backend.services.WebSocketService.broadcast
import io.screenly.anthias.android.backend.validation.RequestValidators
import io.screenly.anthias.android.backend.validation.ValidationException
import io.ktor.http.ContentDisposition
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.fromFilePath
import io.ktor.server.request.receive
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondRedirect
import io.ktor.server.routing.*
import io.ktor.server.util.getOrFail
import java.io.File

fun Route.assetRoutes(service: AssetService, filesDir: String) {
    route("/assets") {
        get {
            call.respond(service.listAssets())
        }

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

        get("/{assetId}") {
            val id = call.validAssetId() ?: return@get
            val asset = service.getAsset(id)
                ?: return@get call.respond(HttpStatusCode.NotFound, ErrorResponse("Asset not found"))

            call.respond(asset)
        }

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

        delete("/{assetId}") {
            val id = call.validAssetId() ?: return@delete

            if (!service.deleteAsset(id)) {
                call.respond(HttpStatusCode.NotFound, ErrorResponse("Asset not found"))
                return@delete
            }

            broadcast("asset_update", "*")
            call.respond(HttpStatusCode.NoContent)
        }

        get("/{assetId}/content") {
            val id = call.validAssetId() ?: return@get
            val asset = service.getAsset(id) ?: return@get call.respond(HttpStatusCode.NotFound)

            val uri = asset.uri ?: return@get call.respond(HttpStatusCode.BadRequest)

            if (uri.startsWith("/") || uri.startsWith("file://")) {
                val file = File(uri.removePrefix("file://"))
                if (!file.canonicalPath.startsWith(File(filesDir).canonicalPath)) {
                    return@get call.respond(HttpStatusCode.Forbidden)
                }
                if (!file.exists()) return@get call.respond(HttpStatusCode.NotFound)

                val contentType = asset.mimetype?.let { ContentType.parse(it) }
                    ?: ContentType.fromFilePath(file.name).firstOrNull()
                    ?: ContentType.Application.OctetStream

                if (contentType.contentType != "video") {
                    call.response.header(
                        HttpHeaders.ContentDisposition,
                        ContentDisposition.Attachment
                            .withParameter(ContentDisposition.Parameters.FileName, file.name)
                            .toString()
                    )
                }

                call.respond(io.ktor.server.http.content.LocalFileContent(file, contentType))
            } else {
                call.respondRedirect(uri)
            }
        }

        post("/order") {
            val req = call.receive<AssetOrderRequest>()
            service.reorderAssets(req.ids)
            broadcast("asset_update", "*")
            call.respond(HttpStatusCode.NoContent)
        }

        get("/errors") {
            call.respond(service.getPlaybackErrors())
        }
    }
}

private fun localFileExists(uri: String?): Boolean {
    if (uri.isNullOrBlank()) return true
    if (!uri.startsWith("/") && !uri.startsWith("file://")) return true
    return File(uri.removePrefix("file://")).exists()
}

private suspend fun RoutingCall.validAssetId(): String? {
    val id = parameters.getOrFail("assetId")
    if (!RequestValidators.isValidAssetId(id)) {
        respond(HttpStatusCode.BadRequest, ErrorResponse("Invalid asset ID"))
        return null
    }
    return id
}

