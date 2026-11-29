package io.screenly.anthias.android.player

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github._514sid.gapless.GaplessAsset
import io.github._514sid.gapless.GaplessEvent
import io.screenly.anthias.android.backend.database.AppDatabase
import io.screenly.anthias.android.backend.database.AssetEntity
import io.screenly.anthias.android.backend.models.MILLIS_PER_SECOND
import io.screenly.anthias.android.backend.models.mediaHeight
import io.screenly.anthias.android.backend.models.mediaWidth
import io.screenly.anthias.android.backend.models.playDaysList
import io.screenly.anthias.android.backend.models.playbackMimeType
import io.screenly.anthias.android.backend.models.refreshIntervalS
import io.screenly.anthias.android.player.repository.PlaybackBroadcaster
import io.screenly.anthias.android.player.repository.PlayerRepository
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.DayOfWeek

class PlayerViewModel(app: Application) : AndroidViewModel(app) {
    private val database = AppDatabase.getInstance(app)
    private val assetDao = database.assetDao()
    private val settingsDao = database.deviceSettingsDao()

    private val repository = PlayerRepository(assetDao, database.playbackErrorDao())
    private val broadcaster = PlaybackBroadcaster()

    private val _isInitialized = MutableStateFlow(false)
    val isInitialized: StateFlow<Boolean> = _isInitialized.asStateFlow()

    private val _screenRotation = MutableStateFlow(0)
    val screenRotation: StateFlow<Int> = _screenRotation.asStateFlow()

    private val _shuffle = MutableStateFlow(false)
    val shuffle: StateFlow<Boolean> = _shuffle.asStateFlow()

    private val _gaplessAssets = MutableStateFlow<List<GaplessAsset>>(emptyList())
    val gaplessAssets: StateFlow<List<GaplessAsset>> = _gaplessAssets.asStateFlow()

    init {
        observeSettings()
        observeAssets()
    }

    private fun observeSettings() {
        settingsDao.observeSettings()
            .onEach { settings ->
                _screenRotation.value = settings?.screenRotation ?: 0
                _shuffle.value = settings?.shufflePlaylist ?: false
            }.launchIn(viewModelScope)
    }

    private fun observeAssets() {
        assetDao.observeEnabled()
            .combine(settingsDao.observeSettings()) { assets, settings ->
                val fallbackS = (settings?.defaultDuration ?: DEFAULT_DURATION_S).toLong()
                assets.map { it.toGaplessAsset(fallbackS) }
            }
            .onEach { assets ->
                _gaplessAssets.value = assets
                _isInitialized.value = true
            }.launchIn(viewModelScope)
    }

    fun handleEvent(event: GaplessEvent) {
        when (event) {
            is GaplessEvent.Started -> viewModelScope.launch {
                broadcaster.broadcastNowPlaying(event.asset.id)
            }
            is GaplessEvent.Preloading -> viewModelScope.launch {
                broadcaster.broadcastPreloading(event.asset?.id)
            }
            is GaplessEvent.Idle -> viewModelScope.launch {
                broadcaster.broadcastIdle()
            }
            is GaplessEvent.Finished -> {}
            is GaplessEvent.PlaybackError -> viewModelScope.launch {
                val id = event.asset.id
                repository.logPlaybackError(id, event.message)
                repository.disableAsset(id)
                broadcaster.broadcastError(id)
            }
        }
    }
}

/**
 * Anthias's model → the player. Scheduling is still evaluated by gapless
 * 0.0.13 from the same fields; the device applies Anthias's rules itself
 * once it moves to Screenly-Labs/gapless, where the host owns the schedule.
 */
private const val DEFAULT_DURATION_S = 10

private fun AssetEntity.toGaplessAsset(fallbackDurationS: Long): GaplessAsset = GaplessAsset(
    id = assetId,
    uri = uri,
    mimeType = playbackMimeType(),
    durationMs = (if (duration > 0) duration else fallbackDurationS.coerceAtLeast(1)) * MILLIS_PER_SECOND,
    startDate = startDate,
    endDate = endDate,
    playDays = playDaysList().map(DayOfWeek::of).toSet(),
    playTimeFrom = playTimeFrom,
    playTimeTo = playTimeTo,
    width = mediaWidth(),
    height = mediaHeight(),
    refreshIntervalMs = refreshIntervalS().takeIf { it > 0 }?.let { it * MILLIS_PER_SECOND },
)
