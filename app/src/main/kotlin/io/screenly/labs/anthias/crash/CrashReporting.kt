package io.screenly.labs.anthias.crash

import android.content.Context
import io.screenly.labs.anthias.BuildConfig
import io.screenly.labs.anthias.backend.services.UsageStatistics
import io.sentry.Sentry
import io.sentry.SentryOptions
import io.sentry.android.core.SentryAndroid

private const val DSN =
    "https://4b35c97084d359e4419f1ef5fea5e91f@sentry.srly.io/3"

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
