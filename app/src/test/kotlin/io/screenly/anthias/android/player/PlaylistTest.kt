package io.screenly.anthias.android.player

import io.screenly.anthias.android.backend.database.AssetEntity
import io.screenly.anthias.android.backend.models.FOREVER_US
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
        end: Long = FOREVER_US,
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
        val p = playlist(
            asset("a", 0),
            asset("monday", 1, days = "[1]"),
            asset("expired", 2, end = 1000),
            asset("d", 3)
        )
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

    /** Plays [count] cuts the way the scheduler does: stage with next(), cut with next(), then onStarted(). */
    private fun Playlist.play(count: Int, from: String? = null): List<String> {
        var current = from
        return (1..count).map {
            val staged = next(current, now)?.assetId
            val cut = next(current, now)!!.assetId
            assertEquals("the staged asset is the one cut to", staged, cut)
            onStarted(cut, now)
            current = cut
            cut
        }
    }

    @Test
    fun shufflePlaysEveryAssetOncePerPass() {
        val ids = (0 until 6).map { "x$it" }
        val p = playlist(*ids.mapIndexed { i, id -> asset(id, i) }.toTypedArray(), shuffle = true)
        val played = p.play(6 * 5)
        played.chunked(6).forEach { pass -> assertEquals(ids.toSet(), pass.toSet()) }
        // A new pass doesn't start with the asset that ended the last one.
        played.zipWithNext().forEach { (a, b) -> assertTrue("$a played twice in a row", a != b) }
    }

    @Test
    fun shuffleReshufflesEachPass() {
        val ids = (0 until 6).map { "x$it" }
        val p = playlist(*ids.mapIndexed { i, id -> asset(id, i) }.toTypedArray(), shuffle = true)
        val passes = p.play(6 * 4).chunked(6)
        assertTrue("every pass in the same order", passes.toSet().size > 1)
    }

    @Test
    fun nextOnlyLooks() {
        val p = playlist(asset("a", 0), asset("b", 1), asset("c", 2), shuffle = true)
        // At the end of a pass, asking again and again must not reshuffle.
        val last = p.play(3).last()
        val answers = (1..10).map { p.next(last, now)?.assetId }.toSet()
        assertEquals(1, answers.size)
    }

    @Test
    fun removingTheAssetOnScreenMovesToTheOneAfterIt() {
        val all = listOf(asset("a", 0), asset("b", 1), asset("c", 2), asset("d", 3))
        val p = playlist(*all.toTypedArray())
        assertEquals(listOf("a", "b"), p.play(2))
        p.update(all.filterNot { it.assetId == "b" }, shuffle = false)
        assertEquals("c", p.next("b", now)?.assetId)
        assertEquals("a", p.previous("b", now)?.assetId)
        assertEquals(listOf("c", "d", "a"), p.play(3, from = "b"))
    }

    @Test
    fun removingTheLastAssetOnScreenWraps() {
        val all = listOf(asset("a", 0), asset("b", 1), asset("c", 2))
        val p = playlist(*all.toTypedArray())
        p.play(3)
        p.update(all.filterNot { it.assetId == "c" }, shuffle = false)
        assertEquals("a", p.next("c", now)?.assetId)
    }

    @Test
    fun removingTheAssetOnScreenKeepsTheShufflePass() {
        val all = (0 until 6).map { asset("x$it", it) }
        val p = playlist(*all.toTypedArray(), shuffle = true)
        val firstThree = p.play(3)
        val gone = firstThree.last()
        p.update(all.filterNot { it.assetId == gone }, shuffle = true)
        // The pass carries on with the three assets it hadn't played yet, not from its top.
        val rest = p.play(3, from = gone)
        assertEquals(all.map { it.assetId }.toSet() - firstThree.toSet(), rest.toSet())
    }

    @Test
    fun nextChangeIsTheSoonestStartWindowOrMidnight() {
        val nowUs = now.toEpochMilli() * 1000
        assertNull(playlist(asset("a", 0)).msUntilNextChange(now))
        assertEquals(10_000L, playlist(asset("a", 0, start = nowUs + 10_000_000)).msUntilNextChange(now))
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
        val p = playlist(
            asset("a", 0, start = nowUs + 60_000_000),
            asset("b", 1, start = nowUs + 5_000_000, end = 1000),
            asset("c", 2, start = nowUs + 20_000_000)
        )
        assertEquals(20_000L, p.msUntilNextChange(now))
    }
}
