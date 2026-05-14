package io.screenly.anthias.android.backend.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import io.screenly.anthias.BuildConfig

@Database(
    entities = [AssetEntity::class, DeviceSettingsEntity::class, PlaybackErrorEntity::class],
    version = 1,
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
                ).apply {
                        if (BuildConfig.DEBUG) fallbackToDestructiveMigration(dropAllTables = true)
                    }.build().also { instance = it }
            }
    }
}
