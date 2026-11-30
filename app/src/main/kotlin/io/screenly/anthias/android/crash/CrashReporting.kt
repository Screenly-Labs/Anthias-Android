package io.screenly.anthias.android.crash

import android.content.Context
import io.screenly.anthias.BuildConfig
import io.screenly.anthias.android.backend.services.UsageStatistics
import io.sentry.Sentry
import io.sentry.SentryOptions
import io.sentry.android.core.SentryAndroid

private const val DSN =
    "https://7f410cc13c76480da422840d720952d3@o4512299107287040.ingest.us.sentry.io/4512515847880704"

/**
 * Crash and error reporting to Sentry. It runs only while the user hasn't
 * opted out of usage statistics, and every event goes through [SentryScrubber].
 *
 * The app, its HTTP server and its foreground services share one process, so
 * starting it from `Application.onCreate` covers all of them.
 */
object CrashReporting {

    @Volatile private var enabled = false

    /** Starts or stops reporting to match the usage-statistics opt-out. */
    @Synchronized
    fun update(context: Context) {
        val shouldRun = !UsageStatistics.isOptedOut(context)
        if (shouldRun == enabled) return
        enabled = shouldRun
        if (shouldRun) start(context.applicationContext) else Sentry.close()
    }

    private fun start(context: Context) {
        SentryAndroid.init(context) { options ->
            options.dsn = DSN
            options.release = BuildConfig.VERSION_NAME
            options.environment = if (BuildConfig.DEBUG) "debug" else "production"
            options.isDebug = BuildConfig.DEBUG

            // Deprecated for `dataCollection`, but setting any `dataCollection` field
            // switches its unset fields to collecting. With only this, all stay off.
            @Suppress("DEPRECATION")
            options.isSendDefaultPii = false
            options.isAttachServerName = false
            options.isAttachScreenshot = false
            options.isAttachViewHierarchy = false

            options.beforeSend = SentryOptions.BeforeSendCallback { event, _ ->
                if (enabled) SentryScrubber.scrub(event) else null
            }
            options.beforeBreadcrumb = SentryOptions.BeforeBreadcrumbCallback { breadcrumb, _ ->
                SentryScrubber.scrub(breadcrumb)
            }
        }
    }
}
