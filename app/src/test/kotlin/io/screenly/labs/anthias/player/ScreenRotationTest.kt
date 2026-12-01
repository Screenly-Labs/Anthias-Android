package io.screenly.labs.anthias.player

import org.junit.Assert.assertEquals
import org.junit.Test

/** A 1920×1080 screen; touches in screen pixels, landing in the content's own coordinates. */
class ScreenRotationTest {
    private fun lands(degrees: Int, x: Float, y: Float) =
        ScreenRotation.toContent(ScreenRotation.frame(degrees, 1920, 1080), x, y)

    @Test
    fun `0 degrees leaves touches where they are`() {
        assertEquals(ScreenRotation.Frame(1920, 1080, 0f, 0f, 0f), ScreenRotation.frame(0, 1920, 1080))
        assertEquals(0f to 0f, lands(0, 0f, 0f))
        assertEquals(1440f to 270f, lands(0, 1440f, 270f))
    }

    @Test
    fun `90 degrees, content turned clockwise into a portrait 1080x1920`() {
        assertEquals(ScreenRotation.Frame(1080, 1920, 420f, -420f, 90f), ScreenRotation.frame(90, 1920, 1080))
        assertEquals(0f to 0f, lands(90, 1920f, 0f)) // the content's top left is the screen's top right
        assertEquals(1080f to 1920f, lands(90, 0f, 1080f))
        assertEquals(540f to 960f, lands(90, 960f, 540f))
        assertEquals(270f to 480f, lands(90, 1440f, 270f))
    }

    @Test
    fun `180 degrees, upside down`() {
        assertEquals(ScreenRotation.Frame(1920, 1080, 0f, 0f, 180f), ScreenRotation.frame(180, 1920, 1080))
        assertEquals(1920f to 1080f, lands(180, 0f, 0f))
        assertEquals(1440f to 270f, lands(180, 480f, 810f))
    }

    @Test
    fun `270 degrees, content turned anticlockwise into a portrait 1080x1920`() {
        assertEquals(ScreenRotation.Frame(1080, 1920, 420f, -420f, 270f), ScreenRotation.frame(270, 1920, 1080))
        assertEquals(0f to 0f, lands(270, 0f, 1080f)) // the content's top left is the screen's bottom left
        assertEquals(1080f to 1920f, lands(270, 1920f, 0f))
        assertEquals(810f to 1440f, lands(270, 1440f, 270f))
    }

    @Test
    fun `an unsupported angle is 0`() {
        assertEquals(ScreenRotation.frame(0, 1920, 1080), ScreenRotation.frame(45, 1920, 1080))
    }
}
