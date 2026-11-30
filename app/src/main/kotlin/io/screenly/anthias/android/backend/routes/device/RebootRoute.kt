package io.screenly.anthias.android.backend.routes.device

import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import io.screenly.anthias.android.backend.dto.MessageResponse
import io.screenly.anthias.android.backend.openapi.ApiResponse
import io.screenly.anthias.android.backend.openapi.EndpointSpec
import io.screenly.anthias.android.backend.openapi.Operation
import io.screenly.anthias.android.backend.services.DeviceControlService

val rebootSpec = EndpointSpec(
    path = "/api/v2/reboot",
    method = "post",
    operation = Operation(
        summary = "Reboot the device",
        description = "Needs the app to be the device owner (see README); answers 503 otherwise.",
        operationId = "reboot",
        tags = listOf("device"),
        responses = mapOf("200" to ApiResponse("Rebooting"), "503" to ApiResponse("Not allowed to reboot this device")),
    ),
)

fun Route.rebootRoute(control: DeviceControlService) {
    post("/reboot") {
        if (!control.canReboot()) {
            return@post call.respond(
                HttpStatusCode.ServiceUnavailable,
                MessageResponse("Rebooting needs Anthias to be the device owner. See the README."),
            )
        }
        call.respond(HttpStatusCode.OK)
        control.rebootSoon()
    }
}
