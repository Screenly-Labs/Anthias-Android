package io.screenly.labs.anthias.receiver

import org.junit.Assert.assertEquals
import org.junit.Test

class BootActionTest {
    private fun decide(deviceOwner: Boolean = false, homeApp: Boolean = false, overlays: Boolean = false) =
        BootAction.decide(isDeviceOwner = deviceOwner, isHomeApp = homeApp, canDrawOverlays = overlays)

    @Test
    fun `a device owner starts the player, even when Home went to another launcher`() {
        assertEquals(BootAction.StartPlayer, decide(deviceOwner = true))
        assertEquals(BootAction.StartPlayer, decide(deviceOwner = true, homeApp = true))
    }

    @Test
    fun `the home app starts the player`() {
        assertEquals(BootAction.StartPlayer, decide(homeApp = true))
    }

    @Test
    fun `display over other apps starts the player`() {
        assertEquals(BootAction.StartPlayer, decide(overlays = true))
    }

    @Test
    fun `with none of them nothing is started`() {
        assertEquals(BootAction.None, decide())
    }
}
