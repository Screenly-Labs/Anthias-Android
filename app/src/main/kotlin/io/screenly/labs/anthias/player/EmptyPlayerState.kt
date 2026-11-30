package io.screenly.labs.anthias.player

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.screenly.labs.anthias.R
import kotlin.math.sin
import kotlin.math.cos

@Composable
fun EmptyPlayerState() {
    val serverAddress = remember { getLocalIp() }

    val infiniteTransition = rememberInfiniteTransition(label = "bg")

    val shift by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(26000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shift"
    )

    val offsetX = (sin(shift * Math.PI * 2) * 45f).toFloat()
    val offsetY = (cos(shift * Math.PI * 2) * 35f).toFloat()

    val ambientBrush = Brush.radialGradient(
        colors = listOf(
            Color(0xFF050505),
            Color(0xFF020202),
            Color(0xFF000000)
        ),
        center = Offset(900f + offsetX, 600f + offsetY),
        radius = 2400f
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ambientBrush)
        )

        Column(
            modifier = Modifier
                .align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {

            Image(
                painter = painterResource(id = R.drawable.anthiaslogo),
                contentDescription = null,
                modifier = Modifier
                    .size(140.dp)
                    .alpha(0.92f)
            )

            Spacer(modifier = Modifier.height(36.dp))

            Text(
                text = "To manage content, visit in a browser",
                color = Color.White.copy(alpha = 0.70f),
                fontSize = 20.sp,
                fontWeight = FontWeight.Light,
                letterSpacing = 0.2.sp
            )

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "Both devices must be on the same network",
                color = Color.White.copy(alpha = 0.22f),
                fontSize = 14.sp,
                fontWeight = FontWeight.Light
            )

            Spacer(modifier = Modifier.height(60.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "ADDRESS",
                    color = Color.White.copy(alpha = 0.12f),
                    fontSize = 11.sp,
                    letterSpacing = 2.2.sp
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = serverAddress,
                    color = Color.White.copy(alpha = 0.40f),
                    fontSize = 22.sp,
                    letterSpacing = 1.1.sp
                )
            }
        }
    }
}