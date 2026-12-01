package io.screenly.labs.anthias.backend.services

import android.content.Context
import androidx.core.content.edit
import kotlin.math.roundToLong

/**
 * Daily touch counters for usage statistics, as in Anthias (`anthias_common/touch_stats.py`): the
 * player counts, the daily telemetry reports the totals and subtracts what it sent, so a failed
 * send keeps them for the next day. Only counts and durations: no addresses, positions or anything
 * a visitor typed. Nothing is counted while usage statistics are turned off.
 */
object TouchStats {
    const val SESSIONS = "sessions"
    const val SESSION_SECONDS = "session_seconds"

    /** Touch to start: a touch on another asset that jumped to the touch home page. */
    const val HOME_WAKES = "home_wakes"

    /** Touches dropped because no interactive page was on screen. */
    const val IGNORED_TAPS = "ignored_taps"

    private const val SHORT_S = 10L
    private const val MINUTE_S = 60L
    private const val FIVE_MINUTES_S = 300L

    /** Upper bounds (seconds) of the session-length buckets; the last one is open. */
    private val SESSION_BUCKETS: List<Pair<Long?, String>> = listOf(
        SHORT_S to "sessions_lt10s",
        MINUTE_S to "sessions_10_60s",
        FIVE_MINUTES_S to "sessions_1_5m",
        null to "sessions_gt5m",
    )

    val FIELDS: List<String> =
        listOf(SESSIONS, SESSION_SECONDS, HOME_WAKES, IGNORED_TAPS) + SESSION_BUCKETS.map { it.second }

    private const val PREFS_NAME = "anthias_touch_stats"

    fun sessionBucket(seconds: Double): String =
        SESSION_BUCKETS.first { (upper, _) -> upper == null || seconds < upper }.second

    /** The counters one session adds. */
    fun sessionCounts(seconds: Double): Map<String, Long> {
        val s = seconds.coerceAtLeast(0.0)
        return mapOf(SESSIONS to 1L, SESSION_SECONDS to s.roundToLong(), sessionBucket(s) to 1L)
    }

    /**
     * The `touch_activity` event's params (each counter as `touch_<name>`), or null when nothing
     * happened: the event is only sent on days with activity.
     */
    fun activityParams(stats: Map<String, Long>): Map<String, Long>? =
        stats.takeIf { counts -> counts.values.any { it > 0 } }
            ?.let { counts -> FIELDS.associate { "touch_$it" to (counts[it] ?: 0L) } }

    fun record(context: Context, field: String, amount: Long = 1) = add(context, mapOf(field to amount))

    fun recordSession(context: Context, seconds: Double) = add(context, sessionCounts(seconds))

    /** The current totals, every field present. */
    fun snapshot(context: Context): Map<String, Long> {
        val prefs = prefs(context)
        return FIELDS.associateWith { prefs.getLong(it, 0L) }
    }

    /** After a successful send: subtracts what was sent, keeping anything counted since. */
    @Synchronized
    fun consume(context: Context, sent: Map<String, Long>) {
        val prefs = prefs(context)
        prefs.edit { sent.forEach { (k, v) -> putLong(k, (prefs.getLong(k, 0L) - v).coerceAtLeast(0L)) } }
    }

    @Synchronized
    private fun add(context: Context, counts: Map<String, Long>) {
        if (UsageStatistics.isOptedOut(context)) return
        val prefs = prefs(context)
        prefs.edit { counts.forEach { (k, v) -> putLong(k, prefs.getLong(k, 0L) + v) } }
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
