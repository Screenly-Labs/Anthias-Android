package io.screenly.labs.anthias.player.repository

import io.screenly.labs.anthias.backend.database.AssetDao
import io.screenly.labs.anthias.backend.database.PlaybackErrorDao
import io.screenly.labs.anthias.backend.database.PlaybackErrorEntity

class PlayerRepository(
    private val assetDao: AssetDao,
    private val errorDao: PlaybackErrorDao
) {
    suspend fun logPlaybackError(assetId: String, errorMessage: String) {
        errorDao.insert(PlaybackErrorEntity(assetId = assetId, errorMessage = errorMessage))
    }

    suspend fun disableAsset(assetId: String) {
        assetDao.disableAsset(assetId)
    }
}