package io.screenly.anthias.android.backend.server

import android.content.Context
import android.content.res.AssetManager
import android.util.Log
import io.ktor.server.application.Application
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.screenly.anthias.android.backend.database.AppDatabase
import io.screenly.anthias.android.backend.management.ControllerPush
import io.screenly.anthias.android.backend.management.M2MServer
import io.screenly.anthias.android.backend.management.ManagementService
import io.screenly.anthias.android.backend.management.ManagementStore
import io.screenly.anthias.android.backend.plugins.configureCORS
import io.screenly.anthias.android.backend.plugins.configureHTTP
import io.screenly.anthias.android.backend.plugins.configureManagementGate
import io.screenly.anthias.android.backend.plugins.configureRouting
import io.screenly.anthias.android.backend.plugins.configureSerialization
import io.screenly.anthias.android.backend.plugins.configureStatusPages
import io.screenly.anthias.android.backend.plugins.configureWebSockets
import io.screenly.anthias.android.backend.services.AppService
import io.screenly.anthias.android.backend.services.AssetService
import io.screenly.anthias.android.backend.services.AuthService
import io.screenly.anthias.android.backend.services.DeviceControlService
import io.screenly.anthias.android.backend.services.DeviceInfoService
import io.screenly.anthias.android.backend.services.DeviceSettingsService
import io.screenly.anthias.android.backend.services.InfoService
import io.screenly.anthias.android.backend.services.ThumbnailService
import io.screenly.anthias.android.backend.services.UpdateCheckService
import kotlinx.coroutines.CoroutineScope

const val SERVER_PORT = 8000

/** Multi-screen management: the service, port 8443 and the status connection to the controller. */
class Management(
    val service: ManagementService,
    val m2m: M2MServer,
    val push: ControllerPush,
) {
    /** Opens or closes port 8443 and the status connection to match the state. */
    fun sync(scope: CoroutineScope) {
        try {
            if (service.listenerNeeded) m2m.start() else m2m.stop()
        } catch (
            // Opening the port touches the keystore, TLS and sockets; any failure is logged and tried again next sync
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            Log.e("Management", "Could not open port ${ManagementService.M2M_PORT}", e)
        }
        if (service.isManaged) push.start(scope) else push.stop()
    }
}

suspend fun buildServer(db: AppDatabase, filesDir: String, context: Context): Triple<EmbeddedServer<*, *>, UpdateCheckService, Management> {
    val thumbnailService = ThumbnailService(filesDir)
    val assetService = AssetService(
        dao = db.assetDao(),
        errorDao = db.playbackErrorDao(),
        thumbnailService = thumbnailService,
        assetDir = filesDir,
    )
    val authService = AuthService.get(context)
    val deviceSettingsService = DeviceSettingsService(db.deviceSettingsDao(), authService, context)
        .also { it.initialize() }
    val appService = AppService(context)
    val updateCheckService = UpdateCheckService(context)
    val infoService = InfoService(context, filesDir, DeviceInfoService(context), updateCheckService)
    val deviceControlService = DeviceControlService(context)
    val managementService = ManagementService(
        ManagementStore(context),
        deviceName = { deviceSettingsService.getSettings().playerName },
        authEnabled = { authService.enabled },
    )
    deviceSettingsService.managementActive = { managementService.listenerNeeded }
    val management = Management(
        service = managementService,
        m2m = M2MServer(managementService, SERVER_PORT),
        push = ControllerPush(managementService, infoService::health, infoService::warnings),
    )

    val services = Services(
        assets = assetService,
        thumbnails = thumbnailService,
        deviceSettings = deviceSettingsService,
        info = infoService,
        deviceControl = deviceControlService,
        app = appService,
        updateCheck = updateCheckService,
        management = management,
        auth = authService,
    )
    val server = embeddedServer(CIO, port = SERVER_PORT, host = "0.0.0.0") {
        module(services, filesDir, context.assets)
    }
    return Triple(server, updateCheckService, management)
}

fun Application.module(services: Services, filesDir: String, assetManager: AssetManager) {
    configureSerialization()
    configureWebSockets()
    configureCORS()
    configureStatusPages()
    configureHTTP()
    configureManagementGate(services.management.service, services.management.m2m, services.auth)
    configureRouting(services, filesDir, assetManager)
}
