package io.screenly.labs.anthias.backend.server

import android.content.Context
import android.content.Intent
import android.util.Log

object ServerServiceStarter {
    private const val TAG = "ServerServiceStarter"

    /**
     * Starts the web server's service and returns whether Android accepted the start.
     *
     * Android 12+ refuses a foreground service started from the background. A process started for
     * BOOT_COMPLETED is only exempt for a short time after boot, and a slow device can deliver the
     * broadcast after that has run out. The caller starts it again once the player is on screen.
     */
    fun start(context: Context): Boolean = try {
        context.startForegroundService(Intent(context, ServerService::class.java))
        true
    } catch (e: IllegalStateException) {
        Log.w(TAG, "Web server not started yet: Android refused a foreground service from the background", e)
        false
    }
}
