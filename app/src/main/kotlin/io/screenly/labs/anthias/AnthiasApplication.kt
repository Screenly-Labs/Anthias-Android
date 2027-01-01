package io.screenly.labs.anthias

import android.app.Activity
import android.app.Application
import android.os.Bundle
import io.screenly.labs.anthias.backend.database.AppDatabase
import io.screenly.labs.anthias.backend.server.ServerServiceStarter
import io.screenly.labs.anthias.backend.server.ServerState
import io.screenly.labs.anthias.crash.CrashReporting
import io.screenly.labs.anthias.service.StayOnTopServiceStarter
import kotlinx.coroutines.flow.MutableStateFlow
import java.lang.ref.WeakReference

class AnthiasApplication : Application() {
    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }

    override fun onCreate() {
        super.onCreate()
        CrashReporting.update(this)
        startTimeMs = System.currentTimeMillis()

        // Refused when the process starts in the background, such as late after boot. Throwing here
        // would kill the process before BootReceiver gets to bring the player up.
        var serverStarted = ServerServiceStarter.start(this)

        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            private var startedActivities = 0

            override fun onActivityStarted(activity: Activity) {
                startedActivities++
                isForeground = true

                // With the player on screen, Android allows the start it refused earlier
                if (!serverStarted) serverStarted = ServerServiceStarter.start(activity)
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
