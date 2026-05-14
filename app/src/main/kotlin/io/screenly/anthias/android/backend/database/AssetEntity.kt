package io.screenly.anthias.android.backend.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "assets")
data class AssetEntity(
    @PrimaryKey
    @ColumnInfo(name = "asset_id") val assetId: String,
    val name: String?,
    val uri: String?,
    val mimetype: String?,
    @ColumnInfo(name = "start_date") val startDate: Long?,      // epoch ms
    @ColumnInfo(name = "end_date") val endDate: Long?,          // epoch ms
    val duration: Long?,                                        // user override, ms, nullable
    @ColumnInfo(name = "default_duration_ms") val defaultDurationMs: Long,  // auto-detected, ms
    @ColumnInfo(name = "is_enabled") val isEnabled: Boolean = false,
    val nocache: Boolean = false,
    @ColumnInfo(name = "play_order") val playOrder: Int = 0,
    @ColumnInfo(name = "play_days") val playDays: String?,
    @ColumnInfo(name = "play_time_from") val playTimeFrom: String?,
    @ColumnInfo(name = "play_time_to") val playTimeTo: String?,
    @ColumnInfo(name = "refresh_interval_s") val refreshIntervalS: Int?,
    val width: Int? = null,
    val height: Int? = null,
)
