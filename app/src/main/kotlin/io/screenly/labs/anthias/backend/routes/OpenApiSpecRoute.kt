package io.screenly.labs.anthias.backend.routes

import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.screenly.labs.anthias.backend.models.IDLE_TIMEOUT_S_DEFAULT
import io.screenly.labs.anthias.backend.models.IDLE_TIMEOUT_S_MAX
import io.screenly.labs.anthias.backend.models.IDLE_TIMEOUT_S_MIN
import io.screenly.labs.anthias.backend.models.MAX_ALLOWED_SITES
import io.screenly.labs.anthias.backend.openapi.Components
import io.screenly.labs.anthias.backend.openapi.OpenApiInfo
import io.screenly.labs.anthias.backend.openapi.OpenApiSpec
import io.screenly.labs.anthias.backend.openapi.PathItem
import io.screenly.labs.anthias.backend.openapi.boolSchema
import io.screenly.labs.anthias.backend.openapi.intSchema
import io.screenly.labs.anthias.backend.openapi.numberSchema
import io.screenly.labs.anthias.backend.openapi.ref
import io.screenly.labs.anthias.backend.openapi.stringSchema
import io.screenly.labs.anthias.backend.routes.app.appBringToFrontSpec
import io.screenly.labs.anthias.backend.routes.app.appRestartSpec
import io.screenly.labs.anthias.backend.routes.app.appUpdateCheckSpec
import io.screenly.labs.anthias.backend.routes.assets.assetContentSpec
import io.screenly.labs.anthias.backend.routes.assets.assetDeleteSpec
import io.screenly.labs.anthias.backend.routes.assets.assetGetSpec
import io.screenly.labs.anthias.backend.routes.assets.assetMediaSpec
import io.screenly.labs.anthias.backend.routes.assets.assetPatchSpec
import io.screenly.labs.anthias.backend.routes.assets.assetThumbnailSpec
import io.screenly.labs.anthias.backend.routes.assets.assetUpdateSpec
import io.screenly.labs.anthias.backend.routes.assets.assetsControlSpec
import io.screenly.labs.anthias.backend.routes.assets.assetsCreateSpec
import io.screenly.labs.anthias.backend.routes.assets.assetsErrorsSpec
import io.screenly.labs.anthias.backend.routes.assets.assetsListSpec
import io.screenly.labs.anthias.backend.routes.assets.assetsOrderSpec
import io.screenly.labs.anthias.backend.routes.assets.fileAssetSpec
import io.screenly.labs.anthias.backend.routes.auth.authLoginSpec
import io.screenly.labs.anthias.backend.routes.auth.authLogoutSpec
import io.screenly.labs.anthias.backend.routes.auth.authStatusSpec
import io.screenly.labs.anthias.backend.routes.device.deviceSettingsGetSpec
import io.screenly.labs.anthias.backend.routes.device.deviceSettingsPatchSpec
import io.screenly.labs.anthias.backend.routes.device.displayPowerSpec
import io.screenly.labs.anthias.backend.routes.device.infoSpec
import io.screenly.labs.anthias.backend.routes.device.rebootSpec
import io.screenly.labs.anthias.backend.routes.management.managementJoinSpec
import io.screenly.labs.anthias.backend.routes.management.managementLeaveSpec
import io.screenly.labs.anthias.backend.routes.management.managementStatusSpec
import io.screenly.labs.anthias.backend.routes.management.pairingCertificateSpec
import io.screenly.labs.anthias.backend.routes.management.pairingSpec
import io.screenly.labs.anthias.player.PlayerSettings
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private val allSpecs = listOf(
    assetsListSpec, assetsCreateSpec, assetGetSpec, assetUpdateSpec, assetPatchSpec, assetDeleteSpec,
    assetsOrderSpec, assetsControlSpec, assetContentSpec, fileAssetSpec,
    deviceSettingsGetSpec, deviceSettingsPatchSpec, infoSpec, rebootSpec, displayPowerSpec,
    // Android extensions
    assetMediaSpec, assetThumbnailSpec, assetsErrorsSpec,
    appRestartSpec, appBringToFrontSpec, appUpdateCheckSpec,
    // Multi-screen management
    authStatusSpec, authLoginSpec, authLogoutSpec,
    managementStatusSpec, managementJoinSpec, managementLeaveSpec, pairingCertificateSpec, pairingSpec,
)

/** An integer, or null (OpenAPI 3.0). */
private fun nullableIntSchema(): JsonElement = buildJsonObject {
    put("type", "integer")
    put("nullable", true)
}

private fun objectSchema(vararg properties: Pair<String, JsonElement>): JsonElement = objectSchema(properties.asList())

private fun objectSchema(properties: List<Pair<String, JsonElement>>): JsonElement =
    buildJsonObject {
        put("type", "object")
        put(
            "properties",
            buildJsonObject {
                for ((name, schema) in properties) {
                    put(name, schema)
                }
            }
        )
    }

/** Touch (interactive pages and touch to start), as in Anthias's `AssetSerializerV2`. */
private val touchProperties: List<Pair<String, JsonElement>> = listOf(
    "interactive" to boolSchema(),
    "idle_timeout_s" to buildJsonObject {
        put("type", "integer")
        put("minimum", IDLE_TIMEOUT_S_MIN)
        put("maximum", IDLE_TIMEOUT_S_MAX)
        put("default", IDLE_TIMEOUT_S_DEFAULT)
    },
    "allowed_sites" to buildJsonObject {
        put("type", "array")
        put("items", stringSchema())
        put("maxItems", MAX_ALLOWED_SITES)
    },
    "touch_home" to boolSchema(),
)

private val componentSchemas: Map<String, JsonElement> = buildMap {
    put(
        "Asset",
        objectSchema(
            listOf(
                "asset_id" to stringSchema(),
                "name" to stringSchema(),
                "uri" to stringSchema(),
                "start_date" to stringSchema(),
                "end_date" to stringSchema(),
                "duration" to intSchema(),
                "mimetype" to stringSchema(),
                "is_enabled" to boolSchema(),
                "nocache" to boolSchema(),
                "play_order" to intSchema(),
                "skip_asset_check" to boolSchema(),
                "skip_ssl_verify" to boolSchema(),
                "is_active" to boolSchema(),
                "is_processing" to boolSchema(),
                "play_days" to buildJsonObject {
                    put("type", "array")
                    put("items", intSchema())
                },
                "play_time_from" to stringSchema(),
                "play_time_to" to stringSchema(),
                "is_reachable" to boolSchema(),
                "last_reachability_check" to stringSchema(),
                "metadata" to buildJsonObject { put("type", "object") },
                "refresh_interval_s" to intSchema(),
                "custom_headers" to buildJsonObject {
                    put("type", "object")
                    put("additionalProperties", stringSchema())
                },
            ) + touchProperties,
        )
    )
    put(
        "AssetCreate",
        objectSchema(
            listOf(
                "name" to stringSchema(),
                "uri" to stringSchema(),
                "ext" to stringSchema(),
                "start_date" to stringSchema(),
                "end_date" to stringSchema(),
                "duration" to intSchema(),
                "mimetype" to stringSchema(),
                "is_enabled" to boolSchema(),
                "nocache" to boolSchema(),
                "play_order" to intSchema(),
                "skip_asset_check" to boolSchema(),
                "skip_ssl_verify" to boolSchema(),
                "play_days" to buildJsonObject {
                    put("type", "array")
                    put("items", intSchema())
                },
                "play_time_from" to stringSchema(),
                "play_time_to" to stringSchema(),
                "refresh_interval_s" to intSchema(),
                "custom_headers" to buildJsonObject {
                    put("type", "object")
                    put("additionalProperties", stringSchema())
                },
            ) + touchProperties,
        )
    )
    put(
        "AssetUpdate",
        objectSchema(
            listOf(
                "name" to stringSchema(),
                "start_date" to stringSchema(),
                "end_date" to stringSchema(),
                "duration" to intSchema(),
                "is_enabled" to boolSchema(),
                "nocache" to boolSchema(),
                "play_order" to intSchema(),
                "skip_asset_check" to boolSchema(),
                "skip_ssl_verify" to boolSchema(),
                "play_days" to buildJsonObject {
                    put("type", "array")
                    put("items", intSchema())
                },
                "play_time_from" to stringSchema(),
                "play_time_to" to stringSchema(),
                "refresh_interval_s" to intSchema(),
                "custom_headers" to buildJsonObject {
                    put("type", "object")
                    put("additionalProperties", stringSchema())
                },
            ) + touchProperties,
        )
    )
    put("AssetOrder", objectSchema("ids" to stringSchema()))
    put(
        "AssetContent",
        objectSchema(
            "type" to stringSchema(),
            "url" to stringSchema(),
            "filename" to stringSchema(),
            "mimetype" to stringSchema(),
            "content" to stringSchema(),
        )
    )
    put(
        "FileAsset",
        objectSchema(
            "uri" to stringSchema(),
            "ext" to stringSchema(),
            "upload_id" to stringSchema(),
        )
    )
    put(
        "DeviceSettings",
        objectSchema(
            "player_name" to stringSchema(),
            "audio_output" to stringSchema(),
            "default_duration" to intSchema(),
            "default_streaming_duration" to intSchema(),
            "date_format" to stringSchema(),
            "timezone" to stringSchema(),
            "auth_backend" to stringSchema(),
            "show_splash" to boolSchema(),
            "default_assets" to boolSchema(),
            "shuffle_playlist" to boolSchema(),
            "skip_deactivated_asset" to boolSchema(),
            "use_24_hour_clock" to boolSchema(),
            "debug_logging" to boolSchema(),
            "prefer_dark_mode" to boolSchema(),
            "verify_ssl" to boolSchema(),
            "screen_rotation" to intSchema(),
            "username" to stringSchema(),
            "display_power_schedule_enabled" to boolSchema(),
            "display_power_on_time" to stringSchema(),
            "display_power_off_time" to stringSchema(),
            "display_power_days" to stringSchema(),
            "stay_on_top_interval" to intSchema(),
            "analytics_opt_out" to boolSchema(),
            // gapless's player settings (PlayerSettings)
            "video_surface_view" to boolSchema(),
            "video_surface_control_layers" to boolSchema(),
            "video_reuse_decoder" to boolSchema(),
            "video_play_beyond_decoder_capabilities" to boolSchema(),
            "video_decoder_fallback" to boolSchema(),
            "video_stall_timeout_ms" to intSchema(),
            "video_target_buffer_bytes" to intSchema(),
            "video_min_buffer_ms" to intSchema(),
            "video_max_buffer_ms" to intSchema(),
            "video_buffer_for_playback_ms" to intSchema(),
            "video_buffer_for_playback_after_rebuffer_ms" to intSchema(),
            "max_video_decoders" to nullableIntSchema(),
            "max_large_video_decoders" to nullableIntSchema(),
            "web_user_agent" to stringSchema(),
            "web_allow_third_party_cookies" to boolSchema(),
            "web_mixed_content_mode" to buildJsonObject {
                put("type", "string")
                put("enum", JsonArray(PlayerSettings.MIXED_CONTENT_MODES.keys.map(::JsonPrimitive)))
            },
            "web_kill_hung_renderer" to boolSchema(),
            "web_chrome_debugging" to boolSchema(),
            "ready_timeout_ms" to intSchema(),
        )
    )
    put("Message", objectSchema("message" to stringSchema()))
    put(
        "Management",
        objectSchema(
            "state" to stringSchema(),
            "managed" to boolSchema(),
            "controller_name" to stringSchema(),
            "controller_url" to stringSchema(),
            "check_code" to stringSchema(),
            "screen_fingerprint" to stringSchema(),
            "port" to intSchema(),
        )
    )
    put(
        "AuthStatus",
        objectSchema("enabled" to boolSchema(), "authenticated" to boolSchema(), "username" to stringSchema())
    )
    put("Login", objectSchema("username" to stringSchema(), "password" to stringSchema()))
    put("ManagementJoin", objectSchema("join_info" to stringSchema(), "screen_host" to stringSchema()))
    put(
        "Info",
        objectSchema(
            "viewlog" to stringSchema(),
            "loadavg" to numberSchema(),
            "free_space" to stringSchema(),
            "display_power" to stringSchema(),
            "anthias_version" to stringSchema(),
            "device_model" to stringSchema(),
            "uptime" to buildJsonObject { put("type", "object") },
            "memory" to buildJsonObject { put("type", "object") },
            "under_voltage" to buildJsonObject { put("type", "object") },
            "storage" to buildJsonObject { put("type", "object") },
            "up_to_date" to boolSchema(),
            "ip_addresses" to buildJsonObject {
                put("type", "array")
                put("items", stringSchema())
            },
            "mac_address" to stringSchema(),
            "host_user" to stringSchema(),
            "time" to buildJsonObject { put("type", "object") },
            "android" to ref("DeviceInfo"),
        )
    )
    put(
        "DeviceInfo",
        objectSchema(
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
        )
    )
    put(
        "PlaybackError",
        objectSchema(
            "id" to numberSchema(),
            "assetId" to stringSchema(),
            "assetName" to stringSchema(),
            "errorMessage" to stringSchema(),
            "timestamp" to stringSchema(),
        )
    )
    put(
        "UpdateCheck",
        objectSchema(
            "current_version" to stringSchema(),
            "latest_version" to stringSchema(),
            "last_checked_ms" to numberSchema(),
            "update_available" to boolSchema(),
        )
    )
    put(
        "Error",
        objectSchema(
            "error" to stringSchema(),
            "detail" to stringSchema(),
        )
    )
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
            info = OpenApiInfo(title = "Anthias Android API", version = "v2"),
            paths = paths,
            components = Components(schemas = componentSchemas),
        )
        call.respond(spec)
    }
}
