package io.screenly.anthias.android.backend.services

import io.ktor.websocket.Frame
import io.ktor.websocket.WebSocketSession
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

object WebSocketService {
    private val sessions = ConcurrentHashMap<String, WebSocketSession>()
    private val sessionsMutex = Mutex()

    suspend fun register(id: String, session: WebSocketSession) {
        sessionsMutex.withLock {
            sessions[id] = session
        }
    }

    suspend fun unregister(id: String) {
        sessionsMutex.withLock {
            sessions.remove(id)
        }
    }

    suspend fun broadcast(type: String, assetId: String?) {
        val assetIdJson = if (assetId != null) "\"$assetId\"" else "null"
        val message = """{"type":"$type","asset_id":$assetIdJson}"""
        val frame = Frame.Text(message)
        sessionsMutex.withLock {
            sessions.values.forEach { session ->
                runCatching { session.send(frame.copy()) }
            }
        }
    }
}
