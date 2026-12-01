package io.screenly.labs.anthias.backend.services

import android.content.Context
import android.hardware.input.InputManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.InputDevice
import io.screenly.labs.anthias.backend.database.AssetDao
import io.screenly.labs.anthias.backend.database.DeviceSettingsDao
import io.screenly.labs.anthias.backend.models.isInteractive
import io.screenly.labs.anthias.backend.models.isWebPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom

private const val TAG = "TelemetryService"

private const val ANALYTICS_MEASURE_ID = "G-S3VX8HTPK7"

// nosemgrep: generic.secrets.gitleaks.generic-api-key — GA4 Measurement Protocol secret; it ships in every APK and can only send events
private const val ANALYTICS_API_SECRET = "G8NcBpRIS9qBsOj3ODK8gw"
private const val ANALYTICS_URL = "https://www.google-analytics.com/mp/collect"
private const val ANALYTICS_TIMEOUT_MS = 5_000

private const val PREFS_NAME = "anthias_telemetry"
private const val PREF_DEVICE_ID = "device_id"
private const val PREF_LAST_SENT = "last_sent_ms"
private const val DEVICE_ID_LENGTH = 15
private const val COOLDOWN_MS = 24L * 60 * 60 * 1_000
private const val CHECK_INTERVAL_MS = 60L * 60 * 1_000 // check every hour

private val DEVICE_ID_CHARS = ('a'..'z') + ('0'..'9')

class TelemetryService(
    private val context: Context,
    private val dao: AssetDao,
    private val settingsDao: DeviceSettingsDao,
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun startPeriodicTelemetry(scope: CoroutineScope) {
        scope.launch {
            while (isActive) {
                sendTelemetry()
                delay(CHECK_INTERVAL_MS)
            }
        }
    }

    private suspend fun sendTelemetry() {
        if (UsageStatistics.isOptedOut(context) || isOnCooldown()) return

        val touch = TouchStats.snapshot(context)
        val payload = buildPayload(touch)

        val sent = withContext(Dispatchers.IO) {
            postPayload(payload)
        }

        if (sent) {
            prefs.edit().putLong(PREF_LAST_SENT, System.currentTimeMillis()).apply()
            TouchStats.consume(context, touch)
        }
    }

    private fun isOnCooldown(): Boolean {
        val lastSent = prefs.getLong(PREF_LAST_SENT, 0L)
        return System.currentTimeMillis() - lastSent < COOLDOWN_MS
    }

    private fun getDeviceId(): String {
        val androidId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        if (!androidId.isNullOrBlank() && androidId != "9774d56d682e549c") return androidId

        prefs.getString(PREF_DEVICE_ID, null)?.let { return it }
        val rng = SecureRandom()
        val id = (1..DEVICE_ID_LENGTH)
            .map { DEVICE_ID_CHARS[rng.nextInt(DEVICE_ID_CHARS.size)] }
            .joinToString("")
        prefs.edit().putString(PREF_DEVICE_ID, id).apply()
        return id
    }

    private suspend fun buildPayload(touch: Map<String, Long>): JSONObject {
        val settings = settingsDao.getSettings()
        val assetCounts = getAssetCounts()
        val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        val versionName = packageInfo.versionName ?: "unknown"
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            packageInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            packageInfo.versionCode.toLong()
        }

        val params = JSONObject().apply {
            put("version_name", versionName)
            put("version_code", versionCode)
            put("device_manufacturer", Build.MANUFACTURER)
            put("device_model", Build.MODEL)
            put("android_version", Build.VERSION.RELEASE)
            put("android_sdk", Build.VERSION.SDK_INT)
            put("screen_rotation", settings?.screenRotation ?: 0)
            put("shuffle_playlist", settings?.shufflePlaylist ?: false)
            put("asset_count", assetCounts["asset_count"])
            put("asset_image_count", assetCounts["asset_image_count"])
            put("asset_video_count", assetCounts["asset_video_count"])
            put("asset_webpage_count", assetCounts["asset_webpage_count"])
            touchSetup().forEach { (k, v) -> put(k, v) }
        }
        val events = JSONArray().put(
            JSONObject().apply {
                put("name", "device_active")
                put("params", params)
            }
        )
        TouchStats.activityParams(touch)?.let { activity ->
            events.put(
                JSONObject().apply {
                    put("name", "touch_activity")
                    put("params", JSONObject(activity))
                }
            )
        }

        return JSONObject().apply {
            put("client_id", getDeviceId())
            put("events", events)
        }
    }

    /** Whether touch is set up on this screen, as Anthias reports it on `device_active`. */
    private suspend fun touchSetup(): Map<String, Any> {
        val assets = try {
            dao.getAll().filter { it.isEnabled }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, "asset query failed: $e")
            emptyList()
        }
        val inputManager = context.getSystemService(InputManager::class.java)
        val touchscreen = inputManager?.inputDeviceIds?.any { id ->
            val device = inputManager.getInputDevice(id)
            device != null && !device.isVirtual && device.supportsSource(InputDevice.SOURCE_TOUCHSCREEN)
        } == true
        return mapOf(
            "asset_interactive_count" to assets.count { it.isWebPage && it.isInteractive },
            "touchscreen_attached" to touchscreen,
            "touch_home_set" to assets.any { it.touchHome },
        )
    }

    private suspend fun getAssetCounts(): Map<String, Int> {
        val mimetypes = try {
            dao.getEnabledMimetypes()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, "asset mimetype query failed: $e")
            emptyList()
        }

        var imageCount = 0
        var videoCount = 0
        var webpageCount = 0

        for (mime in mimetypes) {
            when {
                mime.startsWith("image/") -> imageCount++
                mime.startsWith("video/") -> videoCount++
                else -> webpageCount++
            }
        }

        return mapOf(
            "asset_count" to mimetypes.size,
            "asset_image_count" to imageCount,
            "asset_video_count" to videoCount,
            "asset_webpage_count" to webpageCount,
        )
    }

    private fun postPayload(payload: JSONObject): Boolean {
        return try {
            val url = URL("$ANALYTICS_URL?measurement_id=$ANALYTICS_MEASURE_ID&api_secret=$ANALYTICS_API_SECRET")
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.setRequestProperty("Content-Type", "application/json")
            conn.connectTimeout = ANALYTICS_TIMEOUT_MS
            conn.readTimeout = ANALYTICS_TIMEOUT_MS
            conn.doOutput = true

            conn.outputStream.use { it.write(payload.toString().toByteArray()) }
            conn.responseCode // trigger the request
            conn.disconnect()
            true
        } catch (e: Exception) {
            Log.d(TAG, "Telemetry POST failed: $e")
            false
        }
    }
}
