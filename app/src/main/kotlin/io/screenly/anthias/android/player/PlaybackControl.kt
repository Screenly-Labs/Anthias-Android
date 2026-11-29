package io.screenly.anthias.android.player

/**
 * Lets the HTTP server steer the player (`/api/v2/assets/control/...`).
 * The player registers itself while it exists.
 */
object PlaybackControl {
    /** Safe to call from any thread: the player hops to its own. */
    interface Target {
        fun next()
        fun previous()

        /** Shows the asset now. The caller checks first that it exists and is active. */
        fun show(assetId: String)
    }

    @Volatile
    var target: Target? = null
}
