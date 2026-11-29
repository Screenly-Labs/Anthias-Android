package io.screenly.anthias.android.backend.dto

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AssetDtoTest {
    // The settings the server installs in configureSerialization()
    private val json = Json {
        isLenient = true
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    @Test
    fun `an asset request reads the snake_case fields the web UI sends`() {
        val req = json.decodeFromString<AssetRequest>(
            """
            {
              "name": "Clock",
              "uri": "https://example.com/clock",
              "mimetype": "text/html",
              "start_date": "2026-01-01T00:00:00Z",
              "end_date": "2026-12-31T00:00:00Z",
              "duration": 15000,
              "default_duration": 10000,
              "is_enabled": false,
              "play_order": 3,
              "nocache": true,
              "play_days": [0, 4],
              "play_time_from": "08:00",
              "play_time_to": "17:30",
              "refresh_interval_s": 60,
              "width": 1920,
              "height": 1080
            }
            """
        )

        assertEquals(
            AssetRequest(
                name = "Clock",
                uri = "https://example.com/clock",
                mimetype = "text/html",
                startDate = "2026-01-01T00:00:00Z",
                endDate = "2026-12-31T00:00:00Z",
                duration = 15_000,
                defaultDurationMs = 10_000,
                isEnabled = false,
                playOrder = 3,
                nocache = true,
                playDays = listOf(0, 4),
                playTimeFrom = "08:00",
                playTimeTo = "17:30",
                refreshIntervalS = 60,
                width = 1920,
                height = 1080,
            ),
            req,
        )
    }

    @Test
    fun `an empty asset request is enabled, first in order and cached`() {
        val req = json.decodeFromString<AssetRequest>("{}")

        assertTrue(req.isEnabled)
        assertEquals(0, req.playOrder)
        assertFalse(req.nocache)
        assertNull(req.uri)
        assertNull(req.playDays)
    }

    @Test
    fun `unknown fields are ignored`() {
        val req = json.decodeFromString<AssetRequest>("""{"name": "a", "skip_asset_check": true}""")
        assertEquals("a", req.name)
    }

    @Test
    fun `a patch leaves every field it does not name as null`() {
        val patch = json.decodeFromString<AssetPatchRequest>("""{"is_enabled": false}""")

        assertEquals(AssetPatchRequest(isEnabled = false), patch)
    }

    @Test
    fun `a response writes snake_case fields and leaves out nulls`() {
        val response = AssetResponse(
            assetId = "abc",
            name = "Clock",
            uri = "https://example.com/clock",
            mimetype = "text/html",
            startDate = null,
            endDate = null,
            duration = null,
            defaultDurationMs = 10_000,
            isEnabled = true,
            isActive = true,
            playOrder = 2,
            nocache = false,
            playDays = listOf(1, 2),
            playTimeFrom = null,
            playTimeTo = null,
            refreshIntervalS = null,
            width = null,
            height = null,
        )

        val fields = Json.parseToJsonElement(json.encodeToString(response)).jsonObject

        assertEquals(
            setOf(
                "asset_id", "name", "uri", "mimetype", "default_duration", "is_enabled",
                "is_active", "play_order", "nocache", "play_days",
            ),
            fields.keys,
        )
        assertEquals("abc", fields.getValue("asset_id").toString().trim('"'))
        assertEquals("10000", fields.getValue("default_duration").toString())
    }
}
