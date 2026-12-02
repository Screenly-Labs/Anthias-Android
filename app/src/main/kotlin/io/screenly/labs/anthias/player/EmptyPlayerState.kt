package io.screenly.labs.anthias.player

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun EmptyPlayerState() {
    val serverAddress = remember { getLocalIp() }

    AnthiasCanvas {
        Column(
            modifier = Modifier
                .align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AnthiasLogo(height = 64.dp)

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
