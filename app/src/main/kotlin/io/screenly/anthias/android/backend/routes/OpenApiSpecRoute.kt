package io.screenly.anthias.android.backend.routes

import io.screenly.anthias.android.backend.openapi.Components
import io.screenly.anthias.android.backend.openapi.OpenApiInfo
import io.screenly.anthias.android.backend.openapi.OpenApiSpec
import io.screenly.anthias.android.backend.openapi.PathItem
import io.screenly.anthias.android.backend.openapi.boolSchema
import io.screenly.anthias.android.backend.openapi.intSchema
import io.screenly.anthias.android.backend.openapi.numberSchema
import io.screenly.anthias.android.backend.openapi.stringSchema
import io.screenly.anthias.android.backend.routes.app.appBringToFrontSpec
import io.screenly.anthias.android.backend.routes.app.appRestartSpec
import io.screenly.anthias.android.backend.routes.app.appUpdateCheckSpec
import io.screenly.anthias.android.backend.routes.assets.assetContentSpec
import io.screenly.anthias.android.backend.routes.assets.assetDeleteSpec
import io.screenly.anthias.android.backend.routes.assets.assetGetSpec
import io.screenly.anthias.android.backend.routes.assets.assetPatchSpec
import io.screenly.anthias.android.backend.routes.assets.assetThumbnailSpec
import io.screenly.anthias.android.backend.routes.assets.assetUpdateSpec
import io.screenly.anthias.android.backend.routes.assets.assetsCreateSpec
import io.screenly.anthias.android.backend.routes.assets.assetsErrorsSpec
import io.screenly.anthias.android.backend.routes.assets.assetsListSpec
import io.screenly.anthias.android.backend.routes.assets.assetsOrderSpec
import io.screenly.anthias.android.backend.routes.assets.assetsUploadSpec
import io.screenly.anthias.android.backend.routes.device.deviceInfoSpec
import io.screenly.anthias.android.backend.routes.device.deviceSettingsGetSpec
import io.screenly.anthias.android.backend.routes.device.deviceSettingsPatchSpec
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private val allSpecs = listOf(
    appRestartSpec, appBringToFrontSpec, appUpdateCheckSpec,
    assetsListSpec, assetsCreateSpec, assetGetSpec, assetUpdateSpec, assetPatchSpec,
    assetDeleteSpec, assetContentSpec, assetsOrderSpec, assetsErrorsSpec,
    assetsUploadSpec, assetThumbnailSpec,
    deviceSettingsGetSpec, deviceSettingsPatchSpec, deviceInfoSpec,
)

private fun objectSchema(vararg properties: Pair<String, JsonElement>): JsonElement =
    buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            for ((name, schema) in properties) {
                put(name, schema)
            }
        })
    }

private val componentSchemas: Map<String, JsonElement> = buildMap {
    put("Asset", objectSchema(
        "asset_id" to stringSchema(),
        "name" to stringSchema(),
        "uri" to stringSchema(),
        "mimetype" to stringSchema(),
        "start_date" to stringSchema(),
        "end_date" to stringSchema(),
        "duration" to numberSchema(),
        "default_duration" to numberSchema(),
        "is_enabled" to boolSchema(),
        "is_active" to boolSchema(),
        "play_order" to intSchema(),
        "nocache" to boolSchema(),
        "play_days" to buildJsonObject { put("type", "array"); put("items", intSchema()) },
        "play_time_from" to stringSchema(),
        "play_time_to" to stringSchema(),
        "refresh_interval_s" to intSchema(),
        "width" to intSchema(),
        "height" to intSchema(),
    ))
    put("AssetRequest", objectSchema(
        "name" to stringSchema(),
        "uri" to stringSchema(),
        "mimetype" to stringSchema(),
        "start_date" to stringSchema(),
        "end_date" to stringSchema(),
        "duration" to numberSchema(),
        "default_duration" to numberSchema(),
        "is_enabled" to boolSchema(),
        "play_order" to intSchema(),
        "nocache" to boolSchema(),
        "play_days" to buildJsonObject { put("type", "array"); put("items", intSchema()) },
        "play_time_from" to stringSchema(),
        "play_time_to" to stringSchema(),
        "refresh_interval_s" to intSchema(),
        "width" to intSchema(),
        "height" to intSchema(),
    ))
    put("AssetPatchRequest", objectSchema(
        "name" to stringSchema(),
        "uri" to stringSchema(),
        "mimetype" to stringSchema(),
        "start_date" to stringSchema(),
        "end_date" to stringSchema(),
        "duration" to numberSchema(),
        "is_enabled" to boolSchema(),
        "play_order" to intSchema(),
        "nocache" to boolSchema(),
        "play_days" to buildJsonObject { put("type", "array"); put("items", intSchema()) },
        "play_time_from" to stringSchema(),
        "play_time_to" to stringSchema(),
        "refresh_interval_s" to intSchema(),
        "width" to intSchema(),
        "height" to intSchema(),
    ))
    put("AssetOrderRequest", objectSchema(
        "ids" to buildJsonObject { put("type", "array"); put("items", stringSchema()) },
    ))
    put("FileUploadResponse", objectSchema(
        "uri" to stringSchema(),
        "ext" to stringSchema(),
        "mimetype" to stringSchema(),
        "width" to intSchema(),
        "height" to intSchema(),
        "duration" to numberSchema(),
        "default_duration" to numberSchema(),
    ))
    put("DeviceSettings", objectSchema(
        "player_name" to stringSchema(),
        "default_duration" to intSchema(),
        "default_streaming_duration" to intSchema(),
        "shuffle_playlist" to boolSchema(),
        "screen_rotation" to intSchema(),
        "stay_on_top_interval" to intSchema(),
    ))
    put("DeviceSettingsPatch", objectSchema(
        "player_name" to stringSchema(),
        "default_duration" to intSchema(),
        "default_streaming_duration" to intSchema(),
        "shuffle_playlist" to boolSchema(),
        "screen_rotation" to intSchema(),
        "stay_on_top_interval" to intSchema(),
    ))
    put("DeviceInfo", objectSchema(
        "device_uptime_s" to numberSchema(),
        "app_uptime_s" to numberSchema(),
        "device_manufacturer" to stringSchema(),
        "device_model" to stringSchema(),
        "android_version" to stringSchema(),
        "android_sdk" to intSchema(),
        "hardware" to stringSchema(),
        "board" to stringSchema(),
        "soc_manufacturer" to stringSchema(),
        "soc_model" to stringSchema(),
        "gpu_vendor" to stringSchema(),
        "gpu_renderer" to stringSchema(),
        "ram_usage" to numberSchema(),
        "ram_total" to numberSchema(),
        "storage_free" to numberSchema(),
        "storage_total" to numberSchema(),
        "can_draw_overlays" to boolSchema(),
        "screen_width" to intSchema(),
        "screen_height" to intSchema(),
        "physical_width" to intSchema(),
        "physical_height" to intSchema(),
        "density_dpi" to intSchema(),
        "is_foreground" to boolSchema(),
        "is_main_activity_on_top" to boolSchema(),
    ))
    put("PlaybackError", objectSchema(
        "id" to numberSchema(),
        "assetId" to stringSchema(),
        "assetName" to stringSchema(),
        "errorMessage" to stringSchema(),
        "timestamp" to stringSchema(),
    ))
    put("UpdateCheck", objectSchema(
        "current_version" to stringSchema(),
        "latest_version" to stringSchema(),
        "last_checked_ms" to numberSchema(),
        "update_available" to boolSchema(),
    ))
    put("Error", objectSchema(
        "error" to stringSchema(),
        "detail" to stringSchema(),
    ))
}

fun Route.openApiSpecRoute() {
    get("/openapi.json") {
        val paths = allSpecs
            .groupBy { it.path }
            .mapValues { (_, ops) ->
                PathItem(
                    get = ops.find { it.method == "get" }?.operation,
                    post = ops.find { it.method == "post" }?.operation,
                    put = ops.find { it.method == "put" }?.operation,
                    patch = ops.find { it.method == "patch" }?.operation,
                    delete = ops.find { it.method == "delete" }?.operation,
                )
            }
        val spec = OpenApiSpec(
            info = OpenApiInfo(title = "Anthias Android API", version = "v1"),
            paths = paths,
            components = Components(schemas = componentSchemas),
        )
        call.respond(spec)
    }
}
