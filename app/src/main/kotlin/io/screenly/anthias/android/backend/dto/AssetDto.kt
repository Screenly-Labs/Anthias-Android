package io.screenly.anthias.android.backend.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class AssetRequest(
    val name: String? = null,
    val uri: String? = null,
    val mimetype: String? = null,
    @SerialName("start_date") val startDate: String? = null,
    @SerialName("end_date") val endDate: String? = null,
    val duration: Long? = null,                                          // user override, ms
    @SerialName("default_duration") val defaultDurationMs: Long? = null, // auto-detected, ms
    @SerialName("is_enabled") val isEnabled: Boolean = true,
    @SerialName("play_order") val playOrder: Int = 0,
    val nocache: Boolean = false,
    @SerialName("play_days") val playDays: List<Int>? = null,
    @SerialName("play_time_from") val playTimeFrom: String? = null,
    @SerialName("play_time_to") val playTimeTo: String? = null,
    @SerialName("refresh_interval_s") val refreshIntervalS: Int? = null,
    val width: Int? = null,
    val height: Int? = null,
)

@Serializable
data class AssetPatchRequest(
    val name: String? = null,
    val uri: String? = null,
    val mimetype: String? = null,
    @SerialName("start_date") val startDate: String? = null,
    @SerialName("end_date") val endDate: String? = null,
    val duration: Long? = null,
    @SerialName("is_enabled") val isEnabled: Boolean? = null,
    @SerialName("play_order") val playOrder: Int? = null,
    val nocache: Boolean? = null,
    @SerialName("play_days") val playDays: List<Int>? = null,
    @SerialName("play_time_from") val playTimeFrom: String? = null,
    @SerialName("play_time_to") val playTimeTo: String? = null,
    @SerialName("refresh_interval_s") val refreshIntervalS: Int? = null,
    val width: Int? = null,
    val height: Int? = null,
)

@Serializable
data class AssetResponse(
    @SerialName("asset_id") val assetId: String,
    val name: String?,
    val uri: String?,
    val mimetype: String?,
    @SerialName("start_date") val startDate: String?,
    @SerialName("end_date") val endDate: String?,
    val duration: Long?,                                           // user override, ms
    @SerialName("default_duration") val defaultDurationMs: Long,  // auto-detected, ms
    @SerialName("is_enabled") val isEnabled: Boolean,
    @SerialName("is_active") val isActive: Boolean,
    @SerialName("play_order") val playOrder: Int,
    val nocache: Boolean,
    @SerialName("play_days") val playDays: List<Int>?,
    @SerialName("play_time_from") val playTimeFrom: String?,
    @SerialName("play_time_to") val playTimeTo: String?,
    @SerialName("refresh_interval_s") val refreshIntervalS: Int?,
    val width: Int?,
    val height: Int?,
)

@Serializable
data class AssetOrderRequest(val ids: List<String>)

@Serializable
data class FileUploadResponse(
    val uri: String,
    val ext: String,
    val mimetype: String?,
    val width: Int? = null,
    val height: Int? = null,
    val duration: Long? = null,                                     // intrinsic media duration, ms (null for images)
    @SerialName("default_duration") val defaultDuration: Long? = null, // effective default: video duration or settings default
)
