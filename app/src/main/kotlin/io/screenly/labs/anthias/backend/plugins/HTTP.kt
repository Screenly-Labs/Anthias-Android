package io.screenly.labs.anthias.backend.plugins

import io.ktor.server.application.*
import io.ktor.server.plugins.partialcontent.*

fun Application.configureHTTP() {
    install(PartialContent) {
        maxRangeCount = 10
    }
}