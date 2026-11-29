package io.screenly.anthias.android.backend.routes.device

import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.patch
import io.screenly.anthias.android.backend.dto.MessageResponse
import io.screenly.anthias.android.backend.openapi.EndpointSpec
import io.screenly.anthias.android.backend.openapi.Operation
import io.screenly.anthias.android.backend.openapi.badRequest
import io.screenly.anthias.android.backend.openapi.jsonBody
import io.screenly.anthias.android.backend.openapi.okJson
import io.screenly.anthias.android.backend.routes.receiveJsonObject
import io.screenly.anthias.android.backend.services.DeviceSettingsService
import io.screenly.anthias.android.backend.services.WebSocketService.broadcast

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
