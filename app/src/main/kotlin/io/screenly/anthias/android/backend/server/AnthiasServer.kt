package io.screenly.anthias.android.backend.server

import android.content.Context
import android.content.res.AssetManager
import io.ktor.server.application.Application
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.screenly.anthias.android.backend.database.AppDatabase
import io.screenly.anthias.android.backend.plugins.configureCORS
import io.screenly.anthias.android.backend.plugins.configureHTTP
import io.screenly.anthias.android.backend.plugins.configureRouting
import io.screenly.anthias.android.backend.plugins.configureSerialization
import io.screenly.anthias.android.backend.plugins.configureStatusPages
import io.screenly.anthias.android.backend.plugins.configureWebSockets
import io.screenly.anthias.android.backend.services.AppService
import io.screenly.anthias.android.backend.services.AssetService
import io.screenly.anthias.android.backend.services.DeviceControlService
import io.screenly.anthias.android.backend.services.DeviceInfoService
import io.screenly.anthias.android.backend.services.DeviceSettingsService
import io.screenly.anthias.android.backend.services.InfoService
import io.screenly.anthias.android.backend.services.ThumbnailService
import io.screenly.anthias.android.backend.services.UpdateCheckService

const val SERVER_PORT = 8000

suspend fun buildServer(db: AppDatabase, filesDir: String, context: Context): Pair<EmbeddedServer<*, *>, UpdateCheckService> {
    val thumbnailService = ThumbnailService(filesDir)
    val assetService = AssetService(
        dao = db.assetDao(),
        errorDao = db.playbackErrorDao(),
        thumbnailService = thumbnailService,
        assetDir = filesDir,
    )
    val deviceSettingsService = DeviceSettingsService(db.deviceSettingsDao()).also { it.initialize() }
    val appService = AppService(context)
    val updateCheckService = UpdateCheckService(context)
    val infoService = InfoService(context, filesDir, DeviceInfoService(context), updateCheckService)
    val deviceControlService = DeviceControlService(context)

    val server = embeddedServer(CIO, port = SERVER_PORT, host = "0.0.0.0") {
        module(
            assetService = assetService,
            thumbnailService = thumbnailService,
            deviceSettingsService = deviceSettingsService,
            infoService = infoService,
            deviceControlService = deviceControlService,
            appService = appService,
            updateCheckService = updateCheckService,
            filesDir = filesDir,
            assetManager = context.assets
        )
    }
    return Pair(server, updateCheckService)
}

fun Application.module(
    assetService: AssetService,
    thumbnailService: ThumbnailService,
    deviceSettingsService: DeviceSettingsService,
    infoService: InfoService,
    deviceControlService: DeviceControlService,
    appService: AppService,
    updateCheckService: UpdateCheckService,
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
        infoService = infoService,
        deviceControlService = deviceControlService,
        appService = appService,
        updateCheckService = updateCheckService,
        filesDir = filesDir,
        assetManager = assetManager
    )
}
