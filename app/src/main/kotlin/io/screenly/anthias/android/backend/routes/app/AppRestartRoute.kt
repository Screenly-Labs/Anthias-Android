package io.screenly.anthias.android.backend.routes.app

import io.screenly.anthias.android.backend.openapi.ApiResponse
import io.screenly.anthias.android.backend.openapi.EndpointSpec
import io.screenly.anthias.android.backend.openapi.Operation
import io.screenly.anthias.android.backend.services.AppService
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post

val appRestartSpec = EndpointSpec(
    path = "/api/v1/app/restart",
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
