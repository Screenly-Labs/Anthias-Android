package io.screenly.anthias.android.backend.routes.assets

import android.webkit.MimeTypeMap
import io.ktor.http.ContentType
import io.ktor.server.response.respond
import io.ktor.server.response.respondOutputStream
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.screenly.anthias.android.backend.openapi.ApiResponse
import io.screenly.anthias.android.backend.openapi.EndpointSpec
import io.screenly.anthias.android.backend.openapi.MediaType
import io.screenly.anthias.android.backend.openapi.Operation
import io.screenly.anthias.android.backend.openapi.notFound
import io.screenly.anthias.android.backend.openapi.pathParam
import io.screenly.anthias.android.backend.openapi.ref
import io.screenly.anthias.android.backend.routes.assetIdParam
import io.screenly.anthias.android.backend.routes.assetNotFound
import io.screenly.anthias.android.backend.services.AssetService
import io.screenly.anthias.android.backend.validation.RequestValidators
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.io.File
import java.util.Base64

val assetContentSpec = EndpointSpec(
    path = "/api/v2/assets/{assetId}/content",
    method = "get",
    operation = Operation(
        summary = "Get asset content",
        description = "For a URL asset `{type: \"url\", url}`. " +
            "For a file `{type: \"file\", filename, mimetype, content}` " +
            "with the file base64-encoded in `content`. To stream the file itself use /media.",
        operationId = "getAssetContent",
        tags = listOf("assets"),
        parameters = listOf(pathParam("assetId")),
        responses = mapOf(
            "200" to ApiResponse("Content", mapOf("application/json" to MediaType(ref("AssetContent")))),
            "404" to notFound(),
        ),
    ),
)

fun Route.assetContentRoute(service: AssetService, assetDir: String) {
    get("/{assetId}/content") {
        val asset = service.getEntity(call.assetIdParam()) ?: throw assetNotFound()
        val file = File(asset.uri)
        if (!asset.uri.startsWith("/") || !RequestValidators.isFileInside(asset.uri, assetDir)) {
            call.respond(
                buildJsonObject {
                    put("type", JsonPrimitive("url"))
                    put("url", JsonPrimitive(asset.uri))
                }
            )
            return@get
        }

        val mimetype = MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(asset.name.substringAfterLast('.', "").lowercase())
            ?: "application/octet-stream"
        val head = buildJsonObject {
            put("type", JsonPrimitive("file"))
            put("filename", JsonPrimitive(asset.name))
            put("mimetype", JsonPrimitive(mimetype))
        }.toString().dropLast(1) + ",\"content\":\""

        // Streamed, so memory stays flat however large the file is.
        call.respondOutputStream(ContentType.Application.Json) {
            write(head.toByteArray())
            val encoder = Base64.getEncoder().wrap(object : java.io.FilterOutputStream(this) {
                override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
                override fun close() = flush() // keep the response open for the closing bytes
            })
            file.inputStream().use { it.copyTo(encoder) }
            encoder.close()
            write("\"}".toByteArray())
        }
    }
}
