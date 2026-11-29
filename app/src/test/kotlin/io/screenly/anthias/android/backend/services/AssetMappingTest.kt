package io.screenly.anthias.android.backend.services

import io.screenly.anthias.android.backend.database.AssetEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class AssetMappingTest {

    private fun entity(
        startDate: Long? = null,
        endDate: Long? = null,
        playDays: String? = null,
        isEnabled: Boolean = true,
    ) = AssetEntity(
        assetId = "abc",
        name = "Clock",
        uri = "https://example.com/clock",
        mimetype = "text/html",
        startDate = startDate,
        endDate = endDate,
        duration = 15_000,
        defaultDurationMs = 10_000,
        isEnabled = isEnabled,
        nocache = true,
        playOrder = 4,
        playDays = playDays,
        playTimeFrom = "08:00",
        playTimeTo = "17:30",
        refreshIntervalS = 60,
        width = 1920,
        height = 1080,
    )

    @Test
    fun `an entity maps to a response field by field`() {
        val response = entity().toDomain().toResponse()

        assertEquals("abc", response.assetId)
        assertEquals("Clock", response.name)
        assertEquals("https://example.com/clock", response.uri)
        assertEquals("text/html", response.mimetype)
        assertEquals(15_000L, response.duration)
        assertEquals(10_000L, response.defaultDurationMs)
        assertTrue(response.nocache)
        assertEquals(4, response.playOrder)
        assertEquals("08:00", response.playTimeFrom)
        assertEquals("17:30", response.playTimeTo)
        assertEquals(60, response.refreshIntervalS)
        assertEquals(1920, response.width)
        assertEquals(1080, response.height)
    }

    @Test
    fun `stored epoch milliseconds are returned as ISO-8601 instants`() {
        val start = Instant.parse("2026-01-01T00:00:00Z")
        val end = Instant.parse("2026-12-31T23:59:59.500Z")

        val response = entity(startDate = start.toEpochMilli(), endDate = end.toEpochMilli()).toDomain().toResponse()

        assertEquals("2026-01-01T00:00:00Z", response.startDate)
        assertEquals("2026-12-31T23:59:59.500Z", response.endDate)
    }

    @Test
    fun `missing dates stay null`() {
        val response = entity().toDomain().toResponse()

        assertNull(response.startDate)
        assertNull(response.endDate)
    }

    @Test
    fun `play days are decoded from their stored JSON`() {
        assertEquals(listOf(0, 2, 6), entity(playDays = "[0,2,6]").toDomain().playDays)
        assertEquals(emptyList<Int>(), entity(playDays = "[]").toDomain().playDays)
        assertNull(entity(playDays = null).toDomain().playDays)
    }

    @Test
    fun `corrupt play days are dropped instead of failing the asset`() {
        assertNull(entity(playDays = "mon,tue").toDomain().playDays)
    }

    @Test
    fun `an asset is active exactly when it is enabled`() {
        assertTrue(entity(isEnabled = true).toDomain().toResponse().isActive)
        assertFalse(entity(isEnabled = false).toDomain().toResponse().isActive)
        assertFalse(entity(isEnabled = false).toDomain().toResponse().isEnabled)
    }
}
