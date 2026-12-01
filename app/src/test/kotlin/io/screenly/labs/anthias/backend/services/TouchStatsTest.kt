package io.screenly.labs.anthias.backend.services

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TouchStatsTest {
    @Test
    fun `sessions fall into Anthias's length buckets`() {
        assertEquals("sessions_lt10s", TouchStats.sessionBucket(9.9))
        assertEquals("sessions_10_60s", TouchStats.sessionBucket(10.0))
        assertEquals("sessions_1_5m", TouchStats.sessionBucket(60.0))
        assertEquals("sessions_gt5m", TouchStats.sessionBucket(300.0))
    }

    @Test
    fun `a session adds one visit, its rounded length and its bucket`() {
        assertEquals(
            mapOf("sessions" to 1L, "session_seconds" to 35L, "sessions_10_60s" to 1L),
            TouchStats.sessionCounts(34.6),
        )
        assertEquals(0L, TouchStats.sessionCounts(-3.0).getValue("session_seconds"))
    }

    @Test
    fun `touch_activity is only sent on days with activity, with every counter`() {
        assertNull(TouchStats.activityParams(TouchStats.FIELDS.associateWith { 0L }))
        val params = TouchStats.activityParams(mapOf("home_wakes" to 2L))!!
        assertEquals(TouchStats.FIELDS.map { "touch_$it" }.toSet(), params.keys)
        assertEquals(2L, params["touch_home_wakes"])
        assertEquals(0L, params["touch_sessions"])
    }
}
