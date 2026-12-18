package io.screenly.labs.anthias.player

import android.webkit.WebSettings
import io.screenly.labs.gapless.GaplessVideoConfig

/**
 * gapless's settings, which the right value of depends on the device, as set in the web
 * dashboard. Stored in `device_settings` (embedded in DeviceSettingsEntity). Every default is the
 * library's own.
 *
 * How a change reaches the screen: the decoder limits are set on the running `GaplessDecoders`;
 * [videoStallTimeoutMs], [videoReuseDecoder] and [videoPlayBeyondDecoderCapabilities] apply from
 * the next clip; [readyTimeoutMs] takes a new controller; any other video or web setting rebuilds
 * the player, which picks up what it was showing again.
 */
data class PlayerSettings(
    // ---- Video (GaplessVideoConfig) ----
    val videoSurfaceView: Boolean = false,
    val videoSurfaceControlLayers: Boolean = false,
    val videoReuseDecoder: Boolean = false,
    val videoPlayBeyondDecoderCapabilities: Boolean = false,
    val videoDecoderFallback: Boolean = false,
    val videoStallTimeoutMs: Long = 15_000,
    val videoTargetBufferBytes: Int = DEFAULT_TARGET_BUFFER_BYTES,
    val videoMinBufferMs: Int = 1_000,
    val videoMaxBufferMs: Int = 3_000,
    val videoBufferForPlaybackMs: Int = 500,
    val videoBufferForPlaybackAfterRebufferMs: Int = 1_000,

    // ---- Decoders (GaplessDecoders); null is no limit ----
    val maxVideoDecoders: Int? = null,
    val maxLargeVideoDecoders: Int? = 1,

    // ---- Web pages (GaplessWebConfig) ----
    /** Null keeps the WebView's own. */
    val webUserAgent: String? = null,
    val webAllowThirdPartyCookies: Boolean = false,
    val webMixedContentMode: Int = WebSettings.MIXED_CONTENT_NEVER_ALLOW,
    val webKillHungRenderer: Boolean = true,
    val webChromeDebugging: Boolean = false,

    // ---- Playback (GaplessController) ----
    val readyTimeoutMs: Long = 10_000,
) {
    /** @throws IllegalArgumentException for values gapless refuses; [problem] says which first. */
    fun videoConfig() = GaplessVideoConfig(
        enableDecoderFallback = videoDecoderFallback,
        minBufferMs = videoMinBufferMs,
        maxBufferMs = videoMaxBufferMs,
        bufferForPlaybackMs = videoBufferForPlaybackMs,
        bufferForPlaybackAfterRebufferMs = videoBufferForPlaybackAfterRebufferMs,
        stallTimeoutMs = videoStallTimeoutMs,
        targetBufferBytes = videoTargetBufferBytes,
        surfaceView = videoSurfaceView,
        playBeyondDecoderCapabilities = videoPlayBeyondDecoderCapabilities,
        reuseDecoder = videoReuseDecoder,
        surfaceControlLayers = videoSurfaceControlLayers,
    )

    /** What GaplessWebConfig is built from: a change to it rebuilds the player. */
    data class Web(
        val userAgent: String?,
        val allowThirdPartyCookies: Boolean,
        val mixedContentMode: Int,
        val killHungRenderer: Boolean,
        val chromeDebugging: Boolean,
    )

    fun web() = Web(
        userAgent = webUserAgent,
        allowThirdPartyCookies = webAllowThirdPartyCookies,
        mixedContentMode = webMixedContentMode,
        killHungRenderer = webKillHungRenderer,
        chromeDebugging = webChromeDebugging,
    )

    /**
     * The first setting gapless would refuse, as the API field and why, or null if it takes them
     * all. Checked when settings are saved, so a bad value is refused then instead of ending the app.
     */
    @Suppress("CyclomaticComplexMethod", "ReturnCount") // one check per rule gapless has
    fun problem(): Pair<String, String>? {
        if (videoStallTimeoutMs != 0L && videoStallTimeoutMs !in MIN_STALL_TIMEOUT_MS..MAX_TIMEOUT_MS) {
            return "video_stall_timeout_ms" to
                "Must be 0 (no stall check) or $MIN_STALL_TIMEOUT_MS to $MAX_TIMEOUT_MS."
        }
        if (videoTargetBufferBytes != 0 && videoTargetBufferBytes !in BYTES_PER_MB..MAX_TARGET_BUFFER_BYTES) {
            return "video_target_buffer_bytes" to
                "Must be 0 (Media3's limit) or $BYTES_PER_MB to $MAX_TARGET_BUFFER_BYTES bytes."
        }
        for ((field, value) in listOf(
            "video_buffer_for_playback_ms" to videoBufferForPlaybackMs,
            "video_buffer_for_playback_after_rebuffer_ms" to videoBufferForPlaybackAfterRebufferMs,
            "video_min_buffer_ms" to videoMinBufferMs,
            "video_max_buffer_ms" to videoMaxBufferMs,
        )) {
            if (value !in 0..MAX_BUFFER_MS) return field to "Must be 0 to $MAX_BUFFER_MS."
        }
        if (videoMinBufferMs < videoBufferForPlaybackMs || videoMinBufferMs < videoBufferForPlaybackAfterRebufferMs) {
            return "video_min_buffer_ms" to "Must be at least both buffer-to-start values."
        }
        if (videoMaxBufferMs < videoMinBufferMs) return "video_max_buffer_ms" to "Must be at least the minimum buffer."
        maxVideoDecoders?.let {
            if (it !in 1..MAX_DECODERS) {
                return "max_video_decoders" to "Must be 1 to $MAX_DECODERS, or null for no limit."
            }
        }
        maxLargeVideoDecoders?.let {
            if (it !in 1..MAX_DECODERS) {
                return "max_large_video_decoders" to "Must be 1 to $MAX_DECODERS, or null for no limit."
            }
        }
        webUserAgent?.let {
            if (it.isBlank() || it.length > MAX_USER_AGENT || !it.all { c -> c in ' '..'~' }) {
                return "web_user_agent" to "Must be printable ASCII, at most $MAX_USER_AGENT characters, or empty."
            }
        }
        if (webMixedContentMode !in MIXED_CONTENT_MODES.values) return "web_mixed_content_mode" to "Not a valid choice."
        if (readyTimeoutMs !in 1..MAX_TIMEOUT_MS) return "ready_timeout_ms" to "Must be 1 to $MAX_TIMEOUT_MS."
        return runCatching { videoConfig() }.exceptionOrNull()
            ?.let { "video" to (it.message ?: "Invalid video settings.") }
    }

    companion object {
        const val BYTES_PER_MB = 1024 * 1024
        const val DEFAULT_TARGET_BUFFER_BYTES = 32 * BYTES_PER_MB
        const val MIN_STALL_TIMEOUT_MS = 1_000L
        const val MAX_TIMEOUT_MS = 600_000L
        const val MAX_BUFFER_MS = 600_000
        const val MAX_TARGET_BUFFER_BYTES = 512 * BYTES_PER_MB
        const val MAX_DECODERS = 16
        const val MAX_USER_AGENT = 512

        /** `web_mixed_content_mode` in the API ↔ WebSettings. */
        val MIXED_CONTENT_MODES = mapOf(
            "never_allow" to WebSettings.MIXED_CONTENT_NEVER_ALLOW,
            "compatibility" to WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE,
            "always_allow" to WebSettings.MIXED_CONTENT_ALWAYS_ALLOW,
        )
    }
}
