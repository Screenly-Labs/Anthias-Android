package io.screenly.anthias.android.backend.server

import io.screenly.anthias.android.backend.services.AppService
import io.screenly.anthias.android.backend.services.AssetService
import io.screenly.anthias.android.backend.services.AuthService
import io.screenly.anthias.android.backend.services.DeviceControlService
import io.screenly.anthias.android.backend.services.DeviceSettingsService
import io.screenly.anthias.android.backend.services.InfoService
import io.screenly.anthias.android.backend.services.ThumbnailService
import io.screenly.anthias.android.backend.services.UpdateCheckService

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
