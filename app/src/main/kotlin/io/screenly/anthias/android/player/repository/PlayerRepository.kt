package io.screenly.anthias.android.player.repository

import io.screenly.anthias.android.backend.database.AssetDao
import io.screenly.anthias.android.backend.database.PlaybackErrorDao
import io.screenly.anthias.android.backend.database.PlaybackErrorEntity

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