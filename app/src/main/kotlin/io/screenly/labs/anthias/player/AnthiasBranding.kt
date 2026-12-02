package io.screenly.labs.anthias.player

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import io.screenly.labs.anthias.R

private const val PLUM_ARGB = 0xFF270035
private const val CANVAS_DEEP_ARGB = 0xFF0F0019
private const val HIGHLIGHT_TOP_ARGB = 0x737C30CD // rgba(124, 48, 205, 0.45)
private const val HIGHLIGHT_BOTTOM_ARGB = 0x665B2090 // rgba(91, 32, 144, 0.4)

/** Anthias's colours (`palette.css`): plum-800, and the deep canvas its splash page sits on. */
val AnthiasPlum = Color(PLUM_ARGB)
val AnthiasCanvasDeep = Color(CANVAS_DEEP_ARGB)

private val HIGHLIGHT_TOP = Color(HIGHLIGHT_TOP_ARGB)
private val HIGHLIGHT_BOTTOM = Color(HIGHLIGHT_BOTTOM_ARGB)

/** Width over height of the full logo (`logo-full-splash.svg`). */
private const val LOGO_ASPECT = 3.56f
private const val HIGHLIGHT_REACH = 0.55f

/** The background of Anthias's viewer splash page: a plum gradient with two soft highlights. */
@Composable
fun AnthiasCanvas(
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.linearGradient(listOf(AnthiasPlum, AnthiasCanvasDeep)))
            .drawBehind {
                val reach = size.maxDimension * HIGHLIGHT_REACH
                drawRect(
                    Brush.radialGradient(
                        listOf(HIGHLIGHT_TOP, Color.Transparent),
                        center = Offset(size.width * 0.2f, size.height * 0.1f),
                        radius = reach,
                    )
                )
                drawRect(
                    Brush.radialGradient(
                        listOf(HIGHLIGHT_BOTTOM, Color.Transparent),
                        center = Offset(size.width * 0.85f, size.height * 0.9f),
                        radius = reach,
                    )
                )
            },
        contentAlignment = contentAlignment,
        content = content,
    )
}

/** The full Anthias logo, mark and white wordmark, as its viewer splash shows it. */
@Composable
fun AnthiasLogo(height: Dp, modifier: Modifier = Modifier, alpha: Float = 1f) {
    Image(
        painter = painterResource(id = R.drawable.anthias_logo_full),
        contentDescription = "Anthias",
        modifier = modifier.height(height).aspectRatio(LOGO_ASPECT),
        alpha = alpha,
    )
}
