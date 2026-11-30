package io.screenly.labs.anthias.backend.management

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * A controller that accepts the TCP connection and never answers, as found on the test box: the
 * join must stop, and its connection close, within a second of being cancelled, not after the
 * 60 s read timeout.
 */
class JoinClientTest {
    private lateinit var server: ServerSocket
    private val accepted = CountDownLatch(1)
    private val closedByClient = CountDownLatch(1)

    @Before
    fun startSilentController() {
        server = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        Thread {
            runCatching {
                server.accept().use { socket: Socket ->
                    accepted.countDown()
                    // Read the TLS ClientHello and anything else, never answer; -1 means the client closed.
                    val input = socket.getInputStream()
                    while (input.read() >= 0) Unit
                    closedByClient.countDown()
                }
            }
        }.apply { isDaemon = true }.start()
    }

    @After
    fun stop() {
        server.close()
    }

    private val url get() = "https://127.0.0.1:${server.localPort}/api/v2/controller/join"

    @Test
    fun `cancel stops a join the controller never answers, and closes its connection`() = runBlocking {
        val client = JoinClient()
        val join = async(Dispatchers.IO) { runCatching { client.post(url, "00".repeat(32), "{}") } }
        assertTrue("the join never connected", accepted.await(5, TimeUnit.SECONDS))

        val start = System.nanoTime()
        assertTrue("nothing was in flight to cancel", client.cancel())
        val result = withTimeout(CANCEL_BUDGET_MS) { join.await() }
        val elapsedMs = (System.nanoTime() - start) / 1_000_000

        val error = result.exceptionOrNull() ?: fail("the join succeeded against a silent controller")
        assertTrue("expected CancelledException, got $error", error is JoinClient.CancelledException)
        assertTrue("the connection is still open", closedByClient.await(CANCEL_BUDGET_MS, TimeUnit.MILLISECONDS))
        assertTrue("took $elapsedMs ms", elapsedMs < CANCEL_BUDGET_MS)
    }

    @Test
    fun `cancelling the coroutine also closes the connection`() = runBlocking {
        val client = JoinClient()
        val join = async(Dispatchers.IO) { client.post(url, "00".repeat(32), "{}") }
        assertTrue("the join never connected", accepted.await(5, TimeUnit.SECONDS))

        val start = System.nanoTime()
        join.cancel()
        withTimeout(CANCEL_BUDGET_MS) { join.join() }
        assertTrue("the connection is still open", closedByClient.await(CANCEL_BUDGET_MS, TimeUnit.MILLISECONDS))
        assertTrue("took too long", (System.nanoTime() - start) / 1_000_000 < CANCEL_BUDGET_MS)
    }

    @Test
    fun `cancel with nothing in flight does nothing`() {
        assertTrue(!JoinClient().cancel())
    }

    private companion object {
        const val CANCEL_BUDGET_MS = 1_000L
    }
}
