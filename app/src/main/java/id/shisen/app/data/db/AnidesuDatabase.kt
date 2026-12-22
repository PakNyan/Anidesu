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
    version = 4,
    exportSchema = false
)
abstract class AnidesuDatabase : RoomDatabase() {
    abstract fun anidesuDao(): AnidesuDao

    companion object {
        private const val DB_NAME = "anidesu_room.db"
        private const val LEGACY_DB_NAME = "shisen_room.db"

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE history ADD COLUMN anilist_id INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE history ADD COLUMN mal_id INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE history ADD COLUMN genres TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE history ADD COLUMN season_year INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE history ADD COLUMN studio TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE bookmarks ADD COLUMN studio TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE history ADD COLUMN format TEXT NOT NULL DEFAULT ''")
            }
        }

        @Volatile
        private var instance: AnidesuDatabase? = null

        fun getInstance(context: Context): AnidesuDatabase {
            return instance ?: synchronized(this) {
                instance ?: run {
                    runCatching { context.applicationContext.deleteDatabase(LEGACY_DB_NAME) }
                    Room.databaseBuilder(
                        context.applicationContext,
                        AnidesuDatabase::class.java,
                        DB_NAME
                    )
                        .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                        .fallbackToDestructiveMigration(false)
                        .build()
                        .also { instance = it }
                }
            }
        }
    }
}
