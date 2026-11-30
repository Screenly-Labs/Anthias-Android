package io.screenly.labs.anthias.player

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.screenly.labs.anthias.R

@Composable
fun PortInUseState(port: Int, countdown: Int) {
    val context = LocalContext.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Image(
                painter = painterResource(id = R.drawable.anthiaslogo),
                contentDescription = null,
                modifier = Modifier.size(100.dp),
                alpha = 0.35f
            )

            Spacer(modifier = Modifier.height(40.dp))

            Text(
                text = "Port $port is already in use",
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.2.sp
            )

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "Another app is occupying port $port.",
                color = Color.White.copy(alpha = 0.40f),
                fontSize = 15.sp,
                fontWeight = FontWeight.Light
            )

            Text(
                text = "Force-stop it to free the port.",
                color = Color.White.copy(alpha = 0.40f),
                fontSize = 15.sp,
                fontWeight = FontWeight.Light
            )

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = if (countdown == 0) "Starting server…" else "Retrying in ${countdown}s…",
                color = Color.White.copy(alpha = 0.22f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Light
            )

            Spacer(modifier = Modifier.height(48.dp))

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(8.dp))
                    .clickable {
                        context.startActivity(
                            Intent(Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Open App Manager",
                    color = Color.White.copy(alpha = 0.60f),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}
