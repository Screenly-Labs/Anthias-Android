package io.screenly.labs.anthias.backend.routes.device

import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.screenly.labs.anthias.backend.openapi.EndpointSpec
import io.screenly.labs.anthias.backend.openapi.Operation
import io.screenly.labs.anthias.backend.openapi.okJson
import io.screenly.labs.anthias.backend.services.DeviceSettingsService

val deviceSettingsGetSpec = EndpointSpec(
    path = "/api/v2/device_settings",
    method = "get",
    operation = Operation(
        summary = "Get device settings",
        operationId = "getDeviceSettings",
        tags = listOf("device"),
        responses = mapOf("200" to okJson("DeviceSettings")),
    ),
)

fun Route.deviceSettingsGetRoute(settingsService: DeviceSettingsService) {
    get("/device_settings") {
        call.respond(settingsService.getSettings())
    }
}
