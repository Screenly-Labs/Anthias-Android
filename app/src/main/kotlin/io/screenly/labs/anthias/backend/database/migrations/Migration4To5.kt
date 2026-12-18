package io.screenly.labs.anthias.backend.database.migrations

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** gapless's player settings (PlayerSettings), each at the library's default. */
object Migration4To5 : Migration(startVersion = 4, endVersion = 5) {
    private val columns = listOf(
        "videoSurfaceView INTEGER NOT NULL DEFAULT 0",
        "videoSurfaceControlLayers INTEGER NOT NULL DEFAULT 0",
        "videoReuseDecoder INTEGER NOT NULL DEFAULT 0",
        "videoPlayBeyondDecoderCapabilities INTEGER NOT NULL DEFAULT 0",
        "videoDecoderFallback INTEGER NOT NULL DEFAULT 0",
        "videoStallTimeoutMs INTEGER NOT NULL DEFAULT 15000",
        "videoTargetBufferBytes INTEGER NOT NULL DEFAULT 33554432",
        "videoMinBufferMs INTEGER NOT NULL DEFAULT 1000",
        "videoMaxBufferMs INTEGER NOT NULL DEFAULT 3000",
        "videoBufferForPlaybackMs INTEGER NOT NULL DEFAULT 500",
        "videoBufferForPlaybackAfterRebufferMs INTEGER NOT NULL DEFAULT 1000",
        "maxVideoDecoders INTEGER",
        "maxLargeVideoDecoders INTEGER DEFAULT 1",
        "webUserAgent TEXT",
        "webAllowThirdPartyCookies INTEGER NOT NULL DEFAULT 0",
        "webMixedContentMode INTEGER NOT NULL DEFAULT 1",
        "webKillHungRenderer INTEGER NOT NULL DEFAULT 1",
        "webChromeDebugging INTEGER NOT NULL DEFAULT 0",
        "readyTimeoutMs INTEGER NOT NULL DEFAULT 10000",
    )

    override fun migrate(db: SupportSQLiteDatabase) {
        columns.forEach { db.execSQL("ALTER TABLE device_settings ADD COLUMN $it") }
    }
}
