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
    val controller by viewModel.controller.collectAsStateWithLifecycle()
    val settings by viewModel.playerSettings.collectAsStateWithLifecycle()

    var warmedUp by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(1000)
        warmedUp = true
    }

    // Made again only when a web setting changes: gapless rebuilds the player whenever its config
    // changes, and a new configureWebView function is never equal to the last.
    val web = settings.web()
    val webConfig = remember(web) {
        GaplessWebConfig(
            enableChromeDebugging = web.chromeDebugging || BuildConfig.DEBUG,
            userAgent = web.userAgent,
            allowThirdPartyCookies = web.allowThirdPartyCookies,
            mixedContentMode = web.mixedContentMode,
            killHungRenderer = web.killHungRenderer,
            // gapless shows a page that sets no background of its own on white, as a browser does.
            configureWebView = TouchGate::configure,
        )
    }
    // Equal configs don't rebuild; the settings that apply live (stall timeout, reuse decoder,
    // beyond decoder capabilities) don't either. The decoder limits are set on viewModel.decoders.
    val videoConfig = remember(settings) { settings.videoConfig() }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        // One player, for whichever controller is current: a new controller replaces it.
        GaplessPlayer(
            controller = controller,
            modifier = Modifier.fillMaxSize(),
            videoConfig = videoConfig,
            webConfig = webConfig,
            decoders = viewModel.decoders,
        )
        when {
            !warmedUp || state == PlaybackScheduler.State.Initializing -> InitializingPlayerState()
            state == PlaybackScheduler.State.Empty -> EmptyPlayerState()
            state == PlaybackScheduler.State.Idle -> IdlePlayerState()
            else -> Unit
        }
    }
}
