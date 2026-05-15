package io.screenly.anthias.android.backend.plugins

import android.content.res.AssetManager
import io.screenly.anthias.android.backend.routes.appRoutes
import io.screenly.anthias.android.backend.routes.assetRoutes
import io.screenly.anthias.android.backend.routes.fileAssetRoutes
import io.screenly.anthias.android.backend.routes.deviceRoutes
import io.screenly.anthias.android.backend.routes.thumbnailRoutes
import io.screenly.anthias.android.backend.services.AppService
import io.screenly.anthias.android.backend.services.AssetService
import io.screenly.anthias.android.backend.services.DeviceInfoService
import io.screenly.anthias.android.backend.services.DeviceSettingsService
import io.screenly.anthias.android.backend.services.ThumbnailService
import io.screenly.anthias.android.backend.services.UpdateCheckService
import io.screenly.anthias.android.backend.services.WebSocketService
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.response.respond
import io.ktor.server.response.respondOutputStream
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.channels.ClosedReceiveChannelException
import java.util.UUID
import io.ktor.server.websocket.webSocket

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

fun Application.configureRouting(
    assetService: AssetService,
    thumbnailService: ThumbnailService,
    deviceSettingsService: DeviceSettingsService,
    deviceInfoService: DeviceInfoService,
    appService: AppService,
    updateCheckService: UpdateCheckService,
    filesDir: String,
    assetManager: AssetManager,
) {
    routing {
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

        route("/api/v1") {
            appRoutes(appService, updateCheckService)
            assetRoutes(assetService, filesDir)
            fileAssetRoutes(filesDir, deviceSettingsService)
            deviceRoutes(settingsService = deviceSettingsService, infoService = deviceInfoService)
            thumbnailRoutes(assetService, thumbnailService)
        }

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
}
