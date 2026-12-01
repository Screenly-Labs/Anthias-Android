package io.screenly.labs.anthias.player

import android.view.MotionEvent

/**
 * The input gate's decision, one touch event at a time (see TouchGate). A gesture is decided by its
 * DOWN: one that starts while the gate is closed is dropped up to its UP or CANCEL, even if the gate
 * opens meanwhile. A finger rests about 80 ms, so the UP of a touch-to-start tap arrives after the
 * cut to the home page; it must neither reach that page nor count as someone using it. Pure, so it
 * is tested on the JVM.
 */
class GestureGate(private val clock: () -> Long) {
    /** Whether an interactive page is on screen. Changing it starts the page untouched. */
    var open = false
        set(value) {
            field = value
            lastInputAt = null
        }

    /** When the page on screen last had input, or null if it hasn't. */
    var lastInputAt: Long? = null
        private set

    /** The gesture under way started on a closed gate. */
    private var dropping = false

    /** Whether to pass a touch event on. [onBlocked] hears about a gesture the gate dropped. */
    fun allowTouch(action: Int, onBlocked: () -> Unit): Boolean {
        if (action == MotionEvent.ACTION_DOWN) {
            dropping = !open
            if (dropping) onBlocked()
        }
        val ends = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL
        if (dropping || !open) {
            if (ends) dropping = false
            return false
        }
        lastInputAt = clock()
        return true
    }

    /** Whether to pass a key press on (system keys aside). */
    fun allowKey(): Boolean {
        if (!open) return false
        lastInputAt = clock()
        return true
    }
}
