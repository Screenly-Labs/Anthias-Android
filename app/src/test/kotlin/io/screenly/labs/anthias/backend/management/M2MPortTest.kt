package io.screenly.labs.anthias.backend.management

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.net.BindException

class M2MPortTest {
    @Test
    fun `8443 first, then the rest of the range, when nothing is saved`() {
        assertEquals((8443..8452).toList(), M2MPort.candidates(saved = 0, controllerKnowsPort = false))
    }

    @Test
    fun `a saved port is tried first, so the port stays the same across restarts`() {
        assertEquals(
            listOf(8444, 8443) + (8445..8452),
            M2MPort.candidates(saved = 8444, controllerKnowsPort = false),
        )
    }

    @Test
    fun `once the controller has the port, only that port is tried`() {
        assertEquals(listOf(8444), M2MPort.candidates(saved = 8444, controllerKnowsPort = true))
        // A screen joined before the port could move is on 8443.
        assertEquals(listOf(8443), M2MPort.candidates(saved = 0, controllerKnowsPort = true))
    }

    @Test
    fun `a saved port outside the range counts as unset`() {
        assertEquals(8443, M2MPort.current(9000))
        assertEquals(8443, M2MPort.current(-1))
        assertEquals(8452, M2MPort.current(8452))
    }

    @Test
    fun `binds the first free port and reports each busy one`() {
        val busy = mutableListOf<Pair<Int, Int?>>()
        val (port, value) = M2MPort.bindFirst(
            M2MPort.candidates(saved = 0, controllerKnowsPort = false),
            onBusy = { p, next -> busy += p to next },
        ) { p -> if (p < 8445) throw BindException("Address already in use") else "socket $p" }

        assertEquals(8445, port)
        assertEquals("socket 8445", value)
        assertEquals(listOf(8443 to 8444, 8444 to 8445), busy)
    }

    @Test
    fun `when every port is busy the last bind error is thrown`() {
        val busy = mutableListOf<Pair<Int, Int?>>()
        assertThrows(BindException::class.java) {
            M2MPort.bindFirst(listOf(8444), onBusy = { p, next -> busy += p to next }) {
                throw BindException("Address already in use")
            }
        }
        assertEquals(listOf(8444 to null), busy)
    }

    @Test
    fun `the port to report is the first free one, as a join would take it`() {
        val ports = M2MPort.candidates(saved = 0, controllerKnowsPort = false)
        assertEquals(8443, M2MPort.firstFree(ports) { true })
        // Google Cast holds 8443.
        assertEquals(8444, M2MPort.firstFree(ports) { it != 8443 })
        // A saved port stays first while it is free.
        assertEquals(8445, M2MPort.firstFree(M2MPort.candidates(saved = 8445, controllerKnowsPort = false)) { true })
        // Nothing free: the first, which a join then reports as taken.
        assertEquals(8443, M2MPort.firstFree(ports) { false })
    }

    @Test
    fun `a port another socket holds can't be bound`() {
        java.net.ServerSocket(0).use { held ->
            assertEquals(false, M2MPort.canBind(held.localPort))
        }
    }

    @Test
    fun `with Cast installed and no saved port, 8443 is skipped, even while still free after boot`() {
        val ports = M2MPort.candidates(saved = 0, controllerKnowsPort = false, skipDefault = true)
        assertEquals((8444..8452).toList(), ports)
        assertEquals(8444, M2MPort.firstFree(ports) { true })
    }

    @Test
    fun `with Cast installed, a saved port is still preferred, 8443 included`() {
        assertEquals(
            listOf(8445, 8444) + (8446..8452),
            M2MPort.candidates(saved = 8445, controllerKnowsPort = false, skipDefault = true),
        )
        // A screen that joined on 8443 before Cast was there keeps it.
        assertEquals(8443, M2MPort.candidates(saved = 8443, controllerKnowsPort = false, skipDefault = true).first())
        // Once the controller has the port, only that one.
        assertEquals(listOf(8443), M2MPort.candidates(saved = 0, controllerKnowsPort = true, skipDefault = true))
    }
}
