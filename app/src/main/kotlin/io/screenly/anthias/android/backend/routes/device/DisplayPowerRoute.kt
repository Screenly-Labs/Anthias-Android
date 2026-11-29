package io.screenly.anthias.android.backend.routes.device

import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import io.screenly.anthias.android.backend.dto.MessageResponse
import io.screenly.anthias.android.backend.openapi.ApiResponse
import io.screenly.anthias.android.backend.openapi.EndpointSpec
import io.screenly.anthias.android.backend.openapi.Operation
import io.screenly.anthias.android.backend.openapi.pathParam

val displayPowerSpec = EndpointSpec(
    path = "/api/v2/display/{state}",
    method = "post",
    operation = Operation(
        summary = "Set display power (on, off)",
        description = "Android apps can't switch an HDMI display through CEC, " +
            "so this answers 503, as Anthias does without a CEC adapter.",
        operationId = "setDisplayPower",
        tags = listOf("device"),
        parameters = listOf(pathParam("state")),
        responses = mapOf("400" to ApiResponse("Invalid state"), "503" to ApiResponse("No display control")),
    ),
)

fun Route.displayPowerRoute() {
    post("/display/{state}") {
        if (call.parameters["state"] !in setOf("on", "off")) {
            return@post call.respond(HttpStatusCode.BadRequest, MessageResponse("Invalid display state."))
        }
        call.respond(
            HttpStatusCode.ServiceUnavailable,
            MessageResponse("No HDMI-CEC control available on this device.")
        )
    }
}
