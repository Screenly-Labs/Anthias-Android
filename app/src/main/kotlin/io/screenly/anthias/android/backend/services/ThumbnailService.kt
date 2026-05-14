package io.screenly.anthias.android.backend.services

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.os.Build
import androidx.core.graphics.scale
import io.screenly.anthias.android.backend.dto.AssetResponse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import androidx.core.graphics.createBitmap

class ThumbnailService(filesDir: String) {
    private val thumbnailDir = File(filesDir, "thumbnails").apply { mkdirs() }
    private val scope = CoroutineScope(Dispatchers.IO)
    private val maxSize = 320

    fun getThumbnailFile(assetId: String): File {
        return File(thumbnailDir, "$assetId.jpg")
    }

    fun deleteThumbnail(assetId: String) {
        getThumbnailFile(assetId).delete()
    }

    fun generateThumbnailAsync(asset: AssetResponse) {
        scope.launch {
            generateThumbnailSync(asset)
        }
    }

    suspend fun generateThumbnailSync(asset: AssetResponse): File = withContext(Dispatchers.IO) {
        val outputFile = getThumbnailFile(asset.assetId)
        val uri = asset.uri ?: return@withContext createBlackSquare(outputFile)

        if (!uri.startsWith("/") && !uri.startsWith("file://")) {
            return@withContext createBlackSquare(outputFile)
        }

        val inputFile = File(uri.removePrefix("file://"))
        if (!inputFile.exists()) {
            return@withContext createBlackSquare(outputFile)
        }

        try {
            val bitmap: Bitmap? = when {
                asset.mimetype?.startsWith("video/") == true ->
                    createVideoThumbnail(inputFile)

                asset.mimetype?.startsWith("image/") == true ->
                    createImageThumbnail(inputFile)

                else -> null
            }

            if (bitmap != null) {
                saveBitmap(bitmap, outputFile)
                bitmap.recycle()
            } else {
                createBlackSquare(outputFile)
            }
        } catch (_: Exception) {
            createBlackSquare(outputFile)
        }
        outputFile
    }

    private fun createBlackSquare(file: File): File {
        val bitmap = createBitmap(maxSize, maxSize, Bitmap.Config.RGB_565)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.BLACK)
        saveBitmap(bitmap, file)
        bitmap.recycle()
        return file
    }

    private fun saveBitmap(bitmap: Bitmap, file: File) {
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 75, out)
        }
    }

    private fun createVideoThumbnail(file: File): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    1_000_000,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    maxSize,
                    maxSize
                )
            } else {
                retriever.getFrameAtTime(
                    1_000_000,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                )?.let { scaleBitmap(it) }
            }
        } catch (_: Exception) {
            null
        } finally {
            retriever.release()
        }
    }

    private fun createImageThumbnail(file: File): Bitmap? {
        val options = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }

        BitmapFactory.decodeFile(file.absolutePath, options)

        options.inSampleSize = calculateInSampleSize(options)
        options.inJustDecodeBounds = false
        options.inPreferredConfig = Bitmap.Config.RGB_565

        return try {
            BitmapFactory.decodeFile(file.absolutePath, options)
        } catch (_: Exception) {
            null
        }
    }

    private fun calculateInSampleSize(
        options: BitmapFactory.Options,
    ): Int {
        val (height, width) = options.outHeight to options.outWidth
        var inSampleSize = 1

        if (height > maxSize || width > maxSize) {
            val halfHeight = height / 2
            val halfWidth = width / 2

            while ((halfHeight / inSampleSize) >= maxSize &&
                (halfWidth / inSampleSize) >= maxSize
            ) {
                inSampleSize *= 2
            }
        }

        return inSampleSize
    }

    @SuppressLint("UseKtx")
    private fun scaleBitmap(bitmap: Bitmap): Bitmap {
        val ratio = minOf(
            maxSize.toFloat() / bitmap.width,
            maxSize.toFloat() / bitmap.height
        )

        val width = (bitmap.width * ratio).toInt()
        val height = (bitmap.height * ratio).toInt()

        val scaled = bitmap.scale(width, height)
        bitmap.recycle()
        return scaled
    }
}
