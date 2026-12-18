package io.screenly.labs.anthias.backend.services

import android.content.Context
import io.screenly.labs.anthias.backend.database.DeviceSettingsDao
import io.screenly.labs.anthias.backend.database.DeviceSettingsEntity
import io.screenly.labs.anthias.backend.dto.DeviceSettingsV2
import io.screenly.labs.anthias.backend.dto.withPlayer
import io.screenly.labs.anthias.backend.models.DURATION_S_MAX
import io.screenly.labs.anthias.backend.validation.ApiError
import io.screenly.labs.anthias.backend.validation.JsonFields
import io.screenly.labs.anthias.crash.CrashReporting
import io.screenly.labs.anthias.player.PlayerSettings
import kotlinx.serialization.json.JsonObject

data class DeviceSettings(
    val playerName: String = "Anthias",
    val defaultDuration: Int = 10,
    val defaultStreamingDuration: Int = 300,
    val shufflePlaylist: Boolean = false,
    val screenRotation: Int = 0,
    val stayOnTopInterval: Int = 10,
    val player: PlayerSettings = PlayerSettings(),
)

private const val STAY_ON_TOP_INTERVAL_S_MAX = 3600L

class DeviceSettingsService(
    private val dao: DeviceSettingsDao,
    private val auth: AuthService,
    private val context: Context,
) {
    /** Whether this screen is joining or managed by a controller; set once management exists. */
    var managementActive: () -> Boolean = { false }

    @Volatile private var settings = DeviceSettings()

    suspend fun initialize() {
        val entity = dao.getSettings()
        if (entity != null) {
            settings = entity.toDomain()
        } else {
            dao.insert(settings.toEntity())
        }
    }

    fun getSettings(): DeviceSettingsV2 = DeviceSettingsV2(
        playerName = settings.playerName,
        defaultDuration = settings.defaultDuration,
        defaultStreamingDuration = settings.defaultStreamingDuration,
        shufflePlaylist = settings.shufflePlaylist,
        screenRotation = settings.screenRotation,
        stayOnTopInterval = settings.stayOnTopInterval,
        authBackend = if (auth.enabled) "auth_basic" else "",
        username = auth.username,
        analyticsOptOut = UsageStatistics.isOptedOut(context),
    ).withPlayer(settings.player)

    /**
     * Anthias `UpdateDeviceSettingsSerializerV2`. Settings that have no
     * meaning on Android are accepted and ignored, except turning on
     * authentication, which is refused rather than silently not done.
     */
    suspend fun patchSettings(body: JsonObject) {
        val f = JsonFields(body)
        val rotation = f.long("screen_rotation")?.toInt()
        if (rotation != null && rotation !in listOf(0, 90, 180, 270)) {
            throw ApiError.field("screen_rotation", "\"$rotation\" is not a valid choice.")
        }
        // Checked before anything is saved, so a bad value saves nothing.
        val player = checkedPlayerSettings(f)
        if (f.string("auth_backend", allowBlank = true) == "" && auth.enabled && managementActive()) {
            throw ApiError.error(
                "This screen is joining or managed by a controller, which needs authentication. Leave management first."
            )
        }
        auth.applySettings(f)

        val updated = settings.copy(
            playerName = f.string("player_name", allowBlank = true) ?: settings.playerName,
            defaultDuration = f.long("default_duration", min = 0, max = DURATION_S_MAX)?.toInt()
                ?: settings.defaultDuration,
            defaultStreamingDuration = f.long("default_streaming_duration", min = 0, max = DURATION_S_MAX)?.toInt()
                ?: settings.defaultStreamingDuration,
            shufflePlaylist = f.boolean("shuffle_playlist") ?: settings.shufflePlaylist,
            screenRotation = rotation ?: settings.screenRotation,
            stayOnTopInterval = f.long("stay_on_top_interval", min = 1, max = STAY_ON_TOP_INTERVAL_S_MAX)?.toInt()
                ?: settings.stayOnTopInterval,
            player = player,
        )

        dao.update(updated.toEntity())
        settings = updated

        // Kept outside Room so it can be read before Sentry starts
        f.boolean("analytics_opt_out")?.let {
            UsageStatistics.setOptedOut(context, it)
            CrashReporting.update(context)
        }
    }

    private fun checkedPlayerSettings(f: JsonFields): PlayerSettings {
        val player = f.playerSettings(settings.player)
        player.problem()?.let { (field, message) -> throw ApiError.field(field, message) }
        return player
    }

    private fun DeviceSettingsEntity.toDomain() = DeviceSettings(
        playerName = playerName,
        defaultDuration = defaultDuration,
        defaultStreamingDuration = defaultStreamingDuration,
        shufflePlaylist = shufflePlaylist,
        screenRotation = screenRotation,
        stayOnTopInterval = stayOnTopInterval,
        player = player,
    )

    private fun DeviceSettings.toEntity() = DeviceSettingsEntity(
        id = 0,
        playerName = playerName,
        defaultDuration = defaultDuration,
        defaultStreamingDuration = defaultStreamingDuration,
        shufflePlaylist = shufflePlaylist,
        screenRotation = screenRotation,
        stayOnTopInterval = stayOnTopInterval,
        player = player,
    )
}

/** The player settings in [this] body, over [current]; ranges are checked by PlayerSettings.problem. */
@Suppress("CyclomaticComplexMethod") // one `?: current` per field
internal fun JsonFields.playerSettings(current: PlayerSettings): PlayerSettings {
    fun int(name: String) = long(name, min = Int.MIN_VALUE.toLong(), max = Int.MAX_VALUE.toLong())?.toInt()

    /** Absent: unchanged. Null: no limit. */
    fun limit(name: String, current: Int?): Int? = when {
        !has(name) -> current
        isNull(name) -> null
        else -> int(name)
    }

    val userAgent = when {
        !has("web_user_agent") -> current.webUserAgent
        isNull("web_user_agent") -> null
        else -> string("web_user_agent", allowBlank = true)?.takeIf { it.isNotEmpty() }
    }
    val mixedContent = string("web_mixed_content_mode")?.let {
        PlayerSettings.MIXED_CONTENT_MODES[it]
            ?: throw ApiError.field("web_mixed_content_mode", "\"$it\" is not a valid choice.")
    }
    return PlayerSettings(
        videoSurfaceView = boolean("video_surface_view") ?: current.videoSurfaceView,
        videoSurfaceControlLayers = boolean("video_surface_control_layers") ?: current.videoSurfaceControlLayers,
        videoReuseDecoder = boolean("video_reuse_decoder") ?: current.videoReuseDecoder,
        videoPlayBeyondDecoderCapabilities = boolean("video_play_beyond_decoder_capabilities")
            ?: current.videoPlayBeyondDecoderCapabilities,
        videoDecoderFallback = boolean("video_decoder_fallback") ?: current.videoDecoderFallback,
        videoStallTimeoutMs = long("video_stall_timeout_ms", min = 0) ?: current.videoStallTimeoutMs,
        videoTargetBufferBytes = int("video_target_buffer_bytes") ?: current.videoTargetBufferBytes,
        videoMinBufferMs = int("video_min_buffer_ms") ?: current.videoMinBufferMs,
        videoMaxBufferMs = int("video_max_buffer_ms") ?: current.videoMaxBufferMs,
        videoBufferForPlaybackMs = int("video_buffer_for_playback_ms") ?: current.videoBufferForPlaybackMs,
        videoBufferForPlaybackAfterRebufferMs = int("video_buffer_for_playback_after_rebuffer_ms")
            ?: current.videoBufferForPlaybackAfterRebufferMs,
        maxVideoDecoders = limit("max_video_decoders", current.maxVideoDecoders),
        maxLargeVideoDecoders = limit("max_large_video_decoders", current.maxLargeVideoDecoders),
        webUserAgent = userAgent,
        webAllowThirdPartyCookies = boolean("web_allow_third_party_cookies") ?: current.webAllowThirdPartyCookies,
        webMixedContentMode = mixedContent ?: current.webMixedContentMode,
        webKillHungRenderer = boolean("web_kill_hung_renderer") ?: current.webKillHungRenderer,
        webChromeDebugging = boolean("web_chrome_debugging") ?: current.webChromeDebugging,
        readyTimeoutMs = long("ready_timeout_ms") ?: current.readyTimeoutMs,
    )
}
