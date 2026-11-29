package io.screenly.anthias.android.backend.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Anthias `DeviceSettingsSerializerV2`. Settings Android doesn't have
 * report fixed values; `stay_on_top_interval` is Android's own.
 */
@Serializable
data class DeviceSettingsV2(
    @SerialName("player_name") val playerName: String,
    @SerialName("audio_output") val audioOutput: String = "hdmi",
    @SerialName("default_duration") val defaultDuration: Int,
    @SerialName("default_streaming_duration") val defaultStreamingDuration: Int,
    @SerialName("date_format") val dateFormat: String = "mm/dd/yyyy",
    val timezone: String = "",
    @SerialName("auth_backend") val authBackend: String = "",
    @SerialName("show_splash") val showSplash: Boolean = false,
    @SerialName("default_assets") val defaultAssets: Boolean = false,
    @SerialName("shuffle_playlist") val shufflePlaylist: Boolean,
    @SerialName("skip_deactivated_asset") val skipDeactivatedAsset: Boolean = true,
    @SerialName("use_24_hour_clock") val use24HourClock: Boolean = false,
    @SerialName("debug_logging") val debugLogging: Boolean = false,
    @SerialName("prefer_dark_mode") val preferDarkMode: Boolean = false,
    @SerialName("verify_ssl") val verifySsl: Boolean = true,
    @SerialName("screen_rotation") val screenRotation: Int,
    val username: String = "",
    @SerialName("display_power_schedule_enabled") val displayPowerScheduleEnabled: Boolean = false,
    @SerialName("display_power_on_time") val displayPowerOnTime: String = "08:00",
    @SerialName("display_power_off_time") val displayPowerOffTime: String = "22:00",
    @SerialName("display_power_days") val displayPowerDays: String = "0,1,2,3,4,5,6",
    @SerialName("stay_on_top_interval") val stayOnTopInterval: Int,
    /** Android's own: true stops the daily usage-statistics ping and crash reporting. */
    @SerialName("analytics_opt_out") val analyticsOptOut: Boolean = false,
)
