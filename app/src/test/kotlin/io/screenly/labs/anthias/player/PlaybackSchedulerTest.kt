package io.screenly.labs.anthias.player

import io.github._514sid.gapless.GaplessController
import io.screenly.labs.anthias.backend.database.AssetEntity
import io.screenly.labs.anthias.backend.models.FOREVER_US
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The scheduler against a real gapless controller with no player attached: every cut is reported
 * on screen once the controller's ready timeout runs out, so playback moves on in virtual time.
 * Each `prepareNext` shows up as a Preloading event, which the listener records.
 */
class PlaybackSchedulerTest {
    private val preloadMs = 2_000L
    private val readyTimeoutMs = 100L

    private class Recorder : PlaybackScheduler.Listener {
        val started = mutableListOf<String>()
        val preloading = mutableListOf<String>()
        override fun onStarted(assetId: String) { started += assetId }
        override fun onPreloading(assetId: String) { preloading += assetId }
        override fun onIdle() = Unit
        override fun onFailed(assetId: String, message: String) = Unit
    }

    private fun asset(id: String, order: Int, uri: String = "https://example.com/$id", duration: Long = 20) =
        AssetEntity(
            assetId = id, name = id, uri = uri, mimetype = "webpage", startDate = 0, endDate = FOREVER_US,
            duration = duration, isEnabled = true, playOrder = order,
        )

    private inner class Harness(scope: TestScope) {
        val recorder = Recorder()
        val scheduler = PlaybackScheduler(
            scope.backgroundScope,
            GaplessController(scope.backgroundScope, preloadMs, readyTimeoutMs),
            recorder,
        )

        fun update(vararg assets: AssetEntity) = scheduler.update(assets.toList(), false, 10, 300)
    }

    /** Plays [assets] until the first one is on screen and the second is staged. */
    private fun TestScope.playing(vararg assets: AssetEntity): Harness =
        Harness(this).also {
            runCurrent()
            it.update(*assets)
            advanceTimeBy(preloadMs + readyTimeoutMs + 1)
            runCurrent()
            assertEquals(listOf("a"), it.recorder.started)
            assertEquals(listOf("a", "b"), it.recorder.preloading)
        }

    @Test
    fun `a publish that leaves the next asset as it was does not stage it again`() = runTest {
        val h = playing(asset("a", 0), asset("b", 1), asset("c", 2))

        // A publish arrives as one update per changed asset and then one for everything. Here
        // only c changed, and b only in its slot length, which gapless doesn't see.
        h.update(asset("a", 0), asset("b", 1, duration = 15), asset("c", 2, uri = "https://example.com/c2"))
        h.update(asset("a", 0), asset("b", 1, duration = 15), asset("c", 2, uri = "https://example.com/c2"))
        runCurrent()
        assertEquals(listOf("a", "b"), h.recorder.preloading)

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
        assertEquals(listOf("a", "b", "b"), h.recorder.preloading)

        // Staging the same version again is still a no-op.
        h.update(asset("a", 0), asset("b", 1, uri = "https://example.com/b2"), asset("c", 2))
        runCurrent()
        assertEquals(listOf("a", "b", "b"), h.recorder.preloading)
    }

    @Test
    fun `a publish that puts another asset next stages that one instead`() = runTest {
        val h = playing(asset("a", 0), asset("b", 1), asset("c", 2))

        h.update(asset("a", 0), asset("new", 1), asset("b", 2), asset("c", 3))
        runCurrent()
        assertEquals(listOf("a", "b", "new"), h.recorder.preloading)

        advanceTimeBy(20_000 + readyTimeoutMs + 1)
        runCurrent()
        assertEquals(listOf("a", "new"), h.recorder.started)
    }
}
