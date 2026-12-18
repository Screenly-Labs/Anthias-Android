package io.screenly.labs.anthias.backend.validation

import java.io.File
import java.net.URI

object RequestValidators {
    private val assetIdRegex = Regex("^[a-zA-Z0-9_-]{1,64}$")
    private val uploadIdRegex = Regex("^[0-9a-f]{32}$")
    private val extRegex = Regex("^\\.[a-z0-9]{1,10}$")
    private val headerNameRegex = Regex("^[!#$%&'*+\\-.^_`|~0-9A-Za-z]+$")

    fun isValidAssetId(id: String): Boolean = assetIdRegex.matches(id)

    fun isValidUploadId(id: String): Boolean = uploadIdRegex.matches(id)

    fun isValidExt(ext: String): Boolean = extRegex.matches(ext)

    /** An HTTP header name token (RFC 9110). */
    fun isValidHeaderName(name: String): Boolean = headerNameRegex.matches(name)

    /**
     * Printable ASCII and tabs only: what HTTP allows, and what gapless checks when an asset is played
     * (it throws on anything else, such as a line break or a non-ASCII character).
     */
    fun isValidHeaderValue(value: String): Boolean = value.all { it == '\t' || it in ' '..'~' }

    /** Anthias `validate_url`: http, https or rtsp, with a host. rtsps is allowed too on Android. */
    fun isValidUrl(uri: String): Boolean = try {
        val parsed = URI(uri)
        parsed.scheme?.lowercase() in setOf("http", "https", "rtsp", "rtsps") && !parsed.authority.isNullOrBlank()
    } catch (_: Exception) {
        false
    }

    /** A local path must be an existing file inside the asset directory (no traversal, no symlinks out). */
    fun isFileInside(path: String, dir: String): Boolean {
        val file = File(path)
        val root = File(dir).canonicalFile
        val canonical = file.canonicalFile
        return canonical.parentFile == root && canonical.isFile
    }
}
