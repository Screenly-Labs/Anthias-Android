package io.screenly.anthias.android.receiver

import android.app.admin.DeviceAdminReceiver

/**
 * Lets Anthias act as device owner, which is what allows it to reboot
 * the device for a remote command. Set it up once over adb on a device
 * with no accounts:
 *
 *     adb shell dpm set-device-owner io.screenly.anthias.android/io.screenly.anthias.android.receiver.AnthiasDeviceAdminReceiver
 */
class AnthiasDeviceAdminReceiver : DeviceAdminReceiver()
