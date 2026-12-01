package io.screenly.labs.anthias

import android.app.Activity
import android.app.ActivityManager
import android.app.admin.DevicePolicyManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.provider.Settings
import android.util.Log
import androidx.core.content.edit
import androidx.core.net.toUri
import io.screenly.labs.anthias.receiver.AnthiasDeviceAdminReceiver

/**
 * Keeps the player on screen, using what Android offers for kiosks, strongest first:
 *
 * 1. **Device owner:** Anthias runs in lock-task mode, so nothing else can come to the front,
 *    and asks to be the persistent home app. Some launchers (Google TV's) stay Home regardless,
 *    so BootReceiver also starts the player after boot.
 * 2. **Home app:** the system starts Anthias after boot and returns to it on Home.
 * 3. **"Display over other apps":** StayOnTopService brings the player back to the front.
 *    Without any of these, nothing brings it back after a reboot.
 */
object KioskMode {
    private const val TAG = "KioskMode"
    private const val PREFS = "kiosk"
    private const val KEY_OVERLAY_ASKED = "overlay_permission_asked"

    fun isDeviceOwner(context: Context): Boolean =
        context.getSystemService(DevicePolicyManager::class.java)?.isDeviceOwnerApp(context.packageName) == true

    fun isHomeApp(context: Context): Boolean = homePackage(context) == context.packageName

    /** The package Home resolves to now. */
    private fun homePackage(context: Context): String? {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = context.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
        return resolved?.activityInfo?.packageName
    }

    /** Whether the warning that Home went to another launcher was logged, so it is only logged once. */
    private var warnedHomeNotTaken = false

    /** Called from MainActivity.onResume. */
    fun apply(activity: Activity) {
        if (isDeviceOwner(activity)) {
            enterLockTask(activity)
        } else if (!isHomeApp(activity) && !Settings.canDrawOverlays(activity)) {
            askForOverlayPermissionOnce(activity)
        }
    }

    private fun enterLockTask(activity: Activity) {
        val dpm = activity.getSystemService(DevicePolicyManager::class.java) ?: return
        val admin = ComponentName(activity, AnthiasDeviceAdminReceiver::class.java)
        try {
            dpm.setLockTaskPackages(admin, arrayOf(activity.packageName))
            dpm.addPersistentPreferredActivity(
                admin,
                IntentFilter(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                    addCategory(Intent.CATEGORY_DEFAULT)
                },
                ComponentName(activity, MainActivity::class.java),
            )
            // Google TV keeps its own launcher as Home whatever the device owner prefers. Lock-task
            // mode still holds while the player runs, and BootReceiver starts it after a reboot.
            if (!warnedHomeNotTaken && !isHomeApp(activity)) {
                warnedHomeNotTaken = true
                Log.w(
                    TAG,
                    "Device owner, but Home still goes to ${homePackage(activity)}; " +
                        "BootReceiver starts the player after boot",
                )
            }
            val am = activity.getSystemService(ActivityManager::class.java)
            if (am?.lockTaskModeState == ActivityManager.LOCK_TASK_MODE_NONE) {
                activity.startLockTask()
                Log.i(TAG, "Device owner: home app and lock-task mode on")
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Could not enter lock-task mode", e)
        }
    }

    /**
     * Opens the system's "Display over other apps" screen for Anthias, once: if the user backs out,
     * the player keeps working, it just won't come back to the front by itself.
     */
    private fun askForOverlayPermissionOnce(activity: Activity) {
        val prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_OVERLAY_ASKED, false)) return
        prefs.edit { putBoolean(KEY_OVERLAY_ASKED, true) }
        val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:${activity.packageName}".toUri())
        try {
            activity.startActivity(intent)
            Log.i(TAG, "Asked for 'Display over other apps'")
        } catch (e: ActivityNotFoundException) {
            // Some TV builds leave this screen out; README.md describes the adb way.
            Log.w(TAG, "No 'Display over other apps' settings screen on this device", e)
        }
    }
}
