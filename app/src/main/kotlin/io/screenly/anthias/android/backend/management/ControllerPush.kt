package io.screenly.anthias.android.backend.management

import android.util.Log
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
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import kotlin.random.Random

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
            delay((delayS * Random.nextDouble(0.8, 1.2) * 1000).toLong())
            val cap = if (System.currentTimeMillis() < fastUntil) FAST_RETRY_MAX_S else RETRY_MAX_S
            delayS = minOf(delayS * 2, cap)
        }
    }

    private suspend fun currentCoroutineContextActive() = kotlin.coroutines.coroutineContext.isActive

    /** One connection; true if it opened. */
    private suspend fun session(): Boolean {
        val cert = service.clientCertificate() ?: return false
        val uri = URI(service.controllerUrl)
        val url = "wss://${uri.rawAuthority}$PATH"
        val client = PinnedTls.okHttp(service.controllerFingerprint, NodeIdentity.privateKey, { arrayOf(cert) }) {
            pingInterval(PING_INTERVAL_S, TimeUnit.SECONDS)
            readTimeout(0, TimeUnit.SECONDS)
            connectTimeout(OPEN_TIMEOUT_S, TimeUnit.SECONDS)
        }
        val events = Channel<Event>(Channel.UNLIMITED)
        val ws = client.newWebSocket(
            Request.Builder().url(url).header("User-Agent", "Anthias screen push").build(),
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) { events.trySend(Event.Open(response)) }
                override fun onMessage(webSocket: WebSocket, text: String) { events.trySend(Event.Message(text)) }
                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(1000, null)
                    events.trySend(Event.Closed("closed by the controller ($code $reason)"))
                }
                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    events.trySend(
                        Event.Closed("closed ($code)")
                    )
                }
                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    events.trySend(Event.Closed(t.message ?: t.javaClass.simpleName))
                }
            },
        )
        try {
            val first = withTimeoutOrNull(OPEN_TIMEOUT_S * 1000 + 5_000) { events.receive() }
            if (first !is Event.Open) {
                Log.i(
                    TAG,
                    "Could not open the status connection to $url: ${(first as? Event.Closed)?.reason ?: "timed out"}"
                )
                return false
            }
            (first.response.handshake?.peerCertificates?.firstOrNull() as? X509Certificate)?.let(
                service::learnControllerPin
            )
            Log.i(TAG, "Pushing status to the controller at $url")

            ws.send(message("hello", health()))
            var sentFlags = warnings()
            var sentAt = System.currentTimeMillis()
            var renewalSent = false
            var nextBeat = System.currentTimeMillis() + HEARTBEAT_MS

            while (true) {
                val wait = (nextBeat - System.currentTimeMillis()).coerceAtLeast(0)
                when (val event = withTimeoutOrNull(wait) { events.receive() }) {
                    is Event.Closed -> {
                        Log.i(TAG, "Status connection ended: ${event.reason}")
                        return true
                    }
                    is Event.Message -> if (handle(event.text) == "certificate") {
                        // Reconnect with the new certificate; that retires the old one on the controller.
                        ws.close(1000, null)
                        return true
                    }
                    is Event.Open -> Unit
                    null -> {
                        nextBeat = System.currentTimeMillis() + HEARTBEAT_MS
                        if (!service.isManaged || service.clientCertificate()?.let(Pki::fingerprint) != Pki.fingerprint(cert)) {
                            ws.close(1000, null)
                            return true
                        }
                        if (!renewalSent && Pki.needsRenewal(cert)) {
                            val (key, node) = NodeIdentity.ensure()
                            ws.send(
                                JsonObject(
                                    mapOf(
                                        "type" to JsonPrimitive("renew"),
                                        "csr" to JsonPrimitive(Pki.makeCsr(key, node.publicKey, Pki.fingerprint(node), Pki.ROLE_SCREEN)),
                                    )
                                ).toString()
                            )
                            renewalSent = true
                        }
                        val flags = warnings()
                        if (flags != sentFlags || System.currentTimeMillis() - sentAt >= HEALTH_PUSH_MAX_MS) {
                            ws.send(message("health", health()))
                            sentFlags = flags
                            sentAt = System.currentTimeMillis()
                        } else {
                            ws.send("""{"type":"heartbeat"}""")
                        }
                    }
                }
            }
        } finally {
            ws.cancel()
            events.close()
            client.dispatcher.executorService.shutdown()
        }
    }

    private fun message(type: String, health: Map<String, JsonElement>) =
        JsonObject(mapOf("type" to JsonPrimitive(type), "health" to JsonObject(health))).toString()

    private fun handle(raw: String): String {
        val message = runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return ""
        val type = (message["type"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val text = { key: String -> (message[key] as? JsonPrimitive)?.contentOrNull }
        when (type) {
            "crl" -> text(
                "crl"
            )?.let { if (service.storeCrl(it)) Log.i(TAG, "Stored a new revocation list from the controller") }
            "certificate" -> {
                val pem = text("certificate") ?: return ""
                if (!service.storeClientCert(pem)) return ""
                Log.i(TAG, "Stored a renewed client certificate")
            }
        }
        return type
    }

    companion object {
        private const val TAG = "ControllerPush"
        const val PATH = "/api/v2/controller/ws"
        private const val HEARTBEAT_MS = 60_000L
        private const val HEALTH_PUSH_MAX_MS = 15 * 60_000L
        private const val RETRY_MIN_S = 5.0
        private const val RETRY_MAX_S = 300.0
        private const val FAST_RETRY_MAX_S = 20.0
        private const val FAST_RETRY_WINDOW_MS = 10 * 60_000L
        private const val OPEN_TIMEOUT_S = 20L
        private const val PING_INTERVAL_S = 30L
    }
}
