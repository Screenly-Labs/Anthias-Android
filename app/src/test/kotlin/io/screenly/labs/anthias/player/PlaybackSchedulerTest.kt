package io.screenly.labs.anthias.player

import io.screenly.labs.anthias.backend.database.AssetEntity
import io.screenly.labs.anthias.backend.models.FOREVER_US
import io.screenly.labs.gapless.GaplessAsset
import io.screenly.labs.gapless.GaplessEvent
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.UUID

/**
 * The scheduler against a stand-in for gapless ([FakeCuts]): every cut is reported on screen once
 * the ready timeout runs out, so playback moves on in virtual time.
 * Each `prepareNext` is reported to the listener as staged, which it records.
 */
class PlaybackSchedulerTest {
    private val readyTimeoutMs = 100L

    private class Recorder : PlaybackScheduler.Listener {
        val started = mutableListOf<String>()
        val staged = mutableListOf<String>()
        override fun onStarted(assetId: String) { started += assetId }
        override fun onStaged(assetId: String) { staged += assetId }
        override fun onIdle() = Unit
        val failed = mutableListOf<String>()
        override fun onFailed(assetId: String, message: String) { failed += assetId }
    }

    private fun asset(id: String, order: Int, uri: String = "https://example.com/$id", duration: Long = 20) =
        AssetEntity(
            assetId = id, name = id, uri = uri, mimetype = "webpage", startDate = 0, endDate = FOREVER_US,
            duration = duration, isEnabled = true, playOrder = order,
        )

    private inner class Harness(scope: TestScope) {
        val recorder = Recorder()
        val cuts = FakeCuts(scope.backgroundScope, readyTimeoutMs)
        val scheduler = PlaybackScheduler(
            scope.backgroundScope,
            cuts,
            recorder,
            clock = { scope.currentTime },
        )

        fun update(vararg assets: AssetEntity) = scheduler.update(assets.toList(), false, 10, 300)
    }

    /** Plays [assets] until the first one is on screen and the second is staged. */
    private fun TestScope.playing(vararg assets: AssetEntity): Harness =
        Harness(this).also {
            runCurrent()
            it.update(*assets)
            advanceTimeBy(readyTimeoutMs + 1)
            runCurrent()
            assertEquals(listOf("a"), it.recorder.started)
            assertEquals(listOf("b"), it.recorder.staged)
        }

    @Test
    fun `a publish that leaves the next asset as it was does not stage it again`() = runTest {
        val h = playing(asset("a", 0), asset("b", 1), asset("c", 2))

        // A publish arrives as one update per changed asset and then one for everything. Here
        // only c changed, and b only in its slot length, which gapless doesn't see.
        h.update(asset("a", 0), asset("b", 1, duration = 15), asset("c", 2, uri = "https://example.com/c2"))
        h.update(asset("a", 0), asset("b", 1, duration = 15), asset("c", 2, uri = "https://example.com/c2"))
        runCurrent()
        assertEquals(listOf("b"), h.recorder.staged)

        // a's slot runs out: the cut goes to b, and b plays its new slot length.
        advanceTimeBy(20_000 + readyTimeoutMs + 1)
        runCurrent()
        assertEquals(listOf("a", "b"), h.recorder.started)
        advanceTimeBy(15_000 + readyTimeoutMs + 1)
        runCurrent()
        assertEquals(listOf("a", "b", "c"), h.recorder.started)
    }

    @Test
    fun `a publish that changes the next asset stages it again`() = runTest {
        val h = playing(asset("a", 0), asset("b", 1), asset("c", 2))

        h.update(asset("a", 0), asset("b", 1, uri = "https://example.com/b2"), asset("c", 2))
        runCurrent()
        assertEquals(listOf("b", "b"), h.recorder.staged)

        // Staging the same version again is still a no-op.
        h.update(asset("a", 0), asset("b", 1, uri = "https://example.com/b2"), asset("c", 2))
        runCurrent()
        assertEquals(listOf("b", "b"), h.recorder.staged)
    }

    @Test
    fun `a publish that puts another asset next stages that one instead`() = runTest {
        val h = playing(asset("a", 0), asset("b", 1), asset("c", 2))

        h.update(asset("a", 0), asset("new", 1), asset("b", 2), asset("c", 3))
        runCurrent()
        assertEquals(listOf("b", "new"), h.recorder.staged)

        advanceTimeBy(20_000 + readyTimeoutMs + 1)
        runCurrent()
        assertEquals(listOf("a", "new"), h.recorder.started)
    }

    @Test
    fun `a playback error fails the asset on screen and moves on`() = runTest {
        val h = playing(asset("a", 0), asset("b", 1), asset("c", 2))

        // As gapless reports a 4K video on a 1080p decoder, or an image that never loaded.
        h.cuts.events.emit(
            GaplessEvent.PlaybackError(
                GaplessAsset.Web("a", "https://example.com/a"),
                UUID.randomUUID(),
                "Unsupported"
            ),
        )
        runCurrent()
        assertEquals(listOf("a"), h.recorder.failed)

        advanceTimeBy(1_000 + readyTimeoutMs + 1)
        runCurrent()
        assertEquals(listOf("a", "b"), h.recorder.started)
    }

    @Test
    fun `an asset gapless refuses is failed instead of ending the app`() = runTest {
        val h = playing(asset("a", 0), asset("b", 1, uri = "https://example.com/b"), asset("c", 2))
        h.cuts.refuse = setOf("b")

        advanceTimeBy(20_000 + 1)
        runCurrent()
        assertEquals(listOf("b"), h.recorder.failed)

        advanceTimeBy(1_000 + readyTimeoutMs + 1)
        runCurrent()
        assertEquals(listOf("a", "c"), h.recorder.started)
    }

    @Test
    fun `a new controller plays what was on screen again, keeping its slot`() = runTest {
        val h = playing(asset("a", 0), asset("b", 1))

        advanceTimeBy(5_000)
        val next = FakeCuts(backgroundScope, readyTimeoutMs)
        h.scheduler.replace(next)
        runCurrent()
        assertEquals(listOf("a"), next.played)

        // Shown on the new controller: not a new start, and b is staged on it.
        advanceTimeBy(readyTimeoutMs + 1)
        runCurrent()
        assertEquals(listOf("a"), h.recorder.started)
        assertEquals(listOf("b"), next.prepared)

        // a still leaves when its 20 s slot is up (not 20 s after it was loaded again), on the new controller.
        advanceTimeBy(15_000 - 2 * readyTimeoutMs)
        runCurrent()
        assertEquals(listOf("a"), next.played)
        advanceTimeBy(2 * readyTimeoutMs)
        runCurrent()
        assertEquals(listOf("a", "b"), next.played)
        assertEquals(listOf("a"), h.cuts.played)
    }
}
