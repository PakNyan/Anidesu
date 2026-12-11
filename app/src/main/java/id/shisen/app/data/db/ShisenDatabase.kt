package id.shisen.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        HistoryEntity::class,
        BookmarkEntity::class,
        CacheKvEntity::class,
        WatchedEpisodeEntity::class,
        WatchProgressEntity::class,
        DownloadEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class ShisenDatabase : RoomDatabase() {
    abstract fun shisenDao(): ShisenDao

    companion object {
        private const val DB_NAME = "shisen_room.db"

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE history ADD COLUMN anilist_id INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE history ADD COLUMN mal_id INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE history ADD COLUMN genres TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE history ADD COLUMN season_year INTEGER NOT NULL DEFAULT 0")
            }
        }

        @Volatile
        private var instance: ShisenDatabase? = null

        fun getInstance(context: Context): ShisenDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    ShisenDatabase::class.java,
                    DB_NAME
                )
                    .addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration(false)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
