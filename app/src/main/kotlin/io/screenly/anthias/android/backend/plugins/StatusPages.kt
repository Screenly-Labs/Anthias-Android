package io.screenly.anthias.android.backend.plugins

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respond
import io.screenly.anthias.android.backend.dto.ErrorResponse
import io.screenly.anthias.android.backend.validation.ApiError

fun Application.configureStatusPages() {
    install(StatusPages) {
        exception<ApiError> { call, cause ->
            call.respond(cause.status, cause.body)
        }
        exception<IllegalArgumentException> { call, cause ->
            call.respond(HttpStatusCode.BadRequest, ErrorResponse("Bad Request", cause.message))
        }
        exception<Throwable> { call, cause ->
            call.application.environment.log.error("Unhandled exception", cause)
            call.respond(HttpStatusCode.InternalServerError, ErrorResponse("Internal Server Error", cause.message))
        }
    }
}
