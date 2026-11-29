package io.screenly.anthias.android.backend.routes.assets

import io.ktor.http.HttpStatusCode
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.screenly.anthias.android.backend.openapi.ApiResponse
import io.screenly.anthias.android.backend.openapi.EndpointSpec
import io.screenly.anthias.android.backend.openapi.Operation
import io.screenly.anthias.android.backend.openapi.pathParam
import io.screenly.anthias.android.backend.validation.ApiError

val assetsControlSpec = EndpointSpec(
    path = "/api/v2/assets/control/{command}",
    method = "get",
    operation = Operation(
        summary = "Control asset playback (next, previous, asset&{asset_id})",
        description = "Not available yet: the playback library this build uses can't skip. Answers 501.",
        operationId = "controlAssets",
        tags = listOf("assets"),
        parameters = listOf(pathParam("command")),
        responses = mapOf("200" to ApiResponse("Asset switched"), "501" to ApiResponse("Not supported on this device")),
    ),
)

fun Route.assetsControlRoute() {
    get("/control/{command}") {
        throw ApiError.detail(
            "Skipping between assets is not supported on this device yet.",
            HttpStatusCode.NotImplemented
        )
    }
}
