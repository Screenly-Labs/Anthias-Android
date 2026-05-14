package io.screenly.anthias.android.backend.services

import io.screenly.anthias.android.backend.database.AssetDao
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

private const val CLEANUP_INTERVAL_MS = 60 * 60 * 1000L  // 1 hour
private const val ORPHAN_AGE_THRESHOLD_MS = 60 * 60 * 1000L  // 1 hour

class OrphanFileCleanupService(
    private val dao: AssetDao,
    private val filesDir: String,
) {
    private val thumbnailDir = File(filesDir, "thumbnails")

    fun startPeriodicCleanup(scope: CoroutineScope) {
        scope.launch {
            while (isActive) {
                delay(CLEANUP_INTERVAL_MS)
                runCleanup()
            }
        }
    }

    private suspend fun runCleanup() {
        cleanOrphanMediaFiles()
        cleanOrphanThumbnails()
    }

    private suspend fun cleanOrphanMediaFiles() {
        val dir = File(filesDir)
        if (!dir.isDirectory) return

        val referencedUris = dao.getAllUris().toHashSet()
        val now = System.currentTimeMillis()

        dir.listFiles()?.forEach { file ->
            if (file.isDirectory) return@forEach
            val isOrphan = file.absolutePath !in referencedUris
            val isOldEnough = now - file.lastModified() > ORPHAN_AGE_THRESHOLD_MS
            if (isOrphan && isOldEnough) file.delete()
        }
    }

    private suspend fun cleanOrphanThumbnails() {
        if (!thumbnailDir.isDirectory) return

        val knownIds = dao.getAllIds().toHashSet()

        thumbnailDir.listFiles()?.forEach { file ->
            val assetId = file.nameWithoutExtension
            if (assetId !in knownIds) file.delete()
        }
    }
}
