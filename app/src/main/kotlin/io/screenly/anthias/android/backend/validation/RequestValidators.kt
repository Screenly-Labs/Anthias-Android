package io.screenly.anthias.android.backend.validation

import java.time.Instant

object RequestValidators {
    private val assetIdRegex = Regex("^[a-zA-Z0-9_-]{1,64}$")

    // Rejects blank, too-long, and names containing path separators or null bytes
    private val fileNameRegex = Regex("^[^\\\\/\\x00]{1,256}$")

    private val RTSP_SCHEMES = setOf("rtsp", "rtsps")
    private val RTSP_MIMETYPES = setOf("application/x-rtsp")
    private val ALLOWED_SCHEMES = setOf("http", "https")

    fun isValidAssetId(id: String): Boolean = assetIdRegex.matches(id)

    fun isValidFileName(name: String): Boolean = fileNameRegex.matches(name)

    fun isValidUri(uri: String?, mimetype: String?): Boolean {
        if (uri.isNullOrBlank()) return true
        if (uri.startsWith("/") || uri.startsWith("file://")) return true
        val scheme = uri.substringBefore("://").lowercase()
        if (scheme in RTSP_SCHEMES) return mimetype in RTSP_MIMETYPES
        return scheme in ALLOWED_SCHEMES
    }

    fun areDatesOrdered(startDate: String?, endDate: String?): Boolean {
        if (startDate == null || endDate == null) return true
        return try {
            !Instant.parse(startDate).isAfter(Instant.parse(endDate))
        } catch (_: Exception) {
            true
        }
    }
}
