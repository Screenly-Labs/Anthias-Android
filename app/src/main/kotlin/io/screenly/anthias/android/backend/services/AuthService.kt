package io.screenly.anthias.android.backend.services

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import io.screenly.anthias.android.backend.validation.ApiError
import io.screenly.anthias.android.backend.validation.JsonFields
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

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
        val decoded = decodeBasic(header) ?: return false
        val key = sha256(decoded)
        val cachedUntil = verifiedBasic[key]
        if (cachedUntil != null && cachedUntil > System.currentTimeMillis()) return true
        verifiedBasic.remove(key)
        val ok = checkCredentials(decoded.substringBefore(':'), decoded.substringAfter(':'))
        if (ok) verifiedBasic[key] = System.currentTimeMillis() + BASIC_CACHE_MS
        return ok
    }

    /** `user:password` from a Basic header, or null if it isn't one. */
    private fun decodeBasic(header: String?): String? {
        if (header == null || !header.startsWith(BASIC_PREFIX, ignoreCase = true)) return null
        return runCatching { String(Base64.getDecoder().decode(header.substring(BASIC_PREFIX.length).trim())) }
            .getOrNull()?.takeIf { ':' in it }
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
        val token = ByteArray(TOKEN_BYTES).also(random::nextBytes)
            .let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }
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
        val change = AuthChange.from(f, enabled)
        return if (enabled) change(change) else turnOn(change)
    }

    /** The auth fields of a device-settings PATCH. */
    private class AuthChange(
        val wantOn: Boolean,
        val user: String,
        val password: String,
        val confirm: String,
        val current: String,
    ) {
        companion object {
            fun from(f: JsonFields, enabled: Boolean): AuthChange {
                val backend = f.string("auth_backend", allowBlank = true)
                if (backend != null && backend !in setOf("", "auth_basic")) {
                    throw ApiError.field("auth_backend", "\"$backend\" is not a valid choice.")
                }
                return AuthChange(
                    wantOn = if (backend == null) enabled else backend == "auth_basic",
                    user = f.string("username", allowBlank = true).orEmpty(),
                    password = f.string("password", allowBlank = true).orEmpty(),
                    confirm = f.string("password_2", allowBlank = true).orEmpty(),
                    current = f.string("current_password", allowBlank = true).orEmpty(),
                )
            }
        }
    }

    private fun turnOn(c: AuthChange): Boolean {
        if (!c.wantOn) return false
        if (c.user.isEmpty()) throw ApiError.error("Must provide username")
        if (c.password.isEmpty()) throw ApiError.error("Must provide password")
        setPassword(c.user, c.password, c.confirm)
        Log.i(TAG, "Authentication turned on")
        return true
    }

    /** Already on: any change needs the current password. */
    private fun change(c: AuthChange): Boolean {
        val changing = !c.wantOn || c.password.isNotEmpty() || (c.user.isNotEmpty() && c.user != username)
        if (!changing) return false
        if (c.current.isEmpty() || !verify(c.current, prefs.getString(KEY_HASH, "")!!)) {
            throw ApiError.error("Must supply the current password to change authentication settings.")
        }
        val user = c.user.ifEmpty { username }
        when {
            !c.wantOn -> {
                prefs.edit { remove(KEY_USER).remove(KEY_HASH) }
                Log.i(TAG, "Authentication turned off")
            }
            c.password.isNotEmpty() -> setPassword(user, c.password, c.confirm)
            else -> prefs.edit { putString(KEY_USER, user) }
        }
        endAllSessions()
        return true
    }

    private fun setPassword(user: String, password: String, confirm: String) {
        if (password != confirm) throw ApiError.error("Passwords do not match!")
        checkStrength(user, password)
        store(user, password)
    }

    /** For the adb-only reset receiver: forget the credentials. */
    fun reset() {
        prefs.edit { remove(KEY_USER).remove(KEY_HASH) }
        endAllSessions()
        Log.w(TAG, "Authentication reset from adb")
    }

    private fun endAllSessions() {
        sessions.clear()
        verifiedBasic.clear()
    }

    private fun checkStrength(user: String, password: String) {
        // The gist of Django's default validators: length, not all digits, not the username, not a common one.
        val problem = when {
            password.length < MIN_PASSWORD_LENGTH ->
                "This password is too short. It must contain at least $MIN_PASSWORD_LENGTH characters."
            password.all(Char::isDigit) -> "This password is entirely numeric."
            password.equals(user, ignoreCase = true) -> "The password is too similar to the username."
            password.lowercase() in COMMON -> "This password is too common."
            else -> null
        }
        if (problem != null) throw ApiError.error(problem)
    }

    private fun store(user: String, password: String) {
        prefs.edit { putString(KEY_USER, user).putString(KEY_HASH, hash(password)) }
    }

    // ---- Django-format PBKDF2 ----

    private fun hash(password: String, iterations: Int = ITERATIONS): String {
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
            .let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }
        return "pbkdf2_sha256\$$iterations\$$salt\$${pbkdf2(password, salt, iterations)}"
    }

    /** Checks a Django hash, `pbkdf2_sha256$<iterations>$<salt>$<hash>`. */
    private fun verify(password: String, stored: String): Boolean {
        val fields = stored.split('$')
        val iterations = fields.getOrNull(1)?.toIntOrNull()
        if (fields.size != HASH_FIELDS || fields[0] != "pbkdf2_sha256" || iterations == null) return false
        return MessageDigest.isEqual(pbkdf2(password, fields[2], iterations).toByteArray(), fields.last().toByteArray())
    }

    private fun pbkdf2(password: String, salt: String, iterations: Int) = pbkdf2Sha256(password, salt, iterations)

    private fun sha256(s: String) =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    companion object {
        @Volatile private var instance: AuthService? = null

        /** One per process, so the adb reset ends the sessions the server holds. */
        fun get(context: Context): AuthService = instance ?: synchronized(this) {
            instance ?: AuthService(context.applicationContext).also { instance = it }
        }

        private const val TAG = "AuthService"
        const val SESSION_COOKIE = "anthias_session"
        private const val KEY_USER = "username"
        private const val KEY_HASH = "password_hash"

        /** Django 4.0's count: a fraction of a second on a TV box, paid once per sign-in. */
        private const val ITERATIONS = 260_000
        private const val SESSION_TTL_MS = 14L * 24 * 3600 * 1000
        private const val BASIC_CACHE_MS = 5 * 60_000L
        private const val MAX_FAILURES = 5
        private const val BASIC_PREFIX = "Basic "
        private const val TOKEN_BYTES = 32
        private const val SALT_BYTES = 16
        private const val MIN_PASSWORD_LENGTH = 8
        private const val HASH_FIELDS = 4 // algorithm, iterations, salt, hash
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
