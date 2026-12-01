package io.screenly.labs.anthias.receiver

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log
import androidx.core.content.edit
import io.screenly.labs.anthias.KioskMode
import io.screenly.labs.anthias.MainActivity

/** Brings the player to the front from the background: after boot, an update, or a crash. */
object PlayerLauncher {
    private const val PREFS = "player_launcher"
    private const val KEY_RECOVERIES = "recoveries"

    /**
     * Starts the player when Android lets this app do it from the background (see [BootAction]).
     * Returns whether it was started. [tag] is the log tag of the caller.
     */
    fun bringUp(context: Context, tag: String): Boolean {
        val isDeviceOwner = KioskMode.isDeviceOwner(context)
        return when (
            BootAction.decide(
                isDeviceOwner,
                KioskMode.isHomeApp(context),
                Settings.canDrawOverlays(context)
            )
        ) {
            BootAction.StartPlayer -> start(context, isDeviceOwner, tag)
            BootAction.None -> {
                Log.w(
                    tag,
                    "Player NOT started: 'Display over other apps' is not granted, and Anthias is neither the " +
                        "home app nor device owner, so nothing brings the player to the front",
                )
                false
            }
        }
    }

    /**
     * After the process came back without the player (a crash, or Android killing it): brings the
     * player up again, at most [RecoveryBackoff.MAX_RECOVERIES] times in [RecoveryBackoff.WINDOW_MS],
     * so a player that crashes as it starts doesn't loop.
     */
    fun recover(context: Context, tag: String, now: Long = System.currentTimeMillis()) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val history = RecoveryBackoff.parse(prefs.getString(KEY_RECOVERIES, null))
        if (!RecoveryBackoff.allows(history, now)) {
            Log.w(tag, "Player not started again: it was restarted ${history.size} times in the last 10 minutes")
            return
        }
        if (bringUp(context, tag)) {
            prefs.edit { putString(KEY_RECOVERIES, RecoveryBackoff.record(history, now)) }
        }
    }

    private fun start(context: Context, isDeviceOwner: Boolean, tag: String): Boolean {
        // A singleTask activity: this brings the running player to the front rather than adding one.
        // As device owner it enters lock-task mode again in onResume.
        val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            Log.i(
                tag,
                if (isDeviceOwner) "Device owner: started the player in lock-task mode" else "Started the player"
            )
            true
        } catch (e: ActivityNotFoundException) {
            Log.w(tag, "Could not start the player", e)
            false
        } catch (e: SecurityException) {
            Log.w(tag, "Could not start the player", e)
            false
        }
    }
}

/** How often the player may be brought back automatically. Pure, so it is tested on the JVM. */
object RecoveryBackoff {
    const val MAX_RECOVERIES = 3
    const val WINDOW_MS = 10L * 60 * 1000

    fun parse(stored: String?): List<Long> = stored.orEmpty().split(',').mapNotNull { it.trim().toLongOrNull() }

    /** Whether another start is allowed at [now], given earlier ones in [history]. */
    fun allows(
        history: List<Long>,
        now: Long
    ): Boolean = history.count { now - it in 0 until WINDOW_MS } < MAX_RECOVERIES

    /** [history] with [now] added, keeping only what still counts. */
    fun record(history: List<Long>, now: Long): String =
        (history.filter { now - it in 0 until WINDOW_MS } + now).joinToString(",")
}
