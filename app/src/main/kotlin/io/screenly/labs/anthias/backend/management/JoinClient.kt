package io.screenly.labs.anthias.backend.management

import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.coroutines.executeAsync
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * The join request to a controller, which [cancel] can stop from outside (Leave, or the controller
 * removing the screen). Cancelling the OkHttp call closes its connection at once; cancelling the
 * calling coroutine does the same, through executeAsync.
 */
class JoinClient(
    private val clientFor: (fingerprint: String) -> OkHttpClient = { fingerprint ->
        PinnedTls.okHttp(fingerprint) {
            readTimeout(READ_TIMEOUT_S, TimeUnit.SECONDS)
            callTimeout(CALL_TIMEOUT_S, TimeUnit.SECONDS)
        }
    },
) {
    /** The join was cancelled by [cancel] while in flight. */
    class CancelledException : IOException("The join was cancelled")

    @Volatile private var inFlight: Call? = null

    /** Posts [json] to [url] over TLS pinned to [fingerprint]; returns the status code and body. */
    suspend fun post(url: String, fingerprint: String, json: String): Pair<Int, String> {
        val call = clientFor(fingerprint).newCall(
            Request.Builder().url(url).post(json.toRequestBody("application/json".toMediaType())).build()
        )
        inFlight = call
        return try {
            call.executeAsync().use { it.code to it.body.string() }
        } catch (e: IOException) {
            throw if (call.isCanceled()) CancelledException().apply { initCause(e) } else e
        } finally {
            inFlight = null
        }
    }

    /** Cancels the join in flight, if there is one. Returns whether there was. */
    fun cancel(): Boolean = inFlight?.let {
        it.cancel()
        true
    } ?: false

    private companion object {
        const val READ_TIMEOUT_S = 60L
        const val CALL_TIMEOUT_S = 75L
    }
}
