package io.screenly.labs.anthias.player

import io.screenly.labs.anthias.backend.services.playerSettings
import io.screenly.labs.anthias.backend.validation.ApiError
import io.screenly.labs.anthias.backend.validation.JsonFields
import io.screenly.labs.gapless.GaplessController
import io.screenly.labs.gapless.GaplessDecoders
import io.screenly.labs.gapless.GaplessVideoConfig
import io.screenly.labs.gapless.GaplessWebConfig
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class PlayerSettingsTest {
    private val defaults = PlayerSettings()

    private fun patch(json: String, current: PlayerSettings = defaults) =
        JsonFields(Json.parseToJsonElement(json).jsonObject).playerSettings(current)

    @Test
    fun `the defaults are gapless's own`() = runTest {
        assertEquals(GaplessVideoConfig(), defaults.videoConfig())

        val web = GaplessWebConfig()
        assertEquals(
            PlayerSettings.Web(
                web.userAgent,
                web.allowThirdPartyCookies,
                web.mixedContentMode,
                web.killHungRenderer,
                web.enableChromeDebugging,
            ),
            defaults.web(),
        )

        val decoders = GaplessDecoders()
        assertEquals(decoders.maxVideoDecoders, defaults.maxVideoDecoders)
        assertEquals(decoders.maxLargeVideoDecoders, defaults.maxLargeVideoDecoders)

        val controller = GaplessController(backgroundScope)
        assertEquals(controller.readyTimeoutMs, defaults.readyTimeoutMs)
        controller.close()
        assertNull(defaults.problem())
    }

    @Test
    fun `values gapless refuses are reported against their field`() {
        fun problemOf(p: PlayerSettings) = p.problem()?.first

        assertEquals("video_stall_timeout_ms", problemOf(defaults.copy(videoStallTimeoutMs = 999)))
        assertNull(problemOf(defaults.copy(videoStallTimeoutMs = 0)))
        assertNull(problemOf(defaults.copy(videoStallTimeoutMs = 1_000)))

        assertEquals("video_target_buffer_bytes", problemOf(defaults.copy(videoTargetBufferBytes = 1024)))
        assertNull(problemOf(defaults.copy(videoTargetBufferBytes = 0)))

        assertEquals("video_min_buffer_ms", problemOf(defaults.copy(videoMinBufferMs = 400)))
        assertEquals("video_max_buffer_ms", problemOf(defaults.copy(videoMaxBufferMs = 999)))
        assertEquals("video_buffer_for_playback_ms", problemOf(defaults.copy(videoBufferForPlaybackMs = -1)))

        assertEquals("max_video_decoders", problemOf(defaults.copy(maxVideoDecoders = 0)))
        assertNull(problemOf(defaults.copy(maxVideoDecoders = 1, maxLargeVideoDecoders = null)))

        assertEquals("web_user_agent", problemOf(defaults.copy(webUserAgent = "Mozilla/5.0 caf\u00e9")))
        assertEquals("ready_timeout_ms", problemOf(defaults.copy(readyTimeoutMs = 0)))
    }

    @Test
    fun `a patch changes only the fields it has`() {
        val p = patch(
            """{"video_surface_view": true, "max_video_decoders": 2, "web_mixed_content_mode": "compatibility",
               "web_user_agent": "Mozilla/5.0 (X11; Linux x86_64)", "ready_timeout_ms": 20000}""",
        )
        assertEquals(
            defaults.copy(
                videoSurfaceView = true,
                maxVideoDecoders = 2,
                webMixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE,
                webUserAgent = "Mozilla/5.0 (X11; Linux x86_64)",
                readyTimeoutMs = 20_000,
            ),
            p,
        )

        // null lifts a decoder limit; an empty user agent goes back to the WebView's own.
        assertEquals(
            p.copy(maxVideoDecoders = null, maxLargeVideoDecoders = null, webUserAgent = null),
            patch("""{"max_video_decoders": null, "max_large_video_decoders": null, "web_user_agent": ""}""", p),
        )
        assertEquals(p, patch("{}", p))
    }

    @Test
    fun `an unknown mixed content mode is refused`() {
        assertThrows(ApiError::class.java) { patch("""{"web_mixed_content_mode": "sometimes"}""") }
    }
}
