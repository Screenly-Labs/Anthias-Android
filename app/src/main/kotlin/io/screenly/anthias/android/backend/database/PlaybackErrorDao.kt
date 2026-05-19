package io.screenly.anthias.android.backend.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface PlaybackErrorDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(error: PlaybackErrorEntity)

    @Query("SELECT * FROM playback_errors ORDER BY timestamp DESC")
    suspend fun getAll(): List<PlaybackErrorEntity>

    @Query("DELETE FROM playback_errors WHERE asset_id = :assetId")
    suspend fun deleteByAssetId(assetId: String)
}
