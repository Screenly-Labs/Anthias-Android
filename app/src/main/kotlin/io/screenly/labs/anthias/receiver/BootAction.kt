package io.screenly.labs.anthias.receiver

/**
 * What [BootReceiver] does to get the player on screen. Pure, so it is tested on the JVM.
 */
enum class BootAction {
    /**
     * Start the player now. Android 10 and later let the device owner, the home app and apps with
     * "Display over other apps" start an activity from the background (see
     * BackgroundActivityStartController in AOSP). None of them can leave it to the system: some
     * launchers (Google TV's) stay Home even for a device owner, and after an update nothing
     * starts the home app again.
     */
    StartPlayer,

    /** Nothing may bring the player to the front. */
    None;

    companion object {
        fun decide(isDeviceOwner: Boolean, isHomeApp: Boolean, canDrawOverlays: Boolean): BootAction =
            if (isDeviceOwner || isHomeApp || canDrawOverlays) StartPlayer else None
    }
}
