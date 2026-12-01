package io.screenly.labs.anthias.player

import android.view.MotionEvent.ACTION_CANCEL
import android.view.MotionEvent.ACTION_DOWN
import android.view.MotionEvent.ACTION_MOVE
import android.view.MotionEvent.ACTION_UP
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureGateTest {
    private var now = 1_000L
    private val gate = GestureGate { now }
    private var blocked = 0
    private fun touch(action: Int) = gate.allowTouch(action) { blocked++ }

    @Test
    fun `the rest of a touch-to-start tap neither reaches the home page nor counts as use`() {
        assertFalse(touch(ACTION_DOWN)) // on an image: dropped, wakes the home page
        assertEquals(1, blocked)
        gate.open = true // the cut to the interactive home page, 80 ms into the tap
        now += 80
        assertFalse(touch(ACTION_MOVE))
        assertFalse(touch(ACTION_UP))
        assertNull(gate.lastInputAt)
        assertEquals(1, blocked)

        // The next touch is someone using the page.
        now += 2_000
        assertTrue(touch(ACTION_DOWN))
        assertTrue(touch(ACTION_UP))
        assertEquals(now, gate.lastInputAt)
    }

    @Test
    fun `a swipe that starts the jump is dropped to its end, CANCEL included`() {
        assertFalse(touch(ACTION_DOWN))
        gate.open = true
        repeat(5) { assertFalse(touch(ACTION_MOVE)) }
        assertFalse(touch(ACTION_CANCEL))
        assertNull(gate.lastInputAt)
        assertTrue(touch(ACTION_DOWN))
    }

    @Test
    fun `on an interactive page every event passes and counts`() {
        gate.open = true
        assertTrue(touch(ACTION_DOWN))
        now += 50
        assertTrue(touch(ACTION_MOVE))
        assertEquals(now, gate.lastInputAt)
        assertEquals(0, blocked)
    }

    @Test
    fun `a gesture cut off by a move to another asset is dropped from then on`() {
        gate.open = true
        assertTrue(touch(ACTION_DOWN))
        gate.open = false // slot over mid-gesture
        assertFalse(touch(ACTION_MOVE))
        assertFalse(touch(ACTION_UP))
        assertNull(gate.lastInputAt)
        assertEquals(0, blocked) // only a DOWN wakes the home page
    }

    @Test
    fun `keys only reach an open gate`() {
        assertFalse(gate.allowKey())
        gate.open = true
        assertTrue(gate.allowKey())
        assertEquals(now, gate.lastInputAt)
    }
}
