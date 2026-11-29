package io.screenly.anthias.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import io.screenly.anthias.android.backend.server.ServerState
import io.screenly.anthias.android.backend.server.ServerViewModel
import io.screenly.anthias.android.player.PlayerScreen
import io.screenly.anthias.android.player.PlayerViewModel
import io.screenly.anthias.android.player.PortInUseState

class MainActivity : ComponentActivity() {
    private val playerViewModel: PlayerViewModel by viewModels()
    private val serverViewModel: ServerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        WindowCompat.setDecorFitsSystemWindows(window, false)

        WindowInsetsControllerCompat(window, window.decorView).let { ctrl ->
            ctrl.hide(WindowInsetsCompat.Type.systemBars())
            ctrl.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        setContent {
            val serverState by serverViewModel.serverState.collectAsStateWithLifecycle()
            val countdown by serverViewModel.retryCountdown.collectAsStateWithLifecycle()

            if (serverState is ServerState.PortInUse) {
                PortInUseState(
                    port = (serverState as ServerState.PortInUse).port,
                    countdown = countdown
                )
            } else {
                PlayerScreen(viewModel = playerViewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        KioskMode.apply(this)
    }
}
