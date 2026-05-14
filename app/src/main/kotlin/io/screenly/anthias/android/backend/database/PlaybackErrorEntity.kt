package io.screenly.anthias.android.backend.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "playback_errors",
    indices = [Index(value = ["asset_id"], unique = true)]
)
data class PlaybackErrorEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "asset_id") val assetId: String,
    @ColumnInfo(name = "error_message") val errorMessage: String,
    val timestamp: Long = System.currentTimeMillis()
)
