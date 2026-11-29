package io.screenly.anthias.android.backend.services

import io.screenly.anthias.android.backend.database.AssetDao
import io.screenly.anthias.android.backend.database.AssetEntity
import io.screenly.anthias.android.backend.database.PlaybackErrorDao
import io.screenly.anthias.android.backend.dto.AssetPatchRequest
import io.screenly.anthias.android.backend.dto.AssetRequest
import io.screenly.anthias.android.backend.dto.AssetResponse
import io.screenly.anthias.android.backend.dto.PlaybackErrorResponse
import io.screenly.anthias.android.backend.models.Asset
import io.screenly.anthias.android.backend.models.isActive
import io.screenly.anthias.android.backend.validation.RequestValidators
import io.screenly.anthias.android.backend.validation.ValidationException
import kotlinx.serialization.json.Json
import java.time.Instant
import java.util.UUID

private val json = Json { ignoreUnknownKeys = true }

class AssetService(
    private val dao: AssetDao,
    private val errorDao: PlaybackErrorDao,
    private val thumbnailService: ThumbnailService
) {

    suspend fun listAssets(): List<AssetResponse> =
        dao.getAll().map { it.toDomain().toResponse() }

    suspend fun getAsset(id: String): AssetResponse? =
        dao.getById(id)?.toDomain()?.toResponse()

    suspend fun createAsset(req: AssetRequest): AssetResponse {
        val id = UUID.randomUUID().toString().replace("-", "")
        val maxOrder = dao.getMaxOrder() ?: -1
        val nextOrder = maxOrder + 1

        val entity = AssetEntity(
            assetId = id,
            name = req.name,
            uri = req.uri,
            mimetype = req.mimetype,
            startDate = req.startDate?.let { Instant.parse(it).toEpochMilli() },
            endDate = req.endDate?.let { Instant.parse(it).toEpochMilli() },
            duration = req.duration,
            defaultDurationMs = req.defaultDurationMs ?: 10_000L,
            isEnabled = req.isEnabled,
            nocache = req.nocache,
            playOrder = nextOrder,
            playDays = req.playDays?.let { json.encodeToString(it) },
            playTimeFrom = req.playTimeFrom,
            playTimeTo = req.playTimeTo,
            refreshIntervalS = req.refreshIntervalS,
            width = req.width,
            height = req.height,
        )
        dao.insert(entity)
        val saved = entity.toDomain().toResponse()
        thumbnailService.generateThumbnailAsync(saved)
        return saved
    }

    suspend fun updateAsset(id: String, req: AssetRequest): AssetResponse? {
        val existing = dao.getById(id) ?: return null
        val updated = existing.copy(
            name = req.name,
            uri = req.uri,
            mimetype = req.mimetype,
            startDate = req.startDate?.let { Instant.parse(it).toEpochMilli() },
            endDate = req.endDate?.let { Instant.parse(it).toEpochMilli() },
            duration = req.duration,
            defaultDurationMs = existing.defaultDurationMs,
            isEnabled = req.isEnabled,
            nocache = req.nocache,
            playOrder = req.playOrder,
            playDays = req.playDays?.let { json.encodeToString(it) },
            playTimeFrom = req.playTimeFrom,
            playTimeTo = req.playTimeTo,
            refreshIntervalS = req.refreshIntervalS,
            width = req.width,
            height = req.height,
        )
        dao.update(updated)

        if (existing.uri != updated.uri) {
            errorDao.deleteByAssetId(id)
        }

        if (!existing.isEnabled && updated.isEnabled) {
            errorDao.deleteByAssetId(id)
        }

        if (existing.isEnabled && !updated.isEnabled) {
            WebSocketService.broadcast("asset_disabled", id)
        }

        val response = updated.toDomain().toResponse()
        if (existing.uri != updated.uri) {
            thumbnailService.generateThumbnailAsync(response)
        }
        return response
    }

    suspend fun patchAsset(id: String, req: AssetPatchRequest): AssetResponse? {
        val existing = dao.getById(id) ?: return null
        val mergedStartMs = req.startDate?.let { Instant.parse(it).toEpochMilli() } ?: existing.startDate
        val mergedEndMs = req.endDate?.let { Instant.parse(it).toEpochMilli() } ?: existing.endDate
        if (mergedStartMs != null && mergedEndMs != null && mergedStartMs > mergedEndMs)
            throw ValidationException("Start date must not be after end date")

        val effectiveMimetype = req.mimetype ?: existing.mimetype
        if (req.uri != null && !RequestValidators.isValidUri(req.uri, effectiveMimetype))
            throw ValidationException("URI scheme not allowed for this content type")

        val updated = existing.copy(
            name = req.name ?: existing.name,
            uri = req.uri ?: existing.uri,
            mimetype = req.mimetype ?: existing.mimetype,
            startDate = mergedStartMs,
            endDate = mergedEndMs,
            duration = req.duration ?: existing.duration,
            isEnabled = req.isEnabled ?: existing.isEnabled,
            nocache = req.nocache ?: existing.nocache,
            playOrder = req.playOrder ?: existing.playOrder,
            playDays = req.playDays?.let { json.encodeToString(it) } ?: existing.playDays,
            playTimeFrom = req.playTimeFrom ?: existing.playTimeFrom,
            playTimeTo = req.playTimeTo ?: existing.playTimeTo,
            refreshIntervalS = req.refreshIntervalS ?: existing.refreshIntervalS,
            width = req.width ?: existing.width,
            height = req.height ?: existing.height,
        )
        dao.update(updated)

        if (req.uri != null && req.uri != existing.uri) {
            errorDao.deleteByAssetId(id)
        }

        if (!existing.isEnabled && req.isEnabled == true) {
            errorDao.deleteByAssetId(id)
        }

        if (existing.isEnabled && req.isEnabled == false) {
            WebSocketService.broadcast("asset_disabled", id)
        }

        val response = updated.toDomain().toResponse()
        if (req.uri != null && req.uri != existing.uri) {
            thumbnailService.generateThumbnailAsync(response)
        }
        return response
    }

    suspend fun deleteAsset(id: String): Boolean {
        val deleted = dao.deleteById(id) > 0
        if (deleted) {
            thumbnailService.deleteThumbnail(id)
            errorDao.deleteByAssetId(id)
        }
        return deleted
    }

    suspend fun reorderAssets(ids: List<String>) {
        ids.forEachIndexed { index, id -> dao.updateOrder(id, index) }
    }

    suspend fun getPlaybackErrors(): List<PlaybackErrorResponse> {
        val errors = errorDao.getAll()
        val assetIds = errors.map { it.assetId }.distinct()
        val assets = assetIds.associateWith { dao.getById(it) }

        return errors.map { error ->
            PlaybackErrorResponse(
                id = error.id,
                assetId = error.assetId,
                assetName = assets[error.assetId]?.name,
                errorMessage = error.errorMessage,
                timestamp = Instant.ofEpochMilli(error.timestamp).toString()
            )
        }
    }
}

internal fun AssetEntity.toDomain(): Asset {
    val days: List<Int>? = playDays?.let {
        try { json.decodeFromString(it) } catch (_: Exception) { null }
    }
    return Asset(
        assetId = assetId, name = name, uri = uri, mimetype = mimetype,
        startDate = startDate, endDate = endDate, duration = duration,
        defaultDurationMs = defaultDurationMs,
        isEnabled = isEnabled, nocache = nocache, playOrder = playOrder,
        playDays = days, playTimeFrom = playTimeFrom, playTimeTo = playTimeTo,
        refreshIntervalS = refreshIntervalS,
        width = width, height = height,
    )
}

internal fun Asset.toResponse() = AssetResponse(
    assetId = assetId, name = name, uri = uri, mimetype = mimetype,
    startDate = startDate?.let { Instant.ofEpochMilli(it).toString() },
    endDate = endDate?.let { Instant.ofEpochMilli(it).toString() },
    duration = duration, defaultDurationMs = defaultDurationMs,
    isEnabled = isEnabled, isActive = isActive,
    playOrder = playOrder, nocache = nocache, playDays = playDays,
    playTimeFrom = playTimeFrom, playTimeTo = playTimeTo,
    refreshIntervalS = refreshIntervalS,
    width = width, height = height,
)
