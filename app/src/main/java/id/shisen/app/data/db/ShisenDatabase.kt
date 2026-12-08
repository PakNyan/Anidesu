package id.shisen.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        HistoryEntity::class,
        BookmarkEntity::class,
        CacheKvEntity::class,
        WatchedEpisodeEntity::class,
        WatchProgressEntity::class,
        DownloadEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class ShisenDatabase : RoomDatabase() {
    abstract fun shisenDao(): ShisenDao

    companion object {
        private const val DB_NAME = "shisen_room.db"

        @Volatile
        private var instance: ShisenDatabase? = null

        fun getInstance(context: Context): ShisenDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    ShisenDatabase::class.java,
                    DB_NAME
                )
                    .fallbackToDestructiveMigration(false)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
