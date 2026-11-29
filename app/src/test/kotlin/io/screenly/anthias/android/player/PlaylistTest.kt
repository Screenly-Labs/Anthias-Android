package io.screenly.anthias.android.player

import io.screenly.anthias.android.backend.database.AssetEntity
import io.screenly.anthias.android.backend.models.FOREVER_MS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset
import kotlin.random.Random

class PlaylistTest {
    private val now = Instant.parse("2026-11-27T12:00:00Z") // a Friday

    private fun asset(
        id: String,
        order: Int,
        days: String = "[1,2,3,4,5,6,7]",
        end: Long = FOREVER_MS,
        start: Long = 0,
        from: String? = null,
        to: String? = null,
    ) = AssetEntity(
        assetId = id, name = id, uri = "https://example.com/$id", mimetype = "webpage",
        startDate = start, endDate = end, duration = 10, isEnabled = true, playOrder = order, playDays = days,
        playTimeFrom = from, playTimeTo = to,
    )

    private fun playlist(vararg assets: AssetEntity, shuffle: Boolean = false) =
        Playlist(Random(42)) { ZoneOffset.UTC }.apply { update(assets.toList(), shuffle) }

    @Test
    fun playsInPlayOrderAndWraps() {
        val p = playlist(asset("b", 1), asset("a", 0), asset("c", 2))
        assertEquals("a", p.next(null, now)?.assetId)
        assertEquals("b", p.next("a", now)?.assetId)
        assertEquals("c", p.next("b", now)?.assetId)
        assertEquals("a", p.next("c", now)?.assetId)
    }

    @Test
    fun skipsAssetsOutsideTheirWindow() {
        val p =
            playlist(asset("a", 0), asset("monday", 1, days = "[1]"), asset("expired", 2, end = 1000), asset("d", 3))
        assertEquals("d", p.next("a", now)?.assetId)
        assertEquals("a", p.next("d", now)?.assetId)
    }

    @Test
    fun previousGoesBackAndWraps() {
        val p = playlist(asset("a", 0), asset("b", 1), asset("c", 2))
        assertEquals("a", p.previous("b", now)?.assetId)
        assertEquals("c", p.previous("a", now)?.assetId)
    }

    @Test
    fun singleAssetRepeats() {
        val p = playlist(asset("a", 0))
        assertEquals("a", p.next("a", now)?.assetId)
    }

    @Test
    fun nothingActiveMeansNull() {
        val p = playlist(asset("monday", 0, days = "[1]"))
        assertNull(p.next(null, now))
        assertFalse(p.hasActive(now))
        assertTrue(playlist().isEmpty)
    }

    @Test
    fun removedCurrentContinuesFromTheTop() {
        val p = playlist(asset("a", 0), asset("b", 1))
        assertEquals("a", p.next("gone", now)?.assetId)
    }

    @Test
    fun shufflePlaysEveryAssetOncePerPass() {
        val ids = (0 until 6).map { "x$it" }
        val p = playlist(*ids.mapIndexed { i, id -> asset(id, i) }.toTypedArray(), shuffle = true)
        var current: String? = null
        repeat(3) {
            val pass = (1..6).map { p.next(current, now)!!.assetId.also { id -> current = id } }
            assertEquals(ids.toSet(), pass.toSet())
        }
    }

    @Test
    fun nextChangeIsTheSoonestStartWindowOrMidnight() {
        val nowMs = now.toEpochMilli()
        assertNull(playlist(asset("a", 0)).msUntilNextChange(now))
        assertEquals(10_000L, playlist(asset("a", 0, start = nowMs + 10_000)).msUntilNextChange(now))
        // A window opening at 12:30 today, it being 12:00.
        assertEquals(30 * 60_000L, playlist(asset("a", 0, from = "12:30:00", to = "13:00:00")).msUntilNextChange(now))
        // A window that opened at 09:00 opens again tomorrow at 09:00.
        assertEquals(
            21 * 3_600_000L,
            playlist(asset("a", 0, from = "09:00:00", to = "10:00:00")).msUntilNextChange(now)
        )
        // Monday only: the next chance is midnight.
        assertEquals(12 * 3_600_000L, playlist(asset("a", 0, days = "[1]")).msUntilNextChange(now))
        // The soonest wins; expired assets don't count.
        val p =
            playlist(
                asset("a", 0, start = nowMs + 60_000),
                asset("b", 1, start = nowMs + 5_000, end = 1000),
                asset("c", 2, start = nowMs + 20_000)
            )
        assertEquals(20_000L, p.msUntilNextChange(now))
    }
}
