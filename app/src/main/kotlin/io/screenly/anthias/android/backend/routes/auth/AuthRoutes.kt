package io.screenly.anthias.android.backend.routes.auth

import io.ktor.http.Cookie
import io.ktor.server.request.header
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.screenly.anthias.android.backend.openapi.ApiResponse
import io.screenly.anthias.android.backend.openapi.EndpointSpec
import io.screenly.anthias.android.backend.openapi.Operation
import io.screenly.anthias.android.backend.openapi.jsonBody
import io.screenly.anthias.android.backend.openapi.okJson
import io.screenly.anthias.android.backend.routes.receiveJsonObject
import io.screenly.anthias.android.backend.services.AuthService
import io.screenly.anthias.android.backend.validation.JsonFields
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

val authStatusSpec = EndpointSpec(
    path = "/api/v2/auth/status",
    method = "get",
    operation = Operation(
        summary = "Sign-in state (Android)",
        operationId = "authStatus",
        tags = listOf("auth"),
        responses = mapOf("200" to okJson("AuthStatus")),
    ),
)

val authLoginSpec = EndpointSpec(
    path = "/api/v2/auth/login",
    method = "post",
    operation = Operation(
        summary = "Sign in and get a session cookie (Android)",
        description = "API clients can send HTTP Basic credentials with each request instead.",
        operationId = "login",
        tags = listOf("auth"),
        requestBody = jsonBody("Login"),
        responses = mapOf(
            "200" to okJson("AuthStatus"),
            "401" to ApiResponse("Wrong username or password"),
            "429" to ApiResponse("Too many attempts")
        ),
    ),
)

val authLogoutSpec = EndpointSpec(
    path = "/api/v2/auth/logout",
    method = "post",
    operation = Operation(
        summary = "Sign out (Android)",
        operationId = "logout",
        tags = listOf("auth"),
        responses = mapOf("200" to okJson("AuthStatus"))
    ),
)

fun Route.authRoutes(auth: AuthService) {
    fun status(authenticated: Boolean) = buildJsonObject {
        put("enabled", JsonPrimitive(auth.enabled))
        put("authenticated", JsonPrimitive(!auth.enabled || authenticated))
        put("username", JsonPrimitive(if (authenticated) auth.username else ""))
    }

    get("/auth/status") {
        val ok = auth.isValidSession(call.request.cookies[AuthService.SESSION_COOKIE]) ||
            auth.isValidBasic(call.request.header("Authorization"))
        call.respond(status(ok))
    }
    post("/auth/login") {
        val f = JsonFields(call.receiveJsonObject())
        val token = auth.login(
            f.string("username", required = true, allowBlank = true)!!,
            f.string("password", required = true, allowBlank = true)!!
        )
        call.response.cookies.append(
            Cookie(
                name = AuthService.SESSION_COOKIE,
                value = token,
                maxAge = 14 * 24 * 3600,
                path = "/",
                httpOnly = true,
                extensions = mapOf("SameSite" to "Strict"),
            )
        )
        call.respond(status(true))
    }
    post("/auth/logout") {
        auth.logout(call.request.cookies[AuthService.SESSION_COOKIE])
        call.response.cookies.append(
            Cookie(name = AuthService.SESSION_COOKIE, value = "", maxAge = 0, path = "/", httpOnly = true)
        )
        call.respond(status(false))
    }
}
