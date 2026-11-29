package io.screenly.anthias.android.player

/**
 * Lets the HTTP server steer the player (`/api/v2/assets/control/...`).
 * The player registers itself while it exists.
 */
object PlaybackControl {
    interface Target {
        fun next()
        fun previous()

        /** False when the asset isn't in the playlist or isn't active now. */
        fun show(assetId: String): Boolean
    }

    @Volatile
    var target: Target? = null
}
