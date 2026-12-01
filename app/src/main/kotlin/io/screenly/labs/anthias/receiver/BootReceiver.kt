// MIT License
// Copyright (c) 2025 514sid
// Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the "Software"), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the following conditions:
// The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.
// THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
package io.screenly.labs.anthias.receiver

import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log
import io.screenly.labs.anthias.KioskMode
import io.screenly.labs.anthias.MainActivity
import io.screenly.labs.anthias.service.StayOnTopServiceStarter

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        Log.d(TAG, "onReceive called with action: ${intent?.action}")

        when (intent?.action) {
            // LOCKED_BOOT_COMPLETED only reaches direct-boot-aware receivers, which this isn't: the
            // player needs the user unlocked anyway. BOOT_COMPLETED follows once it is.
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_USER_PRESENT,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                logOutcome(StayOnTopServiceStarter.ensureRunning(context))
                bringUpPlayer(context)
            }
        }
    }

    private fun bringUpPlayer(context: Context) {
        val isDeviceOwner = KioskMode.isDeviceOwner(context)
        when (BootAction.decide(isDeviceOwner, KioskMode.isHomeApp(context), Settings.canDrawOverlays(context))) {
            BootAction.StartPlayer -> startPlayer(context, isDeviceOwner)
            BootAction.None -> Log.w(
                TAG,
                "Player NOT started: 'Display over other apps' is not granted, and Anthias is neither the " +
                    "home app nor device owner, so nothing brings the player to the front",
            )
        }
    }

    private fun startPlayer(context: Context, isDeviceOwner: Boolean) {
        // A singleTask activity: this brings the running player to the front rather than adding one.
        // As device owner it enters lock-task mode again in onResume.
        val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
            Log.i(
                TAG,
                if (isDeviceOwner) "Device owner: started the player in lock-task mode" else "Started the player",
            )
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "Could not start the player", e)
        } catch (e: SecurityException) {
            Log.w(TAG, "Could not start the player", e)
        }
    }

    private fun logOutcome(result: StayOnTopServiceStarter.Result) {
        when (result) {
            StayOnTopServiceStarter.Result.Started -> Log.i(TAG, "StayOnTopService started")
            StayOnTopServiceStarter.Result.AlreadyRunning -> Log.d(TAG, "StayOnTopService already running")
            StayOnTopServiceStarter.Result.Failed -> Log.w(TAG, "StayOnTopService could not be started")
            StayOnTopServiceStarter.Result.NoOverlayPermission ->
                Log.d(TAG, "StayOnTopService not started: 'Display over other apps' is not granted")
        }
    }

    private companion object {
        const val TAG = "BootReceiver"
    }
}
