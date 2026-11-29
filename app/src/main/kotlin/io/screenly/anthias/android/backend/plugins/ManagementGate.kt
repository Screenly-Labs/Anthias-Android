package io.screenly.anthias.android.backend.plugins

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.createApplicationPlugin
import io.ktor.server.application.install
import io.ktor.server.request.header
import io.ktor.server.request.path
import io.ktor.server.response.respond
import io.ktor.util.AttributeKey
import io.screenly.anthias.android.backend.management.M2MServer
import io.screenly.anthias.android.backend.management.ManagementService
import io.screenly.anthias.android.backend.services.AuthService
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.security.MessageDigest

/** Set on calls that came in through port 8443 with the controller's token. */
val ViaController = AttributeKey<Boolean>("ViaController")

fun ApplicationCall.viaController(): Boolean = attributes.getOrNull(ViaController) == true

/**
 * Sorts every call into one of two doors, as Anthias's Caddy listener
 * header and middleware do:
 *
 * - **Port 8443** (the request carries the M2M listener secret): only
 *   `/api/v2/...`, and only with the bearer token this screen gave its
 *   controller. The client certificate was already checked in the TLS
 *   handshake once the screen is approved.
 * - **Port 8000** (the local web UI and API): `/api/v2/pairing...` is not
 *   served here, and while the screen is managed the API answers 403
 *   except for the management status and Leave, like Anthias's
 *   managed-screen lockdown.
 */
fun Application.configureManagementGate(service: ManagementService, m2m: M2MServer, auth: AuthService) {
    install(
        createApplicationPlugin("ManagementGate") {
            onCall { call ->
                val path = call.request.path()
                val listener = call.request.header(M2MServer.LISTENER_HEADER)
                if (listener != null) {
                    if (!MessageDigest.isEqual(listener.toByteArray(), m2m.listenerSecret.toByteArray())) {
                        return@onCall call.respond(HttpStatusCode.Forbidden, detail("Not allowed."))
                    }
                    val token = call.request.header("Authorization")?.removePrefix("Bearer ")?.trim()
                    if (!service.isControllerToken(token)) {
                        return@onCall call.respond(HttpStatusCode.Unauthorized, detail("Invalid token."))
                    }
                    call.attributes.put(ViaController, true)
                    return@onCall
                }
                // Sign-in (Anthias's auth_basic): the UI's files are public, its API and live updates are not.
                val protected = (path.startsWith("/api/") && !path.startsWith("/api/v2/auth/")) || path == "/ws"
                if (auth.enabled && protected &&
                    !auth.isValidSession(call.request.cookies[AuthService.SESSION_COOKIE]) &&
                    !auth.isValidBasic(call.request.header("Authorization"))
                ) {
                    val message = if (call.request.header("Authorization") != null) {
                        "Invalid username or password."
                    } else {
                        "Authentication credentials were not provided."
                    }
                    return@onCall call.respond(HttpStatusCode.Unauthorized, detail(message))
                }
                if (path.startsWith("/api/v2/pairing")) {
                    return@onCall call.respond(HttpStatusCode.NotFound, detail("Not available on this port."))
                }
                // Signing in and the management page stay reachable, so a person can sign in and Leave.
                if (service.isManaged && path.startsWith("/api/") &&
                    !path.startsWith("/api/v2/management") && !path.startsWith("/api/v2/auth/")
                ) {
                    call.respond(
                        HttpStatusCode.Forbidden,
                        detail("This screen is managed by a multi-screen controller. Use the controller to change it."),
                    )
                }
            }
        }
    )
}

private fun detail(message: String) = buildJsonObject { put("detail", JsonPrimitive(message)) }
