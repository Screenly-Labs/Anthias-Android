package io.screenly.anthias.android.backend.routes.device

import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.screenly.anthias.android.backend.openapi.EndpointSpec
import io.screenly.anthias.android.backend.openapi.Operation
import io.screenly.anthias.android.backend.openapi.okJson
import io.screenly.anthias.android.backend.services.InfoService

val infoSpec = EndpointSpec(
    path = "/api/v2/info",
    method = "get",
    operation = Operation(
        summary = "Get system information",
        description = "Anthias's system information, plus the Android details under `android`.",
        operationId = "getInfo",
        tags = listOf("device"),
        responses = mapOf("200" to okJson("Info")),
    ),
)

fun Route.infoRoute(infoService: InfoService) {
    get("/info") {
        call.respond(infoService.info())
    }
}
