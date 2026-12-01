package io.screenly.labs.anthias.receiver

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecoveryBackoffTest {
    private val minute = 60_000L

    @Test
    fun `three restarts in ten minutes, then it backs off`() {
        var history = emptyList<Long>()
        var now = 0L
        repeat(3) {
            assertTrue(RecoveryBackoff.allows(history, now))
            history = RecoveryBackoff.parse(RecoveryBackoff.record(history, now))
            now += minute
        }
        assertFalse(RecoveryBackoff.allows(history, now))
    }

    @Test
    fun `once the oldest restart is ten minutes old, one more is allowed`() {
        val history = listOf(0L, minute, 2 * minute)
        assertFalse(RecoveryBackoff.allows(history, 9 * minute))
        assertTrue(RecoveryBackoff.allows(history, 10 * minute))
    }

    @Test
    fun `old restarts are dropped from what is stored, and garbage reads as none`() {
        assertEquals("700000", RecoveryBackoff.record(listOf(0L, 50_000L), 700_000L))
        assertEquals(emptyList<Long>(), RecoveryBackoff.parse("not,numbers"))
        assertEquals(emptyList<Long>(), RecoveryBackoff.parse(null))
    }
}
