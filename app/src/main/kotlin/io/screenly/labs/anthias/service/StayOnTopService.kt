// MIT License
// Copyright (c) 2025 514sid
// Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the "Software"), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the following conditions:
// The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.
// THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
package io.screenly.labs.anthias.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.Log
import io.screenly.labs.anthias.AnthiasApplication
import io.screenly.labs.anthias.MainActivity
import io.screenly.labs.anthias.R
import io.screenly.labs.anthias.backend.database.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class StayOnTopService : Service() {
    companion object {
        @Volatile
        var isRunning = false
            private set

        fun restart(context: Context) {
            if (isRunning) {
                context.stopService(Intent(context, StayOnTopService::class.java))
            }
            context.startService(Intent(context, StayOnTopService::class.java))
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var checkInterval: Long = 10_000L

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val checkTask = object : Runnable {
        override fun run() {
            if (!AnthiasApplication.isForeground) {
                if (Settings.canDrawOverlays(this@StayOnTopService)) {
                    bringAppToFront()
                } else {
                    Log.w(
                        "StayOnTopService",
                        "Cannot bring app to front: 'Display over other apps' permission not granted"
                    )
                }
            }
            handler.postDelayed(this, checkInterval)
        }
    }

    override fun onCreate() {
        super.onCreate()

        val db = AppDatabase.getInstance(this)
        val settingsDao = db.deviceSettingsDao()

        serviceScope.launch {
            settingsDao.observeSettings()
                .filterNotNull()
                .map { it.stayOnTopInterval }
                .collect { intervalSeconds ->
                    val intervalMs = intervalSeconds * 1000L
                    Log.i("StayOnTopService", "Interval updated: $intervalMs ms")
                    updateCheckInterval(intervalMs)
                }
        }

        startForegroundService()
        handler.post(checkTask)
        isRunning = true
        Log.i("StayOnTopService", "Service created")
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(checkTask)
        serviceScope.cancel()
        isRunning = false
        Log.i("StayOnTopService", "Service destroyed")
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun bringAppToFront() {
        Log.i("StayOnTopService", "Bringing app to front")
        try {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            }
            startActivity(intent)
        } catch (e: Exception) {
            Log.e("StayOnTopService", "Failed to bring app to front: ${e.message}")
        }
    }

    private fun startForegroundService() {
        val channelId = "kiosk_channel"
        val channel = NotificationChannel(
            channelId,
            "Anthias",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
        }

        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(channel)
        val notification: Notification = Notification.Builder(this, channelId)
            .setContentTitle("Anthias")
            .setContentText("Stay-on-top service active")
            .setSmallIcon(R.drawable.ic_stat_anthias)
            .build()
        startForeground(1, notification)
    }

    private fun updateCheckInterval(newInterval: Long) {
        checkInterval = newInterval
        handler.removeCallbacks(checkTask)
        handler.post(checkTask)
    }
}
