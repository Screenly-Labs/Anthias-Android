package io.screenly.labs.anthias.backend.server

import io.screenly.labs.anthias.backend.services.AppService
import io.screenly.labs.anthias.backend.services.AssetService
import io.screenly.labs.anthias.backend.services.AuthService
import io.screenly.labs.anthias.backend.services.DeviceControlService
import io.screenly.labs.anthias.backend.services.DeviceSettingsService
import io.screenly.labs.anthias.backend.services.InfoService
import io.screenly.labs.anthias.backend.services.ThumbnailService
import io.screenly.labs.anthias.backend.services.UpdateCheckService

/** Everything the HTTP routes need, built once in [buildServer]. */
data class Services(
    val assets: AssetService,
    val thumbnails: ThumbnailService,
    val deviceSettings: DeviceSettingsService,
    val info: InfoService,
    val deviceControl: DeviceControlService,
    val app: AppService,
    val updateCheck: UpdateCheckService,
    val management: Management,
    val auth: AuthService,
)
