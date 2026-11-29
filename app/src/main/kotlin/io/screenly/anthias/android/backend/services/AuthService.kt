package io.screenly.anthias.android.backend.services

import android.content.Context
import android.util.Log
import io.screenly.anthias.android.backend.validation.ApiError
import io.screenly.anthias.android.backend.validation.JsonFields
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Sign-in for the web UI and API on port 8000, as Anthias's `auth_basic`:
 * one operator, a username and a password, turned on and off in the device
 * settings. Browsers sign in once and get a session cookie; API clients
 * send HTTP Basic credentials with each request.
 *
 * The password is stored as a Django-format PBKDF2-SHA256 hash
 * (`pbkdf2_sha256$<iterations>$<salt>$<hash>`), computed with the
 * platform's own `SecretKeyFactory`, in the app's private preferences.
 */
class AuthService private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("anthias_auth", Context.MODE_PRIVATE)
    private val random = SecureRandom()

    /** Session token → expiry (ms). In memory: an app restart signs browsers out. */
    private val sessions = ConcurrentHashMap<String, Long>()

    /** SHA-256 of recently verified Basic credentials → expiry, so PBKDF2 runs once, not per request. */
    private val verifiedBasic = ConcurrentHashMap<String, Long>()

    @Volatile private var failures = 0

    @Volatile private var lockedUntil = 0L

    val enabled: Boolean get() = prefs.getString(KEY_HASH, null) != null && prefs.getString(KEY_USER, null) != null

    val username: String get() = if (enabled) prefs.getString(KEY_USER, "") ?: "" else ""

    // ---- checking requests ----

    fun isValidSession(token: String?): Boolean {
        if (token.isNullOrEmpty()) return false
        val expiry = sessions[token] ?: return false
        if (expiry < System.currentTimeMillis()) {
            sessions.remove(token)
            return false
        }
        sessions[token] = System.currentTimeMillis() + SESSION_TTL_MS // sliding
        return true
    }

    /** `Authorization: Basic …` with the operator's credentials. */
    fun isValidBasic(header: String?): Boolean {
        if (header == null || !header.startsWith("Basic ", ignoreCase = true)) return false
        val decoded = runCatching { String(Base64.getDecoder().decode(header.substring(6).trim())) }.getOrNull() ?: return false
        val i = decoded.indexOf(':')
        if (i < 0) return false
        val key = sha256(decoded)
        verifiedBasic[key]?.let { if (it > System.currentTimeMillis()) return true else verifiedBasic.remove(key) }
        if (!checkCredentials(decoded.substring(0, i), decoded.substring(i + 1))) return false
        verifiedBasic[key] = System.currentTimeMillis() + BASIC_CACHE_MS
        return true
    }

    // ---- signing in and out ----

    /** Returns a new session token, or throws a 400/429 the way a login form expects. */
    @Synchronized
    fun login(username: String, password: String): String {
        val now = System.currentTimeMillis()
        if (now < lockedUntil) {
            throw ApiError.detail(
                "Too many failed sign-in attempts. Try again in a minute.",
                io.ktor.http.HttpStatusCode.TooManyRequests
            )
        }
        if (!checkCredentials(username, password)) {
            failures++
            if (failures >= MAX_FAILURES) {
                lockedUntil = now + LOCKOUT_MS
                failures = 0
                Log.w(TAG, "Sign-in locked for a minute after repeated failures")
            }
            throw ApiError.detail("Wrong username or password.", io.ktor.http.HttpStatusCode.Unauthorized)
        }
        failures = 0
        val token = ByteArray(
            32
        ).also(random::nextBytes).let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }
        sessions[token] = now + SESSION_TTL_MS
        return token
    }

    fun logout(token: String?) {
        if (token != null) sessions.remove(token)
    }

    private fun checkCredentials(username: String, password: String): Boolean {
        val storedUser = prefs.getString(KEY_USER, null) ?: return false
        val stored = prefs.getString(KEY_HASH, null) ?: return false
        val userOk = MessageDigest.isEqual(username.toByteArray(), storedUser.toByteArray())
        val passOk = verify(password, stored) // always run, so timing doesn't tell whether the user exists
        return userOk && passOk
    }

    // ---- changing the settings (Anthias's apply_auth_settings) ----

    /**
     * Applies `auth_backend`, `username`, `password`, `password_2` and
     * `current_password` from a device-settings PATCH. Returns true if
     * anything changed (existing sessions are then ended).
     */
    @Synchronized
    fun applySettings(f: JsonFields): Boolean {
        val backend = f.string("auth_backend", allowBlank = true)
        val newUser = f.string("username", allowBlank = true).orEmpty()
        val newPass = f.string("password", allowBlank = true).orEmpty()
        val confirm = f.string("password_2", allowBlank = true).orEmpty()
        val current = f.string("current_password", allowBlank = true).orEmpty()
        if (backend != null && backend !in setOf("", "auth_basic")) {
            throw ApiError.field("auth_backend", "\"$backend\" is not a valid choice.")
        }
        val wantOn = when (backend) {
            null -> enabled
            else -> backend == "auth_basic"
        }

        if (!enabled) {
            if (!wantOn) return false
            if (newUser.isEmpty()) throw ApiError.error("Must provide username")
            if (newPass.isEmpty()) throw ApiError.error("Must provide password")
            if (newPass != confirm) throw ApiError.error("Passwords do not match!")
            checkStrength(newUser, newPass)
            store(newUser, newPass)
            Log.i(TAG, "Authentication turned on")
            return true
        }

        // Already on: any change needs the current password.
        val changing = !wantOn || newPass.isNotEmpty() || (newUser.isNotEmpty() && newUser != username)
        if (!changing) return false
        if (current.isEmpty() || !verify(current, prefs.getString(KEY_HASH, "")!!)) {
            throw ApiError.error("Must supply the current password to change authentication settings.")
        }
        if (!wantOn) {
            prefs.edit().remove(KEY_USER).remove(KEY_HASH).apply()
            endAllSessions()
            Log.i(TAG, "Authentication turned off")
            return true
        }
        val user = newUser.ifEmpty { username }
        if (newPass.isNotEmpty()) {
            if (newPass != confirm) throw ApiError.error("Passwords do not match!")
            checkStrength(user, newPass)
            store(user, newPass)
        } else {
            prefs.edit().putString(KEY_USER, user).apply()
        }
        endAllSessions()
        return true
    }

    /** For the adb-only reset receiver: forget the credentials. */
    fun reset() {
        prefs.edit().remove(KEY_USER).remove(KEY_HASH).apply()
        endAllSessions()
        Log.w(TAG, "Authentication reset from adb")
    }

    private fun endAllSessions() {
        sessions.clear()
        verifiedBasic.clear()
    }

    private fun checkStrength(user: String, password: String) {
        // The gist of Django's default validators: length, not all digits, not the username, not a common one.
        when {
            password.length < 8 -> throw ApiError.error(
                "This password is too short. It must contain at least 8 characters."
            )
            password.all(Char::isDigit) -> throw ApiError.error("This password is entirely numeric.")
            password.equals(
                user,
                ignoreCase = true
            ) -> throw ApiError.error("The password is too similar to the username.")
            password.lowercase() in COMMON -> throw ApiError.error("This password is too common.")
        }
    }

    private fun store(user: String, password: String) {
        prefs.edit().putString(KEY_USER, user).putString(KEY_HASH, hash(password)).apply()
    }

    // ---- Django-format PBKDF2 ----

    private fun hash(password: String, iterations: Int = ITERATIONS): String {
        val salt = ByteArray(
            16
        ).also(random::nextBytes).let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }
        return "pbkdf2_sha256\$$iterations\$$salt\$${pbkdf2(password, salt, iterations)}"
    }

    private fun verify(password: String, stored: String): Boolean {
        val parts = stored.split('$')
        if (parts.size != 4 || parts[0] != "pbkdf2_sha256") return false
        val iterations = parts[1].toIntOrNull() ?: return false
        return MessageDigest.isEqual(pbkdf2(password, parts[2], iterations).toByteArray(), parts[3].toByteArray())
    }

    private fun pbkdf2(password: String, salt: String, iterations: Int) = pbkdf2Sha256(password, salt, iterations)

    private fun sha256(s: String) = MessageDigest.getInstance(
        "SHA-256"
    ).digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    companion object {
        @Volatile private var instance: AuthService? = null

        /** One per process, so the adb reset ends the sessions the server holds. */
        fun get(context: Context): AuthService =
            instance ?: synchronized(this) { instance ?: AuthService(context.applicationContext).also { instance = it } }

        private const val TAG = "AuthService"
        const val SESSION_COOKIE = "anthias_session"
        private const val KEY_USER = "username"
        private const val KEY_HASH = "password_hash"

        /** Django 4.0's count: a fraction of a second on a TV box, paid once per sign-in. */
        private const val ITERATIONS = 260_000
        private const val SESSION_TTL_MS = 14L * 24 * 3600 * 1000
        private const val BASIC_CACHE_MS = 5 * 60_000L
        private const val MAX_FAILURES = 5
        private const val LOCKOUT_MS = 60_000L
        private val COMMON = setOf(
            "password",
            "password1",
            "12345678",
            "qwertyuiop",
            "anthias123",
            "iloveyou",
            "admin123",
            "letmein1"
        )
    }
}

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

    fun int(b: ByteArray, o: Int) =
        ((b[o].toInt() and 0xff) shl 24) or ((b[o + 1].toInt() and 0xff) shl 16) or ((b[o + 2].toInt() and 0xff) shl 8) or (b[o + 3].toInt() and 0xff)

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
