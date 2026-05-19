package io.screenly.anthias.android.player

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun IdlePlayerState() {
    val serverAddress = remember { getLocalIp() }

    val infiniteTransition = rememberInfiniteTransition(label = "bg")

    val shift by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(18000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shift"
    )

    val offsetX = (kotlin.math.sin(shift * Math.PI * 2) * 60f).toFloat()
    val offsetY = (kotlin.math.cos(shift * Math.PI * 2) * 40f).toFloat()

    val bgBrush = Brush.radialGradient(
        colors = listOf(
            Color(0xFF050505),
            Color(0xFF070707),
            Color(0xFF000000)
        ),
        center = Offset(900f + offsetX, 600f + offsetY),
        radius = 1800f
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBrush)
    ) {

        Text(
            text = "Waiting for scheduled content",
            color = Color.White.copy(alpha = 0.28f),
            fontSize = 20.sp,
            fontWeight = FontWeight.Light,
            modifier = Modifier.align(Alignment.Center)
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(36.dp),
            horizontalAlignment = Alignment.End
        ) {
            Text(
                text = "DEVICE ADDRESS",
                color = Color.White.copy(alpha = 0.10f),
                fontSize = 11.sp,
                letterSpacing = 2.2.sp
            )

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = serverAddress,
                color = Color.White.copy(alpha = 0.22f),
                fontSize = 14.sp,
                fontWeight = FontWeight.Light,
                letterSpacing = 1.1.sp
            )
        }
    }
}