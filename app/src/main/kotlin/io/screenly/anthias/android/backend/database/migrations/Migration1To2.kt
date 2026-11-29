package io.screenly.anthias.android.backend.database.migrations

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import io.screenly.anthias.android.backend.models.FOREVER_MS
import io.screenly.anthias.android.backend.models.normalizeTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.roundToLong

/**
 * Moves the asset table onto the Anthias v2 data model.
 *
 * | v1                                   | v2                                        |
 * |--------------------------------------|-------------------------------------------|
 * | real MIME (`image/png`, `text/html`)  | coarse type (`image`, `video`, `webpage`)  |
 * | `duration` ms override, nullable      | `duration` seconds, required               |
 * | `default_duration_ms`                 | folded into `duration`                     |
 * | nullable start/end = unbounded        | required; unbounded = 1970 / 9999          |
 * | `play_days` 0 (Mon)..6, null = all    | 1 (Mon)..7, all days spelled out           |
 * | `refresh_interval_s`, `width`/`height`| inside `metadata`                          |
 *
 * Stream MIME types (`application/x-mpegURL`, `application/x-rtsp`, ...) are
 * kept verbatim: the v2 model accepts them, and they tell the player which
 * protocol to use.
 */
object Migration1To2 : Migration(1, 2) {

    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `assets_new` (
                `asset_id` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `uri` TEXT NOT NULL,
                `mimetype` TEXT NOT NULL,
                `start_date` INTEGER NOT NULL,
                `end_date` INTEGER NOT NULL,
                `duration` INTEGER NOT NULL,
                `is_enabled` INTEGER NOT NULL,
                `nocache` INTEGER NOT NULL,
                `play_order` INTEGER NOT NULL,
                `skip_asset_check` INTEGER NOT NULL,
                `skip_ssl_verify` INTEGER NOT NULL,
                `is_processing` INTEGER NOT NULL,
                `play_days` TEXT NOT NULL,
                `play_time_from` TEXT,
                `play_time_to` TEXT,
                `is_reachable` INTEGER NOT NULL,
                `last_reachability_check` INTEGER,
                `metadata` TEXT NOT NULL,
                PRIMARY KEY(`asset_id`)
            )
            """.trimIndent()
        )

        db.query(
            "SELECT asset_id, name, uri, mimetype, start_date, end_date, duration, " +
                "default_duration_ms, is_enabled, nocache, play_order, play_days, " +
                "play_time_from, play_time_to, refresh_interval_s, width, height FROM assets"
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                val uri = c.getStringOrNull(2) ?: ""
                val oldMime = c.getStringOrNull(3)
                val durationMs = c.getLongOrNull(6) ?: c.getLong(7)
                var from = c.getStringOrNull(12)?.let(::normalizeTime)
                var to = c.getStringOrNull(13)?.let(::normalizeTime)
                if (from != null && to == null) to = "23:59:59"
                if (to != null && from == null) from = "00:00:00"

                val metadata = buildJsonObject {
                    c.getLongOrNull(14)?.let { put("refresh_interval_s", JsonPrimitive(it)) }
                    c.getLongOrNull(15)?.let { put("width", JsonPrimitive(it)) }
                    c.getLongOrNull(16)?.let { put("height", JsonPrimitive(it)) }
                }

                val values = ContentValues().apply {
                    put("asset_id", id)
                    put("name", c.getStringOrNull(1) ?: uri.substringAfterLast('/').ifBlank { id })
                    put("uri", uri)
                    put("mimetype", coarseMimetype(oldMime))
                    put("start_date", c.getLongOrNull(4) ?: 0L)
                    put("end_date", c.getLongOrNull(5) ?: FOREVER_MS)
                    put("duration", (durationMs / 1000.0).roundToLong())
                    put("is_enabled", c.getInt(8))
                    put("nocache", c.getInt(9))
                    put("play_order", c.getInt(10))
                    put("skip_asset_check", 0)
                    put("skip_ssl_verify", 0)
                    put("is_processing", 0)
                    put("play_days", migratePlayDays(c.getStringOrNull(11)))
                    put("play_time_from", from)
                    put("play_time_to", to)
                    put("is_reachable", 1)
                    putNull("last_reachability_check")
                    put("metadata", metadata.toString())
                }
                db.insert("assets_new", SQLiteDatabase.CONFLICT_REPLACE, values)
            }
        }

        db.execSQL("DROP TABLE `assets`")
        db.execSQL("ALTER TABLE `assets_new` RENAME TO `assets`")
    }

    internal fun coarseMimetype(old: String?): String = when {
        old.isNullOrBlank() -> "webpage"
        old.startsWith("image/") -> "image"
        old == "video/any" -> "streaming"
        old.startsWith("video/") -> "video"
        old.startsWith("text/") || old == "application/xhtml+xml" -> "webpage"
        else -> old // stream MIME types stay explicit
    }

    internal fun migratePlayDays(old: String?): String {
        val days = runCatching {
            Json.parseToJsonElement(old ?: "null").jsonArray.map { it.jsonPrimitive.int + 1 }
        }.getOrNull()?.filter { it in 1..7 }?.distinct()?.sorted()
        return (if (days.isNullOrEmpty()) (1..7).toList() else days).joinToString(",", "[", "]")
    }

    private fun android.database.Cursor.getStringOrNull(i: Int): String? = if (isNull(i)) null else getString(i)
    private fun android.database.Cursor.getLongOrNull(i: Int): Long? = if (isNull(i)) null else getLong(i)
}
