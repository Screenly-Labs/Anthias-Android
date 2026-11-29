package io.screenly.anthias.android.backend.plugins

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.plugins.cors.routing.CORS

fun Application.configureCORS() {
    install(CORS) {
        anyHost()

        allowHeader(HttpHeaders.ContentType)
        allowHeader(HttpHeaders.Authorization)
        allowHeader(HttpHeaders.ContentRange)
        allowHeader("X-Upload-Id")
        allowHeader("X-Requested-With")

        allowMethod(HttpMethod.Options)
        allowMethod(HttpMethod.Get)
        allowMethod(HttpMethod.Post)
        allowMethod(HttpMethod.Put)
        allowMethod(HttpMethod.Patch)
        allowMethod(HttpMethod.Delete)

        // Explicitly allowing localhost and 127.0.0.1 with any port if anyHost() was not used
        // allowHost("localhost", ports = listOf(80, 443, 3000, 5173, 8000, 8080))
        // allowHost("127.0.0.1", ports = listOf(80, 443, 3000, 5173, 8000, 8080))
    }
}
