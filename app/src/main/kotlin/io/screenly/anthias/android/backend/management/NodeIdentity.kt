package io.screenly.anthias.android.backend.management

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.BasicConstraints
import org.bouncycastle.asn1.x509.ExtendedKeyUsage
import org.bouncycastle.asn1.x509.Extension
import org.bouncycastle.asn1.x509.GeneralName
import org.bouncycastle.asn1.x509.GeneralNames
import org.bouncycastle.asn1.x509.KeyPurposeId
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Date

/**
 * This device's long-lived identity, as `lib/node_identity.py` makes it:
 * an ECDSA P-256 key and a self-signed certificate valid for ten years.
 *
 * The key is made inside the Android Keystore (hardware-backed where the
 * device has it) and never leaves it. The same key serves port 8443, signs
 * the request for the controller-issued client certificate, and
 * authenticates this screen to its controller.
 */
object NodeIdentity {
    private const val TAG = "NodeIdentity"
    private const val ALIAS = "anthias-node"
    private const val VALIDITY_MS = 3650L * 24 * 3600 * 1000
    private const val COMMON_NAME_PREFIX = "Anthias node"
    private const val NAME_SUFFIX_BYTES = 4

    /** A positive serial under 160 bits, as RFC 5280 allows at most 20 octets. */
    private const val SERIAL_BITS = 159

    /** Valid from a little before now, for peers whose clock is behind. */
    private const val CLOCK_SKEW_MS = 5 * 60_000L

    private val keyStore: KeyStore by lazy { KeyStore.getInstance("AndroidKeyStore").apply { load(null) } }

    @Synchronized
    fun ensure(): Pair<PrivateKey, X509Certificate> {
        val key = keyStore.getKey(ALIAS, null) as? PrivateKey
        val cert = keyStore.getCertificate(ALIAS) as? X509Certificate
        return if (key != null && cert != null && isNodeCertificate(cert)) key to cert else generate()
    }

    /** The self-signed identity made by [generate], not a certificate the controller issued. */
    private fun isNodeCertificate(cert: X509Certificate) =
        Pki.roleOf(cert).isEmpty() && cert.subjectX500Principal.name.contains(COMMON_NAME_PREFIX)

    val privateKey: PrivateKey get() = ensure().first
    val certificate: X509Certificate get() = ensure().second
    val fingerprint: String get() = Pki.fingerprint(certificate)

    private fun generate(): Pair<PrivateKey, X509Certificate> {
        val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
        generator.initialize(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                // TLS 1.2 and 1.3 sign with these; NONE lets the platform's TLS hash for itself.
                .setDigests(
                    KeyProperties.DIGEST_NONE,
                    KeyProperties.DIGEST_SHA256,
                    KeyProperties.DIGEST_SHA384,
                    KeyProperties.DIGEST_SHA512,
                )
                .build()
        )
        val pair = generator.generateKeyPair()

        val commonName = COMMON_NAME_PREFIX + " " + ByteArray(NAME_SUFFIX_BYTES).also {
            SecureRandom().nextBytes(it)
        }.joinToString("") { "%02x".format(it) }
        val name = X500Name("CN=$commonName")
        val now = System.currentTimeMillis()
        val builder = JcaX509v3CertificateBuilder(
            name,
            BigInteger(SERIAL_BITS, SecureRandom()).add(BigInteger.ONE),
            Date(now - CLOCK_SKEW_MS),
            Date(now + VALIDITY_MS),
            name,
            pair.public,
        )
            .addExtension(
                Extension.subjectAlternativeName,
                false,
                GeneralNames(GeneralName(GeneralName.dNSName, commonName.lowercase().replace(' ', '-')))
            )
            .addExtension(Extension.basicConstraints, true, BasicConstraints(false))
            .addExtension(Extension.extendedKeyUsage, false, ExtendedKeyUsage(KeyPurposeId.id_kp_serverAuth))
        val signer = JcaContentSignerBuilder("SHA256withECDSA").build(pair.private)
        val cert = JcaX509CertificateConverter().getCertificate(builder.build(signer))

        // Keep the key where it is and put our certificate next to it.
        keyStore.setKeyEntry(ALIAS, pair.private, null, arrayOf(cert))
        Log.i(TAG, "Generated the node identity ${Pki.fingerprint(cert)}")
        return pair.private to cert
    }
}
