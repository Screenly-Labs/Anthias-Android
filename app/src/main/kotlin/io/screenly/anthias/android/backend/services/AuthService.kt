package io.screenly.anthias.android.backend.services

import android.content.Context
import android.util.Log
import io.screenly.anthias.android.backend.validation.ApiError
import io.screenly.anthias.android.backend.validation.JsonFields
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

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

    private fun pbkdf2(password: String, salt: String, iterations: Int): String {
        val spec = PBEKeySpec(password.toCharArray(), salt.toByteArray(), iterations, 256)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return Base64.getEncoder().encodeToString(key)
    }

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
        private val COMMON =
            setOf("password", "password1", "12345678", "qwertyuiop", "anthias123", "iloveyou", "admin123", "letmein1")
    }
}
