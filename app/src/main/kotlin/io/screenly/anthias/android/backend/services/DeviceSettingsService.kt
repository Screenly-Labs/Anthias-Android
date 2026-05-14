package io.screenly.anthias.android.backend.services

import io.screenly.anthias.android.backend.database.DeviceSettingsDao
import io.screenly.anthias.android.backend.database.DeviceSettingsEntity
import io.screenly.anthias.android.backend.dto.DeviceSettingsPatchRequest
import io.screenly.anthias.android.backend.dto.DeviceSettingsResponse

data class DeviceSettings(
    val playerName: String = "Anthias",
    val defaultDuration: Int = 10,
    val defaultStreamingDuration: Int = 300,
    val shufflePlaylist: Boolean = false,
    val screenRotation: Int = 0,
    val stayOnTopInterval: Int = 10
)

class DeviceSettingsService(
    private val dao: DeviceSettingsDao
) {

    @Volatile private var settings = DeviceSettings()

    suspend fun initialize() {
        val entity = dao.getSettings()
        if (entity != null) {
            settings = entity.toDomain()
        } else {
            dao.insert(settings.toEntity())
        }
    }

    fun getSettings(): DeviceSettingsResponse = DeviceSettingsResponse(
        playerName = settings.playerName,
        defaultDuration = settings.defaultDuration,
        defaultStreamingDuration = settings.defaultStreamingDuration,
        shufflePlaylist = settings.shufflePlaylist,
        screenRotation = settings.screenRotation,
        stayOnTopInterval = settings.stayOnTopInterval
    )

    suspend fun patchSettings(req: DeviceSettingsPatchRequest): Result<DeviceSettingsResponse> {
        if (req.screenRotation != null && req.screenRotation !in listOf(0, 90, 180, 270)) {
            return Result.failure(IllegalArgumentException("Invalid rotation value. Must be 0, 90, 180, or 270."))
        }

        val updatedSettings = settings.copy(
            playerName = req.playerName ?: settings.playerName,
            defaultDuration = req.defaultDuration ?: settings.defaultDuration,
            defaultStreamingDuration = req.defaultStreamingDuration ?: settings.defaultStreamingDuration,
            shufflePlaylist = req.shufflePlaylist ?: settings.shufflePlaylist,
            screenRotation = req.screenRotation ?: settings.screenRotation,
            stayOnTopInterval = req.stayOnTopInterval ?: settings.stayOnTopInterval
        )

        dao.update(updatedSettings.toEntity())
        settings = updatedSettings

        return Result.success(getSettings())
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
