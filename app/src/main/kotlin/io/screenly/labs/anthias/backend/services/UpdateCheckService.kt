package io.screenly.labs.anthias.backend.services

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import io.screenly.labs.anthias.backend.dto.UpdateCheckResponse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private const val TAG = "UpdateCheckService"
private const val GITHUB_API_URL = "https://api.github.com/repos/Screenly-Labs/Anthias-Android/releases/latest"
private const val TIMEOUT_MS = 10_000
private const val DAILY_INTERVAL_MS = 24L * 60 * 60 * 1_000
private const val MAX_RETRIES = 5
private const val INITIAL_RETRY_MS = 60_000L
private const val MAX_RETRY_INTERVAL_MS = 60L * 60 * 1_000

private const val PREFS_NAME = "anthias_updates"
private const val PREF_LATEST_VERSION = "latest_version"
private const val PREF_LAST_CHECKED_MS = "last_checked_ms"

class UpdateCheckService(private val context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun startPeriodicChecks(scope: CoroutineScope) {
        scope.launch {
            while (isActive) {
                checkWithBackoff()
                delay(DAILY_INTERVAL_MS)
            }
        }
    }

    fun getUpdateStatus(): UpdateCheckResponse {
        val currentVersion = getCurrentVersion()
        val latestVersion = prefs.getString(PREF_LATEST_VERSION, null)
        val lastCheckedMs = prefs.getLong(PREF_LAST_CHECKED_MS, 0L).takeIf { it > 0L }
        val updateAvailable = latestVersion != null && isNewerVersion(latestVersion, currentVersion)

        return UpdateCheckResponse(
            currentVersion = currentVersion,
            latestVersion = latestVersion,
            lastCheckedMs = lastCheckedMs,
            updateAvailable = updateAvailable,
        )
    }

    private suspend fun checkWithBackoff() {
        var retryDelayMs = INITIAL_RETRY_MS
        repeat(MAX_RETRIES) { attempt ->
            if (checkForUpdate()) return
            if (attempt < MAX_RETRIES - 1) {
                Log.d(TAG, "Attempt ${attempt + 1} failed, retrying in ${retryDelayMs / 1000}s")
                delay(retryDelayMs)
                retryDelayMs = minOf(retryDelayMs * 2, MAX_RETRY_INTERVAL_MS)
            } else {
                Log.d(TAG, "All $MAX_RETRIES attempts failed, waiting 24h")
            }
        }
    }

    private suspend fun checkForUpdate(): Boolean {
        val latestVersion = withContext(Dispatchers.IO) { fetchLatestVersion() } ?: return false

        prefs.edit {
            putString(PREF_LATEST_VERSION, latestVersion)
            putLong(PREF_LAST_CHECKED_MS, System.currentTimeMillis())
        }
        return true
    }

    private fun fetchLatestVersion(): String? {
        return try {
            val conn = URL(GITHUB_API_URL).openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS

            if (conn.responseCode != 200) {
                Log.w(TAG, "GitHub API returned ${conn.responseCode}")
                conn.disconnect()
                return null
            }

            val body = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
            conn.disconnect()

            JSONObject(body).getString("tag_name").trimStart('v')
        } catch (e: Exception) {
            Log.w(TAG, "Failed to fetch latest release: $e")
            null
        }
    }

    private fun getCurrentVersion(): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "unknown"
    } catch (e: Exception) {
        "unknown"
    }

    private fun isNewerVersion(latest: String, current: String): Boolean = try {
        val latestParts = latest.split(".").map { it.toInt() }
        val currentParts = current.split(".").map { it.toInt() }
        for (i in 0 until maxOf(latestParts.size, currentParts.size)) {
            val l = latestParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (l > c) return true
            if (l < c) return false
        }
        false
    } catch (e: Exception) {
        false
    }
}
