package io.screenly.labs.anthias.backend.services

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import android.provider.Settings
import io.screenly.labs.anthias.AnthiasApplication
import io.screenly.labs.anthias.BuildConfig
import io.screenly.labs.anthias.backend.management.M2MPort
import io.screenly.labs.anthias.backend.server.SERVER_PORT
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Anthias `GET /api/v2/info`, from Android's own system services. The
 * Raspberry Pi sensors (under-voltage, SD-card health) report
 * `supported: false`, as Anthias does on hardware without them. The
 * Android details the web UI shows are under `android`.
 */
class InfoService(
    private val context: Context,
    private val assetDir: String,
    private val deviceInfoService: DeviceInfoService,
    private val updateCheckService: UpdateCheckService,
) {

    /** The multi-screen management port (8443 unless another app held it); set by the server. */
    var managementPort: () -> Int = { M2MPort.DEFAULT }

    fun info(): JsonObject = buildJsonObject {
        put("viewlog", "Not yet implemented")
        health().forEach { (k, v) -> put(k, v) }
        put("up_to_date", !updateCheckService.getUpdateStatus().updateAvailable)
        put("ip_addresses", buildJsonArray { ipAddresses().forEach { add(JsonPrimitive("http://$it:$SERVER_PORT")) } })
        put("mac_address", JsonNull)
        put("host_user", JsonNull)
        val now = ZonedDateTime.now().truncatedTo(ChronoUnit.SECONDS)
        putJsonObject("time") {
            put("iso", now.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME))
            put("timezone", ZoneId.systemDefault().id)
            put("offset", utcOffset(now))
        }
        put("management_port", managementPort())
        put("android", Json.encodeToJsonElement(deviceInfoService.getDeviceInfo()))
    }

    /** The fields a managed screen also reports to its controller. */
    fun health(): Map<String, JsonElement> {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mem = ActivityManager.MemoryInfo().also(am::getMemoryInfo)
        val uptime = Duration.ofMillis(SystemClock.elapsedRealtime())
        val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return mapOf(
            "loadavg" to (loadAvg15()?.let(::JsonPrimitive) ?: JsonNull),
            "free_space" to JsonPrimitive(fileSizeFormat(StatFs(File(assetDir).path).availableBytes)),
            "display_power" to JsonPrimitive(if (power.isInteractive) "on" else "off"),
            "anthias_version" to JsonPrimitive("${BuildConfig.VERSION_NAME}@android"),
            "device_model" to JsonPrimitive("${Build.MANUFACTURER} ${Build.MODEL}".trim()),
            // Online but not showing anything: the player is behind another app, and may have no way back
            "is_foreground" to JsonPrimitive(AnthiasApplication.isForeground),
            "can_draw_overlays" to JsonPrimitive(Settings.canDrawOverlays(context)),
            "uptime" to buildJsonObject {
                put("days", uptime.toDays())
                // The hours past the last whole day, to two decimals
                val hours = uptime.minusDays(uptime.toDays()).toMinutes() / MINUTES_PER_HOUR
                put("hours", "%.2f".format(Locale.ROOT, hours).toDouble())
            },
            "memory" to buildJsonObject {
                put("total", mem.totalMem.toMiB())
                put("used", (mem.totalMem - mem.availMem).toMiB())
                put("free", mem.availMem.toMiB())
                put("shared", 0)
                put("buff", 0)
                put("cache", 0)
                put("available", mem.availMem.toMiB())
                put("low_ram", am.isLowRamDevice)
            },
            "under_voltage" to buildJsonObject {
                put("supported", false)
                put("active", false)
                put("seen_since_boot", false)
                put("first_seen", JsonNull)
                put("last_seen", JsonNull)
                put("count", 0)
            },
            "storage" to buildJsonObject {
                put("supported", false)
                put("status", "unknown")
            },
        )
    }

    /** The warnings a controller shows (`controller/health.py problems`): low disk and low memory. */
    fun warnings(): Set<String> = buildSet {
        if (StatFs(File(assetDir).path).availableBytes < LOW_DISK_BYTES) add("low_disk")
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mem = ActivityManager.MemoryInfo().also(am::getMemoryInfo)
        if (mem.availMem < LOW_MEMORY_BYTES) add("low_memory")
    }

    /** Apps can't read /proc/loadavg on most Android versions; null then. */
    private fun loadAvg15(): Double? = runCatching {
        File("/proc/loadavg").readText().trim().split(' ')[2].toDouble()
    }.getOrNull()

    private fun ipAddresses(): List<String> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .mapNotNull { it.hostAddress }
    }.getOrDefault(emptyList())

    companion object {
        /** Django's `filesizeformat` (1024-based, one decimal, no-break space), which the controller parses. */
        fun fileSizeFormat(bytes: Long): String {
            val nbsp = ' '
            val kb = BYTES_PER_KIB
            val units = listOf("KB", "MB", "GB", "TB", "PB")
            if (bytes < kb) return "$bytes${nbsp}bytes"
            var value = bytes / kb
            var unit = 0
            while (value >= kb && unit < units.lastIndex) {
                value /= kb
                unit++
            }
            return String.format(java.util.Locale.ROOT, "%.1f", value) + nbsp + units[unit]
        }

        /** `UTC+05:30`; ZoneOffset.id is `Z` for UTC itself. */
        fun utcOffset(now: ZonedDateTime): String =
            "UTC" + if (now.offset.totalSeconds == 0) "+00:00" else now.offset.id

        private const val BYTES_PER_KIB = 1024.0
        private const val LOW_DISK_BYTES = 1L shl 30 // 1 GiB
        private const val LOW_MEMORY_BYTES = 64L shl 20 // 64 MiB
        private const val MINUTES_PER_HOUR = 60.0
        private const val MIB_SHIFT = 20

        private fun Long.toMiB(): Long = this shr MIB_SHIFT
    }
}
