package io.screenly.anthias.android.backend.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class UpdateCheckResponse(
    @SerialName("current_version") val currentVersion: String,
    @SerialName("latest_version") val latestVersion: String?,
    @SerialName("last_checked_ms") val lastCheckedMs: Long?,
    @SerialName("update_available") val updateAvailable: Boolean,
)
