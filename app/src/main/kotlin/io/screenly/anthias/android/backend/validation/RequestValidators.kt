package io.screenly.anthias.android.backend.validation

import java.time.Instant

object RequestValidators {
    private val assetIdRegex = Regex("^[a-zA-Z0-9_-]{1,64}$")

    // Rejects blank, too-long, and names containing path separators or null bytes
    private val fileNameRegex = Regex("^[^\\\\/\\x00]{1,256}$")

    fun isValidAssetId(id: String): Boolean = assetIdRegex.matches(id)

    fun isValidFileName(name: String): Boolean = fileNameRegex.matches(name)

    fun areDatesOrdered(startDate: String?, endDate: String?): Boolean {
        if (startDate == null || endDate == null) return true
        return try {
            !Instant.parse(startDate).isAfter(Instant.parse(endDate))
        } catch (_: Exception) {
            true
        }
    }
}
