package io.screenly.anthias.android.player

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.screenly.anthias.android.backend.database.AppDatabase
import io.screenly.anthias.android.backend.database.AssetEntity
import io.screenly.anthias.android.player.repository.PlaybackBroadcaster
import io.screenly.anthias.android.player.repository.PlayerRepository
import io.github._514sid.gapless.GaplessAsset
import io.github._514sid.gapless.GaplessEvent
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
            .onEach { assets ->
                _gaplessAssets.value = assets.mapNotNull { it.toGaplessAsset() }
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

private fun AssetEntity.toGaplessAsset(): GaplessAsset? {
    val uri = uri ?: return null
    val mimeType = mimetype ?: return null
    return GaplessAsset(
        id = assetId,
        uri = uri,
        mimeType = mimeType,
        durationMs = duration ?: defaultDurationMs,
        startDate = startDate,
        endDate = endDate,
        playDays = parsePlayDays(playDays),
        playTimeFrom = playTimeFrom,
        playTimeTo = playTimeTo,
        width = width,
        height = height,
        refreshIntervalMs = refreshIntervalS?.let { it.toLong() * 1000 },
    )
}

internal fun parsePlayDays(json: String?): Set<DayOfWeek>? {
    if (json.isNullOrBlank() || json == "[]" || json == "null") return null
    return json.trim('[', ']', ' ')
        .split(',')
        .mapNotNull { it.trim().toIntOrNull() }
        .map { DayOfWeek.of(it + 1) }
        .toSet()
        .takeIf { it.isNotEmpty() }
}
