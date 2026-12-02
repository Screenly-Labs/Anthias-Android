package io.screenly.labs.anthias.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp

@Composable
fun InitializingPlayerState() {
    AnthiasCanvas(contentAlignment = Alignment.Center) {
        AnthiasLogo(height = 64.dp)
    }
}
