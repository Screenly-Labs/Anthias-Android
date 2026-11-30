package io.screenly.anthias.android

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Bundle
import io.screenly.anthias.android.backend.database.AppDatabase
import io.screenly.anthias.android.backend.server.ServerService
import io.screenly.anthias.android.backend.server.ServerState
import io.screenly.anthias.android.crash.CrashReporting
import io.screenly.anthias.android.service.StayOnTopServiceStarter
import kotlinx.coroutines.flow.MutableStateFlow
import java.lang.ref.WeakReference

class AnthiasApplication : Application() {
    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }

    override fun onCreate() {
        super.onCreate()
        CrashReporting.update(this)
        startTimeMs = System.currentTimeMillis()

        startForegroundService(Intent(this, ServerService::class.java))

        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            private var startedActivities = 0

            override fun onActivityStarted(activity: Activity) {
                startedActivities++
                isForeground = true
                
                StayOnTopServiceStarter.ensureRunning(activity)
            }

            override fun onActivityStopped(activity: Activity) {
                startedActivities--
                if (startedActivities <= 0) {
                    isForeground = false
                }
            }

            override fun onActivityResumed(activity: Activity) {
                topActivity = WeakReference(activity)
            }

            override fun onActivityPaused(activity: Activity) {
                if (topActivity?.get() == activity) {
                    topActivity = null
                }
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    companion object {
        @Volatile var startTimeMs: Long = 0L
            private set

        @Volatile var isForeground: Boolean = false
            private set

        @Volatile var topActivity: WeakReference<Activity>? = null
            private set

        val isMainActivityOnTop: Boolean
            get() = topActivity?.get() is MainActivity

        val serverState = MutableStateFlow<ServerState>(ServerState.Starting)
    }
}
