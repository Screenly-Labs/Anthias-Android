package io.screenly.labs.anthias.backend.server

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import io.ktor.server.engine.EmbeddedServer
import io.screenly.labs.anthias.AnthiasApplication
import io.screenly.labs.anthias.MainActivity
import io.screenly.labs.anthias.R
import io.screenly.labs.anthias.backend.services.OrphanFileCleanupService
import io.screenly.labs.anthias.backend.services.TelemetryService
import io.screenly.labs.anthias.receiver.PlayerLauncher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
            recoverPlayer()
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

    /**
     * When Android restarts the process for this service after a crash or a kill, the player doesn't
     * come back with it, and on Google TV its launcher stays on screen. Once the process has had a
     * moment to show the player itself (a normal launch starts this service from the player), bring
     * it up if it isn't in front.
     */
    private fun recoverPlayer() {
        lifecycleScope.launch {
            delay(PLAYER_SETTLE_MS)
            if (!AnthiasApplication.isMainActivityOnTop) {
                Log.i(TAG, "Process started without the player in front")
                PlayerLauncher.recover(this@ServerService, TAG)
            }
        }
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
            .setSmallIcon(R.drawable.ic_stat_anthias)
            .setContentIntent(openApp)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "anthias_server"
        private const val NOTIFICATION_ID = 1
        private const val TAG = "ServerService"
        private const val PLAYER_SETTLE_MS = 5_000L

        private fun isPortAvailable(port: Int): Boolean = try {
            java.net.ServerSocket(port).use { true }
        } catch (_: java.io.IOException) {
            false
        }
    }
}
