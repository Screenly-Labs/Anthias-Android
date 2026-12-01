package io.screenly.labs.anthias.backend.services

import io.screenly.labs.anthias.backend.database.AssetEntity
import io.screenly.labs.anthias.backend.dto.AssetV2
import io.screenly.labs.anthias.backend.models.FOREVER_US
import io.screenly.labs.anthias.backend.models.toEpochMicros
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** The entity → `AssetSerializerV2` mapping the asset endpoints return. */
class AssetV2MappingTest {
    // The settings the server installs in configureSerialization()
    private val json = Json {
        isLenient = true
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = true
    }

    private val now = Instant.parse("2026-06-01T12:00:00Z")

    private fun entity(
        startDate: Instant = Instant.parse("2026-01-01T00:00:00Z"),
        metadata: String = "{}",
        playDays: String = "[1,2,3,4,5,6,7]",
        playTimeFrom: String? = null,
        playTimeTo: String? = null,
        isEnabled: Boolean = true,
        lastCheck: Long? = null,
    ) = AssetEntity(
        assetId = "abc",
        name = "Clock",
        uri = "https://example.com/clock",
        mimetype = "webpage",
        startDate = startDate.toEpochMicros(),
        endDate = FOREVER_US,
        duration = 15,
        isEnabled = isEnabled,
        nocache = true,
        playOrder = 4,
        skipAssetCheck = true,
        playDays = playDays,
        playTimeFrom = playTimeFrom,
        playTimeTo = playTimeTo,
        lastReachabilityCheck = lastCheck,
        metadata = metadata,
    )

    @Test
    fun `an entity maps to the v2 shape field by field`() {
        val v2 = entity(playTimeFrom = "08:00:00", playTimeTo = "17:30:00").toV2(now)

        assertEquals("abc", v2.assetId)
        assertEquals("Clock", v2.name)
        assertEquals("https://example.com/clock", v2.uri)
        assertEquals("webpage", v2.mimetype)
        assertEquals(15L, v2.duration)
        assertTrue(v2.isEnabled)
        assertTrue(v2.nocache)
        assertEquals(4, v2.playOrder)
        assertTrue(v2.skipAssetCheck)
        assertFalse(v2.skipSslVerify)
        assertFalse(v2.isProcessing)
        assertTrue(v2.isReachable)
        assertEquals("08:00:00", v2.playTimeFrom)
        assertEquals("17:30:00", v2.playTimeTo)
    }

    @Test
    fun `stored dates are returned as ISO-8601 instants`() {
        val v2 = entity(lastCheck = Instant.parse("2026-05-31T23:59:59.500Z").toEpochMilli()).toV2(now)

        assertEquals("2026-01-01T00:00:00Z", v2.startDate)
        assertEquals("9999-12-31T23:59:59Z", v2.endDate)
        assertEquals("2026-05-31T23:59:59.500Z", v2.lastReachabilityCheck)
        assertNull(entity().toV2(now).lastReachabilityCheck)
    }

    @Test
    fun `stored dates keep their microseconds`() {
        val v2 = entity(startDate = Instant.parse("2026-01-01T00:00:00.123456Z")).toV2(now)

        assertEquals("2026-01-01T00:00:00.123456Z", v2.startDate)
    }

    @Test
    fun `play days are a sorted list, and every day when unset or corrupt`() {
        assertEquals(listOf(1, 3, 5), entity(playDays = "[5,1,3,3]").toV2(now).playDays)
        assertEquals((1..7).toList(), entity(playDays = "[]").toV2(now).playDays)
        assertEquals((1..7).toList(), entity(playDays = "mon,tue").toV2(now).playDays)
    }

    @Test
    fun `refresh interval and headers come out of metadata, sanitised`() {
        val v2 = entity(
            metadata = """{"refresh_interval_s": 999999, "width": 1920, """ +
                """"headers": {"X-Token": "abc", "Bad Name": "x"}}""",
        ).toV2(now)

        assertEquals(86_400, v2.refreshIntervalS)
        assertEquals(mapOf("X-Token" to "abc"), v2.customHeaders)
        assertEquals(JsonPrimitive(86_400), v2.metadata["refresh_interval_s"])
        assertEquals(setOf("X-Token"), v2.metadata.getValue("headers").jsonObject.keys)
        assertEquals(JsonPrimitive(1920), v2.metadata["width"])
    }

    @Test
    fun `no metadata means no refresh and no headers`() {
        val v2 = entity().toV2(now)

        assertEquals(0, v2.refreshIntervalS)
        assertEquals(emptyMap<String, String>(), v2.customHeaders)
        assertTrue(v2.metadata.isEmpty())
    }

    @Test
    fun `a disabled asset is not active`() {
        assertTrue(entity().toV2(now).isActive)
        assertFalse(entity(isEnabled = false).toV2(now).isActive)
    }

    @Test
    fun `the JSON uses Anthias's field names and writes nulls`() {
        val fields = Json.parseToJsonElement(json.encodeToString(AssetV2.serializer(), entity().toV2(now))).jsonObject

        assertEquals(
            setOf(
                "asset_id", "name", "uri", "start_date", "end_date", "duration", "mimetype", "is_enabled",
                "nocache", "play_order", "skip_asset_check", "skip_ssl_verify", "is_active", "is_processing",
                "play_days", "play_time_from", "play_time_to", "is_reachable", "last_reachability_check",
                "metadata", "refresh_interval_s", "custom_headers", "interactive", "idle_timeout_s",
                "allowed_sites", "touch_home",
            ),
            fields.keys,
        )
        assertEquals(JsonNull, fields["last_reachability_check"])
    }
}
