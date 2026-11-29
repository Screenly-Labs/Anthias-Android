package io.screenly.anthias.android.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek

class PlayDaysTest {

    @Test
    fun `stored days count from 0 for Monday`() {
        assertEquals(setOf(DayOfWeek.MONDAY), parsePlayDays("[0]"))
        assertEquals(setOf(DayOfWeek.SUNDAY), parsePlayDays("[6]"))
        assertEquals(
            setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY),
            parsePlayDays("[0, 2, 4]"),
        )
    }

    @Test
    fun `no days, an empty list or null means every day`() {
        assertNull(parsePlayDays(null))
        assertNull(parsePlayDays(""))
        assertNull(parsePlayDays("[]"))
        assertNull(parsePlayDays("null"))
    }

    @Test
    fun `entries that are not numbers are skipped`() {
        assertEquals(setOf(DayOfWeek.TUESDAY), parsePlayDays("[1, \"x\"]"))
        assertNull(parsePlayDays("[\"x\"]"))
    }
}
