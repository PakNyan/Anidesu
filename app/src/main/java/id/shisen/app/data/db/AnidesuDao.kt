package id.shisen.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AnidesuDao {
    // --- History ---
    @Query("SELECT * FROM history ORDER BY updated_at DESC LIMIT 50")
    fun observeHistory(): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history ORDER BY updated_at DESC LIMIT 50")
    suspend fun getHistoryList(): List<HistoryEntity>

    @Query("SELECT * FROM history WHERE slug = :slug LIMIT 1")
    suspend fun getHistoryBySlug(slug: String): HistoryEntity?

    @Query("SELECT last_ep FROM history WHERE slug = :slug LIMIT 1")
    suspend fun getLastWatchedEpisode(slug: String): Int?

    @Query("SELECT progress_ms, duration_ms FROM history WHERE slug = :slug AND last_ep = :ep LIMIT 1")
    suspend fun getHistoryProgress(slug: String, ep: Int): PlaybackProgress?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHistory(entity: HistoryEntity)

    @Query("UPDATE history SET progress_ms = 0 WHERE slug = :slug AND last_ep = :ep")
    suspend fun resetHistoryProgress(slug: String, ep: Int)

    @Query("DELETE FROM history WHERE slug = :slug")
    suspend fun deleteHistoryBySlug(slug: String)

    @Query("DELETE FROM history")
    suspend fun clearHistory()

    // --- Watch Progress & Watched Episodes ---
    @Query("SELECT * FROM watch_progress WHERE slug = :slug")
    fun observeProgressBySlug(slug: String): Flow<List<WatchProgressEntity>>

    @Query("SELECT * FROM watch_progress WHERE slug = :slug")
    suspend fun getProgressBySlug(slug: String): List<WatchProgressEntity>

    @Query("SELECT progress_ms, duration_ms FROM watch_progress WHERE slug = :slug AND ep = :ep LIMIT 1")
    suspend fun getEpisodeProgress(slug: String, ep: Int): PlaybackProgress?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWatchProgress(entity: WatchProgressEntity)

    @Query("DELETE FROM watch_progress WHERE slug = :slug AND ep = :ep")
    suspend fun deleteEpisodeProgress(slug: String, ep: Int)

    @Query("DELETE FROM watch_progress")
    suspend fun clearWatchProgress()

    @Query("SELECT ep FROM watched_eps WHERE slug = :slug")
    fun observeWatchedEpisodes(slug: String): Flow<List<Int>>

    @Query("SELECT ep FROM watched_eps WHERE slug = :slug")
    suspend fun getWatchedEpisodes(slug: String): List<Int>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertWatchedEpisode(entity: WatchedEpisodeEntity)

    @Query("DELETE FROM watched_eps")
    suspend fun clearWatchedEpisodes()

    // --- Bookmarks & AniList/MAL ID Mappings ---
    @Query("SELECT * FROM bookmarks WHERE title != '' ORDER BY created_at DESC")
    fun observeBookmarks(): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE title != '' ORDER BY created_at DESC")
    suspend fun getBookmarkList(): List<BookmarkEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM bookmarks WHERE slug = :slug AND title != '')")
    fun observeIsBookmarked(slug: String): Flow<Boolean>

    @Query("SELECT EXISTS(SELECT 1 FROM bookmarks WHERE slug = :slug AND title != '')")
    suspend fun isBookmarked(slug: String): Boolean

    @Query("SELECT * FROM bookmarks WHERE slug = :slug LIMIT 1")
    suspend fun getBookmarkRow(slug: String): BookmarkEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBookmark(entity: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE slug = :slug")
    suspend fun deleteBookmark(slug: String)

    @Query("UPDATE bookmarks SET anilist_id = :anilistId, mal_id = :malId WHERE slug = :slug")
    suspend fun updateIds(slug: String, anilistId: Int, malId: Int): Int

    @Query("SELECT anilist_id FROM bookmarks WHERE slug = :slug LIMIT 1")
    suspend fun getAniListId(slug: String): Int?

    @Query("SELECT mal_id FROM bookmarks WHERE slug = :slug LIMIT 1")
    suspend fun getMalId(slug: String): Int?

    // --- Key-Value Cache ---
    @Query("SELECT * FROM cache_kv WHERE `key` = :key LIMIT 1")
    suspend fun getCacheEntry(key: String): CacheKvEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCacheEntry(entity: CacheKvEntity)

    @Query("DELETE FROM cache_kv WHERE expires_at < :cutoffMs")
    suspend fun cleanupOldCache(cutoffMs: Long)

    @Query("DELETE FROM cache_kv")
    suspend fun clearCacheTable()

    // --- Downloads ---
    @Query("SELECT * FROM downloads ORDER BY updated_at DESC")
    fun observeDownloads(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE slug = :slug ORDER BY ep_number ASC")
    fun observeDownloadsByAnime(slug: String): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads ORDER BY updated_at DESC")
    suspend fun getAllDownloads(): List<DownloadEntity>

    @Query("SELECT * FROM downloads WHERE slug = :slug ORDER BY ep_number ASC")
    suspend fun getDownloadsByAnime(slug: String): List<DownloadEntity>

    @Query("SELECT * FROM downloads WHERE id = :id LIMIT 1")
    suspend fun getDownloadById(id: String): DownloadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDownload(entity: DownloadEntity)

    @Query(
        "UPDATE downloads SET status = :status, progress = :progress, bytes_downloaded = :bytesDownloaded, " +
            "total_bytes = :totalBytes, updated_at = :updatedAt WHERE id = :id"
    )
    suspend fun updateDownloadState(
        id: String,
        status: Int,
        progress: Int,
        bytesDownloaded: Long,
        totalBytes: Long,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("UPDATE downloads SET subtitle_path = :subtitlePath, updated_at = :updatedAt WHERE id = :id")
    suspend fun updateDownloadSubtitlePath(
        id: String,
        subtitlePath: String,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("UPDATE downloads SET storage_type = :storageType, updated_at = :updatedAt")
    suspend fun updateAllDownloadsStorageType(
        storageType: String,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteDownload(id: String)
}
