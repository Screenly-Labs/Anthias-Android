package io.screenly.labs.anthias.player

import io.github._514sid.gapless.GaplessController
import io.screenly.labs.anthias.backend.database.AssetEntity
import io.screenly.labs.anthias.backend.models.FOREVER_US
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Touch in the scheduler: an interactive page holding the rotation while in use, its idle reset,
 * its refresh, and touch to start. Runs against a real gapless controller with no player attached
 * (each cut shows once the ready timeout runs out), in virtual time, with a fake input gate.
 */
class TouchSchedulerTest {
    private val preloadMs = 2_000L
    private val readyTimeoutMs = 100L

    /** Long enough for a cut to show. */
    private val cut = readyTimeoutMs + 1

    private class Recorder : PlaybackScheduler.Listener {
        val started = mutableListOf<String>()
        val preloading = mutableListOf<String>()
        val sessions = mutableListOf<Double>()
        var wakes = 0
        var ignored = 0
        override fun onStarted(assetId: String) { started += assetId }
        override fun onPreloading(assetId: String) { preloading += assetId }
        override fun onIdle() = Unit
        override fun onFailed(assetId: String, message: String) = Unit
        override fun onTouchSession(seconds: Double) { sessions += seconds }
        override fun onTouchHomeWake() { wakes++ }
        override fun onIgnoredTouch() { ignored++ }
    }

    /** The input gate, minus the screen: [tap] is a touch on whatever is up. */
    private class FakeTouch(private val now: () -> Long) : PlaybackScheduler.TouchInput {
        var open: AssetEntity? = null
        var lastInput: Long? = null
        var resets = 0
        lateinit var blocked: () -> Unit

        override fun setInteractive(asset: AssetEntity?) {
            open = asset
            lastInput = null
        }

        override fun msSinceInput(): Long? = lastInput?.let { now() - it }

        override fun resetSession() {
            resets++
        }

        fun tap() = if (open != null) lastInput = now() else blocked()
    }

    private fun asset(
        id: String,
        order: Int,
        duration: Long = 20,
        metadata: String = "{}",
        touchHome: Boolean = false,
        endDate: Long = FOREVER_US,
    ) = AssetEntity(
        assetId = id, name = id, uri = "https://example.com/$id", mimetype = "webpage", startDate = 0,
        endDate = endDate, duration = duration, isEnabled = true, playOrder = order, metadata = metadata,
        touchHome = touchHome,
    )

    private fun interactive(
        id: String,
        order: Int,
        duration: Long = 20,
        idle: Int = 15,
        extra: String = "",
        home: Boolean = false,
    ) =
        asset(id, order, duration, """{"interactive": true, "idle_timeout_s": $idle$extra}""", touchHome = home)

    private inner class Harness(scope: TestScope) {
        val recorder = Recorder()
        val touch = FakeTouch { scope.currentTime }
        val scheduler = PlaybackScheduler(
            scope.backgroundScope,
            GaplessController(scope.backgroundScope, preloadMs, readyTimeoutMs),
            recorder,
            touch = touch,
            clock = { scope.currentTime },
        ).also { s -> touch.blocked = s::onBlockedTouch }

        fun update(vararg assets: AssetEntity) = scheduler.update(assets.toList(), false, 10, 300)
    }

    /** Plays [assets] until the first one is on screen. */
    private fun TestScope.playing(vararg assets: AssetEntity): Harness =
        Harness(this).also {
            runCurrent()
            it.update(*assets)
            advanceTimeBy(preloadMs + readyTimeoutMs + 1)
            runCurrent()
            assertEquals(listOf(assets.first().assetId), it.recorder.started)
        }

    private fun TestScope.advance(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    @Test
    fun `the gate opens only for an interactive page`() = runTest {
        val h = playing(interactive("a", 0), asset("b", 1))
        assertEquals("a", h.touch.open?.assetId)

        advance(20_000 + cut)
        assertEquals(listOf("a", "b"), h.recorder.started)
        assertNull(h.touch.open)
    }

    @Test
    fun `an untouched interactive page leaves at the end of its slot, with no reset`() = runTest {
        val h = playing(interactive("a", 0), asset("b", 1))

        advance(20_000 + cut)
        assertEquals(listOf("a", "b"), h.recorder.started)
        assertEquals(0, h.touch.resets)
    }

    @Test
    fun `in use, the page holds past its slot, then resets once idle and moves on`() = runTest {
        val h = playing(interactive("a", 0, duration = 20, idle = 15), asset("b", 1))

        // Someone uses the page from 5 s to 40 s in, well past its 20 s slot.
        repeat(8) {
            advance(5_000)
            h.touch.tap()
        }
        assertEquals(listOf("a"), h.recorder.started)

        // 15 s after the last touch it resets and, the slot being over, moves on.
        advance(14_000)
        assertEquals(listOf("a"), h.recorder.started)
        assertEquals(0, h.touch.resets)
        advance(2_000 + cut)
        assertEquals(listOf("a", "b"), h.recorder.started)
        assertEquals(1, h.touch.resets)
        assertEquals(listOf(35.0), h.recorder.sessions)
    }

    @Test
    fun `an idle reset before the slot is over loads the page afresh and keeps the slot's end`() = runTest {
        val h = playing(interactive("a", 0, duration = 60, idle = 5), asset("b", 1))

        advance(2_000)
        h.touch.tap()
        advance(5_000 + 1_000 + cut)
        assertEquals(1, h.touch.resets)
        // Loaded afresh (a second preload of a), but not reported as a new start.
        assertEquals(2, h.recorder.preloading.count { it == "a" })
        assertEquals(listOf("a"), h.recorder.started)
        assertEquals("a", h.touch.open?.assetId)

        // Still leaves when its 60 s slot is up, not 60 s after the reload.
        advance(60_000 - 8_000 - 2 * cut + 1_000)
        assertEquals(listOf("a", "b"), h.recorder.started)
    }

    @Test
    fun `a skip still moves on at once, resetting a page in use`() = runTest {
        val h = playing(interactive("a", 0), asset("b", 1))

        advance(3_000)
        h.touch.tap()
        h.scheduler.next()
        advance(cut)
        assertEquals(listOf("a", "b"), h.recorder.started)
        assertEquals(1, h.touch.resets)
        assertEquals(listOf(0.0), h.recorder.sessions)
    }

    @Test
    fun `auto-refresh waits while the page is in use`() = runTest {
        val h =
            playing(
                interactive("a", 0, duration = 120, idle = 30, extra = """, "refresh_interval_s": 10"""),
                asset("b", 1)
            )
        assertEquals(1, h.recorder.preloading.count { it == "a" })

        // Untouched, it refreshes on its interval.
        advance(10_000 + cut)
        assertEquals(2, h.recorder.preloading.count { it == "a" })

        // In use for 25 s: no refresh under the visitor's finger.
        repeat(5) {
            h.touch.tap()
            advance(5_000)
        }
        assertEquals(2, h.recorder.preloading.count { it == "a" })
        assertEquals(0, h.touch.resets)
    }

    @Test
    fun `a touch on another asset jumps to the touch home asset, and the playlist resumes after the one interrupted`() =
        runTest {
            val h = playing(asset("b", 0), asset("c", 1), interactive("h", 2, home = true))

            advance(3_000)
            h.touch.tap()
            advance(2 * cut)
            assertEquals(listOf("b", "h"), h.recorder.started)
            assertEquals(1, h.recorder.wakes)
            assertEquals("h", h.touch.open?.assetId)

            // Untouched, the home page plays its slot, then the playlist carries on after b, not after h.
            advance(20_000 + cut)
            assertEquals(listOf("b", "h", "c"), h.recorder.started)
        }

    @Test
    fun `after the jump the home asset's own turn is skipped if it was next`() = runTest {
        val h = playing(asset("b", 0), interactive("h", 1, home = true), asset("c", 2))

        advance(3_000)
        h.touch.tap()
        advance(2 * cut)
        advance(20_000 + cut)
        assertEquals(listOf("b", "h", "c"), h.recorder.started)
    }

    @Test
    fun `without a touch home asset a touch is ignored`() = runTest {
        val h = playing(asset("b", 0), asset("c", 1))

        h.touch.tap()
        advance(cut)
        assertEquals(listOf("b"), h.recorder.started)
        assertEquals(1, h.recorder.ignored)
        assertEquals(0, h.recorder.wakes)
    }

    @Test
    fun `a touch home asset outside its schedule, or no longer interactive, never overrides the playlist`() = runTest {
        val expired = interactive("h", 1, home = true).copy(endDate = 1)
        val plain = asset("p", 2, touchHome = true)
        val h = playing(asset("b", 0), expired, plain)

        h.touch.tap()
        advance(cut)
        assertEquals(listOf("b"), h.recorder.started)
        assertEquals(1, h.recorder.ignored)
    }
}
