package io.screenly.labs.anthias.backend.database

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey
import io.screenly.labs.anthias.player.PlayerSettings

@Entity(tableName = "device_settings")
data class DeviceSettingsEntity(
    @PrimaryKey val id: Int = 0, // Single row for settings
    val playerName: String = "Anthias",
    val defaultDuration: Int = 10,
    val defaultStreamingDuration: Int = 300,
    val shufflePlaylist: Boolean = false,
    val screenRotation: Int = 0,
    val stayOnTopInterval: Int = 10, // Interval in seconds, default to 10
    /** gapless's settings, one column each. */
    @Embedded val player: PlayerSettings = PlayerSettings(),
)
