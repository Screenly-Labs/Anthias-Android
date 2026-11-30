package io.screenly.anthias.android.backend.routes.management

import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.screenly.anthias.android.backend.management.ManagementService
import io.screenly.anthias.android.backend.openapi.ApiResponse
import io.screenly.anthias.android.backend.openapi.EndpointSpec
import io.screenly.anthias.android.backend.openapi.Operation
import io.screenly.anthias.android.backend.openapi.badRequest
import io.screenly.anthias.android.backend.openapi.jsonBody
import io.screenly.anthias.android.backend.openapi.noContent
import io.screenly.anthias.android.backend.openapi.okJson
import io.screenly.anthias.android.backend.plugins.viaController
import io.screenly.anthias.android.backend.routes.receiveJsonObject
import io.screenly.anthias.android.backend.validation.ApiError
import io.screenly.anthias.android.backend.validation.JsonFields
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

private const val LEAVE_AFTER_REPLY_MS = 500L

val managementStatusSpec = EndpointSpec(
    path = "/api/v2/management",
    method = "get",
    operation = Operation(
        summary = "Multi-screen management state (Android)",
        description = "`state` is none, pending (waiting for approval, with `check_code`) or approved (managed).",
        operationId = "getManagement",
        tags = listOf("management"),
        responses = mapOf("200" to okJson("Management")),
    ),
)

val managementJoinSpec = EndpointSpec(
    path = "/api/v2/management/join",
    method = "post",
    operation = Operation(
        summary = "Ask to join a controller (Android)",
        description = "`join_info` is the `anthias-join:` text from the controller's Screens page; " +
            "`screen_host` is optional, " +
            "for when the controller can't reach this screen at the address it connects from.",
        operationId = "joinController",
        tags = listOf("management"),
        requestBody = jsonBody("ManagementJoin"),
        responses = mapOf("200" to okJson("Management"), "400" to badRequest()),
    ),
)

val managementLeaveSpec = EndpointSpec(
    path = "/api/v2/management/leave",
    method = "post",
    operation = Operation(
        summary = "Leave management, or withdraw a join request (Android)",
        operationId = "leaveManagement",
        tags = listOf("management"),
        responses = mapOf("200" to okJson("Management")),
    ),
)

val pairingCertificateSpec = EndpointSpec(
    path = "/api/v2/pairing/certificate",
    method = "post",
    operation = Operation(
        summary = "Deliver the approved client certificate (controller, port 8443 only)",
        operationId = "pairingCertificate",
        tags = listOf("management"),
        responses = mapOf("204" to noContent(), "400" to badRequest()),
    ),
)

val pairingSpec = EndpointSpec(
    path = "/api/v2/pairing",
    method = "delete",
    operation = Operation(
        summary = "Unpair the calling controller (port 8443 only)",
        operationId = "unpair",
        tags = listOf("management"),
        responses = mapOf("204" to noContent(), "403" to ApiResponse("Not the controller's token")),
    ),
)

/** On port 8000, for this screen's own web UI. */
fun Route.managementRoutes(service: ManagementService) {
    get("/management") { call.respond(service.status()) }
    post("/management/join") {
        val f = JsonFields(call.receiveJsonObject())
        val joinInfo = f.string("join_info", required = true)!!
        call.respond(service.join(joinInfo, f.string("screen_host", allowBlank = true).orEmpty()))
    }
    post("/management/leave") {
        service.leave("left from this screen")
        call.respond(service.status())
    }
}

/** On port 8443, for the controller (the gate has checked its token). */
fun Route.pairingRoutes(service: ManagementService) {
    get("/pairing") {
        call.respond(
            buildJsonObject {
                put("managed", JsonPrimitive(service.isManaged))
                put(
                    "controller_name",
                    if (service.isManaged) {
                        JsonPrimitive(
                            service.controllerName
                        )
                    } else {
                        kotlinx.serialization.json.JsonNull
                    }
                )
            }
        )
    }
    delete("/pairing") {
        if (!call.viaController()) {
            throw ApiError.detail(
                "Call this with the controller's bearer token.",
                HttpStatusCode.Forbidden
            )
        }
        call.respond(HttpStatusCode.NoContent)
        // After the reply is out: this closes the port the request came in on.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            delay(LEAVE_AFTER_REPLY_MS)
            service.leave("removed by the controller")
        }
    }
    post("/pairing/certificate") {
        if (!call.viaController()) throw ApiError.detail("Not available on this port.", HttpStatusCode.NotFound)
        service.installApproval(call.receiveJsonObject())
        call.respond(HttpStatusCode.NoContent)
    }
}
