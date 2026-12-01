package io.screenly.labs.anthias.backend.management

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import java.io.File

/**
 * What this screen knows about its controller. Small values live in the
 * app's private SharedPreferences; the controller's CA, this screen's
 * client certificate and the revocation list are PEM files in private
 * storage, as Anthias keeps them under `~/.anthias/ssl/node`.
 */
class ManagementStore(context: Context) {
    enum class State { NONE, PENDING, APPROVED }

    private val prefs: SharedPreferences = context.getSharedPreferences("anthias_management", Context.MODE_PRIVATE)
    private val dir = File(context.filesDir, "management").apply { mkdirs() }

    val caFile = File(dir, "managed-ca.crt")
    val clientCertFile = File(dir, "managed-client.crt")
    val crlFile = File(dir, "managed-crl.pem")

    var state: State
        get() = runCatching { State.valueOf(prefs.getString("state", null) ?: "NONE") }.getOrDefault(State.NONE)
        set(value) = prefs.edit { putString("state", value.name) }

    var controllerName by prefString("controller_name")
    var controllerUrl by prefString("controller_url")
    var controllerFingerprint by prefString("controller_fp")

    /** SPKI-SHA256 of the controller's key, from the certificate pinned by the join information. */
    var controllerSpki by prefString("controller_spki")

    /** SHA-256 of the bearer token given to the controller; the token itself is not kept. */
    var tokenHash by prefString("token_hash")
    var checkCode by prefString("check_code")
    var requestId by prefString("request_id")
    var requestedAt: Long
        get() = prefs.getLong("requested_at", 0)
        set(value) = prefs.edit { putLong("requested_at", value) }

    /**
     * The management port last used, 0 for none yet (see [M2MPort]). Kept when the rest is cleared,
     * so a screen that had to move off 8443 stays on the same port when it joins again.
     */
    var m2mPort: Int
        get() = prefs.getInt(KEY_M2M_PORT, 0)
        set(value) = prefs.edit { putInt(KEY_M2M_PORT, value) }

    fun clear() {
        val port = m2mPort
        prefs.edit {
            clear()
            if (port != 0) putInt(KEY_M2M_PORT, port)
        }
        listOf(caFile, clientCertFile, crlFile).forEach { it.delete() }
    }

    fun writeAtomically(file: File, text: String) {
        val tmp = File(file.parentFile, ".${file.name}.tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(file)) {
            file.writeText(text)
            tmp.delete()
        }
    }

    private companion object {
        const val KEY_M2M_PORT = "m2m_port"
    }

    private fun prefString(key: String) = object : kotlin.properties.ReadWriteProperty<Any?, String> {
        override fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>) = prefs.getString(key, "") ?: ""
        override fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, value: String) {
            prefs.edit { putString(key, value) }
        }
    }
}
