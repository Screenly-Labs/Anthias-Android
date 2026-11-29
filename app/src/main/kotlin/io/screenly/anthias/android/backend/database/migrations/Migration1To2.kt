package io.screenly.anthias.android.backend.database.migrations

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import io.screenly.anthias.android.backend.models.ALL_DAYS
import io.screenly.anthias.android.backend.models.FOREVER_MS
import io.screenly.anthias.android.backend.models.ISO_DAYS
import io.screenly.anthias.android.backend.models.MILLIS_PER_SECOND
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
        createTable(db)
        db.query(
            "SELECT asset_id, name, uri, mimetype, start_date, end_date, duration, " +
                "default_duration_ms, is_enabled, nocache, play_order, play_days, " +
                "play_time_from, play_time_to, refresh_interval_s, width, height FROM assets"
        ).use { c ->
            while (c.moveToNext()) db.insert("assets_new", SQLiteDatabase.CONFLICT_REPLACE, v2Values(c))
        }
        db.execSQL("DROP TABLE `assets`")
        db.execSQL("ALTER TABLE `assets_new` RENAME TO `assets`")
    }

    private fun createTable(db: SupportSQLiteDatabase) {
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
    }

    /** One v1 row (the columns selected in [migrate], read by name) as a v2 row. */
    private fun v2Values(c: Cursor): ContentValues {
        val id = c.getString(c.getColumnIndexOrThrow("asset_id"))
        val uri = c.stringOrNull("uri") ?: ""
        val durationMs = c.longOrNull("duration") ?: c.getLong(c.getColumnIndexOrThrow("default_duration_ms"))
        var from = c.stringOrNull("play_time_from")?.let(::normalizeTime)
        var to = c.stringOrNull("play_time_to")?.let(::normalizeTime)
        if (from != null && to == null) to = "23:59:59"
        if (to != null && from == null) from = "00:00:00"

        val metadata = buildJsonObject {
            for (key in listOf("refresh_interval_s", "width", "height")) {
                c.longOrNull(key)?.let { put(key, JsonPrimitive(it)) }
            }
        }

        return ContentValues().apply {
            put("asset_id", id)
            put("name", c.stringOrNull("name") ?: uri.substringAfterLast('/').ifBlank { id })
            put("uri", uri)
            put("mimetype", coarseMimetype(c.stringOrNull("mimetype")))
            put("start_date", c.longOrNull("start_date") ?: 0L)
            put("end_date", c.longOrNull("end_date") ?: FOREVER_MS)
            put("duration", (durationMs.toDouble() / MILLIS_PER_SECOND).roundToLong())
            for (key in listOf("is_enabled", "nocache", "play_order")) put(key, c.getInt(c.getColumnIndexOrThrow(key)))
            put("skip_asset_check", 0)
            put("skip_ssl_verify", 0)
            put("is_processing", 0)
            put("play_days", migratePlayDays(c.stringOrNull("play_days")))
            put("play_time_from", from)
            put("play_time_to", to)
            put("is_reachable", 1)
            putNull("last_reachability_check")
            put("metadata", metadata.toString())
        }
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
        }.getOrNull()?.filter { it in ISO_DAYS }?.distinct()?.sorted()
        return (if (days.isNullOrEmpty()) ALL_DAYS else days).joinToString(",", "[", "]")
    }

    private fun Cursor.stringOrNull(column: String): String? =
        getColumnIndexOrThrow(column).let { if (isNull(it)) null else getString(it) }

    private fun Cursor.longOrNull(column: String): Long? =
        getColumnIndexOrThrow(column).let { if (isNull(it)) null else getLong(it) }
}
