package io.screenly.anthias.android.backend.database.migrations

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Asset dates from milliseconds to microseconds, the precision Anthias keeps
 * them in: a controller compares them to the microsecond when it publishes.
 */
object Migration2To3 : Migration(startVersion = 2, endVersion = 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("UPDATE assets SET start_date = start_date * 1000, end_date = end_date * 1000")
    }
}
