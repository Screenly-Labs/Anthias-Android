package io.screenly.anthias.android.backend.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface AssetDao {
    @Query("SELECT * FROM assets ORDER BY play_order ASC")
    suspend fun getAll(): List<AssetEntity>

    @Query("SELECT * FROM assets WHERE is_enabled = 1 ORDER BY play_order ASC")
    fun observeEnabled(): Flow<List<AssetEntity>>

    @Query("SELECT * FROM assets WHERE asset_id = :id")
    suspend fun getById(id: String): AssetEntity?

    @Query("SELECT MAX(play_order) FROM assets")
    suspend fun getMaxOrder(): Int?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(asset: AssetEntity)

    @Update
    suspend fun update(asset: AssetEntity)

    @Query("DELETE FROM assets WHERE asset_id = :id")
    suspend fun deleteById(id: String): Int

    @Query("UPDATE assets SET play_order = :order WHERE asset_id = :id")
    suspend fun updateOrder(id: String, order: Int)

    @Query("UPDATE assets SET is_enabled = 0 WHERE asset_id = :id")
    suspend fun disableAsset(id: String)

    @Query("SELECT uri FROM assets WHERE uri IS NOT NULL")
    suspend fun getAllUris(): List<String>

    @Query("SELECT asset_id FROM assets")
    suspend fun getAllIds(): List<String>

    @Query("SELECT mimetype FROM assets WHERE is_enabled = 1 AND mimetype IS NOT NULL")
    suspend fun getEnabledMimetypes(): List<String>
}
