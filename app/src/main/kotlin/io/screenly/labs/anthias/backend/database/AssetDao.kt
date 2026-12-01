package io.screenly.labs.anthias.backend.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface AssetDao {
    @Query("SELECT * FROM assets ORDER BY play_order ASC")
    suspend fun getAll(): List<AssetEntity>

    @Query("SELECT * FROM assets WHERE is_enabled = 1 AND is_processing = 0 ORDER BY play_order ASC")
    fun observeEnabled(): Flow<List<AssetEntity>>

    @Query("SELECT * FROM assets WHERE asset_id = :id")
    suspend fun getById(id: String): AssetEntity?

    @Query("SELECT MAX(play_order) FROM assets")
    suspend fun getMaxOrder(): Int?

    @Query("SELECT name FROM assets")
    suspend fun getAllNames(): List<String>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(asset: AssetEntity)

    @Update
    suspend fun update(asset: AssetEntity)

    @Query("DELETE FROM assets WHERE asset_id = :id")
    suspend fun deleteById(id: String): Int

    @Query("UPDATE assets SET play_order = :order WHERE asset_id = :id")
    suspend fun updateOrder(id: String, order: Int)

    @Transaction
    suspend fun applyOrder(ids: List<String>) {
        ids.forEachIndexed { index, id -> updateOrder(id, index) }
    }

    @Query("UPDATE assets SET is_enabled = 0 WHERE asset_id = :id")
    suspend fun disableAsset(id: String)

    @Query("SELECT uri FROM assets")
    suspend fun getAllUris(): List<String>

    @Query("SELECT asset_id FROM assets")
    suspend fun getAllIds(): List<String>

    @Query("SELECT mimetype FROM assets WHERE is_enabled = 1")
    suspend fun getEnabledMimetypes(): List<String>

    @Query("UPDATE assets SET touch_home = 0 WHERE touch_home = 1 AND asset_id != :id")
    suspend fun clearOtherTouchHome(id: String)

    @Query("UPDATE assets SET touch_home = :value WHERE asset_id = :id")
    suspend fun updateTouchHome(id: String, value: Boolean)

    /** Makes [id] the touch home asset, or stops it being one. Only one asset holds it, as in Anthias. */
    @Transaction
    suspend fun setTouchHome(id: String, value: Boolean) {
        if (value) clearOtherTouchHome(id)
        updateTouchHome(id, value)
    }
}
