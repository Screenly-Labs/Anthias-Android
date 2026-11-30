package io.screenly.labs.anthias.backend.routes.assets

import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.screenly.labs.anthias.backend.openapi.EndpointSpec
import io.screenly.labs.anthias.backend.openapi.Operation
import io.screenly.labs.anthias.backend.openapi.okJsonArray
import io.screenly.labs.anthias.backend.services.AssetService

val assetsErrorsSpec = EndpointSpec(
    path = "/api/v2/assets/errors",
    method = "get",
    operation = Operation(
        summary = "List recent playback errors",
        operationId = "listPlaybackErrors",
        tags = listOf("assets"),
        responses = mapOf(
            "200" to okJsonArray("PlaybackError"),
        ),
    ),
)

fun Route.assetsErrorsRoute(service: AssetService) {
    get("/errors") {
        call.respond(service.getPlaybackErrors())
    }
}
