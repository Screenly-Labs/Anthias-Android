package io.screenly.anthias.android.backend.database.migrations

import android.content.Context
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class FileMigration(
    private val context: Context,
    startVersion: Int,
    endVersion: Int,
) : Migration(startVersion, endVersion) {

    private val fileName = "${startVersion}_${endVersion}.sql"

    override fun migrate(db: SupportSQLiteDatabase) {
        context.assets.open("migrations/$fileName")
            .bufferedReader()
            .readText()
            .split(";")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .forEach { db.execSQL(it) }
    }
}
