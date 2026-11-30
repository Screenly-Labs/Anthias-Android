package io.screenly.labs.anthias.backend.routes.app

import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.screenly.labs.anthias.backend.openapi.EndpointSpec
import io.screenly.labs.anthias.backend.openapi.Operation
import io.screenly.labs.anthias.backend.openapi.okJson
import io.screenly.labs.anthias.backend.services.UpdateCheckService

val appUpdateCheckSpec = EndpointSpec(
    path = "/api/v2/app/update-check",
    method = "get",
    operation = Operation(
        summary = "Check for a newer app version",
        operationId = "appUpdateCheck",
        tags = listOf("app"),
        responses = mapOf(
            "200" to okJson("UpdateCheck"),
        ),
    ),
)

fun Route.appUpdateCheckRoute(updateCheckService: UpdateCheckService) {
    get("/update-check") {
        call.respond(updateCheckService.getUpdateStatus())
    }
}
