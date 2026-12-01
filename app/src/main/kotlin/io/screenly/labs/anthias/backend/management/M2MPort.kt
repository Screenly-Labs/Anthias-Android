package io.screenly.labs.anthias.backend.management

import java.io.IOException
import java.net.BindException
import java.net.InetSocketAddress
import java.net.ServerSocket

/**
 * Which port the management listener uses. Anthias uses 8443, but on boxes with Google Cast built in
 * (`com.google.android.apps.mediashell`) Cast already holds it. A screen that isn't joined yet then
 * takes the next free port up to [LAST] and tells the controller which one in the join request
 * (`screen_port`). Once the controller has it, the port is kept: it is saved, and only that port is
 * tried again. Pure, so it is tested on the JVM.
 */
object M2MPort {
    const val DEFAULT = 8443

    /** The controller accepts `screen_port` from [DEFAULT] to here. */
    const val LAST = 8452

    val RANGE = DEFAULT..LAST

    /** [saved], or [DEFAULT] when nothing usable was saved. */
    fun current(saved: Int): Int = if (saved in RANGE) saved else DEFAULT

    /**
     * The ports to try, in order: the saved one first. While [controllerKnowsPort] (a join request
     * sent, or approved), only that one, since the controller calls nothing else.
     */
    fun candidates(saved: Int, controllerKnowsPort: Boolean): List<Int> {
        val first = current(saved)
        return if (controllerKnowsPort) listOf(first) else listOf(first) + RANGE.filter { it != first }
    }

    /**
     * The port the listener would take if it opened now: the first of [ports] that [isFree], or the
     * first one when none is (the join then fails with every port in use).
     */
    fun firstFree(ports: List<Int>, isFree: (Int) -> Boolean): Int = ports.firstOrNull(isFree) ?: ports.first()

    /** Whether [port] can be bound right now, as the listener binds it. */
    fun canBind(port: Int): Boolean = try {
        ServerSocket().use {
            it.reuseAddress = true
            it.bind(InetSocketAddress(port))
        }
        true
    } catch (_: IOException) {
        false
    }

    /**
     * Binds the first of [ports] that [bind] can, and returns that port with what [bind] returned.
     * [onBusy] hears about each port that is in use, with the next one to try (null for none).
     * Rethrows the last [BindException] when every port is in use.
     */
    fun <T> bindFirst(ports: List<Int>, onBusy: (port: Int, next: Int?) -> Unit, bind: (Int) -> T): Pair<Int, T> {
        require(ports.isNotEmpty())
        var lastError: BindException? = null
        ports.forEachIndexed { i, port ->
            try {
                return port to bind(port)
            } catch (e: BindException) {
                lastError = e
                onBusy(port, ports.getOrNull(i + 1))
            }
        }
        throw checkNotNull(lastError)
    }
}
