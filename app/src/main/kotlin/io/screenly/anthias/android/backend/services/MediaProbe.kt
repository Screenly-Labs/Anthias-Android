package io.screenly.anthias.android.backend.services

import android.graphics.BitmapFactory
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import java.io.File

/** Media inspection with the platform's own decoders and parsers. */
object MediaProbe {
    private const val HALF_TURN_DEGREES = 180

    data class VideoInfo(val codec: String?, val width: Int?, val height: Int?, val durationMs: Long?)

    /** Decoder MIME types this device can play. */
    val decoders: Set<String> by lazy {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            .filter { !it.isEncoder }
            .flatMap { it.supportedTypes.toList() }
            .map { it.lowercase() }
            .toSet()
    }

    fun videoCodec(file: File): String? {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            (0 until extractor.trackCount)
                .mapNotNull { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME) }
                .firstOrNull { it.startsWith("video/") }
        } catch (_: Exception) {
            null
        } finally {
            extractor.release()
        }
    }

    fun isDecodable(codec: String): Boolean = codec.lowercase() in decoders

    /** Width, height (rotation applied) and length of a local file or a remote URL. */
    fun video(source: String, headers: Map<String, String> = emptyMap()): VideoInfo {
        val retriever = MediaMetadataRetriever()
        return try {
            if (source.startsWith("/")) {
                retriever.setDataSource(source)
            } else {
                retriever.setDataSource(source, headers)
            }
            var w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
            var h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            if (rotation % HALF_TURN_DEGREES != 0) w = h.also { h = w } // a quarter turn swaps the sides
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            VideoInfo(if (source.startsWith("/")) videoCodec(File(source)) else null, w, h, duration)
        } catch (_: Exception) {
            VideoInfo(null, null, null, null)
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun imageSize(file: File): Pair<Int, Int>? = try {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth to opts.outHeight else null
    } catch (_: Exception) {
        null
    }
}
