package io.screenly.anthias.android.backend.models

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

/** "No end date": 9999-12-31T23:59:59Z (milliseconds; database version 1 to 2 only). */
const val FOREVER_MS = 253_402_300_799_000L

/** "No end date": 9999-12-31T23:59:59Z, in microseconds like the stored dates. */
const val FOREVER_US = FOREVER_MS * 1000

/**
 * Asset dates are kept in epoch **microseconds**, as Anthias (Django) keeps
 * them. A controller compares the dates a screen returns with its own to
 * the microsecond, so rounding to milliseconds made every publish re-send
 * assets created in the Anthias UI.
 */
fun Instant.toEpochMicros(): Long = Math.addExact(Math.multiplyExact(epochSecond, 1_000_000L), (nano / 1000).toLong())

fun instantOfMicros(micros: Long): Instant =
    Instant.ofEpochSecond(Math.floorDiv(micros, 1_000_000L), Math.floorMod(micros, 1_000_000L) * 1000)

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
    val nowUs = now.toEpochMicros()
    if (!isEnabled || nowUs <= startDate || nowUs >= endDate) return false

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
 * The stream type to tell the player, or null to let it work the format
 * out itself (it recognises files, `.m3u8`, `.mpd`, `.ism` and `rtsp://`).
 * Only an explicitly chosen stream type is passed on, for a stream whose
 * URL doesn't show what it is.
 */
fun AssetEntity.streamMimeType(): String? = mimetype.takeIf { it in STREAM_MIME_TYPES }

val STREAM_MIME_TYPES = setOf(
    "application/x-mpegURL",
    "application/vnd.apple.mpegurl",
    "application/dash+xml",
    "application/vnd.ms-sstr+xml",
    "application/x-rtsp",
)
