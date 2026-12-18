package io.screenly.labs.anthias.player

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.screenly.labs.anthias.backend.database.AppDatabase
import io.screenly.labs.anthias.backend.services.TouchStats
import io.screenly.labs.anthias.player.repository.PlaybackBroadcaster
import io.screenly.labs.anthias.player.repository.PlayerRepository
import io.screenly.labs.gapless.GaplessController
import io.screenly.labs.gapless.GaplessDecoders
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

class PlayerViewModel(app: Application) : AndroidViewModel(app) {
    private val database = AppDatabase.getInstance(app)
    private val assetDao = database.assetDao()
    private val settingsDao = database.deviceSettingsDao()

    private val repository = PlayerRepository(assetDao, database.playbackErrorDao())
    private val broadcaster = PlaybackBroadcaster()

    private val _controller = MutableStateFlow(GaplessController(scope = viewModelScope))

    /** gapless's controller. Replaced when the ready timeout changes, which it is built with. */
    val controller: StateFlow<GaplessController> = _controller.asStateFlow()

    /** The device's video decoders: their limits are set on it, while it plays. */
    val decoders = GaplessDecoders()

    private val _playerSettings = MutableStateFlow(PlayerSettings())

    /** gapless's settings from the dashboard; see PlayerSettings for what a change rebuilds. */
    val playerSettings: StateFlow<PlayerSettings> = _playerSettings.asStateFlow()

    val scheduler = PlaybackScheduler(
        viewModelScope,
        ControllerCuts(_controller.value),
        object : PlaybackScheduler.Listener {
            override fun onStarted(assetId: String) {
                viewModelScope.launch { broadcaster.broadcastNowPlaying(assetId) }
            }

            override fun onStaged(assetId: String) {
                viewModelScope.launch { broadcaster.broadcastPreloading(assetId) }
            }

            override fun onIdle() {
                viewModelScope.launch { broadcaster.broadcastIdle() }
            }

            override fun onFailed(assetId: String, message: String) {
                viewModelScope.launch {
                    repository.logPlaybackError(assetId, message)
                    repository.disableAsset(assetId)
                    broadcaster.broadcastError(assetId)
                }
            }

            override fun onTouchSession(seconds: Double) = TouchStats.recordSession(app, seconds)

            override fun onTouchHomeWake() = TouchStats.record(app, TouchStats.HOME_WAKES)

            override fun onIgnoredTouch() = TouchStats.record(app, TouchStats.IGNORED_TAPS)
        },
        touch = TouchGate,
    )

    val state: StateFlow<PlaybackScheduler.State> = scheduler.state

    /** Anthias's `screen_rotation` setting, in degrees clockwise (see ScreenRotation). */
    private val _rotation = MutableStateFlow(0)
    val rotation: StateFlow<Int> = _rotation.asStateFlow()

    init {
        PlaybackControl.target = scheduler
        TouchGate.onBlockedTouch = scheduler::onBlockedTouch
        assetDao.observeEnabled()
            .combine(settingsDao.observeSettings()) { assets, settings -> assets to settings }
            .onEach { (assets, settings) ->
                _rotation.value = settings?.screenRotation ?: 0
                applyPlayerSettings(settings?.player ?: PlayerSettings())
                scheduler.update(
                    assets = assets,
                    shuffle = settings?.shufflePlaylist ?: false,
                    defaultDurationS = (settings?.defaultDuration ?: 10).toLong(),
                    defaultStreamingDurationS = (settings?.defaultStreamingDuration ?: 300).toLong(),
                )
            }.launchIn(viewModelScope)
    }

    private fun applyPlayerSettings(player: PlayerSettings) {
        // Saved settings were checked when saved; one gapless refuses anyway (an older row, a newer
        // rule) leaves the player as it was rather than ending the app.
        val problem = player.problem()
        if (problem != null) {
            Log.w(TAG, "Player settings not applied: ${problem.first}: ${problem.second}")
            return
        }
        decoders.maxVideoDecoders = player.maxVideoDecoders
        decoders.maxLargeVideoDecoders = player.maxLargeVideoDecoders
        if (player.readyTimeoutMs != _controller.value.readyTimeoutMs) {
            val old = _controller.value
            val new = GaplessController(viewModelScope, player.readyTimeoutMs)
            scheduler.replace(ControllerCuts(new))
            _controller.value = new
            old.close()
        }
        _playerSettings.value = player
    }

    override fun onCleared() {
        if (PlaybackControl.target === scheduler) PlaybackControl.target = null
        TouchGate.onBlockedTouch = {}
        TouchGate.setInteractive(null)
        super.onCleared()
    }
}

private const val TAG = "PlayerViewModel"
