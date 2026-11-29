package io.screenly.anthias.android.backend.services

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import io.screenly.anthias.android.receiver.AnthiasDeviceAdminReceiver

/** Device-level actions Android only allows a device owner. */
class DeviceControlService(private val context: Context) {
    private val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
    private val admin = ComponentName(context, AnthiasDeviceAdminReceiver::class.java)

    fun canReboot(): Boolean = dpm.isDeviceOwnerApp(context.packageName)

    /** After a moment, so the HTTP reply gets out first. */
    fun rebootSoon() {
        Handler(Looper.getMainLooper()).postDelayed({ dpm.reboot(admin) }, REBOOT_DELAY_MS)
    }

    private companion object {
        /** Long enough for the HTTP response to get out first. */
        const val REBOOT_DELAY_MS = 1000L
    }
}
