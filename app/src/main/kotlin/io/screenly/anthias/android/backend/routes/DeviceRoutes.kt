package io.screenly.anthias.android.backend.routes

import io.screenly.anthias.android.backend.dto.DeviceSettingsPatchRequest
import io.screenly.anthias.android.backend.dto.ErrorResponse
import io.screenly.anthias.android.backend.services.DeviceInfoService
import io.screenly.anthias.android.backend.services.DeviceSettingsService
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.route

fun Route.deviceRoutes(
    settingsService: DeviceSettingsService,
    infoService: DeviceInfoService
) {
    route("/device/settings") {
        get { call.respond(settingsService.getSettings()) }

        patch {
            val req = call.receive<DeviceSettingsPatchRequest>()
            settingsService.patchSettings(req)
                .onSuccess { call.respond(it) }
                .onFailure {
                    call.respond(HttpStatusCode.BadRequest, ErrorResponse(it.message ?: "Bad request"))
                }
        }
    }

    route("/device/info") {
        get { call.respond(infoService.getDeviceInfo()) }
    }
}
