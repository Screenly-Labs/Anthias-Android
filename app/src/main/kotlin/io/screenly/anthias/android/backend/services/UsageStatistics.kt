package io.screenly.anthias.android.backend.services

import android.content.Context
import androidx.core.content.edit

private const val PREFS_NAME = "anthias_telemetry"
private const val PREF_OPT_OUT = "analytics_opt_out"

/**
 * The user's opt-out from usage statistics, which covers both the daily
 * telemetry ping and crash reporting. It lives in shared preferences rather
 * than Room so it can be read synchronously when the process starts.
 */
object UsageStatistics {

    fun isOptedOut(context: Context): Boolean =
        prefs(context).getBoolean(PREF_OPT_OUT, false)

    fun setOptedOut(context: Context, optedOut: Boolean) {
        prefs(context).edit { putBoolean(PREF_OPT_OUT, optedOut) }
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
