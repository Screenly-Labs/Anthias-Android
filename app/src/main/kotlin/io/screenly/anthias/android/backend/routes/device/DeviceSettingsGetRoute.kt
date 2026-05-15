package io.screenly.anthias.android.backend.routes.device

import io.screenly.anthias.android.backend.openapi.EndpointSpec
import io.screenly.anthias.android.backend.openapi.Operation
import io.screenly.anthias.android.backend.openapi.okJson
import io.screenly.anthias.android.backend.services.DeviceSettingsService
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get

val deviceSettingsGetSpec = EndpointSpec(
    path = "/api/v1/device/settings",
    method = "get",
    operation = Operation(
        summary = "Get device settings",
        operationId = "getDeviceSettings",
        tags = listOf("device"),
        responses = mapOf(
            "200" to okJson("DeviceSettings"),
        ),
    ),
)

fun Route.deviceSettingsGetRoute(settingsService: DeviceSettingsService) {
    get {
        call.respond(settingsService.getSettings())
    }
}
