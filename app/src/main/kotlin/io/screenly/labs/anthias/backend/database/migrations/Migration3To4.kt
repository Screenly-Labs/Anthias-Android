package io.screenly.labs.anthias.backend.database.migrations

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Touch to start: the `touch_home` column, off for every existing asset. */
object Migration3To4 : Migration(startVersion = 3, endVersion = 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE assets ADD COLUMN touch_home INTEGER NOT NULL DEFAULT 0")
    }
}
