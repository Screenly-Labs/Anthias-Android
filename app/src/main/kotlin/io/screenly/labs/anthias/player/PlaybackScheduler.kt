package io.screenly.labs.anthias.player

import android.util.Log
import io.github._514sid.gapless.GaplessAsset
import io.github._514sid.gapless.GaplessController
import io.github._514sid.gapless.GaplessEvent
import io.screenly.labs.anthias.backend.database.AssetEntity
import io.screenly.labs.anthias.backend.models.MILLIS_PER_SECOND
import io.screenly.labs.anthias.backend.models.customHeaders
import io.screenly.labs.anthias.backend.models.isActive
import io.screenly.labs.anthias.backend.models.isVideo
import io.screenly.labs.anthias.backend.models.mediaHeight
import io.screenly.labs.anthias.backend.models.mediaWidth
import io.screenly.labs.anthias.backend.models.refreshIntervalS
import io.screenly.labs.anthias.backend.models.streamMimeType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Runs the schedule: gapless only plays what it is told, so this decides
 * what comes next ([Playlist]), how long each asset stays up, and what to
 * do when one fails. Every method runs on the main thread.
 *
 * Each asset is staged with `prepareNext` as soon as the one before it is
 * on screen, and cut to when its slot runs out, or earlier when a video
 * plays to its end.
 */
class PlaybackScheduler(
    private val scope: CoroutineScope,
    val controller: GaplessController,
    private val listener: Listener,
    private val playlist: Playlist = Playlist(),
) : PlaybackControl.Target {

    interface Listener {
        fun onStarted(assetId: String)
        fun onPreloading(assetId: String)
        fun onIdle()

        /** The player gave up on this asset; it should be disabled. */
        fun onFailed(assetId: String, message: String)
    }

    enum class State { Initializing, Empty, Idle, Playing }

    private val _state = MutableStateFlow(State.Initializing)
    val state: StateFlow<State> = _state.asStateFlow()

    private var defaultDurationS = DEFAULT_DURATION_S
    private var defaultStreamingDurationS = DEFAULT_STREAMING_DURATION_S

    /** On screen now (from `Started`). */
    private var current: AssetEntity? = null

    /** Handed to `start`/`play`, not on screen yet. */
    private var awaiting: AssetEntity? = null

    /** Handed to `prepareNext`. */
    private var staged: AssetEntity? = null

    private var slotJob: Job? = null
    private var idleJob: Job? = null

    init {
        scope.launch { controller.events.collect(::onEvent) }
    }

    fun update(assets: List<AssetEntity>, shuffle: Boolean, defaultDurationS: Long, defaultStreamingDurationS: Long) {
        this.defaultDurationS = defaultDurationS.coerceAtLeast(1)
        this.defaultStreamingDurationS = defaultStreamingDurationS.coerceAtLeast(1)
        playlist.update(assets, shuffle)

        val onScreen = current ?: awaiting ?: return playNext(null)
        val fresh = playlist.get(onScreen.assetId)
        if (fresh == null || !fresh.isActive() || toGapless(fresh) != toGapless(onScreen)) {
            // Gone, disabled, out of its window, or what plays changed: move on now, as the Anthias viewer does.
            playNext(onScreen.assetId)
        } else {
            if (current != null) current = fresh else awaiting = fresh
            // Re-stages only if what comes next changed. A publish arrives as several updates, and
            // staging again the asset gapless already holds made the next cut wait out gapless's
            // ready timeout, holding the asset on screen 10 s past its slot.
            stageNext()
        }
    }

    // ---- PlaybackControl.Target (called from the server) ----

    // Counted from the asset being cut to, if there is one: it is what the viewer sees next.
    override fun next() {
        scope.launch { playNext((awaiting ?: current)?.assetId) }
    }

    override fun previous() {
        scope.launch { play(playlist.previous((awaiting ?: current)?.assetId)) }
    }

    override fun show(assetId: String) {
        // The playlist is only touched on the main thread, so look the asset up there.
        scope.launch { playlist.get(assetId)?.let(::play) }
    }

    // ---- schedule ----

    private fun playNext(afterId: String?) = play(playlist.next(afterId))

    private fun play(asset: AssetEntity?) {
        slotJob?.cancel()
        if (asset == null) return goIdle()
        idleJob?.cancel()
        val spec = toGapless(asset) ?: return
        awaiting = asset
        try {
            // start() always waits its preload time before the cut; play() cuts as soon as the asset is
            // ready. So start() only for the very first asset, and play() from then on, also after idle.
            if (_state.value == State.Initializing) controller.start(spec) else controller.play(spec)
        } catch (e: IllegalArgumentException) {
            fail(asset, e.message ?: "Invalid asset")
        }
    }

    private fun stageNext() {
        val now = current ?: return
        val next = playlist.next(now.assetId) ?: return
        val spec = toGapless(next) ?: return
        // Same asset, same thing to play: what gapless has staged is still right. Only the entity
        // is refreshed, so the cut uses its current slot length.
        val alreadyStaged = staged?.let { it.assetId == next.assetId && toGapless(it) == spec } == true
        staged = next
        if (!alreadyStaged) runCatching { controller.prepareNext(spec) }
    }

    private fun goIdle() {
        current = null
        awaiting = null
        staged = null
        controller.stop()
        _state.value = if (playlist.isEmpty) State.Empty else State.Idle
        listener.onIdle()
        // Assets come into their window as time passes. Wake when the next one is due (a start
        // date, a time window opening, a new day), and at least every few seconds regardless.
        idleJob?.cancel()
        idleJob = scope.launch {
            while (isActive) {
                val due = playlist.msUntilNextChange() ?: IDLE_RECHECK_MS
                delay((due + IDLE_SLACK_MS).coerceIn(IDLE_SLACK_MS, IDLE_RECHECK_MS))
                if (playlist.hasActive()) {
                    playNext(null)
                    break
                }
            }
        }
    }

    private fun onEvent(event: GaplessEvent) {
        when (event) {
            is GaplessEvent.Started -> {
                val asset = playlist.get(event.asset.id) ?: awaiting?.takeIf { it.assetId == event.asset.id } ?: return
                current = asset
                awaiting = null
                staged = null
                playlist.onStarted(asset.assetId)
                _state.value = State.Playing
                listener.onStarted(asset.assetId)
                stageNext()
                // Time the slot from when it really started, not from when the event arrived.
                val elapsed = System.currentTimeMillis() - event.timestamp
                slotJob?.cancel()
                slotJob = scope.launch {
                    delay(slotMs(asset) - elapsed)
                    playNext(asset.assetId)
                }
            }
            // A video or stream played to its end before its slot did: no point holding the last frame.
            is GaplessEvent.Completed -> if (event.asset.id == current?.assetId) playNext(current?.assetId)
            is GaplessEvent.Preloading -> listener.onPreloading(event.asset.id)
            is GaplessEvent.PlaybackError -> {
                // The library already retried. This asset is done for.
                val asset = playlist.get(event.asset.id) ?: return
                Log.w(TAG, "Playback error on ${asset.assetId}: ${event.message}")
                fail(asset, event.message)
            }
            is GaplessEvent.PreloadError -> {
                Log.w(TAG, "Could not load ${event.asset.id}: ${event.message}")
                // Only the cut we asked for matters; a staged asset is loaded again on its turn,
                // or staged again by the next update.
                if (event.asset.id == staged?.assetId) staged = null
                if (event.asset.id == awaiting?.assetId) skipAfter(event.asset.id)
            }
            is GaplessEvent.PreloadMissed -> Log.w(TAG, "Preload of ${event.asset.id} took ${event.elapsedMs}ms")
            is GaplessEvent.Ended -> Unit
        }
    }

    private fun fail(asset: AssetEntity, message: String) {
        listener.onFailed(asset.assetId, message)
        skipAfter(asset.assetId)
    }

    /** Moves past a failed asset after a pause, so a playlist where everything fails doesn't spin. */
    private fun skipAfter(assetId: String) {
        slotJob?.cancel()
        slotJob = scope.launch {
            delay(SKIP_DELAY_MS)
            playNext(assetId)
        }
    }

    private fun slotMs(asset: AssetEntity): Long {
        val seconds = when {
            asset.duration > 0 -> asset.duration
            asset.streamMimeType() != null || asset.mimetype == "streaming" -> defaultStreamingDurationS
            else -> defaultDurationS
        }
        return seconds * MILLIS_PER_SECOND
    }

    /** Anthias's asset → what gapless plays. */
    private fun toGapless(asset: AssetEntity): GaplessAsset? = when {
        asset.mimetype == "image" || asset.mimetype.startsWith("image/") ->
            GaplessAsset.Image(id = asset.assetId, uri = asset.uri)
        asset.isVideo || asset.mimetype == "streaming" || asset.streamMimeType() != null ->
            GaplessAsset.Video(
                id = asset.assetId,
                uri = asset.uri,
                mimeType = asset.streamMimeType(),
                width = asset.mediaWidth(),
                height = asset.mediaHeight(),
            )
        else -> GaplessAsset.Web(
            id = asset.assetId,
            uri = asset.uri,
            refreshIntervalMs = asset.refreshIntervalS().takeIf { it > 0 }?.let { it * MILLIS_PER_SECOND },
            requestHeaders = asset.customHeaders(),
        )
    }

    private companion object {
        const val TAG = "PlaybackScheduler"
        const val DEFAULT_DURATION_S = 10L
        const val DEFAULT_STREAMING_DURATION_S = 300L
        const val SKIP_DELAY_MS = 1_000L
        const val IDLE_RECHECK_MS = 5_000L
        const val IDLE_SLACK_MS = 20L
    }
}
