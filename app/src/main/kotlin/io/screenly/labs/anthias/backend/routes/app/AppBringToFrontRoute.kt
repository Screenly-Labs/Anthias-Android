package io.screenly.labs.anthias.backend.routes.app

import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import io.screenly.labs.anthias.backend.openapi.EndpointSpec
import io.screenly.labs.anthias.backend.openapi.Operation
import io.screenly.labs.anthias.backend.openapi.noContent
import io.screenly.labs.anthias.backend.services.AppService

val appBringToFrontSpec = EndpointSpec(
    path = "/api/v2/app/bring-to-front",
    method = "post",
    operation = Operation(
        summary = "Bring app to foreground",
        operationId = "appBringToFront",
        tags = listOf("app"),
        responses = mapOf(
            "204" to noContent(),
        ),
    ),
)

fun Route.appBringToFrontRoute(appService: AppService) {
    post("/bring-to-front") {
        appService.bringToFront()
        call.respond(HttpStatusCode.NoContent)
    }
}
