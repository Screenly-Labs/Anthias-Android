package io.screenly.labs.anthias.backend.services

import android.view.InputDevice
import io.screenly.labs.anthias.backend.services.TouchInput.Device
import org.junit.Assert.assertEquals
import org.junit.Test

class TouchInputTest {
    private val panelName = "ILITEK ILITEK-TP Touchscreen"

    @Test
    fun `a panel in direct mode is a touchscreen`() {
        val status = TouchInput.classify(listOf(Device(panelName, false, InputDevice.SOURCE_TOUCHSCREEN)))
        assertEquals(TouchInput.Status(touchscreen = true, pointerModePanels = emptyList()), status)
    }

    @Test
    fun `a touch panel Android runs as a touchpad is reported by name`() {
        val status = TouchInput.classify(
            listOf(
                Device(panelName, false, InputDevice.SOURCE_MOUSE),
                Device("Logitech USB Receiver", false, InputDevice.SOURCE_MOUSE), // a real mouse isn't a panel
            )
        )
        assertEquals(TouchInput.Status(touchscreen = false, pointerModePanels = listOf(panelName)), status)
    }

    @Test
    fun `virtual devices don't count`() {
        val status = TouchInput.classify(listOf(Device("Virtual", true, InputDevice.SOURCE_TOUCHSCREEN)))
        assertEquals(false, status.touchscreen)
    }
}
