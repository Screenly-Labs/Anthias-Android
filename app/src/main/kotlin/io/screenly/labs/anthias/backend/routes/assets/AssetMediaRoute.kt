package io.screenly.labs.anthias.backend.routes.assets

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.fromFilePath
import io.ktor.server.http.content.LocalFileContent
import io.ktor.server.response.respond
import io.ktor.server.response.respondRedirect
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.screenly.labs.anthias.backend.openapi.ApiResponse
import io.screenly.labs.anthias.backend.openapi.EndpointSpec
import io.screenly.labs.anthias.backend.openapi.Operation
import io.screenly.labs.anthias.backend.openapi.notFound
import io.screenly.labs.anthias.backend.openapi.pathParam
import io.screenly.labs.anthias.backend.routes.assetIdParam
import io.screenly.labs.anthias.backend.routes.assetNotFound
import io.screenly.labs.anthias.backend.services.AssetService
import io.screenly.labs.anthias.backend.validation.ApiError
import io.screenly.labs.anthias.backend.validation.RequestValidators
import java.io.File

val assetMediaSpec = EndpointSpec(
    path = "/api/v2/assets/{assetId}/media",
    method = "get",
    operation = Operation(
        summary = "Stream the asset's file (Android extension)",
        description = "The uploaded file itself, with Range support, for previews. URL assets redirect to their URL.",
        operationId = "getAssetMedia",
        tags = listOf("assets"),
        parameters = listOf(pathParam("assetId")),
        responses = mapOf(
            "200" to ApiResponse("The file"),
            "302" to ApiResponse("Redirect to the asset's URL"),
            "404" to notFound(),
        ),
    ),
)

fun Route.assetMediaRoute(service: AssetService, assetDir: String) {
    get("/{assetId}/media") {
        val asset = service.getEntity(call.assetIdParam()) ?: throw assetNotFound()
        if (!asset.uri.startsWith("/")) return@get call.respondRedirect(asset.uri)
        if (!RequestValidators.isFileInside(asset.uri, assetDir)) {
            throw ApiError.detail("Asset content is no longer available.", HttpStatusCode.NotFound)
        }
        val file = File(asset.uri)
        call.respond(
            LocalFileContent(
                file,
                ContentType.fromFilePath(file.name).firstOrNull() ?: ContentType.Application.OctetStream
            )
        )
    }
}
