package io.screenly.labs.anthias.receiver

import android.app.admin.DeviceAdminReceiver

/**
 * Lets Anthias act as device owner. That makes it the persistent home app and keeps it in
 * lock-task mode (see KioskMode), and allows it to reboot the device for a remote command.
 * Set it up once over adb on a device with no accounts:
 *
 *     adb shell dpm set-device-owner io.screenly.labs.anthias/io.screenly.labs.anthias.receiver.AnthiasDeviceAdminReceiver
 */
class AnthiasDeviceAdminReceiver : DeviceAdminReceiver()
