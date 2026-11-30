package io.screenly.anthias.android.backend.services

import android.content.Context
import io.screenly.anthias.android.backend.database.DeviceSettingsDao
import io.screenly.anthias.android.backend.database.DeviceSettingsEntity
import io.screenly.anthias.android.backend.dto.DeviceSettingsV2
import io.screenly.anthias.android.backend.models.DURATION_S_MAX
import io.screenly.anthias.android.backend.validation.ApiError
import io.screenly.anthias.android.backend.validation.JsonFields
import io.screenly.anthias.android.crash.CrashReporting
import kotlinx.serialization.json.JsonObject

data class DeviceSettings(
    val playerName: String = "Anthias",
    val defaultDuration: Int = 10,
    val defaultStreamingDuration: Int = 300,
    val shufflePlaylist: Boolean = false,
    val screenRotation: Int = 0,
    val stayOnTopInterval: Int = 10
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
    )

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
        )

        dao.update(updated.toEntity())
        settings = updated

        // Kept outside Room so it can be read before Sentry starts
        f.boolean("analytics_opt_out")?.let {
            UsageStatistics.setOptedOut(context, it)
            CrashReporting.update(context)
        }
    }

    private fun DeviceSettingsEntity.toDomain() = DeviceSettings(
        playerName = playerName,
        defaultDuration = defaultDuration,
        defaultStreamingDuration = defaultStreamingDuration,
        shufflePlaylist = shufflePlaylist,
        screenRotation = screenRotation,
        stayOnTopInterval = stayOnTopInterval
    )

    private fun DeviceSettings.toEntity() = DeviceSettingsEntity(
        id = 0,
        playerName = playerName,
        defaultDuration = defaultDuration,
        defaultStreamingDuration = defaultStreamingDuration,
        shufflePlaylist = shufflePlaylist,
        screenRotation = screenRotation,
        stayOnTopInterval = stayOnTopInterval
    )
}
