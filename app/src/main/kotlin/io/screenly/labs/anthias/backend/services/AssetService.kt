package io.screenly.labs.anthias.backend.services

import io.screenly.labs.anthias.backend.database.AssetDao
import io.screenly.labs.anthias.backend.database.AssetEntity
import io.screenly.labs.anthias.backend.database.PlaybackErrorDao
import io.screenly.labs.anthias.backend.dto.AssetV2
import io.screenly.labs.anthias.backend.dto.PlaybackErrorResponse
import io.screenly.labs.anthias.backend.models.ALL_DAYS
import io.screenly.labs.anthias.backend.models.DURATION_S_MAX
import io.screenly.labs.anthias.backend.models.ISO_DAYS
import io.screenly.labs.anthias.backend.models.MAX_ASSET_HEADERS
import io.screenly.labs.anthias.backend.models.MILLIS_PER_SECOND
import io.screenly.labs.anthias.backend.models.REFRESH_INTERVAL_S_MAX
import io.screenly.labs.anthias.backend.models.TOUCH_HOME_ERROR
import io.screenly.labs.anthias.backend.models.allowedSites
import io.screenly.labs.anthias.backend.models.canBeTouchHome
import io.screenly.labs.anthias.backend.models.clampIdleTimeout
import io.screenly.labs.anthias.backend.models.customHeaders
import io.screenly.labs.anthias.backend.models.foldTouchFields
import io.screenly.labs.anthias.backend.models.idleTimeoutS
import io.screenly.labs.anthias.backend.models.instantOfMicros
import io.screenly.labs.anthias.backend.models.isActive
import io.screenly.labs.anthias.backend.models.isInteractive
import io.screenly.labs.anthias.backend.models.isInteractiveValue
import io.screenly.labs.anthias.backend.models.isLocalFile
import io.screenly.labs.anthias.backend.models.isVideo
import io.screenly.labs.anthias.backend.models.metadataObject
import io.screenly.labs.anthias.backend.models.normalizeAllowedSites
import io.screenly.labs.anthias.backend.models.normalizeTime
import io.screenly.labs.anthias.backend.models.playDaysList
import io.screenly.labs.anthias.backend.models.refreshIntervalS
import io.screenly.labs.anthias.backend.validation.ApiError
import io.screenly.labs.anthias.backend.validation.JsonFields
import io.screenly.labs.anthias.backend.validation.RequestValidators
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import java.io.File
import java.time.Instant
import java.util.UUID
import kotlin.math.roundToLong

/**
 * The asset half of Anthias's `/api/v2`, with the same rules as
 * `CreateAssetSerializerV2` / `UpdateAssetSerializerV2`, so the Anthias
 * web UI and a multi-screen controller can manage this device unchanged.
 */
private const val TIME_FORMAT_ERROR =
    "Time has wrong format. Use one of these formats instead: hh:mm[:ss[.uuuuuu]]."

class AssetService(
    private val dao: AssetDao,
    private val errorDao: PlaybackErrorDao,
    private val thumbnailService: ThumbnailService,
    private val assetDir: String,
) {

    suspend fun listAssets(): List<AssetV2> {
        val now = Instant.now()
        return dao.getAll().map { it.toV2(now) }
    }

    suspend fun getAsset(id: String): AssetV2? = dao.getById(id)?.toV2()

    suspend fun getEntity(id: String): AssetEntity? = dao.getById(id)

    suspend fun createAsset(body: JsonObject): AssetV2 {
        val f = JsonFields(body)
        f.requireAll("name", "uri", "start_date", "end_date", "duration", "mimetype", "is_enabled")
        val name = f.string("name", required = true)!!.replace("&amp;", "&")
        val rawUri = f.string("uri", required = true)!!
        val startDate = f.dateTime("start_date", required = true)!!
        val endDate = f.dateTime("end_date", required = true)!!
        val duration = f.long("duration", required = true, min = 0, max = DURATION_S_MAX)!!
        val mimetype = f.string("mimetype", required = true)!!
        val isEnabled = f.boolean("is_enabled", required = true)!!
        val ext = f.string("ext", allowBlank = true).orEmpty()
        val playDays = parsePlayDays(f)
        val (timeFrom, timeTo) = parseTimeWindow(f, null)
        if (startDate > endDate) throw ApiError.field("end_date", "End date must not be before the start date.")

        if (mimetype == "youtube_asset") {
            throw ApiError.field("mimetype", "YouTube assets are not supported on Android.")
        }

        val id = UUID.randomUUID().toString().replace("-", "")
        val uri = storeUri(rawUri, ext, id)
        val metadata = buildMap<String, kotlinx.serialization.json.JsonElement> {
            parseRefreshInterval(f)?.let { put("refresh_interval_s", JsonPrimitive(it)) }
            parseHeaders(f)?.takeIf { it.isNotEmpty() }?.let { put("headers", it) }
        }.toMutableMap()
        foldTouchFields(f, metadata)
        val touchHome = touchHomeOnCreate(f, mimetype, metadata)
        val finalDuration = measure(uri, rawUri, mimetype, duration, metadata)

        val playOrder = f.long("play_order")?.toInt() ?: ((dao.getMaxOrder() ?: -1) + 1)

        val entity = AssetEntity(
            assetId = id,
            name = uniqueName(name),
            uri = uri,
            mimetype = mimetype,
            startDate = startDate,
            endDate = endDate,
            duration = finalDuration,
            isEnabled = isEnabled,
            nocache = f.boolean("nocache") ?: false,
            playOrder = playOrder,
            skipAssetCheck = f.boolean("skip_asset_check") ?: false,
            skipSslVerify = f.boolean("skip_ssl_verify") ?: false,
            isProcessing = f.boolean("is_processing") ?: false,
            playDays = (playDays ?: ALL_DAYS).joinToString(",", "[", "]"),
            playTimeFrom = timeFrom,
            playTimeTo = timeTo,
            metadata = JsonObject(metadata).toString(),
        )
        dao.insert(entity)
        if (touchHome) dao.setTouchHome(id, true)
        thumbnailService.generateThumbnailAsync(entity)
        return entity.copy(touchHome = touchHome).toV2()
    }

    /** `touch_home` on a new asset; only an interactive web page can have it. */
    private fun touchHomeOnCreate(f: JsonFields, mimetype: String, metadata: Map<String, JsonElement>): Boolean {
        val touchHome = f.boolean("touch_home") == true
        if (touchHome && ("web" !in mimetype || !isInteractiveValue(metadata["interactive"]))) {
            throw ApiError.field("touch_home", TOUCH_HOME_ERROR)
        }
        return touchHome
    }

    /** PUT (`partial = false`) and PATCH. The URI and type of an asset never change. */
    suspend fun updateAsset(id: String, body: JsonObject, partial: Boolean): AssetV2? {
        val existing = dao.getById(id) ?: return null
        val f = JsonFields(body)
        val required = !partial
        if (required) f.requireAll("name", "start_date", "end_date", "duration", "is_enabled")

        var updated = withSchedule(withOptionalFields(existing, f), f, required).copy(
            name = f.string("name", required = required) ?: existing.name,
            metadata = updatedMetadata(existing, f),
        )
        // Never written through the plain update: setTouchHome() clears the previous home first, and
        // an asset that stops being interactive stops being home too.
        val touchHome = f.boolean("touch_home")
        if (touchHome == true && !updated.canBeTouchHome) throw ApiError.field("touch_home", TOUCH_HOME_ERROR)
        val home = touchHome ?: (existing.touchHome && updated.canBeTouchHome)
        dao.update(updated)
        if (home || existing.touchHome) dao.setTouchHome(id, home)
        updated = updated.copy(touchHome = home)

        if (!existing.isEnabled && updated.isEnabled) errorDao.deleteByAssetId(id)
        if (existing.isEnabled && !updated.isEnabled) WebSocketService.broadcast("asset_disabled", id)
        return updated.toV2()
    }

    /** Deletes the asset and, like Anthias, its file when it lives in the asset directory. */
    suspend fun deleteAsset(id: String): Boolean {
        val existing = dao.getById(id) ?: return false
        dao.deleteById(id)
        if (existing.isLocalFile && RequestValidators.isFileInside(existing.uri, assetDir)) {
            withContext(Dispatchers.IO) { File(existing.uri).delete() }
        }
        thumbnailService.deleteThumbnail(id)
        errorDao.deleteByAssetId(id)
        return true
    }

    /** `ids` is one comma-separated string. Assets left out keep their position number. */
    suspend fun reorderAssets(idsCsv: String) {
        val ids = idsCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        dao.applyOrder(ids)
    }

    suspend fun getPlaybackErrors(): List<PlaybackErrorResponse> {
        val errors = errorDao.getAll()
        val names = errors.map { it.assetId }.distinct().associateWith { dao.getById(it)?.name }
        return errors.map { error ->
            PlaybackErrorResponse(
                id = error.id,
                assetId = error.assetId,
                assetName = names[error.assetId],
                errorMessage = error.errorMessage,
                timestamp = Instant.ofEpochMilli(error.timestamp).toString(),
            )
        }
    }

    /**
     * Escapes the URI as Anthias does. A local upload (from POST /file_asset) is renamed to
     * <asset_id><ext>; anything else must be a valid URL.
     */
    private fun storeUri(rawUri: String, ext: String, id: String): String {
        val uri = rawUri.replace("&amp;", "&")
            .replace("<", "&lt;").replace(">", "&gt;")
            .replace("'", "&apos;").replace("\"", "&quot;")
        if (uri.startsWith("/")) return storeUpload(uri, ext, id)
        if (!RequestValidators.isValidUrl(uri)) throw ApiError.field("uri", "Invalid URL. Failed to add asset.")
        return uri
    }

    private fun storeUpload(path: String, ext: String, id: String): String {
        if (!RequestValidators.isFileInside(path, assetDir)) {
            throw ApiError.field("uri", "Invalid file path. Failed to add asset.")
        }
        if (ext.isNotEmpty() && !RequestValidators.isValidExt(ext)) {
            throw ApiError.field("ext", "Invalid file extension.")
        }
        val target = File(assetDir, "$id$ext")
        if (!File(path).renameTo(target)) throw ApiError.error("Could not store the uploaded file.")
        return target.absolutePath
    }

    /**
     * The duration to store, adding the media size to [metadata]. Videos are measured on the
     * device, as in Anthias: the client sends 0.
     */
    private suspend fun measure(
        uri: String,
        rawUri: String,
        mimetype: String,
        duration: Long,
        metadata: MutableMap<String, kotlinx.serialization.json.JsonElement>,
    ): Long {
        if ("video" !in mimetype) {
            if (uri.startsWith("/") && mimetype == "image") {
                MediaProbe.imageSize(File(uri))?.let { (w, h) ->
                    metadata["width"] = JsonPrimitive(w)
                    metadata["height"] = JsonPrimitive(h)
                }
            }
            return duration
        }
        if (duration != 0L) throw ApiError.error("Duration must be zero for video assets.")
        val info = withContext(Dispatchers.IO) { MediaProbe.video(uri) }
        val ms = info.durationMs ?: run {
            if (uri.startsWith("/")) File(uri).delete()
            throw ApiError.error("Could not determine duration of video '$rawUri'")
        }
        info.width?.let { metadata["width"] = JsonPrimitive(it) }
        info.height?.let { metadata["height"] = JsonPrimitive(it) }
        return (ms.toDouble() / MILLIS_PER_SECOND).roundToLong().coerceIn(0, DURATION_S_MAX)
    }

    /** Dates, duration, enabled state, days and time window; a PATCH leaves out what it doesn't change. */
    private fun withSchedule(existing: AssetEntity, f: JsonFields, required: Boolean): AssetEntity {
        val startDate = f.dateTime("start_date", required = required) ?: existing.startDate
        val endDate = f.dateTime("end_date", required = required) ?: existing.endDate
        val duration = f.long("duration", required = required, min = 0, max = DURATION_S_MAX)
        val isEnabled = f.boolean("is_enabled", required = required) ?: existing.isEnabled
        val playDays = parsePlayDays(f)
        val (timeFrom, timeTo) = parseTimeWindow(f, existing)
        if (startDate > endDate) throw ApiError.field("end_date", "End date must not be before the start date.")
        return existing.copy(
            startDate = startDate,
            endDate = endDate,
            duration = if (existing.isVideo) existing.duration else (duration ?: existing.duration),
            isEnabled = isEnabled,
            playDays = playDays?.joinToString(",", "[", "]") ?: existing.playDays,
            playTimeFrom = timeFrom,
            playTimeTo = timeTo,
        )
    }

    private fun updatedMetadata(existing: AssetEntity, f: JsonFields): String {
        val metadata = existing.metadataObject().toMutableMap()
        parseRefreshInterval(f)?.let { metadata["refresh_interval_s"] = JsonPrimitive(it) }
        parseHeaders(f)?.let { if (it.isEmpty()) metadata.remove("headers") else metadata["headers"] = it }
        foldTouchFields(f, metadata)
        return JsonObject(metadata).toString()
    }

    /** The fields PUT and PATCH may leave out: absent means unchanged. */
    private fun withOptionalFields(existing: AssetEntity, f: JsonFields) = existing.copy(
        isProcessing = f.boolean("is_processing") ?: existing.isProcessing,
        nocache = f.boolean("nocache") ?: existing.nocache,
        playOrder = f.long("play_order")?.toInt() ?: existing.playOrder,
        skipAssetCheck = f.boolean("skip_asset_check") ?: existing.skipAssetCheck,
        skipSslVerify = f.boolean("skip_ssl_verify") ?: existing.skipSslVerify,
    )

    private suspend fun uniqueName(name: String): String {
        val names = dao.getAllNames().toHashSet()
        if (name !in names) return name
        var i = 1
        while ("$name-$i" in names) i++
        return "$name-$i"
    }

    private fun parsePlayDays(f: JsonFields): List<Int>? {
        val array = f.array("play_days") ?: return null
        val days = array.map {
            val d = (it as? JsonPrimitive)?.intOrNull
            if (d == null || d !in ISO_DAYS) {
                throw ApiError.field(
                    "play_days",
                    "Invalid day: $it. Must be 1 (Mon) - 7 (Sun)."
                )
            }
            d
        }.distinct().sorted()
        if (days.isEmpty()) {
            throw ApiError.field(
                "play_days",
                "play_days must contain at least one day. " +
                    "To stop playback entirely, disable the asset (is_enabled=false).",
            )
        }
        return days
    }

    /** Both ends set, or neither; checked against the merged state for a PATCH. */
    private fun parseTimeWindow(f: JsonFields, existing: AssetEntity?): Pair<String?, String?> {
        fun read(field: String, current: String?): String? = when {
            !f.has(field) -> current
            f.isNull(field) -> null
            else -> {
                val s = f.string(field, allowBlank = true)!!
                if (s.isEmpty()) {
                    null
                } else {
                    normalizeTime(s) ?: throw ApiError.field(field, TIME_FORMAT_ERROR)
                }
            }
        }
        val from = read("play_time_from", existing?.playTimeFrom)
        val to = read("play_time_to", existing?.playTimeTo)
        if ((from == null) != (to == null)) {
            throw ApiError.field(
                if (from != null) "play_time_to" else "play_time_from",
                "play_time_from and play_time_to must be set together.",
            )
        }
        return from to to
    }

    private fun parseRefreshInterval(f: JsonFields): Int? =
        f.long("refresh_interval_s", min = 0, max = REFRESH_INTERVAL_S_MAX.toLong())?.toInt()

    private fun parseHeaders(f: JsonFields): JsonObject? {
        val headers = f.obj("custom_headers") ?: return null
        val invalid = ApiError.field(
            "custom_headers",
            "Invalid custom headers. Each entry needs a valid header-name token (letters, digits, and " +
                "!#\$%&'*+-.^_`|~) and a value of printable ASCII characters, and at most " +
                "$MAX_ASSET_HEADERS headers are allowed.",
        )
        val valid = headers.size <= MAX_ASSET_HEADERS && headers.all { (k, v) ->
            val value = (v as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
            value != null && RequestValidators.isValidHeaderName(k) && RequestValidators.isValidHeaderValue(value)
        }
        if (!valid) throw invalid
        return headers
    }
}

fun AssetEntity.toV2(now: Instant = Instant.now()) = AssetV2(
    assetId = assetId,
    name = name,
    uri = uri,
    startDate = instantOfMicros(startDate).toString(),
    endDate = instantOfMicros(endDate).toString(),
    duration = duration,
    mimetype = mimetype,
    isEnabled = isEnabled,
    nocache = nocache,
    playOrder = playOrder,
    skipAssetCheck = skipAssetCheck,
    skipSslVerify = skipSslVerify,
    isActive = isActive(now),
    isProcessing = isProcessing,
    playDays = playDaysList(),
    playTimeFrom = playTimeFrom,
    playTimeTo = playTimeTo,
    isReachable = isReachable,
    lastReachabilityCheck = lastReachabilityCheck?.let { Instant.ofEpochMilli(it).toString() },
    metadata = metadataObject().let { m ->
        JsonObject(
            m.toMutableMap().apply {
                if ("refresh_interval_s" in m) put("refresh_interval_s", JsonPrimitive(refreshIntervalS()))
                if ("headers" in m) put("headers", JsonObject(customHeaders().mapValues { JsonPrimitive(it.value) }))
                if ("interactive" in m) put("interactive", JsonPrimitive(isInteractive))
                if ("idle_timeout_s" in m) put("idle_timeout_s", JsonPrimitive(clampIdleTimeout(m["idle_timeout_s"])))
                if ("allowed_sites" in m) {
                    put("allowed_sites", JsonArray(normalizeAllowedSites(m["allowed_sites"]).map(::JsonPrimitive)))
                }
            }
        )
    },
    refreshIntervalS = refreshIntervalS(),
    customHeaders = customHeaders(),
    interactive = isInteractive,
    idleTimeoutS = idleTimeoutS(),
    allowedSites = allowedSites(),
    touchHome = touchHome,
)
