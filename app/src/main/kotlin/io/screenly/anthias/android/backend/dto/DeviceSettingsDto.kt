package io.screenly.anthias.android.backend.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class DeviceSettingsResponse(
    @SerialName("player_name") val playerName: String,
    @SerialName("default_duration") val defaultDuration: Int,
    @SerialName("default_streaming_duration") val defaultStreamingDuration: Int,
    @SerialName("shuffle_playlist") val shufflePlaylist: Boolean,
    @SerialName("screen_rotation") val screenRotation: Int = 0,
    @SerialName("stay_on_top_interval") val stayOnTopInterval: Int
)

@Serializable
data class DeviceSettingsPatchRequest(
    @SerialName("player_name") val playerName: String? = null,
    @SerialName("default_duration") val defaultDuration: Int? = null,
    @SerialName("default_streaming_duration") val defaultStreamingDuration: Int? = null,
    @SerialName("shuffle_playlist") val shufflePlaylist: Boolean? = null,
    @SerialName("screen_rotation") val screenRotation: Int? = null,
    @SerialName("stay_on_top_interval") val stayOnTopInterval: Int? = null
)
