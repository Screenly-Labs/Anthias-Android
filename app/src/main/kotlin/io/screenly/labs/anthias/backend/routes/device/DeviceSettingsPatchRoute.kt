package io.screenly.labs.anthias.backend.routes.device

import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.patch
import io.screenly.labs.anthias.backend.dto.MessageResponse
import io.screenly.labs.anthias.backend.openapi.EndpointSpec
import io.screenly.labs.anthias.backend.openapi.Operation
import io.screenly.labs.anthias.backend.openapi.badRequest
import io.screenly.labs.anthias.backend.openapi.jsonBody
import io.screenly.labs.anthias.backend.openapi.okJson
import io.screenly.labs.anthias.backend.routes.receiveJsonObject
import io.screenly.labs.anthias.backend.services.DeviceSettingsService
import io.screenly.labs.anthias.backend.services.WebSocketService.broadcast

val deviceSettingsPatchSpec = EndpointSpec(
    path = "/api/v2/device_settings",
    method = "patch",
    operation = Operation(
        summary = "Update device settings",
        description = "Settings Anthias has but Android doesn't (audio output, splash, ...) are accepted and ignored.",
        operationId = "patchDeviceSettings",
        tags = listOf("device"),
        requestBody = jsonBody("DeviceSettings"),
        responses = mapOf("200" to okJson("Message"), "400" to badRequest()),
    ),
)

fun Route.deviceSettingsPatchRoute(settingsService: DeviceSettingsService) {
    patch("/device_settings") {
        settingsService.patchSettings(call.receiveJsonObject())
        broadcast("settings_update", "*")
        call.respond(MessageResponse("Settings were successfully saved."))
    }
}
