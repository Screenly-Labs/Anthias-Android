package io.screenly.labs.anthias.backend.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import io.screenly.labs.anthias.BuildConfig
import io.screenly.labs.anthias.backend.database.migrations.Migration1To2
import io.screenly.labs.anthias.backend.database.migrations.Migration2To3
import io.screenly.labs.anthias.backend.database.migrations.Migration3To4
import io.screenly.labs.anthias.backend.database.migrations.Migration4To5

@Database(
    entities = [AssetEntity::class, DeviceSettingsEntity::class, PlaybackErrorEntity::class],
    version = 5,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun assetDao(): AssetDao
    abstract fun deviceSettingsDao(): DeviceSettingsDao
    abstract fun playbackErrorDao(): PlaybackErrorDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "anthias.db",
                ).addMigrations(Migration1To2, Migration2To3, Migration3To4, Migration4To5).apply {
                    if (BuildConfig.DEBUG) fallbackToDestructiveMigration(dropAllTables = true)
                }.build().also { instance = it }
            }
    }
}
