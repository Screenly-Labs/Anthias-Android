package io.screenly.anthias.android.backend.management

import org.bouncycastle.asn1.ASN1Integer
import org.bouncycastle.asn1.ASN1OctetString
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x500.X500NameBuilder
import org.bouncycastle.asn1.x500.style.BCStyle
import org.bouncycastle.asn1.x509.Extension
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import org.bouncycastle.pkcs.jcajce.JcaPKCS10CertificationRequestBuilder
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.cert.CertificateFactory
import java.security.cert.X509CRL
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.Date

/**
 * The certificate rules Anthias's `lib/pki.py` applies, with the platform's
 * own X.509 and CRL classes doing the parsing and signature checks.
 * BouncyCastle is used only to build a signing request and to read names
 * and the CRL number, which the platform API doesn't expose.
 */
@Suppress("TooManyFunctions") // the one place that touches JCA and Bouncy Castle: certificates, CRLs, CSRs and pins
object Pki {
    private const val PEM_LINE_LENGTH = 64
    private const val MAX_COMMON_NAME = 64 // X.520 ub-common-name
    private const val CHECK_CODE_LENGTH = 12
    private const val CHECK_CODE_GROUP = 4

    const val ORG = "Anthias"
    const val ROLE_CONTROLLER = "anthias-controller"
    const val ROLE_SCREEN = "anthias-screen"
    const val MAX_PEM_BYTES = 16 * 1024
    const val MAX_CRL_BYTES = 48 * 1024

    /** Renew the client certificate when fewer than 30 days are left. */
    const val RENEW_BEFORE_MS = 30L * 24 * 3600 * 1000

    class PkiException(message: String) : Exception(message)

    private val factory: CertificateFactory get() = CertificateFactory.getInstance("X.509")

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /** SHA-256 of the whole certificate (DER): what join information and pins carry. */
    fun fingerprint(cert: X509Certificate): String = sha256Hex(cert.encoded)

    /** SHA-256 of the SubjectPublicKeyInfo (DER): Anthias's key pin. */
    fun spkiSha256(key: PublicKey): String = sha256Hex(key.encoded)

    fun spkiMatches(cert: X509Certificate, pin: String): Boolean = pin.isNotBlank() &&
        MessageDigest.isEqual(spkiSha256(cert.publicKey).toByteArray(), pin.trim().lowercase().toByteArray())

    fun samePublicKey(a: PublicKey, b: PublicKey): Boolean = a.encoded.contentEquals(b.encoded)

    fun normalizeFingerprint(value: String): String? =
        value.trim().lowercase().replace(":", "").takeIf { Regex("^[0-9a-f]{64}$").matches(it) }

    // ---- PEM ----

    fun pem(type: String, der: ByteArray): String {
        val body = Base64.getMimeEncoder(PEM_LINE_LENGTH, "\n".toByteArray()).encodeToString(der)
        return "-----BEGIN $type-----\n$body\n-----END $type-----\n"
    }

    fun certPem(cert: X509Certificate) = pem("CERTIFICATE", cert.encoded)

    fun crlPem(crl: X509CRL) = pem("X509 CRL", crl.encoded)

    fun loadCert(pem: String): X509Certificate {
        if (pem.isBlank() || pem.length > MAX_PEM_BYTES) throw PkiException("The certificate is missing or too large.")
        return try {
            factory.generateCertificate(ByteArrayInputStream(pem.toByteArray())) as X509Certificate
        } catch (_: Exception) {
            throw PkiException("That is not a PEM certificate.")
        }
    }

    fun loadDerCert(der: ByteArray): X509Certificate =
        factory.generateCertificate(ByteArrayInputStream(der)) as X509Certificate

    fun loadCrl(pem: String): X509CRL {
        if (pem.isBlank() || pem.length > MAX_CRL_BYTES) {
            throw PkiException(
                "The revocation list is missing or too large."
            )
        }
        return try {
            factory.generateCRL(ByteArrayInputStream(pem.toByteArray())) as X509CRL
        } catch (_: Exception) {
            throw PkiException("That is not a PEM revocation list.")
        }
    }

    // ---- names, roles, signing requests ----

    private fun x500(cert: X509Certificate) = X500Name.getInstance(cert.subjectX500Principal.encoded)

    /** The OU, when it is one of Anthias's two roles. */
    fun roleOf(cert: X509Certificate): String {
        val rdn = x500(cert).getRDNs(BCStyle.OU).firstOrNull() ?: return ""
        val role = rdn.first.value.toString()
        return if (role == ROLE_CONTROLLER || role == ROLE_SCREEN) role else ""
    }

    /** `O=Anthias, OU=<role>, CN=<common name>`, signed with the (Keystore) key. */
    fun makeCsr(key: PrivateKey, publicKey: PublicKey, commonName: String, role: String): String {
        val subject = X500NameBuilder(BCStyle.INSTANCE)
            .addRDN(BCStyle.O, ORG)
            .addRDN(BCStyle.OU, role)
            .addRDN(BCStyle.CN, commonName.take(MAX_COMMON_NAME))
            .build()
        val signer = JcaContentSignerBuilder("SHA256withECDSA").build(key)
        val csr = JcaPKCS10CertificationRequestBuilder(subject, publicKey).build(signer)
        return pem("CERTIFICATE REQUEST", csr.encoded)
    }

    // ---- checks (lib/pki.py) ----

    private fun signedBy(cert: X509Certificate, ca: X509Certificate): Boolean = try {
        cert.verify(ca.publicKey)
        true
    } catch (_: Exception) {
        false
    }

    fun checkCa(ca: X509Certificate) {
        if (ca.basicConstraints < 0 || !signedBy(ca, ca)) {
            throw PkiException(
                "That certificate is not a self-signed CA."
            )
        }
    }

    fun checkClientCert(
        cert: X509Certificate,
        ca: X509Certificate,
        role: String,
        publicKey: PublicKey? = null,
        at: Date = Date(),
    ) {
        if (!signedBy(cert, ca)) throw PkiException("The certificate was not issued by this CA.")
        if (roleOf(cert) != role) throw PkiException("The certificate is not a $role certificate.")
        if (at.before(cert.notBefore) || at.after(cert.notAfter)) {
            throw PkiException(
                "The certificate is expired or not yet valid."
            )
        }
        if (publicKey != null && !samePublicKey(cert.publicKey, publicKey)) {
            throw PkiException("The certificate is not for this device's key.")
        }
    }

    fun checkCrl(crl: X509CRL, ca: X509Certificate) {
        try {
            crl.verify(ca.publicKey)
        } catch (_: Exception) {
            throw PkiException("The revocation list is not signed by this CA.")
        }
    }

    fun crlNumber(crl: X509CRL): Long {
        val raw = crl.getExtensionValue(Extension.cRLNumber.id) ?: return 0
        return ASN1Integer.getInstance(ASN1OctetString.getInstance(raw).octets).value.toLong()
    }

    fun needsRenewal(cert: X509Certificate, now: Long = System.currentTimeMillis()): Boolean =
        cert.notAfter.time - now < RENEW_BEFORE_MS

    /** `pki.check_code`: the 12-character code both devices show so a person can compare them. */
    fun checkCode(secret: String, controllerFp: String, screenFp: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(
            "anthias-check-code-v1\u0000".toByteArray() + secret.toByteArray() + byteArrayOf(0) +
                controllerFp.lowercase().toByteArray() + byteArrayOf(0) + screenFp.lowercase().toByteArray()
        )
        return base32(digest).take(CHECK_CODE_LENGTH).chunked(CHECK_CODE_GROUP).joinToString("-")
    }

    @Suppress("MagicNumber") // RFC 4648 base32: 8-bit bytes regrouped into 5-bit symbols
    private fun base32(data: ByteArray): String {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        val out = StringBuilder()
        var buffer = 0
        var bits = 0
        for (b in data) {
            buffer = (buffer shl 8) or (b.toInt() and 0xff)
            bits += 8
            while (bits >= 5) {
                out.append(alphabet[(buffer shr (bits - 5)) and 31])
                bits -= 5
            }
        }
        if (bits > 0) out.append(alphabet[(buffer shl (5 - bits)) and 31])
        return out.toString()
    }
}
