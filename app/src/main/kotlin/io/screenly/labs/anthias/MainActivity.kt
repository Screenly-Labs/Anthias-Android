package io.screenly.labs.anthias

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.doOnLayout
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.screenly.labs.anthias.backend.server.ServerState
import io.screenly.labs.anthias.backend.server.ServerViewModel
import io.screenly.labs.anthias.player.PlayerScreen
import io.screenly.labs.anthias.player.PlayerViewModel
import io.screenly.labs.anthias.player.PortInUseState
import io.screenly.labs.anthias.player.ScreenRotation
import io.screenly.labs.anthias.player.TouchGate
import kotlinx.coroutines.launch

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

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { playerViewModel.rotation.collect(::rotateContent) }
        }
    }

    // The input gate: touches and key presses only reach an interactive page (see TouchGate).
    override fun dispatchTouchEvent(
        ev: MotionEvent
    ): Boolean = !TouchGate.allowTouch(ev) || super.dispatchTouchEvent(ev)

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean =
        !TouchGate.allowTouch(ev) || super.dispatchGenericMotionEvent(ev)

    // Activity.dispatchKeyEvent is public platform API; androidx's ComponentActivity marks its own
    // override restricted, which lint reports for any subclass that overrides it.
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        !TouchGate.allowKey(event) || super.dispatchKeyEvent(event)

    /** Turns the whole content view for `screen_rotation`; see ScreenRotation for why not in Compose. */
    private fun rotateContent(degrees: Int) {
        val parent = findViewById<FrameLayout>(android.R.id.content)
        val content = parent.getChildAt(0) ?: return
        parent.doOnLayout {
            val frame = ScreenRotation.frame(degrees, parent.width, parent.height)
            content.layoutParams = FrameLayout.LayoutParams(frame.width, frame.height)
            content.translationX = frame.translationX
            content.translationY = frame.translationY
            content.rotation = frame.rotation
        }
    }

    override fun onResume() {
        super.onResume()
        KioskMode.apply(this)
    }
}
