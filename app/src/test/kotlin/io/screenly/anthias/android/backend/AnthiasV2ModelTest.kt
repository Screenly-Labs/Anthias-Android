package io.screenly.anthias.android.backend

import io.screenly.anthias.android.backend.database.AssetEntity
import io.screenly.anthias.android.backend.database.migrations.Migration1To2
import io.screenly.anthias.android.backend.models.FOREVER_US
import io.screenly.anthias.android.backend.models.isActive
import io.screenly.anthias.android.backend.models.normalizeTime
import io.screenly.anthias.android.backend.models.playDaysList
import io.screenly.anthias.android.backend.services.InfoService
import io.screenly.anthias.android.backend.validation.JsonFields
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

/** The rules Anthias's `Asset.is_active` and serializers apply, mirrored here. */
class AnthiasV2ModelTest {
    private val zone: ZoneId = ZoneOffset.UTC

    private fun asset(
        days: String = "[1,2,3,4,5,6,7]",
        from: String? = null,
        to: String? = null,
        start: Long = 0,
        end: Long = FOREVER_US,
        enabled: Boolean = true,
    ) = AssetEntity(
        assetId = "a", name = "a", uri = "https://example.com", mimetype = "webpage",
        startDate = start, endDate = end, duration = 10, isEnabled = enabled,
        playDays = days, playTimeFrom = from, playTimeTo = to,
    )

    // 2026-11-27 is a Friday (ISO 5).
    private fun at(day: Int, hour: Int, minute: Int = 0) =
        ZonedDateTime.of(LocalDateTime.of(2026, 11, day, hour, minute), zone).toInstant()

    @Test
    fun disabledOrOutsideDatesIsInactive() {
        assertFalse(asset(enabled = false).isActive(at(27, 12), zone))
        assertFalse(asset(end = at(27, 11).toEpochMilli() * 1000).isActive(at(27, 12), zone))
        assertFalse(asset(start = at(27, 13).toEpochMilli() * 1000).isActive(at(27, 12), zone))
        assertTrue(asset().isActive(at(27, 12), zone))
    }

    @Test
    fun dayWindow() {
        assertTrue(asset(days = "[5]").isActive(at(27, 12), zone))
        assertFalse(asset(days = "[1,2]").isActive(at(27, 12), zone))
    }

    @Test
    fun sameDayTimeWindowIsHalfOpen() {
        val a = asset(from = "09:00:00", to = "17:00:00")
        assertTrue(a.isActive(at(27, 9), zone))
        assertFalse(a.isActive(at(27, 17), zone))
    }

    @Test
    fun overnightWindowBelongsToTheDayItStarts() {
        val fridayNight = asset(days = "[5]", from = "22:00:00", to = "06:00:00")
        assertTrue(fridayNight.isActive(at(27, 23), zone)) // Friday 23:00
        assertTrue(fridayNight.isActive(at(28, 5), zone)) // Saturday 05:00, still Friday's window
        assertFalse(fridayNight.isActive(at(28, 23), zone)) // Saturday night is not Friday's
        assertFalse(fridayNight.isActive(at(27, 12), zone))
    }

    @Test
    fun junkPlayDaysFallBackToEveryDay() {
        assertEquals((1..7).toList(), asset(days = "nonsense").playDaysList())
        assertEquals((1..7).toList(), asset(days = "[0, 9]").playDaysList())
        assertEquals(listOf(2, 5), asset(days = "[5,2,5]").playDaysList())
    }

    @Test
    fun timesAreNormalised() {
        assertEquals("08:00:00", normalizeTime("08:00"))
        assertEquals("08:00:05", normalizeTime("08:00:05.123456"))
        assertNull(normalizeTime("8 o'clock"))
    }

    @Test
    fun migrationMapsMimeTypesAndDays() {
        assertEquals("image", Migration1To2.coarseMimetype("image/png"))
        assertEquals("video", Migration1To2.coarseMimetype("video/mp4"))
        assertEquals("streaming", Migration1To2.coarseMimetype("video/any"))
        assertEquals("webpage", Migration1To2.coarseMimetype("text/html"))
        assertEquals("webpage", Migration1To2.coarseMimetype(null))
        assertEquals("application/x-mpegURL", Migration1To2.coarseMimetype("application/x-mpegURL"))

        assertEquals("[1,3,5]", Migration1To2.migratePlayDays("[0,2,4]"))
        assertEquals("[1,2,3,4,5,6,7]", Migration1To2.migratePlayDays(null))
        assertEquals("[1,2,3,4,5,6,7]", Migration1To2.migratePlayDays("[]"))
    }

    @Test
    fun fileSizeFormatMatchesDjango() {
        assertEquals("512 bytes", InfoService.fileSizeFormat(512))
        assertEquals("1.0 KB", InfoService.fileSizeFormat(1024))
        assertEquals("17.9 GB", InfoService.fileSizeFormat((17.9 * 1024 * 1024 * 1024).toLong()))
    }

    @Test
    fun datesParseLikeDrf() {
        val expected = at(27, 12).toEpochMilli() * 1000
        assertEquals(expected, JsonFields.parseDateTime("2026-11-27T12:00:00Z"))
        assertEquals(expected, JsonFields.parseDateTime("2026-11-27T12:00:00+00:00"))
        assertEquals(expected, JsonFields.parseDateTime("2026-11-27T16:00:00+04:00"))
        assertEquals(expected, JsonFields.parseDateTime("2026-11-27T12:00:00"))
        assertNull(JsonFields.parseDateTime("27/11/2026"))
    }

    @Test
    fun datesKeepMicroseconds() {
        val us = JsonFields.parseDateTime("2026-07-14T16:51:46.327238+00:00")!!
        assertEquals(
            "2026-07-14T16:51:46.327238Z",
            io.screenly.anthias.android.backend.models.instantOfMicros(us).toString()
        )
        assertEquals(
            "2026-07-14T16:51:46Z",
            io.screenly.anthias.android.backend.models.instantOfMicros(
                JsonFields.parseDateTime("2026-07-14T16:51:46Z")!!
            ).toString()
        )
    }
}
