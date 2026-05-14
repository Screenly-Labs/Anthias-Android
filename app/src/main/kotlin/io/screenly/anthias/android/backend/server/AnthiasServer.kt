package io.screenly.anthias.android.backend.server

import android.content.Context
import android.content.res.AssetManager
import io.screenly.anthias.android.backend.database.AppDatabase
import io.screenly.anthias.android.backend.plugins.configureCORS
import io.screenly.anthias.android.backend.plugins.configureHTTP
import io.screenly.anthias.android.backend.plugins.configureRouting
import io.screenly.anthias.android.backend.plugins.configureSerialization
import io.screenly.anthias.android.backend.plugins.configureStatusPages
import io.screenly.anthias.android.backend.plugins.configureWebSockets
import io.screenly.anthias.android.backend.services.AppService
import io.screenly.anthias.android.backend.services.AssetService
import io.screenly.anthias.android.backend.services.DeviceInfoService
import io.screenly.anthias.android.backend.services.DeviceSettingsService
import io.screenly.anthias.android.backend.services.ThumbnailService
import io.ktor.server.application.Application
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer

const val SERVER_PORT = 8000

suspend fun buildServer(db: AppDatabase, filesDir: String, context: Context): EmbeddedServer<*, *> {
    val thumbnailService = ThumbnailService(filesDir)
    val assetService = AssetService(
        dao = db.assetDao(),
        errorDao = db.playbackErrorDao(),
        thumbnailService = thumbnailService
    )
    val deviceSettingsService = DeviceSettingsService(db.deviceSettingsDao()).also { it.initialize() }
    val deviceInfoService = DeviceInfoService(context)
    val appService = AppService(context)

    return embeddedServer(CIO, port = SERVER_PORT, host = "0.0.0.0") {
        module(
            assetService = assetService,
            thumbnailService = thumbnailService,
            deviceSettingsService = deviceSettingsService,
            deviceInfoService = deviceInfoService,
            appService = appService,
            filesDir = filesDir,
            assetManager = context.assets
        )
    }
}

fun Application.module(
    assetService: AssetService,
    thumbnailService: ThumbnailService,
    deviceSettingsService: DeviceSettingsService,
    deviceInfoService: DeviceInfoService,
    appService: AppService,
    filesDir: String,
    assetManager: AssetManager,
) {
    configureSerialization()
    configureWebSockets()
    configureCORS()
    configureStatusPages()
    configureHTTP()
    configureRouting(
        assetService = assetService,
        thumbnailService = thumbnailService,
        deviceSettingsService = deviceSettingsService,
        deviceInfoService = deviceInfoService,
        appService = appService,
        filesDir = filesDir,
        assetManager = assetManager
    )
}
