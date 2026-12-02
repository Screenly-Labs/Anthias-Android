package io.screenly.labs.anthias.player

import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun IdlePlayerState() {
    val serverAddress = remember { getLocalIp() }

    AnthiasCanvas {
        AnthiasLogo(
            height = 40.dp,
            alpha = 0.5f,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 48.dp),
        )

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
