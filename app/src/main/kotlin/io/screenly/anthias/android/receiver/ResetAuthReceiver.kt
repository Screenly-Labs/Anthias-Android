package io.screenly.anthias.android.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.screenly.anthias.android.backend.services.AuthService

/**
 * Forgotten password: turns sign-in off. Only callable over adb, because
 * the manifest requires android.permission.DUMP, which the shell has and
 * apps can't get:
 *
 *     adb shell am broadcast -a io.screenly.anthias.android.RESET_AUTH -n io.screenly.anthias.android/.receiver.ResetAuthReceiver
 */
class ResetAuthReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION) AuthService.get(context).reset()
    }

    companion object {
        const val ACTION = "io.screenly.anthias.android.RESET_AUTH"
    }
}
