package io.screenly.anthias.android.backend.services

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.Process
import io.screenly.anthias.android.backend.server.ServerService
import io.screenly.anthias.android.service.StayOnTopService

class AppService(private val context: Context) {
    fun bringToFront() {
        if (!android.provider.Settings.canDrawOverlays(context)) return
        val intent = Intent(context, io.screenly.anthias.android.MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        context.startActivity(intent)
    }

    fun restart() {
        Handler(Looper.getMainLooper()).postDelayed({
            context.stopService(Intent(context, ServerService::class.java))
            context.stopService(Intent(context, StayOnTopService::class.java))

            val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            val mainIntent = Intent.makeRestartActivityTask(intent?.component)
            
            val pendingIntent = PendingIntent.getActivity(
                context, 
                0, 
                mainIntent, 
                PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            alarmManager.set(AlarmManager.RTC, System.currentTimeMillis() + 500, pendingIntent)
            
            Process.killProcess(Process.myPid())
        }, 1000)
    }
}
