package io.screenly.labs.anthias.backend.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class DeviceInfoResponse(
    // Uptime
    @SerialName("device_uptime_s") val deviceUptimeS: Long,
    @SerialName("app_uptime_s") val appUptimeS: Long,

    // Device identity
    @SerialName("device_manufacturer") val deviceManufacturer: String,
    @SerialName("device_model") val deviceModel: String,
    @SerialName("android_version") val androidVersion: String,
    @SerialName("android_sdk") val androidSdk: Int,

    // Chipset
    val hardware: String,
    val board: String,
    @SerialName("soc_manufacturer") val socManufacturer: String?,
    @SerialName("soc_model") val socModel: String?,

    // GPU
    @SerialName("gpu_vendor") val gpuVendor: String,
    @SerialName("gpu_renderer") val gpuRenderer: String?,

    // Memory (bytes)
    @SerialName("ram_usage") val ramUsage: Long,
    @SerialName("ram_total") val ramTotal: Long,

    // Storage (bytes)
    @SerialName("storage_free") val storageFree: Long,
    @SerialName("storage_total") val storageTotal: Long,

    // Display
    @SerialName("can_draw_overlays") val canDrawOverlays: Boolean,
    @SerialName("screen_width") val screenWidth: Int,
    @SerialName("screen_height") val screenHeight: Int,
    @SerialName("physical_width") val physicalWidth: Int,
    @SerialName("physical_height") val physicalHeight: Int,
    @SerialName("density_dpi") val densityDpi: Int,

    // Touch input
    /** A touchscreen in direct mode: taps reach interactive pages. */
    val touchscreen: Boolean,
    /** Touch panels Android runs as a touchpad: taps only move a hidden cursor (see README.md). */
    @SerialName("touch_panels_in_pointer_mode") val touchPanelsInPointerMode: List<String>,

    // App Status
    @SerialName("is_foreground") val isForeground: Boolean,
    @SerialName("is_main_activity_on_top") val isMainActivityOnTop: Boolean,
)
