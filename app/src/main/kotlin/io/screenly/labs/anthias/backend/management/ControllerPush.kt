package io.screenly.labs.anthias.backend.management

import android.util.Log
import io.screenly.labs.anthias.backend.models.MILLIS_PER_SECOND
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.net.URI
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import kotlin.random.asKotlinRandom

/**
 * The status connection a managed screen keeps open to its controller
 * (`lib/push.py`): `wss://<controller>:8443/api/v2/controller/ws`,
 * authenticated by the controller-issued client certificate (Keystore key),
 * with the controller pinned by fingerprint.
 *
 * Sends `hello` with health on connect, then every minute a `heartbeat`, or
 * `health` when the set of warnings changed or 15 minutes passed. Asks once
 * per connection for a new certificate when fewer than 30 days are left.
 * Stores the revocation lists and certificates the controller sends.
 */
class ControllerPush(
    private val service: ManagementService,
    private val health: () -> Map<String, JsonElement>,
    private val warnings: () -> Set<String>,
) {
    private sealed interface Event {
        data class Open(val response: Response) : Event
        data class Message(val text: String) : Event
        data class Closed(val reason: String) : Event
    }

    private var job: Job? = null

    @Synchronized
    fun start(scope: CoroutineScope) {
        if (job?.isActive == true) return
        job = scope.launch { runForever() }
    }

    @Synchronized
    fun stop() {
        job?.cancel()
        job = null
    }

    private suspend fun runForever() {
        var delayS = RETRY_MIN_S
        var fastUntil = 0L
        while (currentCoroutineContextActive()) {
            val opened = runCatching { session() }.onFailure { Log.i(TAG, "Status connection ended: ${it.message}") }
                .getOrDefault(false)
            if (!service.isManaged) return
            if (opened) {
                delayS = RETRY_MIN_S
                fastUntil = System.currentTimeMillis() + FAST_RETRY_WINDOW_MS
            }
            delay((delayS * jitter.nextDouble(JITTER_MIN, JITTER_MAX) * MILLIS_PER_SECOND).toLong())
            val cap = if (System.currentTimeMillis() < fastUntil) FAST_RETRY_MAX_S else RETRY_MAX_S
            delayS = minOf(delayS * 2, cap)
        }
    }

    private suspend fun currentCoroutineContextActive() = kotlin.coroutines.coroutineContext.isActive

    /** What the heartbeat has sent so far on one connection. */
    private class SentState(var flags: Set<String>, var at: Long, var renewal: Boolean = false)

    /** One connection; true if it opened. */
    private suspend fun session(): Boolean {
        val cert = service.clientCertificate ?: return false
        val url = "wss://${URI(service.controllerUrl).rawAuthority}$PATH"
        val client = PinnedTls.okHttp(service.controllerFingerprint, NodeIdentity.privateKey, { arrayOf(cert) }) {
            pingInterval(PING_INTERVAL_S, TimeUnit.SECONDS)
            readTimeout(0, TimeUnit.SECONDS)
            connectTimeout(OPEN_TIMEOUT_S, TimeUnit.SECONDS)
        }
        val events = Channel<Event>(Channel.UNLIMITED)
        val ws = client.newWebSocket(
            Request.Builder().url(url).header("User-Agent", "Anthias screen push").build(),
            listener(events),
        )
        try {
            if (!awaitOpen(events, url)) return false
            ws.send(message("hello", health()))
            val sent = SentState(warnings(), System.currentTimeMillis())
            var nextBeat = System.currentTimeMillis() + HEARTBEAT_MS
            while (true) {
                val wait = (nextBeat - System.currentTimeMillis()).coerceAtLeast(0)
                val keepOpen = when (val event = withTimeoutOrNull(wait) { events.receive() }) {
                    is Event.Closed -> false.also { Log.i(TAG, "Status connection ended: ${event.reason}") }
                    // Reconnect with a renewed certificate; that retires the old one on the controller.
                    is Event.Message -> handle(event.text) != "certificate"
                    is Event.Open -> true
                    null -> {
                        nextBeat = System.currentTimeMillis() + HEARTBEAT_MS
                        heartbeat(ws, cert, sent)
                    }
                }
                if (!keepOpen) {
                    ws.close(NORMAL_CLOSURE, null)
                    return true
                }
            }
        } finally {
            ws.cancel()
            events.close()
            client.dispatcher.executorService.shutdown()
        }
    }

    private fun listener(events: Channel<Event>) = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            events.trySend(Event.Open(response))
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            events.trySend(Event.Message(text))
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(NORMAL_CLOSURE, null)
            events.trySend(Event.Closed("closed by the controller ($code $reason)"))
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            events.trySend(Event.Closed("closed ($code)"))
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            events.trySend(Event.Closed(t.message ?: t.javaClass.simpleName))
        }
    }

    /** Waits for the connection to open and learns the controller's certificate from it. */
    private suspend fun awaitOpen(events: Channel<Event>, url: String): Boolean {
        val first = withTimeoutOrNull(OPEN_TIMEOUT_S * MILLIS_PER_SECOND + OPEN_GRACE_MS) { events.receive() }
        if (first !is Event.Open) {
            val reason = (first as? Event.Closed)?.reason ?: "timed out"
            Log.i(TAG, "Could not open the status connection to $url: $reason")
            return false
        }
        (first.response.handshake?.peerCertificates?.firstOrNull() as? X509Certificate)?.let(
            service::learnControllerPin
        )
        Log.i(TAG, "Pushing status to the controller at $url")
        return true
    }

    /**
     * Sends health when the warnings changed or it's been a while, a heartbeat otherwise, and a
     * renewal request once the certificate is due. False when this connection should end: the
     * screen left management or its certificate changed.
     */
    private fun heartbeat(ws: WebSocket, cert: X509Certificate, sent: SentState): Boolean {
        val current = service.clientCertificate?.let(Pki::fingerprint)
        if (!service.isManaged || current != Pki.fingerprint(cert)) return false
        if (!sent.renewal && Pki.needsRenewal(cert)) {
            val (key, node) = NodeIdentity.ensure()
            val csr = Pki.makeCsr(key, node.publicKey, Pki.fingerprint(node), Pki.ROLE_SCREEN)
            ws.send(JsonObject(mapOf("type" to JsonPrimitive("renew"), "csr" to JsonPrimitive(csr))).toString())
            sent.renewal = true
        }
        val flags = warnings()
        if (flags != sent.flags || System.currentTimeMillis() - sent.at >= HEALTH_PUSH_MAX_MS) {
            ws.send(message("health", health()))
            sent.flags = flags
            sent.at = System.currentTimeMillis()
        } else {
            ws.send("""{"type":"heartbeat"}""")
        }
        return true
    }

    private fun message(type: String, health: Map<String, JsonElement>) =
        JsonObject(mapOf("type" to JsonPrimitive(type), "health" to JsonObject(health))).toString()

    private fun handle(raw: String): String {
        val message = runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return ""
        val type = (message["type"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val text = { key: String -> (message[key] as? JsonPrimitive)?.contentOrNull }
        when (type) {
            "crl" -> text("crl")?.let {
                if (service.storeCrl(it)) Log.i(TAG, "Stored a new revocation list from the controller")
            }
            "certificate" -> {
                // Only a certificate that was stored ends the connection (the caller reconnects with it).
                if (text("certificate")?.let(service::storeClientCert) != true) return ""
                Log.i(TAG, "Stored a renewed client certificate")
            }
        }
        return type
    }

    companion object {
        private const val TAG = "ControllerPush"
        private val jitter = SecureRandom().asKotlinRandom()
        const val PATH = "/api/v2/controller/ws"
        private const val HEARTBEAT_MS = 60_000L
        private const val HEALTH_PUSH_MAX_MS = 15 * 60_000L
        private const val RETRY_MIN_S = 5.0
        private const val RETRY_MAX_S = 300.0
        private const val FAST_RETRY_MAX_S = 20.0
        private const val FAST_RETRY_WINDOW_MS = 10 * 60_000L
        private const val OPEN_TIMEOUT_S = 20L
        private const val PING_INTERVAL_S = 30L
        private const val OPEN_GRACE_MS = 5_000L
        private const val NORMAL_CLOSURE = 1000 // WebSocket close code
        private const val JITTER_MIN = 0.8
        private const val JITTER_MAX = 1.2
    }
}
