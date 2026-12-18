package io.screenly.labs.anthias.backend.dto

import io.screenly.labs.anthias.player.PlayerSettings
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Anthias `DeviceSettingsSerializerV2`. Settings Android doesn't have
 * report fixed values; `stay_on_top_interval`, `analytics_opt_out` and the
 * player settings (`video_*`, `max_*_decoders`, `web_*`, `ready_timeout_ms`,
 * see PlayerSettings) are Android's own.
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
    @SerialName("video_surface_view") val videoSurfaceView: Boolean = false,
    @SerialName("video_surface_control_layers") val videoSurfaceControlLayers: Boolean = false,
    @SerialName("video_reuse_decoder") val videoReuseDecoder: Boolean = false,
    @SerialName("video_play_beyond_decoder_capabilities") val videoPlayBeyondDecoderCapabilities: Boolean = false,
    @SerialName("video_decoder_fallback") val videoDecoderFallback: Boolean = false,
    @SerialName("video_stall_timeout_ms") val videoStallTimeoutMs: Long = 0,
    @SerialName("video_target_buffer_bytes") val videoTargetBufferBytes: Int = 0,
    @SerialName("video_min_buffer_ms") val videoMinBufferMs: Int = 0,
    @SerialName("video_max_buffer_ms") val videoMaxBufferMs: Int = 0,
    @SerialName("video_buffer_for_playback_ms") val videoBufferForPlaybackMs: Int = 0,
    @SerialName("video_buffer_for_playback_after_rebuffer_ms") val videoBufferForPlaybackAfterRebufferMs: Int = 0,
    /** Null: no limit. */
    @SerialName("max_video_decoders") val maxVideoDecoders: Int? = null,
    /** Null: no limit. */
    @SerialName("max_large_video_decoders") val maxLargeVideoDecoders: Int? = null,
    /** Empty: the WebView's own. */
    @SerialName("web_user_agent") val webUserAgent: String = "",
    @SerialName("web_allow_third_party_cookies") val webAllowThirdPartyCookies: Boolean = false,
    /** `never_allow`, `compatibility` or `always_allow`. */
    @SerialName("web_mixed_content_mode") val webMixedContentMode: String = "",
    @SerialName("web_kill_hung_renderer") val webKillHungRenderer: Boolean = false,
    @SerialName("web_chrome_debugging") val webChromeDebugging: Boolean = false,
    @SerialName("ready_timeout_ms") val readyTimeoutMs: Long = 0,
)

fun DeviceSettingsV2.withPlayer(p: PlayerSettings) = copy(
    videoSurfaceView = p.videoSurfaceView,
    videoSurfaceControlLayers = p.videoSurfaceControlLayers,
    videoReuseDecoder = p.videoReuseDecoder,
    videoPlayBeyondDecoderCapabilities = p.videoPlayBeyondDecoderCapabilities,
    videoDecoderFallback = p.videoDecoderFallback,
    videoStallTimeoutMs = p.videoStallTimeoutMs,
    videoTargetBufferBytes = p.videoTargetBufferBytes,
    videoMinBufferMs = p.videoMinBufferMs,
    videoMaxBufferMs = p.videoMaxBufferMs,
    videoBufferForPlaybackMs = p.videoBufferForPlaybackMs,
    videoBufferForPlaybackAfterRebufferMs = p.videoBufferForPlaybackAfterRebufferMs,
    maxVideoDecoders = p.maxVideoDecoders,
    maxLargeVideoDecoders = p.maxLargeVideoDecoders,
    webUserAgent = p.webUserAgent.orEmpty(),
    webAllowThirdPartyCookies = p.webAllowThirdPartyCookies,
    webMixedContentMode = PlayerSettings.MIXED_CONTENT_MODES.entries
        .firstOrNull { it.value == p.webMixedContentMode }?.key ?: "never_allow",
    webKillHungRenderer = p.webKillHungRenderer,
    webChromeDebugging = p.webChromeDebugging,
    readyTimeoutMs = p.readyTimeoutMs,
)
