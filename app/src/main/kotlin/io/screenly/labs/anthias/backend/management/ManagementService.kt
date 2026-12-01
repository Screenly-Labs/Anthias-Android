package io.screenly.labs.anthias.backend.management

import android.util.Log
import io.ktor.http.HttpStatusCode
import io.screenly.labs.anthias.backend.validation.ApiError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.net.HttpURLConnection.HTTP_ACCEPTED
import java.net.HttpURLConnection.HTTP_FORBIDDEN
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Base64
import javax.net.ssl.SSLException

/**
 * The screen side of Anthias's multi-screen management (`lib/management.py`):
 * joining a controller, receiving its approval, renewals and revocation
 * lists, and leaving again.
 */
class ManagementService(
    private val store: ManagementStore,
    private val deviceName: () -> String,
    private val authEnabled: () -> Boolean,
) {
    /** Called when the state changes, so the management listener and the status connection follow it. */
    var onChange: (ManagementStore.State) -> Unit = {}

    /** The port the management listener is open on, or null while it isn't (set by the server). */
    var listeningPort: () -> Int? = { null }

    /** Whether a port is free to bind; a test replaces it. */
    var portIsFree: (Int) -> Boolean = M2MPort::canBind

    /** Whether Google Cast is installed and enabled, so 8443 is avoided (set by the server). */
    var castInstalled: () -> Boolean = { false }

    /** The port saved by the last listener, 0 for none (see [M2MPort.candidates]). */
    val savedPort: Int get() = store.m2mPort

    private val joinClient = JoinClient()

    @Volatile var joinInProgress = false
        private set

    val state: ManagementStore.State get() = effectiveState()

    data class JoinInfo(val url: String, val fingerprint: String, val secret: String, val name: String)

    // ---- state ----

    private fun effectiveState(): ManagementStore.State {
        val s = store.state
        if (s == ManagementStore.State.PENDING && System.currentTimeMillis() - store.requestedAt > PENDING_TTL_MS) {
            Log.i(TAG, "The join request expired unapproved")
            store.clear()
            return ManagementStore.State.NONE
        }
        return s
    }

    /** Whether the management port should be open: while joining, waiting for approval, or managed. */
    val listenerNeeded: Boolean get() = joinInProgress || state != ManagementStore.State.NONE

    val isManaged: Boolean get() = state == ManagementStore.State.APPROVED

    /**
     * The management port: 8443 unless something else held it when this screen joined (see [M2MPort]).
     * The listener saves the port it opened, since that is what the controller is told.
     */
    var m2mPort: Int
        get() = M2MPort.current(store.m2mPort)
        set(value) {
            store.m2mPort = value
        }

    /**
     * The management port to show: the one open now; once a join request is out, the one the
     * controller has; otherwise the one a join would take now, so a screen whose 8443 another app
     * holds (Google Cast) doesn't claim 8443.
     */
    fun reportedPort(): Int = listeningPort() ?: if (state != ManagementStore.State.NONE) {
        m2mPort
    } else {
        M2MPort.firstFree(M2MPort.candidates(savedPort, false, skipDefault = castInstalled()), portIsFree)
    }

    val controllerName: String get() = store.controllerName
    val controllerUrl: String get() = store.controllerUrl
    val controllerFingerprint: String get() = store.controllerFingerprint

    fun status(): JsonObject = buildJsonObject {
        val s = state
        put("state", s.name.lowercase())
        put("managed", s == ManagementStore.State.APPROVED)
        put("controller_name", if (s == ManagementStore.State.NONE) null else store.controllerName)
        put("controller_url", if (s == ManagementStore.State.NONE) null else controllerWebUrl())
        put("check_code", if (s == ManagementStore.State.NONE) null else store.checkCode)
        put("screen_fingerprint", runCatching { NodeIdentity.fingerprint }.getOrNull())
        put("port", reportedPort())
    }

    private fun controllerWebUrl(): String {
        val host = runCatching { URI(store.controllerUrl).host }.getOrNull() ?: return ""
        return "https://${if (':' in host) "[$host]" else host}/screens/"
    }

    // ---- joining ----

    @Suppress("ThrowsCount") // one throw per thing wrong with the join information, each with its own message
    private fun parseJoinInfo(raw: String): JoinInfo {
        val text = raw.filterNot { it.isWhitespace() }
        if (!text.startsWith(JOIN_PREFIX)) {
            throw bad(
                "That is not Anthias join information. Copy it from the controller's Screens page; " +
                    "it starts with \"$JOIN_PREFIX\".",
            )
        }
        val data = try {
            // The URL-safe decoder accepts the snippet without its padding.
            Json.parseToJsonElement(String(Base64.getUrlDecoder().decode(text.removePrefix(JOIN_PREFIX)))).jsonObject
        } catch (e: IllegalArgumentException) {
            // Bad base64 or bad JSON (SerializationException is an IllegalArgumentException)
            throw bad(
                "The join information is incomplete or damaged. Copy it again from the controller."
            ).also { it.initCause(e) }
        }
        if ((data["v"] as? JsonPrimitive)?.contentOrNull != "1") {
            throw bad("This join information is from a different Anthias version.")
        }
        val url = data.str("url").trim().trimEnd('/')
        val uri = runCatching { URI(url) }.getOrNull()
        if (uri?.scheme != "https" || uri.host.isNullOrBlank()) throw bad("The join information has no https address.")
        val fp = Pki.normalizeFingerprint(data.str("fp"))
            ?: throw bad("The join information has no valid certificate fingerprint.")
        val secret = data.str("secret").ifEmpty { throw bad("The join information has no secret.") }
        val name = collapseSpaces(data.str("name")).ifEmpty { uri.host }
        return JoinInfo(url, fp, secret, name.take(MAX_NAME_LEN))
    }

    suspend fun join(snippet: String, screenHost: String): JsonObject = withContext(Dispatchers.IO) {
        if (!authEnabled()) {
            throw bad(
                "Turn on authentication before joining a controller. While authentication is off the API is open " +
                    "to anyone on the network, so a controller token would not protect it.",
            )
        }
        if (state == ManagementStore.State.APPROVED) {
            throw bad("This screen is already managed by ${store.controllerName}. Leave management first.")
        }
        val info = parseJoinInfo(snippet)
        val host = screenHost.trim().takeIf { it.isNotEmpty() }?.also {
            if (it.length > MAX_HOST_LEN || it.any(Char::isWhitespace) || '/' in it) {
                throw bad("Enter this screen's address as an IP address or DNS name.")
            }
        }
        if (state == ManagementStore.State.PENDING) store.clear() // a new request replaces the old one

        val (key, cert) = NodeIdentity.ensure()
        val ownFp = Pki.fingerprint(cert)
        val token = ByteArray(TOKEN_BYTES).also { SecureRandom().nextBytes(it) }
            .let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }

        // The controller calls back on the management port with this token before it answers, so both
        // must be ready first.
        store.tokenHash = Pki.sha256Hex(token.toByteArray())
        joinInProgress = true
        onChange(state)
        val port = listeningPort() ?: run {
            abortJoin()
            throw bad(
                "This screen could not open a management port: ports ${M2MPort.DEFAULT}–${M2MPort.LAST} are " +
                    "all in use by other apps.",
            )
        }

        val payload = buildJsonObject {
            put("secret", info.secret)
            put("screen_name", deviceName().ifBlank { "Anthias ${ownFp.take(SHORT_FINGERPRINT_LEN)}" })
            put("screen_fp", ownFp)
            put("screen_port", port)
            put("token", token)
            put("screen_cert", Pki.certPem(cert))
            put("csr", Pki.makeCsr(key, cert.publicKey, ownFp, Pki.ROLE_SCREEN))
            if (host != null) put("screen_host", host)
        }
        recordPending(info, sendJoin(info, payload), ownFp)
        status()
    }

    /** Posts the join request to the controller, over TLS pinned to the join information's fingerprint. */
    private suspend fun sendJoin(info: JoinInfo, payload: JsonObject): JsonObject = try {
        val (code, body) = joinClient.post(info.url + JOIN_PATH, info.fingerprint, payload.toString())
        if (code != HTTP_ACCEPTED) throw bad(joinFailureReason(code, body))
        runCatching { Json.parseToJsonElement(body).jsonObject }.getOrDefault(JsonObject(emptyMap()))
    } catch (e: ApiError) {
        abortJoin()
        throw e
    } catch (e: JoinClient.CancelledException) {
        // Leave or Remove cancelled it and has already cleared the state; clearing it again here
        // could wipe a join started since.
        Log.i(TAG, "Join ${info.url}: cancelled")
        throw bad("The join was cancelled.").also { it.initCause(e) }
    } catch (e: SSLException) {
        Log.w(TAG, "Join ${info.url}: TLS/pin failure", e)
        abortJoin()
        throw bad(
            "The controller's certificate does not match the join information, so this screen did not connect. " +
                "Check the address, or copy the join information again.",
        )
    } catch (e: CancellationException) {
        abortJoin()
        throw e
    } catch (
        @Suppress("TooGenericExceptionCaught") // any other failure means the controller couldn't be reached
        e: Exception,
    ) {
        Log.w(TAG, "Join ${info.url}: connection failed", e)
        abortJoin()
        throw bad("Could not reach the controller at ${info.url}.").also { it.initCause(e) }
    }

    /** Stores what the controller answered and waits for its approval. */
    private fun recordPending(info: JoinInfo, confirmed: JsonObject, ownFp: String) {
        val code = Pki.checkCode(info.secret, info.fingerprint, ownFp)
        if (confirmed.str("check_code").let { it.isNotEmpty() && it != code }) {
            Log.w(TAG, "Join ${info.url}: the controller shows a different check code")
        }
        store.controllerName = collapseSpaces(confirmed.str("controller_name")).ifEmpty { info.name }.take(MAX_NAME_LEN)
        store.controllerUrl = info.url
        store.controllerFingerprint = info.fingerprint
        store.controllerSpki = controllerPin(confirmed.str("controller_certificate"), info.fingerprint)
        store.requestId = confirmed.str("request_id").take(MAX_REQUEST_ID_LEN)
        store.checkCode = code
        store.requestedAt = System.currentTimeMillis()
        store.state = ManagementStore.State.PENDING
        joinInProgress = false
        Log.i(TAG, "Asked to join controller ${store.controllerName} at ${info.url}; waiting for approval")
        onChange(state)
    }

    private fun collapseSpaces(text: String) = text.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")

    private fun abortJoin() {
        joinInProgress = false
        store.clear()
        onChange(state)
    }

    private fun joinFailureReason(code: Int, body: String): String {
        val detail = runCatching { Json.parseToJsonElement(body).jsonObject.str("detail") }.getOrDefault("")
        return when {
            code == HTTP_FORBIDDEN ->
                "The controller rejected the join information. It may have been regenerated; copy it again."
            detail.isNotEmpty() -> "The controller refused to add this screen: $detail"
            else -> "The controller refused to add this screen (HTTP $code)."
        }
    }

    /** SPKI pin of the controller certificate, but only if it is the one the join information pinned. */
    private fun controllerPin(pem: String, fingerprint: String): String {
        if (pem.isBlank()) return ""
        val cert = runCatching { Pki.loadCert(pem) }.getOrNull() ?: return ""
        if (Pki.fingerprint(cert) != fingerprint.lowercase()) {
            Log.w(TAG, "Ignoring a controller certificate that isn't the pinned one")
            return ""
        }
        return Pki.spkiSha256(cert.publicKey)
    }

    /** Records the controller's key from the certificate it presented, if it is the pinned one. */
    fun learnControllerPin(cert: X509Certificate) {
        if (store.controllerSpki.isNotEmpty() || state == ManagementStore.State.NONE) return
        if (Pki.fingerprint(cert) == store.controllerFingerprint) store.controllerSpki = Pki.spkiSha256(cert.publicKey)
    }

    // ---- calls from the controller (the management port) ----

    /** The bearer token is the one given to the controller, and the request it belongs to is still live. */
    fun isControllerToken(token: String?): Boolean {
        if (token.isNullOrEmpty() || store.tokenHash.isEmpty()) return false
        if (state == ManagementStore.State.NONE && !joinInProgress) return false
        return MessageDigest.isEqual(Pki.sha256Hex(token.toByteArray()).toByteArray(), store.tokenHash.toByteArray())
    }

    /** `POST /pairing/certificate`: the approval, or later a REST renewal. */
    @Synchronized
    @Suppress("ThrowsCount") // one throw per reason to refuse an approval, each with its own message
    fun installApproval(body: JsonObject) {
        val s = state
        if (s == ManagementStore.State.NONE) {
            throw bad(
                "This token does not belong to a join request.",
                HttpStatusCode.Forbidden
            )
        }
        val ca: X509Certificate
        val cert: X509Certificate
        val crlPem = body.str("crl")
        try {
            ca = Pki.loadCert(body.str("ca_certificate")).also(Pki::checkCa)
            cert = Pki.loadCert(body.str("certificate"))
            Pki.checkClientCert(cert, ca, Pki.ROLE_SCREEN, NodeIdentity.certificate.publicKey)
            val crl = Pki.loadCrl(crlPem)
            Pki.checkCrl(crl, ca)
            if (crl.isRevoked(cert)) throw bad("The certificate delivered is already revoked.")
        } catch (e: Pki.PkiException) {
            throw bad("The approval was not valid: ${e.message}").also { it.initCause(e) }
        }

        if (store.controllerSpki.isEmpty()) {
            store.controllerSpki = controllerPin(body.str("controller_certificate"), store.controllerFingerprint)
        }
        if (store.controllerSpki.isEmpty()) {
            throw bad(
                "The approval did not include the controller's pinned certificate. " +
                    "Update the controller to the same Anthias version as this screen.",
            )
        }

        if (s == ManagementStore.State.APPROVED) {
            val installed = controllerCa
            if (installed == null || Pki.fingerprint(installed) != Pki.fingerprint(ca)) {
                throw bad("The renewed certificate is from a different CA than the one this screen was approved with.")
            }
            storeCrl(crlPem)
            store.writeAtomically(store.clientCertFile, Pki.certPem(cert))
            Log.i(TAG, "Stored a renewed client certificate (REST)")
            return
        }

        store.writeAtomically(store.caFile, Pki.certPem(ca))
        store.writeAtomically(store.clientCertFile, Pki.certPem(cert))
        store.writeAtomically(store.crlFile, crlPem)
        collapseSpaces(body.str("controller_name")).take(MAX_NAME_LEN).takeIf { it.isNotEmpty() }
            ?.let { store.controllerName = it }
        store.state = ManagementStore.State.APPROVED
        Log.i(TAG, "Approved by controller ${store.controllerName}")
        onChange(state)
    }

    /** `DELETE /pairing` from the controller (removed, or the request was rejected), or Leave here. */
    fun leave(reason: String) {
        // A join still waiting on the controller is stopped now, not left to time out.
        if (joinClient.cancel()) Log.i(TAG, "Cancelled the join in flight: $reason")
        if (store.state == ManagementStore.State.NONE && !joinInProgress) return
        Log.i(TAG, "Leaving management: $reason")
        joinInProgress = false
        store.clear()
        onChange(state)
    }

    /**
     * `m2m_caller_allowed`: once approved, only a controller certificate from
     * the controller's CA, not revoked, and for the controller's pinned key.
     */
    @Suppress("ThrowsCount") // one throw per reason to refuse the controller, each with its own message
    fun checkControllerCertificate(cert: X509Certificate) {
        if (state != ManagementStore.State.APPROVED) return
        val ca = controllerCa ?: throw Pki.PkiException("This screen has no certificate for its controller.")
        Pki.checkClientCert(cert, ca, Pki.ROLE_CONTROLLER)
        val crl = runCatching { Pki.loadCrl(store.crlFile.readText()) }.getOrNull()
            ?: throw Pki.PkiException("This screen has no revocation list from its controller.")
        if (crl.isRevoked(cert)) throw Pki.PkiException("That controller certificate has been revoked.")
        if (store.controllerSpki.isEmpty()) {
            throw Pki.PkiException(
                "This screen has not pinned its controller's key yet. " +
                    "It does so the next time it connects to the controller.",
            )
        }
        if (!Pki.spkiMatches(cert, store.controllerSpki)) {
            throw Pki.PkiException("That certificate is not for this screen's controller.")
        }
    }

    val controllerCa: X509Certificate? get() = runCatching { Pki.loadCert(store.caFile.readText()) }.getOrNull()

    val clientCertificate: X509Certificate? get() = runCatching {
        Pki.loadCert(
            store.clientCertFile.readText()
        )
    }.getOrNull()

    /** A newer revocation list from the controller, if it is signed by its CA. */
    @Synchronized
    @Suppress("ReturnCount") // each reason to ignore a revocation list returns false
    fun storeCrl(pem: String): Boolean {
        val ca = controllerCa ?: return false
        val crl = try {
            Pki.loadCrl(pem).also { Pki.checkCrl(it, ca) }
        } catch (e: Pki.PkiException) {
            Log.w(TAG, "Ignoring a revocation list: ${e.message}")
            return false
        }
        val current = runCatching { Pki.loadCrl(store.crlFile.readText()) }.getOrNull()
        if (current != null && Pki.crlNumber(crl) < Pki.crlNumber(current)) return false
        store.writeAtomically(store.crlFile, pem)
        return true
    }

    /** A renewed client certificate, if it is for this device's key and from the controller's CA. */
    @Synchronized
    fun storeClientCert(pem: String): Boolean {
        val ca = controllerCa ?: return false
        return try {
            val cert = Pki.loadCert(pem)
            Pki.checkClientCert(cert, ca, Pki.ROLE_SCREEN, NodeIdentity.certificate.publicKey)
            store.writeAtomically(store.clientCertFile, Pki.certPem(cert))
            true
        } catch (e: Pki.PkiException) {
            Log.w(TAG, "Ignoring a renewed certificate: ${e.message}")
            false
        }
    }

    private fun bad(message: String, status: HttpStatusCode = HttpStatusCode.BadRequest) = ApiError.detail(
        message,
        status
    )

    private fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()

    companion object {
        private const val TAG = "Management"
        const val JOIN_PREFIX = "anthias-join:"
        const val JOIN_PATH = "/api/v2/controller/join"
        const val MAX_NAME_LEN = 80
        const val PENDING_TTL_MS = 25L * 3600 * 1000
        private const val MAX_HOST_LEN = 253 // a DNS name
        private const val MAX_REQUEST_ID_LEN = 64
        private const val TOKEN_BYTES = 32
        private const val SHORT_FINGERPRINT_LEN = 8
    }
}
