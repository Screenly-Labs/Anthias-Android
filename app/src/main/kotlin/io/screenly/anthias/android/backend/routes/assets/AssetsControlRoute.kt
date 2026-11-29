package io.screenly.anthias.android.backend.routes.assets

import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.screenly.anthias.android.backend.models.isActive
import io.screenly.anthias.android.backend.openapi.ApiResponse
import io.screenly.anthias.android.backend.openapi.EndpointSpec
import io.screenly.anthias.android.backend.openapi.Operation
import io.screenly.anthias.android.backend.openapi.pathParam
import io.screenly.anthias.android.backend.services.AssetService
import io.screenly.anthias.android.backend.validation.ApiError
import io.screenly.anthias.android.player.PlaybackControl

val assetsControlSpec = EndpointSpec(
    path = "/api/v2/assets/control/{command}",
    method = "get",
    operation = Operation(
        summary = "Control asset playback",
        description = "`next`, `previous`, or `asset&{asset_id}` to show that asset now.",
        operationId = "controlAssets",
        tags = listOf("assets"),
        parameters = listOf(pathParam("command")),
        responses = mapOf(
            "200" to ApiResponse("Asset switched"),
            "400" to ApiResponse("Unknown command"),
            "404" to ApiResponse("The asset isn't in the playlist or isn't active now"),
            "503" to ApiResponse("The player isn't running"),
        ),
    ),
)

fun Route.assetsControlRoute(service: AssetService) {
    get("/control/{command}") {
        val target = PlaybackControl.target
            ?: throw ApiError.detail("The player isn't running.", HttpStatusCode.ServiceUnavailable)
        val command = call.parameters["command"].orEmpty()
        when {
            command == "next" -> target.next()
            command == "previous" -> target.previous()
            command.startsWith("asset&") -> {
                // Checked against the database, not the player's copy of the playlist, which can be
                // a moment behind a change just made through the API.
                val asset = service.getEntity(command.removePrefix("asset&"))
                if (asset == null || !asset.isActive()) {
                    throw ApiError.detail(
                        "That asset isn't in the playlist or isn't active now.",
                        HttpStatusCode.NotFound
                    )
                }
                target.show(asset.assetId)
            }
            else -> throw ApiError.detail(
                "Unknown command. Use next, previous or asset&{asset_id}.",
                HttpStatusCode.BadRequest
            )
        }
        call.respond(kotlinx.serialization.json.JsonPrimitive("Asset switched")) // a JSON string, as in Anthias
    }
}
