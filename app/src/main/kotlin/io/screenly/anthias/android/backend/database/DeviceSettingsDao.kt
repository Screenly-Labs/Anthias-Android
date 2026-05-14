package io.screenly.anthias.android.backend.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DeviceSettingsDao {
    @Query("SELECT * FROM device_settings WHERE id = 0")
    suspend fun getSettings(): DeviceSettingsEntity?

    @Query("SELECT * FROM device_settings WHERE id = 0")
    fun observeSettings(): Flow<DeviceSettingsEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(settings: DeviceSettingsEntity)

    @Update
    suspend fun update(settings: DeviceSettingsEntity)
}
