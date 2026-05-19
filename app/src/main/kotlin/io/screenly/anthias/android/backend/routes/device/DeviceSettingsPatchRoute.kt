package io.screenly.anthias.android.backend.routes.device

import io.screenly.anthias.android.backend.dto.DeviceSettingsPatchRequest
import io.screenly.anthias.android.backend.dto.ErrorResponse
import io.screenly.anthias.android.backend.openapi.EndpointSpec
import io.screenly.anthias.android.backend.openapi.Operation
import io.screenly.anthias.android.backend.openapi.badRequest
import io.screenly.anthias.android.backend.openapi.jsonBody
import io.screenly.anthias.android.backend.openapi.okJson
import io.screenly.anthias.android.backend.services.DeviceSettingsService
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.patch

val deviceSettingsPatchSpec = EndpointSpec(
    path = "/api/v1/device/settings",
    method = "patch",
    operation = Operation(
        summary = "Update device settings",
        operationId = "patchDeviceSettings",
        tags = listOf("device"),
        requestBody = jsonBody("DeviceSettingsPatch"),
        responses = mapOf(
            "200" to okJson("DeviceSettings"),
            "400" to badRequest(),
        ),
    ),
)

fun Route.deviceSettingsPatchRoute(settingsService: DeviceSettingsService) {
    patch {
        val req = call.receive<DeviceSettingsPatchRequest>()
        settingsService.patchSettings(req)
            .onSuccess { call.respond(it) }
            .onFailure {
                call.respond(HttpStatusCode.BadRequest, ErrorResponse(it.message ?: "Bad request"))
            }
    }
}
