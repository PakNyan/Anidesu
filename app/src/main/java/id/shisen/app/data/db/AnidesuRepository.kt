package id.shisen.app.data.db

import android.content.Context
import androidx.room.withTransaction
import id.shisen.app.data.model.Anime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class AnidesuRepository private constructor(private val db: AnidesuDatabase) {
    private val dao: AnidesuDao = db.anidesuDao()

    fun observeHistory(): Flow<List<Anime>> = dao.observeHistory().map { rows ->
        rows.map { r ->
            val inferredAid = r.anilistId.takeIf { it > 0 }
                ?: r.slug.substringAfterLast('-').toIntOrNull()
                ?: 0
            val resolvedFormat = r.format.ifBlank { "TV" }
            val isMovie = resolvedFormat.equals("MOVIE", ignoreCase = true)
            Anime(
                id = inferredAid,
                anilistId = inferredAid,
                idMal = r.malId,
                slug = r.slug,
                title = r.title,
                poster = r.poster,
                format = resolvedFormat,
                genres = r.genres.split(',').map { it.trim() }.filter { it.isNotBlank() },
                studio = r.studio,
                seasonYear = r.seasonYear,
                lastPlayedEp = if (isMovie) 1 else r.lastEp,
                lastPlayedProgressMs = r.progressMs,
                totalEpisodes = if (isMovie) 1 else 0,
                epsCounter = if (isMovie) "1 Ep" else "Ep ${r.lastEp}"
            )
        }
    }

    fun observeBookmarks(): Flow<List<Anime>> = dao.observeBookmarks().map { rows ->
        rows.map { r ->
            Anime(
                id = r.anilistId,
                anilistId = r.anilistId,
                idMal = r.malId,
                slug = r.slug,
                title = r.title,
                poster = r.poster,
                score = r.score,
                format = r.format,
                epsCounter = r.epsCounter,
                studio = r.studio,
                isFavorite = true
            )
        }
    }

    fun observeIsBookmarked(slug: String): Flow<Boolean> = dao.observeIsBookmarked(slug)

    fun observeWatchedEpisodes(slug: String): Flow<Set<Int>> =
        dao.observeWatchedEpisodes(slug).map { it.toSet() }

    fun observeProgressMap(slug: String): Flow<Map<Int, PlaybackProgress>> =
        dao.observeProgressBySlug(slug).map { list ->
            list.associate { it.ep to PlaybackProgress(it.progressMs, it.durationMs) }
        }

    fun observeDownloads(): Flow<List<DownloadEntity>> = dao.observeDownloads()

    fun observeDownloadsByAnime(slug: String): Flow<List<DownloadEntity>> =
        dao.observeDownloadsByAnime(slug)

    suspend fun saveHistory(
        slug: String,
        title: String,
        poster: String,
        ep: Int,
        progressMs: Long,
        durationMs: Long,
        anilistId: Int = 0,
        malId: Int = 0,
        genres: List<String> = emptyList(),
        seasonYear: Int = 0,
        studio: String = "",
        format: String = ""
    ) = withContext(Dispatchers.IO) {
        if (slug.isBlank()) return@withContext
        val now = System.currentTimeMillis()
        db.withTransaction {
            val prev = dao.getHistoryBySlug(slug)
            val resolvedAid = anilistId.takeIf { it > 0 } ?: prev?.anilistId ?: 0
            val resolvedMal = malId.takeIf { it > 0 } ?: prev?.malId ?: 0
            val resolvedGenres = if (genres.isNotEmpty()) {
                genres.distinct().joinToString(",")
            } else {
                prev?.genres.orEmpty()
            }
            val resolvedYear = seasonYear.takeIf { it > 0 } ?: prev?.seasonYear ?: 0
            val resolvedStudio = studio.ifBlank { prev?.studio.orEmpty() }
            val resolvedFormat = format.ifBlank { prev?.format.orEmpty() }

            dao.upsertHistory(
                HistoryEntity(
                    slug = slug,
                    title = title,
                    poster = poster,
                    lastEp = ep,
                    progressMs = progressMs,
                    durationMs = durationMs,
                    updatedAt = now,
                    anilistId = resolvedAid,
                    malId = resolvedMal,
                    genres = resolvedGenres,
                    seasonYear = resolvedYear,
                    studio = resolvedStudio,
                    format = resolvedFormat
                )
            )
            dao.upsertWatchProgress(
                WatchProgressEntity(
                    slug = slug,
                    ep = ep,
                    progressMs = progressMs,
                    durationMs = durationMs,
                    updatedAt = now
                )
            )
            dao.insertWatchedEpisode(WatchedEpisodeEntity(slug = slug, ep = ep))
        }
    }

    suspend fun updateHistoryMetadata(
        slug: String,
        anilistId: Int,
        malId: Int,
        genres: List<String>,
        seasonYear: Int,
        studio: String = ""
    ) = withContext(Dispatchers.IO) {
        if (slug.isBlank()) return@withContext
        val prev = dao.getHistoryBySlug(slug) ?: return@withContext
        dao.upsertHistory(
            prev.copy(
                anilistId = anilistId.takeIf { it > 0 } ?: prev.anilistId,
                malId = malId.takeIf { it > 0 } ?: prev.malId,
                genres = if (genres.isNotEmpty()) genres.distinct().joinToString(",") else prev.genres,
                seasonYear = seasonYear.takeIf { it > 0 } ?: prev.seasonYear,
                studio = studio.ifBlank { prev.studio }
            )
        )
    }

    suspend fun getEpisodeProgress(slug: String, ep: Int): PlaybackProgress =
        withContext(Dispatchers.IO) {
            if (slug.isBlank()) return@withContext PlaybackProgress()
            dao.getEpisodeProgress(slug, ep)
                ?: dao.getHistoryProgress(slug, ep)
                ?: PlaybackProgress()
        }

    suspend fun getEpisodeProgressMap(slug: String): Map<Int, PlaybackProgress> =
        withContext(Dispatchers.IO) {
            if (slug.isBlank()) emptyMap()
            else dao.getProgressBySlug(slug).associate {
                it.ep to PlaybackProgress(it.progressMs, it.durationMs)
            }
        }

    suspend fun clearEpisodeProgress(slug: String, ep: Int) = withContext(Dispatchers.IO) {
        if (slug.isBlank()) return@withContext
        dao.deleteEpisodeProgress(slug, ep)
        dao.resetHistoryProgress(slug, ep)
    }

    suspend fun deleteHistoryItem(slug: String) = withContext(Dispatchers.IO) {
        if (slug.isNotBlank()) {
            dao.deleteHistoryBySlug(slug)
        }
    }

    suspend fun clearAllHistory() = withContext(Dispatchers.IO) {
        db.withTransaction {
            dao.clearHistory()
            dao.clearWatchProgress()
            dao.clearWatchedEpisodes()
        }
    }

    suspend fun getLastWatchedEpisode(slug: String): Int =
        withContext(Dispatchers.IO) { dao.getLastWatchedEpisode(slug) ?: 0 }

    suspend fun getWatchedEpisodeNumbers(slug: String): Set<Int> =
        withContext(Dispatchers.IO) { dao.getWatchedEpisodes(slug).toSet() }

    suspend fun markEpisodeWatched(slug: String, ep: Int) = withContext(Dispatchers.IO) {
        if (slug.isNotBlank()) dao.insertWatchedEpisode(WatchedEpisodeEntity(slug, ep))
    }

    suspend fun toggleBookmark(anime: Anime): Boolean = withContext(Dispatchers.IO) {
        if (dao.isBookmarked(anime.slug)) {
            dao.deleteBookmark(anime.slug)
            false
        } else {
            addBookmark(anime)
            true
        }
    }

    suspend fun addBookmark(anime: Anime) = withContext(Dispatchers.IO) {
        if (anime.slug.isBlank()) return@withContext
        val existingAid = dao.getAniListId(anime.slug) ?: 0
        val existingMal = dao.getMalId(anime.slug) ?: 0
        val safeTitle = anime.displayTitle()
        val aid = if (anime.anilistId > 0) anime.anilistId else if (anime.id > 0) anime.id else existingAid
        val mid = if (anime.idMal > 0) anime.idMal else existingMal
        dao.upsertBookmark(
            BookmarkEntity(
                slug = anime.slug,
                title = safeTitle,
                poster = anime.poster,
                score = anime.score,
                format = anime.format.ifBlank { "TV" },
                epsCounter = anime.epsCounter.ifBlank { "-" },
                createdAt = System.currentTimeMillis(),
                anilistId = aid,
                malId = mid,
                studio = anime.studio
            )
        )
    }

    suspend fun removeBookmark(slug: String) = withContext(Dispatchers.IO) {
        dao.deleteBookmark(slug)
    }

    suspend fun isBookmarked(slug: String): Boolean =
        withContext(Dispatchers.IO) { dao.isBookmarked(slug) }

    suspend fun getHistorySnapshot(): List<Anime> = withContext(Dispatchers.IO) {
        dao.getHistoryList().map { r ->
            val resolvedFormat = r.format.ifBlank { "TV" }
            val isMovie = resolvedFormat.equals("MOVIE", ignoreCase = true)
            Anime(
                slug = r.slug,
                title = r.title,
                poster = r.poster,
                format = resolvedFormat,
                studio = r.studio,
                lastPlayedEp = if (isMovie) 1 else r.lastEp,
                lastPlayedProgressMs = r.progressMs,
                totalEpisodes = if (isMovie) 1 else 0,
                epsCounter = if (isMovie) "1 Ep" else "Ep ${r.lastEp}"
            )
        }
    }

    suspend fun getBookmarksSnapshot(): List<Anime> = withContext(Dispatchers.IO) {
        dao.getBookmarkList().map { r ->
            Anime(
                id = r.anilistId,
                anilistId = r.anilistId,
                idMal = r.malId,
                slug = r.slug,
                title = r.title,
                poster = r.poster,
                score = r.score,
                format = r.format,
                epsCounter = r.epsCounter,
                studio = r.studio,
                isFavorite = true
            )
        }
    }

    suspend fun saveAniListMapping(slug: String, anilistId: Int, malId: Int) =
        withContext(Dispatchers.IO) {
            if (slug.isBlank()) return@withContext
            val updated = dao.updateIds(slug, anilistId, malId)
            if (updated == 0) {
                dao.upsertBookmark(
                    BookmarkEntity(
                        slug = slug,
                        title = "",
                        poster = "",
                        anilistId = anilistId,
                        malId = malId
                    )
                )
            }
        }

    suspend fun getAniListId(slug: String): Int =
        withContext(Dispatchers.IO) { dao.getAniListId(slug) ?: 0 }

    suspend fun getMalId(slug: String): Int =
        withContext(Dispatchers.IO) { dao.getMalId(slug) ?: 0 }

    suspend fun setCache(key: String, value: String, ttlMs: Long) = withContext(Dispatchers.IO) {
        dao.upsertCacheEntry(
            CacheKvEntity(
                key = key,
                value = value,
                expiresAt = System.currentTimeMillis() + ttlMs
            )
        )
    }

    suspend fun getCache(key: String): String? = withContext(Dispatchers.IO) {
        val entry = dao.getCacheEntry(key) ?: return@withContext null
        if (entry.expiresAt > System.currentTimeMillis()) entry.value else null
    }

    suspend fun getCacheStale(key: String): String? =
        withContext(Dispatchers.IO) { dao.getCacheEntry(key)?.value }

    suspend fun clearCacheTable() = withContext(Dispatchers.IO) { dao.clearCacheTable() }

    suspend fun cleanupOldCache(cutoffMs: Long) = withContext(Dispatchers.IO) {
        dao.cleanupOldCache(cutoffMs)
    }

    // Download helpers
    suspend fun getDownloadById(id: String): DownloadEntity? =
        withContext(Dispatchers.IO) { dao.getDownloadById(id) }

    suspend fun getAllDownloads(): List<DownloadEntity> =
        withContext(Dispatchers.IO) { dao.getAllDownloads() }

    suspend fun upsertDownload(entity: DownloadEntity) =
        withContext(Dispatchers.IO) { dao.upsertDownload(entity) }

    suspend fun updateDownloadState(
        id: String,
        status: Int,
        progress: Int,
        bytesDownloaded: Long,
        totalBytes: Long
    ) = withContext(Dispatchers.IO) {
        dao.updateDownloadState(
            id = id,
            status = status,
            progress = progress.coerceIn(0, 100),
            bytesDownloaded = maxOf(0L, bytesDownloaded),
            totalBytes = maxOf(0L, totalBytes)
        )
    }

    suspend fun updateDownloadSubtitlePath(id: String, path: String) =
        withContext(Dispatchers.IO) { dao.updateDownloadSubtitlePath(id, path) }

    suspend fun updateAllDownloadsStorageType(type: String) =
        withContext(Dispatchers.IO) { dao.updateAllDownloadsStorageType(type) }

    suspend fun deleteDownload(id: String) =
        withContext(Dispatchers.IO) { dao.deleteDownload(id) }

    suspend fun runInTransaction(block: suspend () -> Unit) =
        withContext(Dispatchers.IO) { db.withTransaction { block() } }

    companion object {
        @Volatile
        private var instance: AnidesuRepository? = null

        fun getInstance(context: Context): AnidesuRepository {
            return instance ?: synchronized(this) {
                instance ?: AnidesuRepository(AnidesuDatabase.getInstance(context)).also {
                    instance = it
                }
            }
        }
    }
}
