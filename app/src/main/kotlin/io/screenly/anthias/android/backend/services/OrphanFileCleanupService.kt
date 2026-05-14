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

    fun startPeriodicCleanup(scope: CoroutineScope) {
        scope.launch {
            while (isActive) {
                delay(CLEANUP_INTERVAL_MS)
                runCleanup()
            }
        }
    }

    private suspend fun runCleanup() {
        val dir = File(filesDir)
        if (!dir.isDirectory) return

        val referencedUris = dao.getAllUris().toHashSet()
        val now = System.currentTimeMillis()

        dir.listFiles()?.forEach { file ->
            val isOrphan = file.absolutePath !in referencedUris
            val isOldEnough = now - file.lastModified() > ORPHAN_AGE_THRESHOLD_MS
            if (isOrphan && isOldEnough) {
                file.delete()
            }
        }
    }
}
