package io.screenly.labs.anthias.player

import android.util.Log
import io.screenly.labs.anthias.backend.database.AssetEntity
import io.screenly.labs.anthias.backend.models.MILLIS_PER_SECOND
import io.screenly.labs.anthias.backend.models.customHeaders
import io.screenly.labs.anthias.backend.models.idleTimeoutS
import io.screenly.labs.anthias.backend.models.isActive
import io.screenly.labs.anthias.backend.models.isInteractive
import io.screenly.labs.anthias.backend.models.isVideo
import io.screenly.labs.anthias.backend.models.isWebPage
import io.screenly.labs.anthias.backend.models.mediaHeight
import io.screenly.labs.anthias.backend.models.mediaWidth
import io.screenly.labs.anthias.backend.models.refreshIntervalS
import io.screenly.labs.anthias.backend.models.streamMimeType
import io.screenly.labs.gapless.GaplessAsset
import io.screenly.labs.gapless.GaplessEvent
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
 *
 * Touch, as in Anthias: an interactive web page holds the rotation while
 * someone uses it, and once nobody has touched it for its idle time its
 * web session is reset and the page loaded afresh. A touch on any other
 * asset jumps to the touch home asset, if there is one.
 */
class PlaybackScheduler(
    private val scope: CoroutineScope,
    controller: Cuts,
    private val listener: Listener,
    private val playlist: Playlist = Playlist(),
    private val touch: TouchInput = TouchInput.None,
    /** Milliseconds on a monotonic clock. */
    private val clock: () -> Long = { System.nanoTime() / NANOS_PER_MILLI },
) : PlaybackControl.Target {

    interface Listener {
        fun onStarted(assetId: String)

        /** This asset was handed to gapless to load out of sight, as the next one. */
        fun onStaged(assetId: String)
        fun onIdle()

        /** The player gave up on this asset; it should be disabled. */
        fun onFailed(assetId: String, message: String)

        /** Someone used an interactive page for this long, from the first touch to the last. */
        fun onTouchSession(seconds: Double) = Unit

        /** A touch on another asset jumped to the touch home asset. */
        fun onTouchHomeWake() = Unit

        /** A touch was dropped and woke nothing: no interactive page was on screen. */
        fun onIgnoredTouch() = Unit
    }

    /** The screen's input, as far as playback needs it (see TouchGate). */
    interface TouchInput {
        /**
         * The page now on screen: opens the input gate for an interactive web page, closes it for
         * anything else (null). Either way the page starts untouched.
         */
        fun setInteractive(asset: AssetEntity?)

        /** Milliseconds since the last touch or key press on the page on screen; null if it hasn't had one. */
        fun msSinceInput(): Long?

        /** Throws the web session away: cookies, cache and Web Storage. */
        fun resetSession()

        object None : TouchInput {
            override fun setInteractive(asset: AssetEntity?) = Unit
            override fun msSinceInput(): Long? = null
            override fun resetSession() = Unit
        }
    }

    /** A jump to the touch home asset; the playlist carries on after [resumeAfter] once it's done. */
    private data class Detour(val homeId: String, val resumeAfter: String)

    enum class State { Initializing, Empty, Idle, Playing }

    private val _state = MutableStateFlow(State.Initializing)
    val state: StateFlow<State> = _state.asStateFlow()

    private var defaultDurationS = DEFAULT_DURATION_S
    private var defaultStreamingDurationS = DEFAULT_STREAMING_DURATION_S

    /** On screen now (from `Started`). */
    private var current: AssetEntity? = null

    /** Handed to `play`, not on screen yet. */
    private var awaiting: AssetEntity? = null

    /** Handed to `prepareNext`. */
    private var staged: AssetEntity? = null

    private var slotJob: Job? = null
    private var idleJob: Job? = null

    /** The asset being loaded afresh (after an idle reset, or an auto-refresh), and when its slot ends. */
    private var reloadOf: String? = null
    private var reloadEnd = 0L

    private var detour: Detour? = null

    /** The current visit to an interactive page, for usage statistics: its first and last touch. */
    private var sessionFirst: Long? = null
    private var sessionLast: Long? = null

    private var controller: Cuts = controller
    private var events: Job = collect(controller)

    /** When the slot of the asset on screen ends, on [clock]. */
    private var slotEnd = 0L

    private fun collect(cuts: Cuts) = scope.launch { cuts.events.collect(::onEvent) }

    /**
     * Plays on [cuts] from now on, as when gapless's controller is replaced for a new ready timeout.
     * What was on screen is loaded again on it, keeping its slot's end; a cut on its way is made
     * again; what was staged is staged again once that is on screen.
     */
    fun replace(cuts: Cuts) {
        if (cuts === controller) return
        events.cancel()
        controller = cuts
        events = collect(cuts)
        staged = null
        val pending = awaiting
        val onScreen = current
        when {
            pending != null -> toGapless(pending)?.let { spec ->
                try {
                    cuts.play(spec)
                } catch (e: IllegalArgumentException) {
                    fail(pending, e.message ?: "Invalid asset")
                }
            }
            onScreen != null -> reload(onScreen, slotEnd)
        }
    }

    fun update(assets: List<AssetEntity>, shuffle: Boolean, defaultDurationS: Long, defaultStreamingDurationS: Long) {
        this.defaultDurationS = defaultDurationS.coerceAtLeast(1)
        this.defaultStreamingDurationS = defaultStreamingDurationS.coerceAtLeast(1)
        playlist.update(assets, shuffle)

        val onScreen = current ?: awaiting ?: return playNext(null)
        val fresh = playlist.get(onScreen.assetId)
        val changed = toGapless(fresh ?: onScreen) != toGapless(onScreen) ||
            fresh?.isInteractive != onScreen.isInteractive
        if (fresh == null || !fresh.isActive() || changed) {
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

    /**
     * A touch the closed input gate dropped (main thread): touch to start. Jumps to the touch home
     * asset when it is in the playlist, active and not on screen already; otherwise it is ignored.
     */
    fun onBlockedTouch() {
        val home = playlist.touchHome()
        val onScreen = current
        if (home != null && awaiting?.assetId == home.assetId) return // already on its way
        if (home == null || onScreen == null || onScreen.assetId == home.assetId) {
            listener.onIgnoredTouch()
            return
        }
        Log.i(TAG, "Screen touched; showing the touch home asset")
        listener.onTouchHomeWake()
        val resumeAfter = detour?.resumeAfter ?: onScreen.assetId
        play(home)
        detour = Detour(home.assetId, resumeAfter)
    }

    // ---- schedule ----

    private fun playNext(afterId: String?) = play(nextAfter(afterId))

    /**
     * What follows [afterId]. After a jump to the touch home asset, the playlist carries on after the
     * asset that was interrupted, stepping past the home asset if it was next anyway.
     */
    private fun nextAfter(afterId: String?): AssetEntity? {
        val d = detour?.takeIf { it.homeId == afterId } ?: return playlist.next(afterId)
        val resumed = playlist.next(d.resumeAfter)
        return if (resumed?.assetId == d.homeId) playlist.next(d.homeId) else resumed
    }

    private fun play(asset: AssetEntity?) {
        slotJob?.cancel()
        leavePage()
        reloadOf = null
        detour = null
        if (asset == null) return goIdle()
        idleJob?.cancel()
        val spec = toGapless(asset) ?: return
        awaiting = asset
        try {
            // Cuts as soon as the asset can be shown, or after gapless's ready timeout.
            controller.play(spec)
        } catch (e: IllegalArgumentException) {
            fail(asset, e.message ?: "Invalid asset")
        }
    }

    private fun stageNext() {
        val now = current ?: return
        val next = nextAfter(now.assetId) ?: return
        // An interactive page that follows itself is loaded afresh at the cut instead (see reload):
        // a copy staged now would bring back the session the reset just threw away.
        if (next.assetId == now.assetId && next.isInteractive) return
        val spec = toGapless(next) ?: return
        // Same asset, same thing to play: what gapless has staged is still right. Only the entity
        // is refreshed, so the cut uses its current slot length.
        val alreadyStaged = staged?.let { it.assetId == next.assetId && toGapless(it) == spec } == true
        staged = next
        if (!alreadyStaged) runCatching { controller.prepareNext(spec) }.onSuccess { listener.onStaged(next.assetId) }
    }

    /**
     * Loads the asset on screen afresh, with gapless's seamless cut, and keeps its slot ending at
     * [end]. A copy staged earlier would come back as it was, so it isn't used.
     */
    private fun reload(asset: AssetEntity, end: Long) {
        val spec = toGapless(asset) ?: return
        reloadOf = asset.assetId
        reloadEnd = end
        if (staged?.assetId == asset.assetId) staged = null
        awaiting = asset
        try {
            controller.play(spec)
        } catch (e: IllegalArgumentException) {
            fail(asset, e.message ?: "Invalid asset")
        }
    }

    /**
     * An interactive page on screen: like any page while untouched, leaving at [end] and refreshing
     * on its interval. Once touched, the rotation (and the refresh) holds until nobody has touched it
     * for its idle time; then its session is reset, and it is loaded afresh, or left if [end] passed.
     */
    @Suppress("ReturnCount") // one return per way the page leaves: reset, slot over, refresh
    private suspend fun holdInteractive(asset: AssetEntity, end: Long) {
        val idleMs = asset.idleTimeoutS() * MILLIS_PER_SECOND
        val refreshMs = asset.refreshIntervalS() * MILLIS_PER_SECOND
        val loadedAt = clock()
        var touched = false
        while (true) {
            val since = touch.msSinceInput()
            val now = clock()
            when {
                since != null && since >= idleMs -> {
                    Log.i(TAG, "Interactive asset idle for ${asset.idleTimeoutS()}s; resetting")
                    endSession()
                    touch.resetSession()
                    touch.setInteractive(asset)
                    if (now >= end) playNext(asset.assetId) else reload(asset, end)
                    return
                }
                since != null -> {
                    if (!touched) Log.i(TAG, "Interactive asset in use; holding rotation")
                    touched = true
                    noteInput(since)
                    delay(INTERACTIVE_POLL_MS)
                }
                now >= end -> return playNext(asset.assetId)
                refreshMs > 0 && now - loadedAt >= refreshMs -> return reload(asset, end)
                else -> {
                    val untilRefresh = if (refreshMs > 0) loadedAt + refreshMs - now else Long.MAX_VALUE
                    delay(minOf(INTERACTIVE_POLL_MS, end - now, untilRefresh))
                }
            }
        }
    }

    /** What is on screen is about to go: a page someone used has its session reset first. */
    private fun leavePage() {
        touch.msSinceInput()?.let {
            noteInput(it)
            touch.resetSession()
        }
        endSession()
        touch.setInteractive(null)
    }

    /** The page on screen had input [since] ms ago. */
    private fun noteInput(since: Long) {
        val at = clock() - since
        sessionLast = at
        if (sessionFirst == null) sessionFirst = at
    }

    private fun endSession() {
        val first = sessionFirst
        val last = sessionLast
        if (first != null && last != null) listener.onTouchSession((last - first).toDouble() / MILLIS_PER_SECOND)
        sessionFirst = null
        sessionLast = null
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
            is GaplessEvent.Started -> onStarted(event)
            // A video or stream played to its end before its slot did: no point holding the last frame.
            is GaplessEvent.Completed -> if (event.asset.id == current?.assetId) playNext(current?.assetId)
            is GaplessEvent.PlaybackError -> {
                // The library already retried, or the asset can't play here at all: a video beyond what
                // the device's decoder declares, an image that didn't load within a minute. This asset
                // is done for.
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
            // A PlaybackError for the clip follows, which moves on.
            is GaplessEvent.DecoderLimitReached ->
                Log.w(TAG, "No video decoder for ${event.asset.id}: all ${event.maxVideoDecoders} in use")
            is GaplessEvent.Recovered -> Log.i(
                TAG,
                "Recovered ${event.asset.id} from ${event.cause} (attempt ${event.attempt}, " +
                    "other decoder open: ${event.otherDecoderOpen}): ${event.message}",
            )
            // Cuts follow the schedule, not readiness: an asset not ready by its time is cut to anyway.
            is GaplessEvent.Ready, is GaplessEvent.Ended -> Unit
        }
    }

    private fun onStarted(event: GaplessEvent.Started) {
        val asset = playlist.get(event.asset.id) ?: awaiting?.takeIf { it.assetId == event.asset.id } ?: return
        // Loaded afresh: the same visit to the same asset, so its slot keeps its end.
        val reloaded = reloadOf == asset.assetId
        reloadOf = null
        current = asset
        awaiting = null
        staged = null
        // A jump to the touch home asset doesn't move the playlist on; it resumes after the
        // asset that was interrupted.
        if (!reloaded && detour?.homeId != asset.assetId) playlist.onStarted(asset.assetId)
        _state.value = State.Playing
        if (!reloaded) listener.onStarted(asset.assetId)
        touch.setInteractive(asset.takeIf { it.isWebPage && it.isInteractive })
        stageNext()
        // Time the slot from when it really started, not from when the event arrived.
        val elapsed = System.currentTimeMillis() - event.timestamp
        val end = if (reloaded) reloadEnd else clock() + slotMs(asset) - elapsed
        slotEnd = end
        slotJob?.cancel()
        slotJob = scope.launch {
            if (asset.isWebPage && asset.isInteractive) {
                holdInteractive(asset, end)
            } else {
                delay(end - clock())
                playNext(asset.assetId)
            }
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
            // An interactive page is refreshed here (holdInteractive), so a refresh never lands
            // under someone's finger.
            refreshIntervalMs = asset.refreshIntervalS().takeIf { it > 0 && !asset.isInteractive }
                ?.let { it * MILLIS_PER_SECOND },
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
        const val INTERACTIVE_POLL_MS = 1_000L
        const val NANOS_PER_MILLI = 1_000_000L
    }
}
