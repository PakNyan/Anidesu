package id.shisen.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "history",
    indices = [Index(value = ["slug"], unique = true)]
)
data class HistoryEntity(
    @PrimaryKey val slug: String,
    val title: String,
    val poster: String,
    @ColumnInfo(name = "last_ep") val lastEp: Int,
    @ColumnInfo(name = "progress_ms") val progressMs: Long,
    @ColumnInfo(name = "duration_ms") val durationMs: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "anilist_id") val anilistId: Int = 0,
    @ColumnInfo(name = "mal_id") val malId: Int = 0,
    val genres: String = "",
    @ColumnInfo(name = "season_year") val seasonYear: Int = 0,
    val studio: String = "",
    val format: String = ""
)

@Entity(
    tableName = "bookmarks",
    indices = [
        Index(value = ["slug"], unique = true),
        Index(value = ["anilist_id"]),
        Index(value = ["mal_id"])
    ]
)
data class BookmarkEntity(
    @PrimaryKey val slug: String,
    val title: String,
    val poster: String,
    val score: Double = 0.0,
    val format: String = "TV",
    @ColumnInfo(name = "eps_counter") val epsCounter: String = "-",
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "anilist_id") val anilistId: Int = 0,
    @ColumnInfo(name = "mal_id") val malId: Int = 0,
    val studio: String = ""
)

@Entity(
    tableName = "cache_kv"
)
data class CacheKvEntity(
    @PrimaryKey val key: String,
    val value: String,
    @ColumnInfo(name = "expires_at") val expiresAt: Long
)

@Entity(
    tableName = "watched_eps",
    primaryKeys = ["slug", "ep"],
    indices = [Index(value = ["slug"])]
)
data class WatchedEpisodeEntity(
    val slug: String,
    val ep: Int
)

@Entity(
    tableName = "watch_progress",
    primaryKeys = ["slug", "ep"],
    indices = [Index(value = ["slug"])]
)
data class WatchProgressEntity(
    val slug: String,
    val ep: Int,
    @ColumnInfo(name = "progress_ms") val progressMs: Long,
    @ColumnInfo(name = "duration_ms") val durationMs: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "downloads",
    indices = [Index(value = ["slug"])]
)
data class DownloadEntity(
    @PrimaryKey val id: String,
    val slug: String,
    @ColumnInfo(name = "anime_title") val animeTitle: String,
    val poster: String,
    @ColumnInfo(name = "ep_number") val epNumber: Int,
    @ColumnInfo(name = "ep_title") val epTitle: String,
    @ColumnInfo(name = "stream_url") val streamUrl: String = "",
    @ColumnInfo(name = "headers_json") val headersJson: String = "{}",
    @ColumnInfo(name = "is_hls") val isHls: Boolean = true,
    @ColumnInfo(name = "subtitle_path") val subtitlePath: String = "",
    val status: Int = STATUS_QUEUED,
    val progress: Int = 0,
    @ColumnInfo(name = "bytes_downloaded") val bytesDownloaded: Long = 0L,
    @ColumnInfo(name = "total_bytes") val totalBytes: Long = 0L,
    @ColumnInfo(name = "storage_type") val storageType: String = "internal",
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "updated_at") val updatedAt: Long = System.currentTimeMillis()
) {
    companion object {
        const val STATUS_QUEUED = 0
        const val STATUS_DOWNLOADING = 1
        const val STATUS_PAUSED = 2
        const val STATUS_COMPLETED = 3
        const val STATUS_FAILED = 4

        fun buildId(slug: String?, epNumber: Int): String =
            "${slug ?: "unknown"}_ep_$epNumber"
    }
}

data class PlaybackProgress(
    @ColumnInfo(name = "progress_ms") val progressMs: Long = 0L,
    @ColumnInfo(name = "duration_ms") val durationMs: Long = 0L
) {
    fun shouldResume(): Boolean {
        val minThreshold = progressMs >= 15_000L
        val notNearEnd = durationMs <= 30_000L || progressMs < (durationMs - 30_000L)
        return minThreshold && notNearEnd
    }

    fun formattedTime(): String {
        val totalSec = maxOf(0L, progressMs / 1000L)
        val m = totalSec / 60L
        val s = totalSec % 60L
        return String.format(java.util.Locale.US, "%02d:%02d", m, s)
    }
}
