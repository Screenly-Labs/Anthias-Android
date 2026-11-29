// MIT License
// Copyright (c) 2025 514sid
// Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the "Software"), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the following conditions:
// The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.
// THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
package io.screenly.anthias.android.service

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log

object StayOnTopServiceStarter {
    enum class Result { Started, AlreadyRunning, NoOverlayPermission, Failed }

    fun ensureRunning(context: Context): Result {
        if (StayOnTopService.isRunning) return Result.AlreadyRunning
        if (!Settings.canDrawOverlays(context)) return Result.NoOverlayPermission
        return try {
            context.startForegroundService(Intent(context, StayOnTopService::class.java))
            Result.Started
        } catch (e: IllegalStateException) {
            // Android 12+ refuses foreground services started from the background in some states
            Log.w("StayOnTopServiceStarter", "Could not start StayOnTopService", e)
            Result.Failed
        }
    }

    fun stopIfRunning(context: Context) {
        if (StayOnTopService.isRunning) {
            context.stopService(Intent(context, StayOnTopService::class.java))
        }
    }
}
