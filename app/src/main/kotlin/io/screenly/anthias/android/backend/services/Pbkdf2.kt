@file:Suppress("MagicNumber") // FIPS 180-4 and RFC 2104/8018: SHA-256 constants, block sizes and bit positions

package io.screenly.anthias.android.backend.services

import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * PBKDF2-HMAC-SHA256 for one 32-byte block (RFC 8018): the same result as
 * `SecretKeyFactory("PBKDF2WithHmacSHA256")` and Django, much faster.
 *
 * The HMAC key pads are hashed once; each of the iterations is then two
 * SHA-256 compressions on preset states, with no allocation and no call into
 * native code. Calling the platform's `Mac` 260,000 times cost 8.5 s per
 * sign-in on a 32-bit TV box, nearly all of it per-call overhead.
 */
internal fun pbkdf2Sha256(password: String, salt: String, iterations: Int): String {
    val key = password.toByteArray().let {
        if (it.size > 64) {
            java.security.MessageDigest.getInstance(
                "SHA-256"
            ).digest(it)
        } else {
            it
        }
    }
    val ipad = ByteArray(64) { i -> ((if (i < key.size) key[i].toInt() else 0) xor 0x36).toByte() }
    val opad = ByteArray(64) { i -> ((if (i < key.size) key[i].toInt() else 0) xor 0x5c).toByte() }
    val innerState = Sha256.H0.copyOf().also { Sha256.compress(it, Sha256.words(ipad)) }
    val outerState = Sha256.H0.copyOf().also { Sha256.compress(it, Sha256.words(opad)) }

    // U1 = HMAC(salt || INT(1)), the only message longer than one digest; use the platform's Mac for it.
    val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(password.toByteArray(), "HmacSHA256")) }
    val u1 = mac.doFinal(salt.toByteArray() + byteArrayOf(0, 0, 0, 1))

    val u = IntArray(8) { i -> Sha256.int(u1, i * 4) }
    val acc = u.copyOf()
    val block = IntArray(16)
    val state = IntArray(8)
    repeat(iterations - 1) {
        // inner = SHA256(ipad || U): one block, 32 bytes of U + padding for a 96-byte message.
        innerState.copyInto(state)
        u.copyInto(block)
        block[8] = 0x80000000.toInt()
        for (i in 9..14) block[i] = 0
        block[15] = (64 + 32) * 8
        Sha256.compress(state, block)
        // outer = SHA256(opad || inner)
        state.copyInto(block, 0, 0, 8)
        outerState.copyInto(state)
        block[8] = 0x80000000.toInt()
        for (i in 9..14) block[i] = 0
        block[15] = (64 + 32) * 8
        Sha256.compress(state, block)
        state.copyInto(u)
        for (i in 0 until 8) acc[i] = acc[i] xor u[i]
    }
    val out = ByteArray(32)
    for (i in 0 until 8) for (b in 0 until 4) out[i * 4 + b] = (acc[i] ushr (24 - 8 * b)).toByte()
    return Base64.getEncoder().encodeToString(out)
}

/** The SHA-256 compression function (FIPS 180-4), for [pbkdf2Sha256]. */
internal object Sha256 {
    val H0 = intArrayOf(
        0x6a09e667,
        -0x4498517b,
        0x3c6ef372,
        -0x5ab00ac6,
        0x510e527f,
        -0x64fa9774,
        0x1f83d9ab,
        0x5be0cd19,
    )
    private val K = intArrayOf(
        0x428a2f98, 0x71374491, -0x4a3f0431, -0x164a245b, 0x3956c25b, 0x59f111f1, -0x6dc07d5c, -0x54e3a12b,
        -0x27f85568, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, -0x7f214e02, -0x6423f959, -0x3e640e8c,
        -0x1b64963f, -0x1041b87a, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
        -0x67c1aeae, -0x57ce3993, -0x4ffcd838, -0x40a68039, -0x391ff40d, -0x2a586eb9, 0x06ca6351, 0x14292967,
        0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, -0x7e3d36d2, -0x6d8dd37b,
        -0x5d40175f, -0x57e599b5, -0x3db47490, -0x3893ae5d, -0x2e6d17e7, -0x2966f9dc, -0xbf1ca7b, 0x106aa070,
        0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
        0x748f82ee, 0x78a5636f, -0x7b3787ec, -0x7338fdf8, -0x6f410006, -0x5baf9315, -0x41065c09, -0x398e870e,
    )
    private val w = ThreadLocal.withInitial { IntArray(64) }

    fun int(b: ByteArray, o: Int) = ((b[o].toInt() and 0xff) shl 24) or ((b[o + 1].toInt() and 0xff) shl 16) or
        ((b[o + 2].toInt() and 0xff) shl 8) or (b[o + 3].toInt() and 0xff)

    fun words(block: ByteArray) = IntArray(16) { int(block, it * 4) }

    fun compress(h: IntArray, block: IntArray) {
        val w = w.get()
        for (i in 0 until 16) w[i] = block[i]
        for (i in 16 until 64) {
            val s0 = Integer.rotateRight(w[i - 15], 7) xor Integer.rotateRight(w[i - 15], 18) xor (w[i - 15] ushr 3)
            val s1 = Integer.rotateRight(w[i - 2], 17) xor Integer.rotateRight(w[i - 2], 19) xor (w[i - 2] ushr 10)
            w[i] = w[i - 16] + s0 + w[i - 7] + s1
        }
        var a = h[0]
        var b = h[1]
        var c = h[2]
        var d = h[3]
        var e = h[4]
        var f = h[5]
        var g = h[6]
        var hh = h[7]
        for (i in 0 until 64) {
            val t1 = hh + (Integer.rotateRight(e, 6) xor Integer.rotateRight(e, 11) xor Integer.rotateRight(e, 25)) +
                ((e and f) xor (e.inv() and g)) + K[i] + w[i]
            val t2 = (Integer.rotateRight(a, 2) xor Integer.rotateRight(a, 13) xor Integer.rotateRight(a, 22)) +
                ((a and b) xor (a and c) xor (b and c))
            hh = g
            g = f
            f = e
            e = d + t1
            d = c
            c = b
            b = a
            a = t1 + t2
        }
        h[0] += a
        h[1] += b
        h[2] += c
        h[3] += d
        h[4] += e
        h[5] += f
        h[6] += g
        h[7] += hh
    }
}
