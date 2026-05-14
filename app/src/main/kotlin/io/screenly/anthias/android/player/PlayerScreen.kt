package io.screenly.anthias.android.player

import android.util.Log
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
import io.github._514sid.gapless.GaplessPlayer
import io.github._514sid.gapless.GaplessPlayerConfig
import kotlinx.coroutines.delay

private const val TAG = "PlayerScreen"

@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel
) {
    Log.d(TAG, "Composable entered composition")

    val isInitialized by viewModel.isInitialized.collectAsStateWithLifecycle()
    val assets by viewModel.gaplessAssets.collectAsStateWithLifecycle()
    val shuffle by viewModel.shuffle.collectAsStateWithLifecycle()
    val rotation by viewModel.screenRotation.collectAsStateWithLifecycle()

    var minTimeElapsed by remember { mutableStateOf(false) }

    Log.d(
        TAG,
        "State update -> initialized=$isInitialized assets=${assets.size} shuffle=$shuffle rotation=$rotation"
    )

    LaunchedEffect(Unit) {
        Log.d(TAG, "Initial delay started (1s warm-up)")
        delay(1000)
        minTimeElapsed = true
        Log.d(TAG, "Initial delay finished")
    }

    LaunchedEffect(isInitialized, minTimeElapsed) {
        Log.d(
            TAG,
            "Ready state check -> initialized=$isInitialized minTimeElapsed=$minTimeElapsed ready=${isInitialized && minTimeElapsed}"
        )
    }

    if (!isInitialized || !minTimeElapsed) {
        Log.d(
            TAG,
            "Showing InitializingPlayerState (init=$isInitialized delay=$minTimeElapsed)"
        )
        InitializingPlayerState()
        return
    }

    Log.d(TAG, "Rendering GaplessPlayer with assets=${assets.size}")

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        GaplessPlayer(
            assets = assets,
            rotation = rotation,
            shuffle = shuffle,
            config = GaplessPlayerConfig(
                preloadThresholdMs = 5000L,
                tickIntervalMs = 250L
            ),
            emptyState = {
                Log.d(TAG, "EmptyPlayerState shown (assets=0)")
                EmptyPlayerState()
            },
            idleState = {
                Log.d(TAG, "IdlePlayerState shown")
                IdlePlayerState()
            },
            onEvent = { event ->
                Log.d(TAG, "GaplessPlayer event -> $event")
                viewModel.handleEvent(event)
            }
        )
    }
}