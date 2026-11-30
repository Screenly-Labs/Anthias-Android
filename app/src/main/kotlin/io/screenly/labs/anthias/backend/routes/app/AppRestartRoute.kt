package io.screenly.labs.anthias.backend.routes.app

import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import io.screenly.labs.anthias.backend.openapi.ApiResponse
import io.screenly.labs.anthias.backend.openapi.EndpointSpec
import io.screenly.labs.anthias.backend.openapi.Operation
import io.screenly.labs.anthias.backend.services.AppService

val appRestartSpec = EndpointSpec(
    path = "/api/v2/app/restart",
    method = "post",
    operation = Operation(
        summary = "Restart the app",
        operationId = "appRestart",
        tags = listOf("app"),
        responses = mapOf(
            "202" to ApiResponse("App is restarting"),
        ),
    ),
)

fun Route.appRestartRoute(appService: AppService) {
    post("/restart") {
        appService.restart()
        call.respond(HttpStatusCode.Accepted)
    }
}
