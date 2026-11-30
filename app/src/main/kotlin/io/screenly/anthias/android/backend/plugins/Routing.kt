package io.screenly.anthias.android.backend.plugins

import android.content.res.AssetManager
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.response.respond
import io.ktor.server.response.respondOutputStream
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import io.screenly.anthias.android.backend.routes.app.appBringToFrontRoute
import io.screenly.anthias.android.backend.routes.app.appRestartRoute
import io.screenly.anthias.android.backend.routes.app.appUpdateCheckRoute
import io.screenly.anthias.android.backend.routes.assets.assetContentRoute
import io.screenly.anthias.android.backend.routes.assets.assetDeleteRoute
import io.screenly.anthias.android.backend.routes.assets.assetGetRoute
import io.screenly.anthias.android.backend.routes.assets.assetMediaRoute
import io.screenly.anthias.android.backend.routes.assets.assetPatchRoute
import io.screenly.anthias.android.backend.routes.assets.assetThumbnailRoute
import io.screenly.anthias.android.backend.routes.assets.assetUpdateRoute
import io.screenly.anthias.android.backend.routes.assets.assetsControlRoute
import io.screenly.anthias.android.backend.routes.assets.assetsCreateRoute
import io.screenly.anthias.android.backend.routes.assets.assetsErrorsRoute
import io.screenly.anthias.android.backend.routes.assets.assetsListRoute
import io.screenly.anthias.android.backend.routes.assets.assetsOrderRoute
import io.screenly.anthias.android.backend.routes.assets.fileAssetRoute
import io.screenly.anthias.android.backend.routes.auth.authRoutes
import io.screenly.anthias.android.backend.routes.device.deviceSettingsGetRoute
import io.screenly.anthias.android.backend.routes.device.deviceSettingsPatchRoute
import io.screenly.anthias.android.backend.routes.device.displayPowerRoute
import io.screenly.anthias.android.backend.routes.device.infoRoute
import io.screenly.anthias.android.backend.routes.device.rebootRoute
import io.screenly.anthias.android.backend.routes.management.managementRoutes
import io.screenly.anthias.android.backend.routes.management.pairingRoutes
import io.screenly.anthias.android.backend.routes.openApiSpecRoute
import io.screenly.anthias.android.backend.server.Services
import io.screenly.anthias.android.backend.services.WebSocketService
import kotlinx.coroutines.channels.ClosedReceiveChannelException
import java.util.UUID

private val extMime = mapOf(
    "html" to "text/html; charset=utf-8",
    "js" to "application/javascript",
    "mjs" to "application/javascript",
    "css" to "text/css",
    "svg" to "image/svg+xml",
    "png" to "image/png",
    "jpg" to "image/jpeg",
    "jpeg" to "image/jpeg",
    "webp" to "image/webp",
    "gif" to "image/gif",
    "ico" to "image/x-icon",
    "woff" to "font/woff",
    "woff2" to "font/woff2",
    "ttf" to "font/ttf",
    "json" to "application/json",
    "map" to "application/json",
    "txt" to "text/plain",
)

fun Application.configureRouting(services: Services, filesDir: String, assetManager: AssetManager) {
    routing {
        webSocketRoute()

        // Anthias's /api/v2 (https://anthias.screenly.io/api/), plus a few Android extras:
        // /app/*, /assets/errors, /assets/{id}/thumbnail, /assets/{id}/media.
        route("/api/v2") {
            route("/app") {
                appRestartRoute(services.app)
                appBringToFrontRoute(services.app)
                appUpdateCheckRoute(services.updateCheck)
            }
            route("/assets") {
                assetsListRoute(services.assets)
                assetsCreateRoute(services.assets)
                assetsOrderRoute(services.assets)
                assetsErrorsRoute(services.assets)
                assetsControlRoute(services.assets)
                assetGetRoute(services.assets)
                assetUpdateRoute(services.assets)
                assetPatchRoute(services.assets)
                assetDeleteRoute(services.assets)
                assetContentRoute(services.assets, filesDir)
                assetMediaRoute(services.assets, filesDir)
                assetThumbnailRoute(services.assets, services.thumbnails)
            }
            fileAssetRoute(filesDir)
            deviceSettingsGetRoute(services.deviceSettings)
            deviceSettingsPatchRoute(services.deviceSettings)
            infoRoute(services.info)
            rebootRoute(services.deviceControl)
            displayPowerRoute()
            authRoutes(services.auth)
            managementRoutes(services.management.service)
            pairingRoutes(services.management.service)
            openApiSpecRoute()
        }

        webUiRoutes(assetManager)
    }
}

private fun Route.webSocketRoute() {
    webSocket("/ws") {
        val id = UUID.randomUUID().toString()
        WebSocketService.register(id, this)
        try {
            for (frame in incoming) {
                if (frame is Frame.Text && frame.readText() == "ping") send(Frame.Text("pong"))
            }
        } catch (_: ClosedReceiveChannelException) {
        } finally {
            WebSocketService.unregister(id)
        }
    }
}

/** The web UI's files from the APK's assets; anything else gets index.html, for client-side routes. */
private fun Route.webUiRoutes(assetManager: AssetManager) {
    get("/assets/{path...}") {
        val path = call.parameters.getAll("path")?.joinToString("/")
            ?: return@get call.respond(HttpStatusCode.NotFound)

        val assetPath = "www/assets/$path"
        val ext = path.substringAfterLast('.', "").lowercase()
        val mime = extMime[ext] ?: "application/octet-stream"

        runCatching {
            assetManager.open(assetPath).use { input ->
                call.respondOutputStream(ContentType.parse(mime)) {
                    input.copyTo(this)
                }
            }
        }.onFailure {
            call.respond(HttpStatusCode.NotFound)
        }
    }

    get("{path...}") {
        val path = call.parameters.getAll("path")?.joinToString("/") ?: ""

        if (path.contains(".")) {
            val assetPath = "www/$path"
            val ext = path.substringAfterLast('.', "").lowercase()
            val mime = extMime[ext] ?: "application/octet-stream"

            val success = runCatching {
                assetManager.open(assetPath).use { input ->
                    call.respondOutputStream(ContentType.parse(mime)) {
                        input.copyTo(this)
                    }
                }
                true
            }.getOrDefault(false)

            if (success) return@get
        }

        runCatching {
            assetManager.open("www/index.html").use { input ->
                call.respondOutputStream(ContentType.Text.Html) {
                    input.copyTo(this)
                }
            }
        }.onFailure {
            call.respond(HttpStatusCode.NotFound)
        }
    }
}
