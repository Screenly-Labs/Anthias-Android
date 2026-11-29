package io.screenly.anthias.android.player

import io.screenly.anthias.android.backend.database.AssetEntity
import io.screenly.anthias.android.backend.models.isActive
import java.time.Instant
import java.time.ZoneId
import kotlin.random.Random

/**
 * What plays next, by Anthias's rules: enabled assets in `play_order`,
 * skipping those not active right now (dates, days, time of day). With
 * shuffle on, the order is reshuffled each time the playlist wraps.
 *
 * Pure: no Android, no coroutines, so it is tested on the JVM.
 */
class Playlist(
    private val random: Random = Random.Default,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
) {
    private var assets: List<AssetEntity> = emptyList()
    private var order: List<String> = emptyList()
    private var shuffle = false

    val isEmpty: Boolean get() = assets.isEmpty()

    fun update(newAssets: List<AssetEntity>, shuffle: Boolean) {
        val ids = newAssets.sortedBy { it.playOrder }.map { it.assetId }
        val sameSet = ids.toSet() == order.toSet()
        assets = newAssets
        if (shuffle && (!this.shuffle || !sameSet)) {
            order = ids.shuffled(random)
        } else if (!shuffle) {
            order = ids
        }
        this.shuffle = shuffle
    }

    fun get(id: String): AssetEntity? = assets.firstOrNull { it.assetId == id }

    fun hasActive(now: Instant = Instant.now()): Boolean = assets.any { it.isActive(now, zone()) }

    /** The next active asset after [currentId] (from the top when null or gone); wraps. */
    fun next(currentId: String?, now: Instant = Instant.now()): AssetEntity? {
        if (order.isEmpty()) return null
        val start = order.indexOf(currentId)
        for (step in 1..order.size) {
            val i = start + step
            if (shuffle && i >= order.size && start >= 0) {
                // A new pass: reshuffle, keeping the asset that just played off the front when possible.
                order = order.shuffled(random).let { o ->
                    if (o.size > 1 && o.first() == currentId) o.drop(1) + o.first() else o
                }
                return firstActive(order, now)
            }
            val asset = get(order[Math.floorMod(i, order.size)]) ?: continue
            if (asset.isActive(now, zone())) return asset
        }
        return null
    }

    /** The active asset before [currentId]; wraps. */
    fun previous(currentId: String?, now: Instant = Instant.now()): AssetEntity? {
        if (order.isEmpty()) return null
        val start = order.indexOf(currentId).let { if (it < 0) 0 else it }
        for (step in 1..order.size) {
            val asset = get(order[Math.floorMod(start - step, order.size)]) ?: continue
            if (asset.isActive(now, zone())) return asset
        }
        return null
    }

    private fun firstActive(ids: List<String>, now: Instant): AssetEntity? =
        ids.firstNotNullOfOrNull { id -> get(id)?.takeIf { it.isActive(now, zone()) } }
}
