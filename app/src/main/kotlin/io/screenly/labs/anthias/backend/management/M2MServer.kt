package io.screenly.labs.anthias.backend.management

import android.annotation.SuppressLint
import android.util.Log
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection.HTTP_BAD_REQUEST
import java.net.HttpURLConnection.HTTP_ENTITY_TOO_LARGE
import java.net.HttpURLConnection.HTTP_LENGTH_REQUIRED
import java.net.HttpURLConnection.HTTP_NOT_FOUND
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketException
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.concurrent.Executors
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager

/**
 * Port 8443, the management port a controller calls. It does what Caddy
 * does in front of Anthias: terminates TLS with this device's identity
 * certificate, checks the controller's client certificate once the screen
 * is approved, and passes each `/api/v2/...` request on to the app's own
 * API on port 8000 with two headers added:
 *
 * - `X-Anthias-Listener`: a per-process secret, so the API knows the
 *   request came through here and not straight to port 8000;
 * - `X-Anthias-Client-Cert`: the client certificate (DER, base64), if any.
 *
 * TLS is the platform's own (Conscrypt), and the private key stays in the
 * Android Keystore. One request per connection keeps the proxy simple; the
 * controller's HTTP client reconnects as needed.
 */
class M2MServer(
    private val service: ManagementService,
    private val backendPort: Int,
) {
    val listenerSecret: String = ByteArray(SECRET_BYTES).also { SecureRandom().nextBytes(it) }
        .let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }

    private var serverSocket: SSLServerSocket? = null

    /** The port the listener is open on, or null while it is closed. */
    @Volatile var port: Int? = null
        private set
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "m2m").apply { isDaemon = true } }

    @Synchronized
    fun start() {
        if (serverSocket != null) return
        val (key, cert) = NodeIdentity.ensure()
        val context = SSLContext.getInstance("TLS").apply {
            init(arrayOf(PinnedTls.FixedKeyManager(key) { arrayOf(cert) }), arrayOf(ControllerTrustManager()), null)
        }
        // Once a join request has gone out, the controller only knows the port it named.
        val controllerKnowsPort = service.state != ManagementStore.State.NONE
        val (bound, socket) = M2MPort.bindFirst(
            M2MPort.candidates(service.savedPort, controllerKnowsPort, skipDefault = service.castInstalled()),
            onBusy = { busy, next -> logBusy(busy, next, controllerKnowsPort) },
        ) { candidate ->
            val socket = context.serverSocketFactory.createServerSocket() as SSLServerSocket
            try {
                socket.reuseAddress = true
                socket.bind(InetSocketAddress(candidate), ACCEPT_BACKLOG)
            } catch (e: IOException) {
                runCatching { socket.close() }
                throw e
            }
            socket.apply {
                enabledProtocols = supportedProtocols.filter { it == "TLSv1.2" || it == "TLSv1.3" }.toTypedArray()
            }
        }
        service.m2mPort = bound
        serverSocket = socket
        port = bound
        Log.i(TAG, "Listening on port $bound")
        pool.execute { acceptLoop(socket) }
    }

    private fun logBusy(busy: Int, next: Int?, controllerKnowsPort: Boolean) {
        val what = "Port $busy is in use by another app (EADDRINUSE); Google Cast holds 8443 on many TV boxes"
        when {
            next != null -> Log.w(TAG, "$what. Trying $next.")
            controllerKnowsPort -> Log.e(
                TAG,
                "$what. The controller only reaches this screen on $busy, so it shows as unreachable until " +
                    "the port is free again, or until the screen leaves and joins again.",
            )
            else -> Log.e(TAG, "$what. No free port left from ${M2MPort.DEFAULT} to ${M2MPort.LAST}.")
        }
    }

    @Synchronized
    fun stop() {
        serverSocket?.let {
            runCatching { it.close() }
            Log.i(TAG, "Closed port $port")
        }
        serverSocket = null
        port = null
    }

    private fun acceptLoop(server: SSLServerSocket) {
        while (!server.isClosed) {
            val client = try {
                server.accept() as SSLSocket
            } catch (_: SocketException) {
                return // closed
            } catch (e: IOException) {
                Log.w(TAG, "Accept failed", e)
                null
            }
            if (client != null) {
                // Before approval the token is the gate and a client certificate is optional
                // (Caddy's "request"); once approved one is required ("require_and_verify").
                if (service.isManaged) client.needClientAuth = true else client.wantClientAuth = true
                pool.execute { handle(client) }
            }
        }
    }

    /** Checks the controller's client certificate during the handshake, once approved. */
    @SuppressLint(
        "CustomX509TrustManager"
    ) // only the controller's CA, unrevoked, for its pinned key (checkControllerCertificate)
    private inner class ControllerTrustManager : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            if (!service.isManaged) return
            val leaf = chain?.firstOrNull() ?: throw CertificateException("No client certificate")
            try {
                service.checkControllerCertificate(leaf)
            } catch (e: Pki.PkiException) {
                Log.w(TAG, "Refused a management connection: ${e.message}")
                throw CertificateException(e.message, e)
            }
        }

        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) =
            throw CertificateException("Not a client")

        override fun getAcceptedIssuers(): Array<X509Certificate> =
            if (service.isManaged) listOfNotNull(service.controllerCa).toTypedArray() else emptyArray()
    }

    private fun handle(client: SSLSocket) {
        client.use {
            try {
                client.soTimeout = HEADER_TIMEOUT_MS
                client.startHandshake()
                val peer = runCatching { client.session.peerCertificates.firstOrNull() as? X509Certificate }.getOrNull()
                val input = BufferedInputStream(client.inputStream)
                val output = client.outputStream
                val request = readHead(input)?.let(::parseRequest) ?: return
                val rejection = request.rejection
                if (rejection != null) {
                    respond(output, rejection.first, rejection.second)
                } else {
                    proxy(request, peer, client, input, output)
                }
            } catch (e: IOException) {
                Log.d(TAG, "Management connection ended: ${e.message}")
            }
        }
    }

    /** A request line and its headers; [rejection] is the status and message to answer instead of proxying. */
    private class Request(val requestLine: String, val headers: List<Pair<String, String>>) {
        val length: Long = headers.firstOrNull { it.first.equals("Content-Length", true) }?.second?.toLongOrNull() ?: 0

        val rejection: Pair<Int, String>? get() {
            val parts = requestLine.split(' ')
            return when {
                parts.size != REQUEST_LINE_PARTS || !parts[2].startsWith("HTTP/1.") -> HTTP_BAD_REQUEST to "Bad request"
                !parts[1].startsWith("/api/v2/") -> HTTP_NOT_FOUND to "Not found"
                headers.any {
                    it.first.equals(
                        "Transfer-Encoding",
                        true
                    )
                } -> HTTP_LENGTH_REQUIRED to "Send a Content-Length"
                length < 0 || length > MAX_BODY_BYTES -> HTTP_ENTITY_TOO_LARGE to "Request too large"
                else -> null
            }
        }
    }

    private fun parseRequest(head: String): Request {
        val lines = head.split("\r\n")
        val headers = lines.drop(1).filter { it.isNotEmpty() }.mapNotNull { line ->
            val i = line.indexOf(':')
            if (i <= 0) null else line.substring(0, i).trim() to line.substring(i + 1).trim()
        }
        return Request(lines.first(), headers)
    }

    /** Forwards the request to the HTTP server on [backendPort], with the listener and client-certificate headers. */
    private fun proxy(
        request: Request,
        peer: X509Certificate?,
        client: SSLSocket,
        input: InputStream,
        output: OutputStream
    ) {
        // nosemgrep: kotlin.lang.security.unencrypted-socket — loopback hop to this app's own HTTP server; TLS ends here, on the M2M port
        Socket(InetAddress.getLoopbackAddress(), backendPort).use { backend ->
            backend.soTimeout = BACKEND_TIMEOUT_MS
            val forwarded = StringBuilder().append(request.requestLine).append("\r\n")
            for ((name, value) in request.headers.filter { it.first.lowercase() !in DROPPED_HEADERS }) {
                forwarded.append(name).append(": ").append(value).append("\r\n")
            }
            forwarded.append("$LISTENER_HEADER: $listenerSecret\r\n")
            forwarded.append(
                "$CLIENT_CERT_HEADER: ${peer?.let { Base64.getEncoder().encodeToString(it.encoded) } ?: ""}\r\n"
            )
            forwarded.append("Connection: close\r\n\r\n")
            val toBackend = backend.getOutputStream()
            toBackend.write(forwarded.toString().toByteArray(Charsets.ISO_8859_1))
            client.soTimeout = BODY_TIMEOUT_MS
            copyExactly(input, toBackend, request.length)
            toBackend.flush()
            backend.getInputStream().copyTo(output, BUFFER_BYTES)
            output.flush()
        }
    }

    /** The request line and headers, up to the blank line; null if the client went away. */
    private fun readHead(input: InputStream): String? {
        val buffer = ByteArrayOutputStream()
        var matched = 0 // how much of HEAD_END the buffer ends with
        while (matched < HEAD_END.size && buffer.size() < MAX_HEADER_BYTES) {
            val b = input.read()
            if (b < 0) return null
            buffer.write(b)
            matched = when (b) {
                HEAD_END[matched].toInt() -> matched + 1
                HEAD_END[0].toInt() -> 1
                else -> 0
            }
        }
        return if (matched == HEAD_END.size) {
            buffer.toString(
                Charsets.ISO_8859_1.name()
            ).removeSuffix("\r\n\r\n")
        } else {
            null
        }
    }

    private fun copyExactly(input: InputStream, output: OutputStream, count: Long) {
        var left = count
        val buffer = ByteArray(BUFFER_BYTES)
        while (left > 0) {
            val n = input.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
            if (n < 0) throw IOException("The request body ended early")
            output.write(buffer, 0, n)
            left -= n
        }
    }

    private fun respond(output: OutputStream, code: Int, message: String) {
        val body = """{"detail":"$message"}"""
        output.write(
            (
                "HTTP/1.1 $code $message\r\nContent-Type: application/json\r\nContent-Length: ${body.length}\r\n" +
                    "Connection: close\r\n\r\n$body"
                ).toByteArray()
        )
        output.flush()
    }

    companion object {
        private const val TAG = "M2MServer"
        const val LISTENER_HEADER = "X-Anthias-Listener"
        const val CLIENT_CERT_HEADER = "X-Anthias-Client-Cert"
        private val DROPPED_HEADERS = setOf(
            LISTENER_HEADER.lowercase(),
            CLIENT_CERT_HEADER.lowercase(),
            "connection",
            "keep-alive",
            "proxy-connection",
            "upgrade",
        )
        private const val MAX_HEADER_BYTES = 32 * 1024
        private const val BUFFER_BYTES = 64 * 1024
        private const val SECRET_BYTES = 32
        private const val ACCEPT_BACKLOG = 50
        private const val REQUEST_LINE_PARTS = 3 // method, target, version
        private val HEAD_END = "\r\n\r\n".toByteArray(Charsets.ISO_8859_1)

        /** Anthias's M2M_MAX_BODY_BYTES; uploads come in 8 MiB pieces. */
        private const val MAX_BODY_BYTES = 16L * 1024 * 1024
        private const val HEADER_TIMEOUT_MS = 30_000
        private const val BODY_TIMEOUT_MS = 120_000
        private const val BACKEND_TIMEOUT_MS = 180_000
    }
}
