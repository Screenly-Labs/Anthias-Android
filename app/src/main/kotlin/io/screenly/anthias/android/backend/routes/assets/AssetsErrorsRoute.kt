package io.screenly.anthias.android.backend.routes.assets

import io.screenly.anthias.android.backend.openapi.EndpointSpec
import io.screenly.anthias.android.backend.openapi.Operation
import io.screenly.anthias.android.backend.openapi.okJsonArray
import io.screenly.anthias.android.backend.services.AssetService
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get

val assetsErrorsSpec = EndpointSpec(
    path = "/api/v1/assets/errors",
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
