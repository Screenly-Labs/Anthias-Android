package io.screenly.anthias.android.backend.routes.assets

import android.graphics.BitmapFactory
import android.util.Log
import android.media.*
import io.screenly.anthias.android.backend.dto.ErrorResponse
import io.screenly.anthias.android.backend.dto.FileUploadResponse
import io.screenly.anthias.android.backend.openapi.ApiResponse
import io.screenly.anthias.android.backend.openapi.EndpointSpec
import io.screenly.anthias.android.backend.openapi.MediaType
import io.screenly.anthias.android.backend.openapi.Operation
import io.screenly.anthias.android.backend.openapi.RequestBody
import io.screenly.anthias.android.backend.openapi.badRequest
import io.screenly.anthias.android.backend.openapi.okJson
import io.screenly.anthias.android.backend.services.DeviceSettingsService
import io.screenly.anthias.android.backend.validation.RequestValidators
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.*
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import io.ktor.util.cio.writeChannel
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.copyAndClose
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.util.UUID

data class DeviceCapabilities(
    val codecs: List<String>
)

private fun loadDeviceCapabilities(): DeviceCapabilities {
    val codecList = MediaCodecList(MediaCodecList.REGULAR_CODECS)

    val codecs = codecList.codecInfos
        .filter { !it.isEncoder }
        .flatMap { it.supportedTypes.toList() }
        .distinct()

    return DeviceCapabilities(codecs)
}

val deviceCapabilities by lazy {
    loadDeviceCapabilities()
}

private fun detectMimeFromExtension(ext: String?): String? {
    return when (ext?.lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "heic", "heif" -> "image/heic"
        "avif" -> "image/avif"
        "mp4" -> "video/mp4"
        "mov" -> "video/quicktime"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        else -> null
    }
}

private suspend fun saveRawFile(
    channel: ByteReadChannel,
    dir: File,
    originalFileName: String?
): Pair<String, String?> {
    val extension = originalFileName
        ?.substringAfterLast('.', "")
        ?.lowercase()
        ?.takeIf { it.isNotBlank() }

    val fileName = if (extension != null) {
        "${UUID.randomUUID()}.$extension"
    } else {
        UUID.randomUUID().toString()
    }

    val file = File(dir, fileName)

    var complete = false
    try {
        withContext(Dispatchers.IO) {
            channel.copyAndClose(file.writeChannel())
        }
        complete = true
    } finally {
        // Don't leave a partial upload behind, whether it failed or the client went away
        if (!complete) file.delete()
    }

    return file.absolutePath to extension
}

private fun detectVideoCodec(file: File): String? {
    return try {
        val extractor = MediaExtractor()
        extractor.setDataSource(file.absolutePath)

        for (i in 0 until extractor.trackCount) {
            val format = extractor.getTrackFormat(i)
            val mime = format.getString(MediaFormat.KEY_MIME)
            if (mime?.startsWith("video/") == true) {
                extractor.release()
                return mime
            }
        }

        extractor.release()
        null
    } catch (_: Exception) {
        null
    }
}

private fun isVideoSupported(codecMime: String?, capabilities: DeviceCapabilities): Boolean {
    if (codecMime == null) return false
    return capabilities.codecs.contains(codecMime)
}

data class VideoMetadata(
    val width: Int?,
    val height: Int?,
    val durationMs: Long?
)

private fun extractVideoMetadata(file: File): VideoMetadata {
    return try {
        val retriever = MediaMetadataRetriever()
        retriever.setDataSource(file.absolutePath)

        var w = retriever.extractMetadata(
            MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH
        )?.toIntOrNull()

        var h = retriever.extractMetadata(
            MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT
        )?.toIntOrNull()

        val rotation =
            retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION
            )?.toIntOrNull() ?: 0

        if (rotation == 90 || rotation == 270) {
            val tmp = w
            w = h
            h = tmp
        }

        val durationMs = retriever.extractMetadata(
            MediaMetadataRetriever.METADATA_KEY_DURATION
        )?.toLongOrNull()

        retriever.release()
        VideoMetadata(w, h, durationMs)
    } catch (_: Exception) {
        VideoMetadata(null, null, null)
    }
}

private fun extractImageDimensions(file: File): Pair<Int, Int>? {
    return try {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        if (opts.outWidth > 0 && opts.outHeight > 0) {
            opts.outWidth to opts.outHeight
        } else {
            null
        }
    } catch (_: Exception) {
        null
    }
}

val assetsUploadSpec = EndpointSpec(
    path = "/api/v1/assets/file",
    method = "post",
    operation = Operation(
        summary = "Upload a media file asset",
        operationId = "uploadFileAsset",
        tags = listOf("assets"),
        requestBody = RequestBody(
            description = "Raw file bytes",
            required = true,
            content = mapOf(
                "application/octet-stream" to MediaType(
                    buildJsonObject {
                        put("type", "string")
                        put("format", "binary")
                    }
                )
            )
        ),
        responses = mapOf(
            "201" to okJson("FileUploadResponse"),
            "400" to badRequest(),
        ),
    ),
)

fun Route.assetsUploadRoute(filesDir: String, deviceSettingsService: DeviceSettingsService) {
    post("/file") {
        val dir = File(filesDir).also { it.mkdirs() }
        val originalFileName = call.request.header("X-File-Name")

        if (originalFileName != null && !RequestValidators.isValidFileName(originalFileName)) {
            call.respond(HttpStatusCode.BadRequest, ErrorResponse("Invalid file name"))
            return@post
        }

        val (filePath, extension) = try {
            saveRawFile(call.receiveChannel(), dir, originalFileName)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("AssetsUploadRoute", "Upload failed: $e")
            call.respond(
                HttpStatusCode.InternalServerError,
                ErrorResponse("Upload failed")
            )
            return@post
        }

        val file = File(filePath)
        val ext = extension ?: file.extension.ifBlank { "bin" }
        val mime = detectMimeFromExtension(ext)

        val videoCodec = detectVideoCodec(file)

        if (videoCodec != null) {
            if (!isVideoSupported(videoCodec, deviceCapabilities)) {
                file.delete()
                call.respond(
                    HttpStatusCode.BadRequest,
                    ErrorResponse(
                        error = "Video not supported on this device",
                        detail = "Detected codec=$videoCodec, supported=${deviceCapabilities.codecs}"
                    )
                )
                return@post
            }

            val metadata = extractVideoMetadata(file)

            call.respond(
                HttpStatusCode.Created,
                FileUploadResponse(
                    uri = filePath,
                    ext = ext,
                    mimetype = mime ?: videoCodec,
                    width = metadata.width,
                    height = metadata.height,
                    duration = metadata.durationMs,
                    defaultDuration = metadata.durationMs,
                )
            )
            return@post
        }

        val dimensions = extractImageDimensions(file)

        if (dimensions != null) {
            val settingsDefaultMs = deviceSettingsService.getSettings().defaultDuration * 1000L
            call.respond(
                HttpStatusCode.Created,
                FileUploadResponse(
                    uri = filePath,
                    ext = ext,
                    mimetype = mime,
                    width = dimensions.first,
                    height = dimensions.second,
                    defaultDuration = settingsDefaultMs,
                )
            )
            return@post
        }

        file.delete()

        call.respond(
            HttpStatusCode.BadRequest,
            ErrorResponse(
                error = "File not supported by this device",
                detail = "Supported codecs=${deviceCapabilities.codecs}"
            )
        )
    }
}
