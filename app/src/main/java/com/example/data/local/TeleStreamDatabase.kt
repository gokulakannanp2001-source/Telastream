package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [WatchHistoryEntity::class, PinnedChatEntity::class, PosterCacheEntity::class],
    version = 2,
    exportSchema = false
)
abstract class TeleStreamDatabase : RoomDatabase() {
    abstract fun teleStreamDao(): TeleStreamDao

    companion object {
        @Volatile
        private var instance: TeleStreamDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE watch_history ADD COLUMN posterUrl TEXT")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `poster_cache` (
                        `cacheKey` TEXT NOT NULL PRIMARY KEY,
                        `posterUrl` TEXT,
                        `matchedTitle` TEXT,
                        `matchedYear` INTEGER,
                        `fetchedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): TeleStreamDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    TeleStreamDatabase::class.java,
                    "telestream_local.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
