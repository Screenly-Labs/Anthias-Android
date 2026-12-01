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
}
