package io.screenly.labs.anthias.player

import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The `screen_rotation` setting, applied to the activity's content view: View rotation, size and
 * translation, rather than gapless's Compose rotation. Android maps a touch through a rotated
 * View's inverse matrix before the View gets it, so a tap lands on the page where it shows. Compose
 * doesn't do that for an `AndroidView` under a rotated `graphicsLayer`: it only shifts the event by
 * the layer's origin, so on a rotated screen every touch missed the WebView. Pure, so it is tested
 * on the JVM.
 */
object ScreenRotation {
    /** The content view's size and View properties in a [screenWidth] by [screenHeight] parent. */
    data class Frame(
        val width: Int,
        val height: Int,
        val translationX: Float,
        val translationY: Float,
        val rotation: Float,
    )

    private const val QUARTER_TURN = 90
    private const val TURNS = 4
    private val SUPPORTED = (0 until TURNS).map { it * QUARTER_TURN }.toSet()
    private const val HALF = 2f

    /** [degrees] clockwise, as `screen_rotation`; anything else is 0. */
    fun frame(degrees: Int, screenWidth: Int, screenHeight: Int): Frame {
        val deg = degrees.takeIf { it in SUPPORTED } ?: 0
        val swapped = deg % (2 * QUARTER_TURN) == QUARTER_TURN
        val width = if (swapped) screenHeight else screenWidth
        val height = if (swapped) screenWidth else screenHeight
        // Laid out at the parent's top left; moved so its centre is the screen's, then turned about it.
        return Frame(
            width = width,
            height = height,
            translationX = (screenWidth - width) / HALF,
            translationY = (screenHeight - height) / HALF,
            rotation = deg.toFloat(),
        )
    }

    /**
     * Where a touch at ([x], [y]) on screen lands in the content, as Android's ViewGroup maps it:
     * through the inverse of the frame's translation and its rotation about its centre.
     */
    fun toContent(frame: Frame, x: Float, y: Float): Pair<Float, Float> {
        val pivotX = frame.width / HALF
        val pivotY = frame.height / HALF
        val dx = x - frame.translationX - pivotX
        val dy = y - frame.translationY - pivotY
        val rad = Math.toRadians(-frame.rotation.toDouble())
        val c = cos(rad)
        val s = sin(rad)
        val lx = (dx * c - dy * s + pivotX).toFloat()
        val ly = (dx * s + dy * c + pivotY).toFloat()
        return lx.roundToHundredth() to ly.roundToHundredth()
    }

    private fun Float.roundToHundredth(): Float = (this * HUNDRED).roundToInt() / HUNDRED
    private const val HUNDRED = 100f
}
