// MIT License
// Copyright (c) 2025 514sid
// Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the "Software"), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the following conditions:
// The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.
// THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
package io.screenly.anthias.android.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import io.screenly.anthias.android.KioskMode
import io.screenly.anthias.android.service.StayOnTopServiceStarter

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        Log.d("BootReceiver", "onReceive called with action: ${intent?.action}")

        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_USER_PRESENT,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                logOutcome(context, StayOnTopServiceStarter.ensureRunning(context))
            }
        }
    }

    private fun logOutcome(context: Context, result: StayOnTopServiceStarter.Result) {
        val tag = "BootReceiver"
        when (result) {
            StayOnTopServiceStarter.Result.Started -> Log.i(tag, "StayOnTopService started")
            StayOnTopServiceStarter.Result.AlreadyRunning -> Log.d(tag, "StayOnTopService already running")
            StayOnTopServiceStarter.Result.Failed -> Log.w(tag, "StayOnTopService could not be started")
            StayOnTopServiceStarter.Result.NoOverlayPermission -> when {
                KioskMode.isDeviceOwner(context) -> Log.i(tag, "Device owner: lock-task mode keeps the player in front")
                KioskMode.isHomeApp(context) -> Log.i(tag, "Anthias is the home app; the system starts the player")
                else -> Log.w(
                    tag,
                    "StayOnTopService NOT started: 'Display over other apps' is not granted, and Anthias is " +
                        "neither the home app nor device owner, so nothing brings the player to the front",
                )
            }
        }
    }
}