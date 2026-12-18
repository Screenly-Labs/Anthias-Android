package io.screenly.labs.anthias.player

import io.screenly.labs.gapless.GaplessAsset
import io.screenly.labs.gapless.GaplessEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * gapless with a player that never confirms a cut: like the controller with a player composed,
 * each [play] is reported on screen once [readyTimeoutMs] runs out, so playback moves on in
 * virtual time. A later [play] or [stop] supersedes one still waiting.
 */
class FakeCuts(private val scope: CoroutineScope, private val readyTimeoutMs: Long) : Cuts {
    override val events = MutableSharedFlow<GaplessEvent>(extraBufferCapacity = 64)

    val played = mutableListOf<String>()
    val prepared = mutableListOf<String>()
    private var pending: Job? = null

    /** Assets refused with an IllegalArgumentException, as gapless refuses a value it can't play. */
    var refuse: Set<String> = emptySet()

    override fun play(asset: GaplessAsset) {
        require(asset.id !in refuse) { "Refused ${asset.id}" }
        played += asset.id
        pending?.cancel()
        pending = scope.launch {
            delay(readyTimeoutMs)
            events.emit(GaplessEvent.Started(asset, UUID.randomUUID()))
        }
    }

    override fun prepareNext(asset: GaplessAsset) {
        require(asset.id !in refuse) { "Refused ${asset.id}" }
        prepared += asset.id
    }

    override fun stop() {
        pending?.cancel()
    }
}
