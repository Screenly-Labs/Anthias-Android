package io.screenly.anthias.android.player

import io.screenly.anthias.android.backend.database.AssetEntity
import io.screenly.anthias.android.backend.models.isActive
import io.screenly.anthias.android.backend.models.normalizeTime
import io.screenly.anthias.android.backend.models.playDaysList
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import kotlin.random.Random

/**
 * What plays next, by Anthias's rules: enabled assets in `play_order`,
 * skipping those not active right now (dates, days, time of day). With
 * shuffle on, every asset plays once per pass, in a new order each pass.
 *
 * [next] and [previous] only look: the scheduler asks for the next asset
 * both to preload it and to cut to it, and both must get the same answer.
 * The playlist moves on in [onStarted], once an asset is really on screen.
 *
 * Pure: no Android, no coroutines, so it is tested on the JVM.
 */
class Playlist(
    private val random: Random = Random.Default,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
) {
    private var assets: List<AssetEntity> = emptyList()

    /** This pass, in the order it plays. */
    private var order: List<String> = emptyList()

    /** The next pass's order (shuffle only), fixed ahead of time so preloading and the cut agree. */
    private var upcoming: List<String> = emptyList()
    private var shuffle = false

    /** The asset last on screen, and its position in [order]. When it has since left the playlist,
     *  [position] is where it was: the asset after it comes next. */
    private var lastId: String? = null
    private var position = -1

    val isEmpty: Boolean get() = assets.isEmpty()

    fun update(newAssets: List<AssetEntity>, shuffle: Boolean) {
        val ids = newAssets.sortedBy { it.playOrder }.map { it.assetId }
        val idSet = ids.toSet()
        val previousOrder = order
        assets = newAssets
        order = when {
            !shuffle -> ids
            // Shuffle just turned on: a fresh pass.
            !this.shuffle -> ids.shuffled(random)
            // Keep this pass's order: drop what's gone, and play anything new at the end of it.
            else -> order.filter { it in idSet } + ids.filterNot { it in order }.shuffled(random)
        }
        upcoming = if (shuffle) {
            if (this.shuffle && upcoming.toSet() == idSet) upcoming else ids.shuffled(random)
        } else {
            emptyList()
        }
        this.shuffle = shuffle
        position = positionOf(lastId, previousOrder)
    }

    fun get(id: String): AssetEntity? = assets.firstOrNull { it.assetId == id }

    fun hasActive(now: Instant = Instant.now()): Boolean = assets.any { it.isActive(now, zone()) }

    /**
     * The next active asset after [currentId]: from the top when it's null or unknown, and after
     * where it was when it has just left the playlist. Wraps; with shuffle, into the next pass.
     */
    fun next(currentId: String?, now: Instant = Instant.now()): AssetEntity? {
        if (order.isEmpty()) return null
        val start = indexFor(currentId)
        for (step in 1..order.size) {
            val i = start + step
            if (shuffle && i >= order.size && start >= 0) return firstOfNextPass(currentId, now)
            val asset = get(order[Math.floorMod(i, order.size)]) ?: continue
            if (asset.isActive(now, zone())) return asset
        }
        return null
    }

    /** [assetId] is now on screen. Starts the next pass when the cut to it crossed the end of this one. */
    fun onStarted(assetId: String, now: Instant = Instant.now()) {
        val previous = lastId
        val inThisPass = order.indexOf(assetId) > position
        if (shuffle && previous != null && !inThisPass && firstOfNextPass(previous, now)?.assetId == assetId) {
            // The asset that ended the last pass was kept off the front of this one; play it last instead.
            order = upcoming.let { if (it.indexOf(previous) in 0 until it.indexOf(assetId)) it - previous + previous else it }
            upcoming = order.shuffled(random)
        }
        lastId = assetId
        position = order.indexOf(assetId)
    }

    /** The active asset before [currentId]; wraps. */
    fun previous(currentId: String?, now: Instant = Instant.now()): AssetEntity? {
        if (order.isEmpty()) return null
        val start = indexFor(currentId).let { if (it < 0) 0 else if (currentId !in order) it + 1 else it }
        for (step in 1..order.size) {
            val asset = get(order[Math.floorMod(start - step, order.size)]) ?: continue
            if (asset.isActive(now, zone())) return asset
        }
        return null
    }

    /**
     * Milliseconds until an asset may become active: the soonest future start date, time-window
     * opening or midnight (play days) among the assets. Null when nothing is pending.
     */
    fun msUntilNextChange(now: Instant = Instant.now()): Long? {
        val zone = zone()
        val local = now.atZone(zone)
        val nowMs = now.toEpochMilli()
        val candidates = mutableListOf<Long>()
        for (asset in assets) {
            if (!asset.isEnabled || asset.endDate <= nowMs) continue
            if (asset.startDate > nowMs) candidates += asset.startDate - nowMs
            asset.playTimeFrom?.let(::normalizeTime)?.let { from ->
                var opens = local.toLocalDate().atTime(LocalTime.parse(from)).atZone(zone)
                if (!opens.isAfter(local)) opens = opens.plusDays(1)
                candidates += opens.toInstant().toEpochMilli() - nowMs
            }
            if (asset.playDaysList().size < 7) {
                candidates += local.toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - nowMs
            }
        }
        return candidates.minOrNull()
    }

    /** Where [currentId] is in [order]; for the asset that just left, the position before its successor. */
    private fun indexFor(currentId: String?): Int = when {
        currentId == null -> -1
        currentId in order -> order.indexOf(currentId)
        currentId == lastId -> position
        else -> -1
    }

    /**
     * Where [id] stands in [order] after an update: its own index if it's still there, else just
     * before the first asset that followed it in [previousOrder].
     */
    private fun positionOf(id: String?, previousOrder: List<String>): Int {
        if (id == null) return -1
        order.indexOf(id).let { if (it >= 0) return it }
        val was = previousOrder.indexOf(id)
        if (was < 0) return -1
        val successor = order.indexOfFirst { previousOrder.indexOf(it) > was }
        return if (successor < 0) order.size - 1 else successor - 1
    }

    /** The first active asset of the next pass, keeping [currentId] off its front when there's a choice. */
    private fun firstOfNextPass(currentId: String?, now: Instant): AssetEntity? {
        val active = upcoming.mapNotNull { id -> get(id)?.takeIf { it.isActive(now, zone()) } }
        return if (active.size > 1 && active.first().assetId == currentId) active[1] else active.firstOrNull()
    }
}
