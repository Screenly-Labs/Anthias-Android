package io.screenly.anthias.android.backend.routes

import io.screenly.anthias.android.backend.services.AppService
import io.screenly.anthias.android.backend.services.UpdateCheckService
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route

fun Route.appRoutes(appService: AppService, updateCheckService: UpdateCheckService) {
    route("/app") {
        post("/restart") {
            appService.restart()
            call.respond(HttpStatusCode.Accepted)
        }
        post("/bring-to-front") {
            appService.bringToFront()
            call.respond(HttpStatusCode.NoContent)
        }
        get("/update-check") {
            call.respond(updateCheckService.getUpdateStatus())
        }
    }
}
