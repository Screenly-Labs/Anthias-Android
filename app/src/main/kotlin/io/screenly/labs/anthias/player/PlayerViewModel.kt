package io.screenly.labs.anthias.player

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github._514sid.gapless.GaplessController
import io.github._514sid.gapless.GaplessRotation
import io.screenly.labs.anthias.backend.database.AppDatabase
import io.screenly.labs.anthias.backend.services.TouchStats
import io.screenly.labs.anthias.player.repository.PlaybackBroadcaster
import io.screenly.labs.anthias.player.repository.PlayerRepository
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

    val controller = GaplessController(scope = viewModelScope)

    val scheduler = PlaybackScheduler(
        viewModelScope,
        controller,
        object : PlaybackScheduler.Listener {
            override fun onStarted(assetId: String) {
                viewModelScope.launch { broadcaster.broadcastNowPlaying(assetId) }
            }

            override fun onPreloading(assetId: String) {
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

    private val _rotation = MutableStateFlow(GaplessRotation.Deg0)
    val rotation: StateFlow<GaplessRotation> = _rotation.asStateFlow()

    init {
        PlaybackControl.target = scheduler
        TouchGate.onBlockedTouch = scheduler::onBlockedTouch
        assetDao.observeEnabled()
            .combine(settingsDao.observeSettings()) { assets, settings -> assets to settings }
            .onEach { (assets, settings) ->
                _rotation.value = ROTATIONS[settings?.screenRotation] ?: GaplessRotation.Deg0
                scheduler.update(
                    assets = assets,
                    shuffle = settings?.shufflePlaylist ?: false,
                    defaultDurationS = (settings?.defaultDuration ?: 10).toLong(),
                    defaultStreamingDurationS = (settings?.defaultStreamingDuration ?: 300).toLong(),
                )
            }.launchIn(viewModelScope)
    }

    override fun onCleared() {
        if (PlaybackControl.target === scheduler) PlaybackControl.target = null
        TouchGate.onBlockedTouch = {}
        TouchGate.setInteractive(null)
        super.onCleared()
    }

    private companion object {
        /** Anthias's `screen_rotation` setting, in degrees. */
        val ROTATIONS = mapOf(90 to GaplessRotation.Deg90, 180 to GaplessRotation.Deg180, 270 to GaplessRotation.Deg270)
    }
}
