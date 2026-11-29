package io.screenly.anthias.android.backend.management

import android.annotation.SuppressLint
import okhttp3.OkHttpClient
import java.net.Socket
import java.security.Principal
import java.security.PrivateKey
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509TrustManager

/**
 * TLS the way Anthias's management traffic does it: no CA chain and no
 * hostname, only the peer certificate's SHA-256 pinned from the join
 * information (`lib/pinned_http.py`), and, where asked, this device's
 * Keystore key presented as the client.
 */
object PinnedTls {
    private const val CONNECT_TIMEOUT_S = 10L

    /** Accepts exactly one server certificate, by its DER SHA-256. */
    @SuppressLint("CustomX509TrustManager") // certificate pinning: stricter than the platform's trust store, not looser
    class PinnedTrustManager(private val fingerprint: String) : X509TrustManager {
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            val leaf = chain?.firstOrNull() ?: throw CertificateException("No certificate")
            if (Pki.fingerprint(leaf) != fingerprint) {
                throw CertificateException("The controller's certificate does not match the one this screen joined.")
            }
        }

        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) =
            throw CertificateException("Not a server")

        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    /** Always offers one key and chain; the key may live in the Android Keystore. */
    class FixedKeyManager(
        private val key: PrivateKey,
        private val chain: () -> Array<X509Certificate>,
    ) : X509ExtendedKeyManager() {
        private val alias = "anthias"
        override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?) = arrayOf(alias)
        override fun chooseClientAlias(
            keyType: Array<out String>?,
            issuers: Array<out Principal>?,
            socket: Socket?
        ) = alias
        override fun chooseEngineClientAlias(
            keyType: Array<out String>?,
            issuers: Array<out Principal>?,
            engine: SSLEngine?
        ) = alias
        override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?) = arrayOf(alias)
        override fun chooseServerAlias(keyType: String?, issuers: Array<out Principal>?, socket: Socket?) =
            if (keyType == null || keyType.startsWith("EC")) alias else null
        override fun chooseEngineServerAlias(keyType: String?, issuers: Array<out Principal>?, engine: SSLEngine?) =
            if (keyType == null || keyType.startsWith("EC")) alias else null
        override fun getCertificateChain(alias: String?): Array<X509Certificate> = chain()
        override fun getPrivateKey(alias: String?): PrivateKey = key
    }

    fun okHttp(
        fingerprint: String,
        clientKey: PrivateKey? = null,
        clientChain: (() -> Array<X509Certificate>)? = null,
        builder: OkHttpClient.Builder.() -> Unit = {},
    ): OkHttpClient {
        val trust = PinnedTrustManager(fingerprint)
        val keys = if (clientKey != null && clientChain != null) {
            arrayOf(
                FixedKeyManager(clientKey, clientChain)
            )
        } else {
            null
        }
        val context = SSLContext.getInstance("TLS").apply { init(keys, arrayOf(trust), null) }
        return OkHttpClient.Builder()
            .sslSocketFactory(context.socketFactory, trust)
            .hostnameVerifier { _, _ -> true } // the pin replaces name checks, as in Anthias
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(CONNECT_TIMEOUT_S, TimeUnit.SECONDS)
            .apply(builder)
            .build()
    }
}
