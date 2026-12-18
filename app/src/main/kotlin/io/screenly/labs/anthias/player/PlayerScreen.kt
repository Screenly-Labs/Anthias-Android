package io.screenly.labs.anthias.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.screenly.labs.anthias.BuildConfig
import io.screenly.labs.gapless.GaplessPlayer
import io.screenly.labs.gapless.GaplessWebConfig
import kotlinx.coroutines.delay

@Composable
fun PlayerScreen(viewModel: PlayerViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    var warmedUp by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(1000)
        warmedUp = true
    }

    // Made once: the player is rebuilt whenever its config changes.
    val webConfig = remember {
        GaplessWebConfig(
            enableChromeDebugging = BuildConfig.DEBUG,
            // gapless shows a page that sets no background of its own on white, as a browser does.
            configureWebView = TouchGate::configure,
        )
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        GaplessPlayer(
            controller = viewModel.controller,
            modifier = Modifier.fillMaxSize(),
            webConfig = webConfig,
        )
        when {
            !warmedUp || state == PlaybackScheduler.State.Initializing -> InitializingPlayerState()
            state == PlaybackScheduler.State.Empty -> EmptyPlayerState()
            state == PlaybackScheduler.State.Idle -> IdlePlayerState()
            else -> Unit
        }
    }
}
