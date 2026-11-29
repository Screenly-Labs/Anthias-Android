package io.screenly.anthias.android.backend.management

import android.util.Log
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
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
    val listenerSecret: String = ByteArray(32).also { SecureRandom().nextBytes(it) }
        .let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }

    private var serverSocket: SSLServerSocket? = null
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "m2m").apply { isDaemon = true } }

    @Synchronized
    fun start() {
        if (serverSocket != null) return
        val (key, cert) = NodeIdentity.ensure()
        val context = SSLContext.getInstance("TLS").apply {
            init(arrayOf(PinnedTls.FixedKeyManager(key) { arrayOf(cert) }), arrayOf(ControllerTrustManager()), null)
        }
        val socket = (context.serverSocketFactory.createServerSocket() as SSLServerSocket).apply {
            reuseAddress = true
            bind(InetSocketAddress(ManagementService.M2M_PORT), 50)
            enabledProtocols = supportedProtocols.filter { it == "TLSv1.2" || it == "TLSv1.3" }.toTypedArray()
        }
        serverSocket = socket
        Log.i(TAG, "Listening on port ${ManagementService.M2M_PORT}")
        pool.execute { acceptLoop(socket) }
    }

    @Synchronized
    fun stop() {
        serverSocket?.let {
            runCatching { it.close() }
            Log.i(TAG, "Closed port ${ManagementService.M2M_PORT}")
        }
        serverSocket = null
    }

    private fun acceptLoop(server: SSLServerSocket) {
        while (!server.isClosed) {
            val client = try {
                server.accept() as SSLSocket
            } catch (_: SocketException) {
                break
            } catch (e: IOException) {
                Log.w(TAG, "Accept failed", e)
                continue
            }
            // Before approval the token is the gate and a client certificate is optional
            // (Caddy's "request"); once approved one is required ("require_and_verify").
            if (service.isManaged) client.needClientAuth = true else client.wantClientAuth = true
            pool.execute { handle(client) }
        }
    }

    /** Checks the controller's client certificate during the handshake, once approved. */
    private inner class ControllerTrustManager : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            if (!service.isManaged) return
            val leaf = chain?.firstOrNull() ?: throw CertificateException("No client certificate")
            try {
                service.checkControllerCertificate(leaf)
            } catch (e: Pki.PkiException) {
                Log.w(TAG, "Refused a management connection: ${e.message}")
                throw CertificateException(e.message)
            }
        }

        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) =
            throw CertificateException("Not a client")

        override fun getAcceptedIssuers(): Array<X509Certificate> =
            if (service.isManaged) listOfNotNull(service.controllerCa()).toTypedArray() else emptyArray()
    }

    private fun handle(client: SSLSocket) {
        client.use {
            try {
                client.soTimeout = HEADER_TIMEOUT_MS
                client.startHandshake()
                val peer = runCatching { client.session.peerCertificates.firstOrNull() as? X509Certificate }.getOrNull()
                val input = BufferedInputStream(client.inputStream)
                val output = client.outputStream

                val head = readHead(input) ?: return
                val lines = head.split("\r\n")
                val requestLine = lines.first()
                val parts = requestLine.split(' ')
                if (parts.size != 3 || !parts[2].startsWith("HTTP/1.")) return respond(output, 400, "Bad request")
                val path = parts[1]
                if (!path.startsWith("/api/v2/")) return respond(output, 404, "Not found")

                val headers = lines.drop(1).filter { it.isNotEmpty() }.mapNotNull { line ->
                    val i = line.indexOf(':')
                    if (i <= 0) null else line.substring(0, i).trim() to line.substring(i + 1).trim()
                }
                if (headers.any { it.first.equals("Transfer-Encoding", true) }) {
                    return respond(output, 411, "Send a Content-Length")
                }
                val length = headers.firstOrNull { it.first.equals("Content-Length", true) }?.second?.toLongOrNull() ?: 0
                if (length < 0 || length > MAX_BODY_BYTES) return respond(output, 413, "Request too large")

                Socket("127.0.0.1", backendPort).use { backend ->
                    backend.soTimeout = BACKEND_TIMEOUT_MS
                    val forwarded = StringBuilder().append(requestLine).append("\r\n")
                    for ((name, value) in headers) {
                        if (name.lowercase() in DROPPED_HEADERS) continue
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
                    copyExactly(input, toBackend, length)
                    toBackend.flush()
                    backend.getInputStream().copyTo(output, 64 * 1024)
                    output.flush()
                }
            } catch (e: IOException) {
                Log.d(TAG, "Management connection ended: ${e.message}")
            }
        }
    }

    /** The request line and headers, up to the blank line; null if the client went away. */
    private fun readHead(input: InputStream): String? {
        val buffer = ByteArrayOutputStream()
        var match = 0
        while (buffer.size() < MAX_HEADER_BYTES) {
            val b = input.read()
            if (b < 0) return null
            buffer.write(b)
            match = when {
                b == '\r'.code && (match == 0 || match == 2) -> match + 1
                b == '\n'.code && (match == 1 || match == 3) -> match + 1
                else -> 0
            }
            if (match == 4) return buffer.toString(Charsets.ISO_8859_1.name()).removeSuffix("\r\n\r\n")
        }
        return null
    }

    private fun copyExactly(input: InputStream, output: OutputStream, count: Long) {
        var left = count
        val buffer = ByteArray(64 * 1024)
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

        /** Anthias's M2M_MAX_BODY_BYTES; uploads come in 8 MiB pieces. */
        private const val MAX_BODY_BYTES = 16L * 1024 * 1024
        private const val HEADER_TIMEOUT_MS = 30_000
        private const val BODY_TIMEOUT_MS = 120_000
        private const val BACKEND_TIMEOUT_MS = 180_000
    }
}
