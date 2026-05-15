package io.screenly.anthias.android.backend.routes.device

import io.screenly.anthias.android.backend.openapi.EndpointSpec
import io.screenly.anthias.android.backend.openapi.Operation
import io.screenly.anthias.android.backend.openapi.okJson
import io.screenly.anthias.android.backend.services.DeviceInfoService
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get

val deviceInfoSpec = EndpointSpec(
    path = "/api/v1/device/info",
    method = "get",
    operation = Operation(
        summary = "Get device diagnostics",
        operationId = "getDeviceInfo",
        tags = listOf("device"),
        responses = mapOf(
            "200" to okJson("DeviceInfo"),
        ),
    ),
)

fun Route.deviceInfoRoute(infoService: DeviceInfoService) {
    get {
        call.respond(infoService.getDeviceInfo())
    }
}
