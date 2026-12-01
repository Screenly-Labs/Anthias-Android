package io.screenly.labs.anthias.backend.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** Anthias `AssetSerializerV2`, field for field. */
@Serializable
data class AssetV2(
    @SerialName("asset_id") val assetId: String,
    val name: String,
    val uri: String,
    @SerialName("start_date") val startDate: String,
    @SerialName("end_date") val endDate: String,
    val duration: Long,
    val mimetype: String,
    @SerialName("is_enabled") val isEnabled: Boolean,
    val nocache: Boolean,
    @SerialName("play_order") val playOrder: Int,
    @SerialName("skip_asset_check") val skipAssetCheck: Boolean,
    @SerialName("skip_ssl_verify") val skipSslVerify: Boolean,
    @SerialName("is_active") val isActive: Boolean,
    @SerialName("is_processing") val isProcessing: Boolean,
    @SerialName("play_days") val playDays: List<Int>,
    @SerialName("play_time_from") val playTimeFrom: String?,
    @SerialName("play_time_to") val playTimeTo: String?,
    @SerialName("is_reachable") val isReachable: Boolean,
    @SerialName("last_reachability_check") val lastReachabilityCheck: String?,
    val metadata: JsonObject,
    @SerialName("refresh_interval_s") val refreshIntervalS: Int,
    @SerialName("custom_headers") val customHeaders: Map<String, String>,
    val interactive: Boolean,
    @SerialName("idle_timeout_s") val idleTimeoutS: Int,
    @SerialName("allowed_sites") val allowedSites: List<String>,
    @SerialName("touch_home") val touchHome: Boolean,
)

/** `POST /api/v2/file_asset` response, as in Anthias. */
@Serializable
data class FileAssetResponse(
    val uri: String,
    val ext: String,
    @SerialName("upload_id") val uploadId: String,
)

@Serializable
data class MessageResponse(val message: String)
