package io.screenly.labs.anthias.player

import io.screenly.labs.gapless.GaplessAsset
import io.screenly.labs.gapless.GaplessController
import io.screenly.labs.gapless.GaplessEvent
import kotlinx.coroutines.flow.Flow

/**
 * What [PlaybackScheduler] asks of gapless: [GaplessController] in the app. An interface of its
 * own so tests can stand in for gapless, whose controller only reports an asset on screen once a
 * `GaplessPlayer` is composed for it.
 */
interface Cuts {
    val events: Flow<GaplessEvent>

    /** Cuts to [asset] as soon as it can be shown. @throws IllegalArgumentException for an asset gapless refuses. */
    fun play(asset: GaplessAsset)

    /** Loads [asset] out of sight as the next one. @throws IllegalArgumentException as [play]. */
    fun prepareNext(asset: GaplessAsset)

    fun stop()
}

class ControllerCuts(val controller: GaplessController) : Cuts {
    override val events: Flow<GaplessEvent> get() = controller.events

    override fun play(asset: GaplessAsset) {
        controller.play(asset)
    }

    override fun prepareNext(asset: GaplessAsset) = controller.prepareNext(asset)

    override fun stop() = controller.stop()
}
