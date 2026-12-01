package io.screenly.labs.anthias.backend.services

import android.content.Context
import android.hardware.input.InputManager
import android.view.InputDevice

/**
 * The screen's touch input, as Android sees it. A USB touch panel is often set up as a touchpad
 * (pointer mode): a tap then only moves a hidden cursor and no page gets a touch. Only a system IDC
 * file fixes that (see README.md, "Touchscreens"), so the API reports it to make such a box visible.
 */
object TouchInput {
    data class Device(val name: String, val isVirtual: Boolean, val sources: Int)

    /** [touchscreen]: a touchscreen in direct mode. [pointerModePanels]: touch panels set up as a touchpad. */
    data class Status(val touchscreen: Boolean, val pointerModePanels: List<String>)

    fun classify(devices: List<Device>): Status {
        val real = devices.filterNot { it.isVirtual }
        fun has(d: Device, source: Int) = d.sources and source == source
        return Status(
            touchscreen = real.any { has(it, InputDevice.SOURCE_TOUCHSCREEN) },
            pointerModePanels = real.filter {
                "touch" in it.name.lowercase() && has(it, InputDevice.SOURCE_MOUSE) &&
                    !has(it, InputDevice.SOURCE_TOUCHSCREEN)
            }.map { it.name }.distinct(),
        )
    }

    fun status(context: Context): Status {
        val im = context.getSystemService(InputManager::class.java) ?: return Status(false, emptyList())
        val devices = im.inputDeviceIds.toList().mapNotNull { im.getInputDevice(it) }
            .map { Device(it.name.orEmpty(), it.isVirtual, it.sources) }
        return classify(devices)
    }
}
