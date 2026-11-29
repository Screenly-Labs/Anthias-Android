package io.screenly.anthias.android.backend.services

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import io.screenly.anthias.BuildConfig
import io.screenly.anthias.android.backend.server.SERVER_PORT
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
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.roundToLong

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
        put("android", Json.encodeToJsonElement(deviceInfoService.getDeviceInfo()))
    }

    /** The fields a managed screen also reports to its controller. */
    fun health(): Map<String, JsonElement> {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mem = ActivityManager.MemoryInfo().also(am::getMemoryInfo)
        val uptimeS = SystemClock.elapsedRealtime() / 1000
        val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return mapOf(
            "loadavg" to (loadAvg15()?.let(::JsonPrimitive) ?: JsonNull),
            "free_space" to JsonPrimitive(fileSizeFormat(StatFs(File(assetDir).path).availableBytes)),
            "display_power" to JsonPrimitive(if (power.isInteractive) "on" else "off"),
            "anthias_version" to JsonPrimitive("${BuildConfig.VERSION_NAME}@android"),
            "device_model" to JsonPrimitive("${Build.MANUFACTURER} ${Build.MODEL}".trim()),
            "uptime" to buildJsonObject {
                put("days", uptimeS / 86_400)
                put("hours", ((uptimeS % 86_400) / 3600.0 * 100).roundToLong() / 100.0)
            },
            "memory" to buildJsonObject {
                put("total", mem.totalMem shr 20)
                put("used", (mem.totalMem - mem.availMem) shr 20)
                put("free", mem.availMem shr 20)
                put("shared", 0)
                put("buff", 0)
                put("cache", 0)
                put("available", mem.availMem shr 20)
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
            val kb = 1024.0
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

        fun utcOffset(now: ZonedDateTime): String {
            val total = now.offset.totalSeconds
            if (total == 0) return "UTC+00:00"
            val sign = if (total < 0) '-' else '+'
            val abs = kotlin.math.abs(total)
            return "UTC$sign%02d:%02d".format(abs / 3600, (abs % 3600) / 60)
        }
    }
}
