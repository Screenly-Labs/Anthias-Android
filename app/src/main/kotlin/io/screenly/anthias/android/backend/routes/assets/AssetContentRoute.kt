package io.screenly.anthias.android.backend.routes.assets

import io.screenly.anthias.android.backend.openapi.ApiResponse
import io.screenly.anthias.android.backend.openapi.EndpointSpec
import io.screenly.anthias.android.backend.openapi.MediaType
import io.screenly.anthias.android.backend.openapi.Operation
import io.screenly.anthias.android.backend.openapi.notFound
import io.screenly.anthias.android.backend.openapi.pathParam
import io.screenly.anthias.android.backend.routes.validAssetId
import io.screenly.anthias.android.backend.services.AssetService
import io.ktor.http.ContentDisposition
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.fromFilePath
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondRedirect
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File

val assetContentSpec = EndpointSpec(
    path = "/api/v1/assets/{assetId}/content",
    method = "get",
    operation = Operation(
        summary = "Stream or redirect to asset media content",
        operationId = "getAssetContent",
        tags = listOf("assets"),
        parameters = listOf(pathParam("assetId")),
        responses = mapOf(
            "200" to ApiResponse(
                "Asset media content",
                content = mapOf(
                    "application/octet-stream" to MediaType(
                        buildJsonObject {
                            put("type", "string")
                            put("format", "binary")
                        }
                    )
                )
            ),
            "302" to ApiResponse("Redirect to external URL"),
            "404" to notFound(),
        ),
    ),
)

fun Route.assetContentRoute(service: AssetService, filesDir: String) {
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
}
