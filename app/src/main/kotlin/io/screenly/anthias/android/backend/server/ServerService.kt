package io.screenly.anthias.android.backend.server

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import io.ktor.server.engine.EmbeddedServer
import io.screenly.anthias.android.AnthiasApplication
import io.screenly.anthias.android.MainActivity
import io.screenly.anthias.android.backend.services.OrphanFileCleanupService
import io.screenly.anthias.android.backend.services.TelemetryService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ServerService : LifecycleService() {

    private var server: EmbeddedServer<*, *>? = null
    private var managementRef: Management? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)

        if (server == null) {
            val app = application as AnthiasApplication
            val filesDir = getExternalFilesDir("assets")?.absolutePath
                ?: (filesDir.absolutePath + "/assets")

            lifecycleScope.launch(Dispatchers.IO) {
                if (!isPortAvailable(SERVER_PORT)) {
                    AnthiasApplication.serverState.value = ServerState.PortInUse(SERVER_PORT)
                    return@launch
                }
                val (builtServer, updateCheckService, management) = buildServer(
                    db = app.database,
                    filesDir = filesDir,
                    context = this@ServerService,
                )
                server = builtServer
                server?.start(wait = false)
                AnthiasApplication.serverState.value = ServerState.Running

                managementRef = management
                management.service.onChange = { management.sync(this) }
                management.sync(this)

                OrphanFileCleanupService(
                    dao = app.database.assetDao(),
                    filesDir = filesDir,
                ).startPeriodicCleanup(this)

                TelemetryService(
                    context = this@ServerService,
                    dao = app.database.assetDao(),
                    settingsDao = app.database.deviceSettingsDao(),
                ).startPeriodicTelemetry(this)

                updateCheckService.startPeriodicChecks(this)
            }
        }

        return START_STICKY
    }

    override fun onDestroy() {
        managementRef?.let {
            it.push.stop()
            it.m2m.stop()
        }
        server?.stop(gracePeriodMillis = 500, timeoutMillis = 1000)
        server = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent): IBinder? = super.onBind(intent)

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Anthias Server",
            NotificationManager.IMPORTANCE_LOW,
        ).apply { description = "Keeps the Anthias HTTP server running" }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Anthias running")
            .setContentText("Listening on port $SERVER_PORT")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentIntent(openApp)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "anthias_server"
        private const val NOTIFICATION_ID = 1

        private fun isPortAvailable(port: Int): Boolean = try {
            java.net.ServerSocket(port).use { true }
        } catch (_: java.io.IOException) {
            false
        }
    }
}
