package io.screenly.anthias.android.player.repository

import io.screenly.anthias.android.backend.services.WebSocketService

class PlaybackBroadcaster {
    suspend fun broadcastNowPlaying(assetId: String) {
        WebSocketService.broadcast("now_playing", assetId)
    }

    suspend fun broadcastPreloading(assetId: String?) {
        WebSocketService.broadcast("preloading", assetId)
    }

    suspend fun broadcastIdle() {
        WebSocketService.broadcast("now_playing", null)
    }

    suspend fun broadcastError(assetId: String) {
        WebSocketService.broadcast("asset_error", assetId)
    }
}