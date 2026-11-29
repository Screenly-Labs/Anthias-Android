package io.screenly.anthias.android.backend.routes.assets

import android.os.StatFs
import android.webkit.MimeTypeMap
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.server.request.header
import io.ktor.server.request.receiveMultipart
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import io.ktor.utils.io.jvm.javaio.toInputStream
import io.screenly.anthias.android.backend.dto.FileAssetResponse
import io.screenly.anthias.android.backend.openapi.ApiResponse
import io.screenly.anthias.android.backend.openapi.EndpointSpec
import io.screenly.anthias.android.backend.openapi.MediaType
import io.screenly.anthias.android.backend.openapi.Operation
import io.screenly.anthias.android.backend.openapi.Parameter
import io.screenly.anthias.android.backend.openapi.RequestBody
import io.screenly.anthias.android.backend.openapi.badRequest
import io.screenly.anthias.android.backend.openapi.okJson
import io.screenly.anthias.android.backend.openapi.stringSchema
import io.screenly.anthias.android.backend.services.MediaProbe
import io.screenly.anthias.android.backend.validation.ApiError
import io.screenly.anthias.android.backend.validation.RequestValidators
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.UUID

private const val DISK_FULL = "Not enough free space on the device to store this file."
private val CONTENT_RANGE = Regex("^bytes (\\d+)-(\\d+)/(\\d+)$")

val fileAssetSpec = EndpointSpec(
    path = "/api/v2/file_asset",
    method = "post",
    operation = Operation(
        summary = "Upload file asset",
        description = "Multipart upload in the `file_upload` field. Large files can be sent in pieces with " +
            "`Content-Range: bytes start-end/total`; echo the `upload_id` from the first reply in `X-Upload-Id` " +
            "on the following pieces. When the file is complete it is checked against this device's decoders. " +
            "Create the asset with the returned `uri` and `ext`.",
        operationId = "uploadFileAsset",
        tags = listOf("assets"),
        parameters = listOf(
            Parameter(name = "X-Upload-Id", location = "header", required = false, schema = stringSchema()),
            Parameter(name = "Content-Range", location = "header", required = false, schema = stringSchema()),
        ),
        requestBody = RequestBody(
            required = true,
            content = mapOf(
                "multipart/form-data" to MediaType(
                    buildJsonObject {
                        put("type", "object")
                        putJsonObject("properties") {
                            putJsonObject("file_upload") {
                                put("type", "string")
                                put("format", "binary")
                            }
                        }
                    }
                )
            ),
        ),
        responses = mapOf(
            "200" to okJson("FileAsset"),
            "400" to badRequest(),
            "507" to ApiResponse("Not enough free space"),
        ),
    ),
)

private data class Range(val start: Long, val end: Long, val total: Long)

fun Route.fileAssetRoute(assetDir: String) {
    post("/file_asset") {
        val dir = File(assetDir).also { it.mkdirs() }

        val range = call.request.header(HttpHeaders.ContentRange)?.let { header ->
            val m = CONTENT_RANGE.matchEntire(header.trim())
                ?: throw ApiError.field("Content-Range", "Malformed Content-Range header.")
            val r = Range(m.groupValues[1].toLong(), m.groupValues[2].toLong(), m.groupValues[3].toLong())
            if (r.end < r.start || r.end >= r.total) {
                throw ApiError.field(
                    "Content-Range",
                    "Invalid Content-Range bounds."
                )
            }
            r
        }

        val uploadId = if (range != null) {
            call.request.header("X-Upload-Id")?.trim()?.lowercase()?.also {
                if (!RequestValidators.isValidUploadId(it)) throw ApiError.field("X-Upload-Id", "Malformed upload id.")
            }
        } else {
            null
        }
        val id = uploadId ?: UUID.randomUUID().toString().replace("-", "")
        val target = File(dir, "$id.tmp")

        val incoming = range?.let { it.end - it.start + 1 } ?: call.request.header(HttpHeaders.ContentLength)?.toLongOrNull()
        if (incoming != null && StatFs(dir.path).availableBytes < incoming) {
            throw ApiError.detail(DISK_FULL, HttpStatusCode.InsufficientStorage)
        }

        var result: FileAssetResponse? = null
        val multipart = call.receiveMultipart(formFieldLimit = Long.MAX_VALUE)
        multipart.forEachPart { part ->
            try {
                if (part !is PartData.FileItem || part.name != "file_upload" || result != null) return@forEachPart

                val ext = part.originalFileName?.substringAfterLast('.', "")?.lowercase().orEmpty()
                val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                if (type == null || type.substringBefore('/') !in setOf("image", "video")) {
                    throw ApiError.field("file_upload", "Invalid file type. Expected image or video.")
                }

                val written = try {
                    withContext(Dispatchers.IO) {
                        RandomAccessFile(target, "rw").use { raf ->
                            if (range == null) raf.setLength(0)
                            raf.seek(range?.start ?: 0)
                            var count = 0L
                            part.provider().toInputStream().use { input ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    val n = input.read(buffer)
                                    if (n < 0) break
                                    raf.write(buffer, 0, n)
                                    count += n
                                }
                            }
                            if (range != null && range.end + 1 == range.total) raf.setLength(range.total)
                            count
                        }
                    }
                } catch (e: IOException) {
                    target.delete()
                    if (e.message?.contains("ENOSPC") == true || e.message?.contains("No space left") == true) {
                        throw ApiError.detail(DISK_FULL, HttpStatusCode.InsufficientStorage)
                    }
                    throw e
                }

                if (range != null && written != range.end - range.start + 1) {
                    target.delete()
                    throw ApiError.field("Content-Range", "Chunk length does not match the declared range.")
                }

                val complete = range == null || range.end + 1 == range.total
                if (complete) checkPlayable(target, type)

                val outExt = MimeTypeMap.getSingleton().getExtensionFromMimeType(type) ?: ext
                result = FileAssetResponse(uri = target.absolutePath, ext = ".$outExt", uploadId = id)
            } finally {
                part.dispose()
            }
        }

        call.respond(result ?: throw ApiError.field("file_upload", "No file uploaded."))
    }
}

/** Refuses a finished upload this device can't show, before an asset is made of it. */
private suspend fun checkPlayable(file: File, type: String) = withContext(Dispatchers.IO) {
    if (type.startsWith("video/")) {
        val codec = MediaProbe.videoCodec(file)
        val reason = when {
            codec == null -> "Could not read a video track from this file."
            !MediaProbe.isDecodable(codec) -> "This device has no decoder for $codec video."
            else -> null
        }
        if (reason != null) {
            file.delete()
            throw ApiError.field("file_upload", reason)
        }
    } else if (MediaProbe.imageSize(file) == null) {
        file.delete()
        throw ApiError.field("file_upload", "This device can't decode this image.")
    }
}
