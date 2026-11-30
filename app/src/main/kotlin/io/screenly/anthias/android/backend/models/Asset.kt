package io.screenly.anthias.android.backend.models

import android.webkit.MimeTypeMap
import io.screenly.anthias.android.backend.database.AssetEntity
import io.screenly.anthias.android.backend.validation.RequestValidators
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/** "No end date": 9999-12-31T23:59:59Z. */
const val FOREVER_MS = 253_402_300_799_000L

/** Same caps as Anthias (`app/models.py`). */
const val DURATION_S_MAX = 365L * 24 * 60 * 60
const val REFRESH_INTERVAL_S_MAX = 86_400
const val MAX_ASSET_HEADERS = 20

/** ISO weekdays, 1 (Monday) to 7 (Sunday), as Anthias stores them in `play_days`. */
val ISO_DAYS: IntRange = DayOfWeek.MONDAY.value..DayOfWeek.SUNDAY.value
val ALL_DAYS: List<Int> = ISO_DAYS.toList()

const val MILLIS_PER_SECOND = 1000L

private val TIME_OF_DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

private val json = Json { ignoreUnknownKeys = true }

/** Accepts `HH:MM` or `HH:MM:SS[.ffffff]`; returns `HH:MM:SS`, or null if malformed. */
fun normalizeTime(value: String): String? = try {
    LocalTime.parse(value.trim()).format(TIME_OF_DAY)
} catch (_: DateTimeParseException) {
    null
}

fun AssetEntity.playDaysList(): List<Int> = runCatching {
    json.parseToJsonElement(playDays).jsonArray.map { it.jsonPrimitive.int }
}.getOrNull()?.filter { it in ISO_DAYS }?.distinct()?.sorted()?.takeIf { it.isNotEmpty() } ?: ALL_DAYS

fun AssetEntity.metadataObject(): JsonObject =
    runCatching { json.parseToJsonElement(metadata).jsonObject }.getOrNull() ?: JsonObject(emptyMap())

fun AssetEntity.refreshIntervalS(): Int =
    (metadataObject()["refresh_interval_s"] as? JsonPrimitive)?.intOrNull
        ?.coerceIn(0, REFRESH_INTERVAL_S_MAX) ?: 0

fun AssetEntity.customHeaders(): Map<String, String> {
    val headers = metadataObject()["headers"] as? JsonObject ?: return emptyMap()
    return headers.mapNotNull { (k, v) ->
        val value = (v as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull ?: return@mapNotNull null
        if (RequestValidators.isValidHeaderName(k) && RequestValidators.isValidHeaderValue(value)) k to value else null
    }.toMap()
}

fun AssetEntity.mediaWidth(): Int? = (metadataObject()["width"] as? JsonPrimitive)?.longOrNull?.toInt()
fun AssetEntity.mediaHeight(): Int? = (metadataObject()["height"] as? JsonPrimitive)?.longOrNull?.toInt()

val AssetEntity.isVideo: Boolean get() = "video" in mimetype
val AssetEntity.isLocalFile: Boolean get() = uri.startsWith("/")

/**
 * Anthias's `Asset.is_active`: enabled, strictly inside its date range, and
 * inside its day / time-of-day window in local time. An overnight window
 * (from > to) belongs to the day it starts on.
 */
fun AssetEntity.isActive(now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): Boolean {
    val nowMs = now.toEpochMilli()
    if (!isEnabled || nowMs <= startDate || nowMs >= endDate) return false

    val local = ZonedDateTime.ofInstant(now, zone)
    val weekday = local.dayOfWeek.value
    val days = playDaysList()
    val from = playTimeFrom?.let(::normalizeTime)?.let(LocalTime::parse)
    val to = playTimeTo?.let(::normalizeTime)?.let(LocalTime::parse)
    val time = local.toLocalTime()
    return when {
        from == null || to == null -> weekday in days
        from <= to -> weekday in days && time >= from && time < to
        time >= from -> weekday in days
        // After midnight in an overnight window: it belongs to the day before.
        time < to -> local.dayOfWeek.minus(1).value in days
        else -> false
    }
}

/**
 * The MIME type the player needs. Anthias stores a coarse type, so the
 * protocol of a stream comes from its URI and the container of a file
 * from its extension (via Android's own MIME table).
 */
fun AssetEntity.playbackMimeType(): String {
    if ('/' in mimetype) return mimetype // explicit MIME (stream type picked in the UI)
    val lowerUri = uri.lowercase()
    val path = lowerUri.substringBefore('?').substringBefore('#')
    val ext = path.substringAfterLast('.', "")
    fun fromExt(prefix: String) = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        ?.takeIf { it.startsWith(prefix) } ?: "$prefix*"
    return when (mimetype) {
        "image" -> fromExt("image/")
        "webpage" -> "text/html"
        "video", "streaming" -> when {
            lowerUri.startsWith("rtsp://") || lowerUri.startsWith("rtsps://") -> "application/x-rtsp"
            ext == "m3u8" -> "application/x-mpegURL"
            ext == "mpd" -> "application/dash+xml"
            path.endsWith("/manifest") || ext == "ism" || ext == "isml" -> "application/vnd.ms-sstr+xml"
            else -> fromExt("video/")
        }
        else -> if ("video" in mimetype) fromExt("video/") else "text/html"
    }
}
