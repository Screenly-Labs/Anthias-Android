package io.screenly.labs.anthias.backend.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * One row per asset, laid out like Anthias's `Asset` model so the
 * `/api/v2` endpoints can serve it without translation.
 *
 * - `mimetype` is Anthias's coarse type (`image`, `video`, `webpage`,
 *   `streaming`). Explicit stream MIME types (e.g. `application/x-mpegURL`)
 *   are also accepted and kept verbatim, so streams without a telling
 *   file extension still play.
 * - `duration` is in **seconds**, like Anthias.
 * - `play_days` is a JSON array of ISO weekdays, 1 (Mon) to 7 (Sun).
 * - `play_time_from` / `play_time_to` are `HH:MM:SS` local time, both or neither.
 * - `metadata` is a JSON object: `refresh_interval_s`, `headers`, plus the
 *   media `width` / `height` measured on upload.
 */
@Entity(tableName = "assets")
data class AssetEntity(
    @PrimaryKey
    @ColumnInfo(name = "asset_id") val assetId: String,
    val name: String,
    val uri: String,
    val mimetype: String,
    @ColumnInfo(name = "start_date") val startDate: Long, // epoch µs, UTC (database v3+)
    @ColumnInfo(name = "end_date") val endDate: Long, // epoch µs, UTC
    val duration: Long, // seconds
    @ColumnInfo(name = "is_enabled") val isEnabled: Boolean = false,
    val nocache: Boolean = false,
    @ColumnInfo(name = "play_order") val playOrder: Int = 0,
    @ColumnInfo(name = "skip_asset_check") val skipAssetCheck: Boolean = false,
    @ColumnInfo(name = "skip_ssl_verify") val skipSslVerify: Boolean = false,
    @ColumnInfo(name = "is_processing") val isProcessing: Boolean = false,
    @ColumnInfo(name = "play_days") val playDays: String = "[1,2,3,4,5,6,7]",
    @ColumnInfo(name = "play_time_from") val playTimeFrom: String? = null,
    @ColumnInfo(name = "play_time_to") val playTimeTo: String? = null,
    @ColumnInfo(name = "is_reachable") val isReachable: Boolean = true,
    @ColumnInfo(name = "last_reachability_check") val lastReachabilityCheck: Long? = null,
    val metadata: String = "{}",
    /** Touch to start: a touch on any other asset jumps here. One asset at most (see AssetDao.setTouchHome). */
    @ColumnInfo(name = "touch_home", defaultValue = "0") val touchHome: Boolean = false,
)
