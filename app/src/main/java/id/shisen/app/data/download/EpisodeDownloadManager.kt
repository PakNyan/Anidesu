package id.shisen.app.data.download

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.DatabaseProvider
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import id.shisen.app.data.db.DownloadEntity
import id.shisen.app.data.db.AnidesuRepository
import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.Episode
import id.shisen.app.data.model.StreamSource
import id.shisen.app.data.model.SubtitleCue
import id.shisen.app.data.model.SubtitleTrack
import id.shisen.app.data.network.HttpClientProvider
import id.shisen.app.data.network.NetworkConfig
import id.shisen.app.data.service.StreamResolver
import id.shisen.app.data.subtitle.GtxTranslator
import id.shisen.app.data.subtitle.SubtitleParser
import id.shisen.app.util.AppSettings
import id.shisen.app.util.DownloadStorageHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

@OptIn(UnstableApi::class)
class EpisodeDownloadManager private constructor(private val appContext: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val hostHeadersMap = ConcurrentHashMap<String, Map<String, String>>()
    private val repo = AnidesuRepository.getInstance(appContext)

    private var databaseProvider: DatabaseProvider? = null
    private var downloadCache: SimpleCache? = null
    private var headerInjectingFactory: DataSource.Factory? = null
    private var media3DownloadManager: DownloadManager? = null

    @Volatile
    private var initialized = false

    @Volatile
    private var isPolling = false

    private val progressPollRunnable = object : Runnable {
        override fun run() {
            val dm = media3DownloadManager
            if (!initialized || dm == null) {
                isPolling = false
                return
            }
            val current = dm.currentDownloads
            if (current.isEmpty()) {
                isPolling = false
                return
            }
            scope.launch {
                current.forEach { syncDownloadToDb(it) }
            }
            mainHandler.postDelayed(this, 1000L)
        }
    }

    private fun ensureProgressPolling() {
        mainHandler.post {
            val dm = media3DownloadManager
            if (isPolling || !initialized || dm == null) return@post
            if (dm.currentDownloads.isNotEmpty()) {
                isPolling = true
                mainHandler.postDelayed(progressPollRunnable, 1000L)
            }
        }
    }

    fun ensureInitializedAsync() {
        if (initialized) return
        scope.launch {
            synchronized(this@EpisodeDownloadManager) {
                if (!initialized) initLocked()
            }
        }
    }

    @Synchronized
    private fun initLocked() {
        if (initialized) return
        runCatching { runBlocking { loadPersistedHeaders() } }

        runCatching {
            val cacheDir = DownloadStorageHelper.getMediaCacheDir(appContext)
            databaseProvider = StandaloneDatabaseProvider(appContext)
            downloadCache = SimpleCache(cacheDir, NoOpCacheEvictor(), databaseProvider!!)

            val baseOkHttp = OkHttpDataSource.Factory(HttpClientProvider.getClient())
                .setUserAgent(HttpClientProvider.USER_AGENT)

            headerInjectingFactory = DataSource.Factory {
                val upstream = baseOkHttp.createDataSource()
                object : DataSource {
                    override fun addTransferListener(tl: TransferListener) = upstream.addTransferListener(tl)
                    override fun open(dataSpec: DataSpec): Long {
                        val merged = HashMap(dataSpec.httpRequestHeaders)
                        val host = dataSpec.uri.host?.lowercase(Locale.US).orEmpty()
                        hostHeadersMap[host]?.forEach { (k, v) -> if (k !in merged) merged[k] = v }
                        if ("Referer" !in merged) {
                            merged["Referer"] = NetworkConfig.resolveAppropriateReferer(host, "", dataSpec.uri.toString())
                        }
                        return upstream.open(dataSpec.buildUpon().setHttpRequestHeaders(merged).build())
                    }

                    override fun read(buffer: ByteArray, offset: Int, length: Int) = upstream.read(buffer, offset, length)
                    override fun getUri(): Uri? = upstream.uri
                    override fun getResponseHeaders() = upstream.responseHeaders
                    override fun close() = upstream.close()
                }
            }

            media3DownloadManager = DownloadManager(
                appContext,
                databaseProvider!!,
                downloadCache!!,
                headerInjectingFactory!!,
                Executors.newFixedThreadPool(2)
            ).apply {
                maxParallelDownloads = 2
                addListener(object : DownloadManager.Listener {
                    override fun onDownloadChanged(
                        downloadManager: DownloadManager,
                        download: Download,
                        finalException: Exception?
                    ) {
                        scope.launch { runCatching { syncDownloadToDb(download) } }
                        if (download.state == Download.STATE_DOWNLOADING || download.state == Download.STATE_QUEUED) {
                            ensureProgressPolling()
                        }
                    }

                    override fun onDownloadRemoved(downloadManager: DownloadManager, download: Download) {
                        scope.launch { runCatching { repo.deleteDownload(download.request.id) } }
                    }
                })
            }

            runCatching { runBlocking { syncAllExistingFromMedia3() } }
            initialized = true
            ensureProgressPolling()
        }.onFailure { e ->
            Log.e(TAG, "initLocked failed: ${e.message}")
        }
    }

    @Synchronized
    fun getMedia3DownloadManager(): DownloadManager {
        if (!initialized) initLocked()
        return media3DownloadManager!!
    }

    fun getCacheIfReady(): SimpleCache? {
        return if (initialized) downloadCache else null
    }

    @Synchronized
    fun getCache(): SimpleCache {
        if (!initialized) initLocked()
        return downloadCache!!
    }

    @Synchronized
    fun getCompletedMedia3Download(slug: String?, epNumber: Int): Download? {
        if (slug.isNullOrBlank()) return null
        if (!initialized) runCatching { initLocked() }
        val dm = media3DownloadManager ?: return null
        return runCatching {
            val id = DownloadEntity.buildId(slug, epNumber)
            val d = dm.downloadIndex.getDownload(id)
            if (d != null && d.state == Download.STATE_COMPLETED) d else null
        }.getOrNull()
    }

    fun enqueueDownload(
        anime: Anime,
        episode: Episode,
        targetQuality: String = AppSettings.getPreferredDownloadQuality(appContext),
        onResult: (Boolean, String) -> Unit = { _, _ -> }
    ) {
        if (!HttpClientProvider.isNetworkAvailable(appContext)) {
            mainHandler.post { onResult(false, "Tidak ada koneksi internet") }
            return
        }
        val resolvedQuality = AppSettings.normalizeDownloadQuality(targetQuality)
        val id = DownloadEntity.buildId(anime.slug, episode.number)
        scope.launch {
            runCatching {
                val existing = repo.getDownloadById(id)
                if (existing != null && existing.status == DownloadEntity.STATUS_COMPLETED) {
                    mainHandler.post { onResult(false, "Episode sudah diunduh") }
                    return@launch
                }
                upsertPendingRecord(anime, episode, id)
                StreamResolver.resolve(anime, episode, object : StreamResolver.Callback {
                    override fun onSuccess(source: StreamSource) {
                        scope.launch {
                            startMedia3Download(anime, episode, source, id, resolvedQuality, onResult)
                        }
                    }

                    override fun onError(t: Throwable) {
                        scope.launch {
                            runCatching { repo.updateDownloadState(id, DownloadEntity.STATUS_FAILED, 0, 0L, 0L) }
                            mainHandler.post { onResult(false, t.message ?: "Gagal resolve stream") }
                        }
                    }
                })
            }.onFailure { e ->
                mainHandler.post { onResult(false, e.message ?: "Gagal memulai unduhan") }
            }
        }
    }

    fun enqueueBatchDownloads(
        anime: Anime,
        episodes: List<Episode>,
        targetQuality: String = AppSettings.getPreferredDownloadQuality(appContext),
        onBatchQueued: (queued: Int, skipped: Int) -> Unit = { _, _ -> }
    ) {
        if (episodes.isEmpty()) {
            mainHandler.post { onBatchQueued(0, 0) }
            return
        }
        if (!HttpClientProvider.isNetworkAvailable(appContext)) {
            mainHandler.post { onBatchQueued(0, episodes.size) }
            return
        }
        val resolvedQuality = AppSettings.normalizeDownloadQuality(targetQuality)
        scope.launch {
            val eligible = ArrayList<Episode>()
            var skipped = 0
            repo.runInTransaction {
                for (ep in episodes) {
                    val id = DownloadEntity.buildId(anime.slug, ep.number)
                    val existing = repo.getDownloadById(id)
                    if (existing != null && (existing.status == DownloadEntity.STATUS_COMPLETED ||
                            existing.status == DownloadEntity.STATUS_DOWNLOADING ||
                            existing.status == DownloadEntity.STATUS_QUEUED)
                    ) {
                        skipped++
                        continue
                    }
                    upsertPendingRecord(anime, ep, id)
                    eligible.add(ep)
                }
            }
            mainHandler.post { onBatchQueued(eligible.size, skipped) }
            for (ep in eligible) {
                val dlId = DownloadEntity.buildId(anime.slug, ep.number)
                val current = repo.getDownloadById(dlId)
                if (current == null || current.status == DownloadEntity.STATUS_COMPLETED) continue
                val src = StreamResolver.resolveSync(anime, ep.number)
                if (src == null) {
                    repo.updateDownloadState(dlId, DownloadEntity.STATUS_FAILED, 0, 0L, 0L)
                } else {
                    startMedia3Download(anime, ep, src, dlId, resolvedQuality, null)
                }
            }
        }
    }

    private suspend fun upsertPendingRecord(anime: Anime, episode: Episode, id: String) {
        repo.upsertDownload(
            DownloadEntity(
                id = id,
                slug = anime.slug,
                animeTitle = anime.displayTitle(),
                poster = anime.poster,
                epNumber = episode.number,
                epTitle = episode.title.ifBlank { "Episode ${episode.number}" },
                status = DownloadEntity.STATUS_QUEUED,
                progress = 0,
                storageType = DownloadStorageHelper.getEffectiveStorageType(appContext)
            )
        )
    }

    private suspend fun startMedia3Download(
        anime: Anime,
        episode: Episode,
        source: StreamSource,
        id: String,
        targetQuality: String,
        onResult: ((Boolean, String) -> Unit)?
    ) {
        if (!initialized) initLocked()
        val uri = Uri.parse(source.url)
        uri.host?.lowercase(Locale.US)?.let { host ->
            if (source.headers.isNotEmpty()) hostHeadersMap[host] = source.headers
        }
        val headersJson = JSONObject(source.headers).toString()
        val rec = DownloadEntity(
            id = id,
            slug = anime.slug,
            animeTitle = anime.displayTitle(),
            poster = anime.poster,
            epNumber = episode.number,
            epTitle = episode.title.ifBlank { "Episode ${episode.number}" },
            streamUrl = source.url,
            headersJson = headersJson,
            isHls = source.isHls,
            status = DownloadEntity.STATUS_QUEUED,
            storageType = DownloadStorageHelper.getEffectiveStorageType(appContext)
        )
        repo.upsertDownload(rec)

        val mime = if (source.isHls) MimeTypes.APPLICATION_M3U8 else MimeTypes.VIDEO_MP4
        val reqBuilder = DownloadRequest.Builder(id, uri).setMimeType(mime)
        runCatching {
            val mediaItem = MediaItem.Builder().setUri(uri).setMimeType(mime).build()
            DownloadService.sendAddDownload(
                appContext,
                EpisodeDownloadService::class.java,
                reqBuilder.build(),
                false
            )
            ensureProgressPolling()
            downloadOfflineSubtitle(id, source.subtitles)
            onResult?.let { mainHandler.post { it(true, "Memulai unduhan (${targetQuality}p)") } }
        }.onFailure { e ->
            Log.w(TAG, "Gagal memulai unduhan: ${e.message}")
            repo.updateDownloadState(id, DownloadEntity.STATUS_FAILED, 0, 0L, 0L)
            onResult?.let { mainHandler.post { it(false, e.message ?: "Gagal unduh") } }
        }
    }

    private fun downloadOfflineSubtitle(id: String, tracks: List<SubtitleTrack>) {
        if (tracks.isEmpty()) return
        scope.launch {
            val officialId = SubtitleTrack.findFullIndonesianTrack(tracks)
            val targetTrack = officialId ?: SubtitleTrack.findEnglishTrack(tracks) ?: return@launch
            runCatching {
                val req = Request.Builder().url(targetTrack.url)
                    .header("User-Agent", HttpClientProvider.USER_AGENT).build()
                HttpClientProvider.getClient().newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful || resp.body == null) return@use
                    var cues = SubtitleParser.parse(resp.body!!.string())
                    if (officialId == null && cues.isNotEmpty()) {
                        val tr = GtxTranslator.translateBatchSync(cues)
                        cues = cues.indices.map { i ->
                            SubtitleCue(cues[i].startMs, cues[i].endMs, tr.getOrNull(i)?.ifBlank { cues[i].text } ?: cues[i].text)
                        }
                    }
                    val out = DownloadStorageHelper.getSubtitleFile(appContext, id, ".vtt")
                    out.writeText(serializeToVtt(cues), StandardCharsets.UTF_8)
                    repo.updateDownloadSubtitlePath(id, out.absolutePath)
                }
            }
        }
    }

    fun pauseDownload(id: String) {
        runCatching {
            DownloadService.sendSetStopReason(appContext, EpisodeDownloadService::class.java, id, STOP_REASON_PAUSED, false)
        }
        scope.launch {
            runCatching {
                val rec = repo.getDownloadById(id) ?: return@launch
                repo.updateDownloadState(id, DownloadEntity.STATUS_PAUSED, rec.progress, rec.bytesDownloaded, rec.totalBytes)
            }
        }
    }

    fun resumeDownload(id: String) {
        runCatching {
            DownloadService.sendSetStopReason(appContext, EpisodeDownloadService::class.java, id, Download.STOP_REASON_NONE, false)
        }
        scope.launch {
            runCatching {
                val rec = repo.getDownloadById(id) ?: return@launch
                repo.updateDownloadState(id, DownloadEntity.STATUS_QUEUED, rec.progress, rec.bytesDownloaded, rec.totalBytes)
            }
        }
    }

    fun removeDownload(id: String) {
        runCatching {
            DownloadService.sendRemoveDownload(appContext, EpisodeDownloadService::class.java, id, false)
        }
        scope.launch {
            runCatching {
                val rec = repo.getDownloadById(id)
                if (rec != null && rec.subtitlePath.isNotEmpty()) {
                    File(rec.subtitlePath).takeIf { it.isFile }?.delete()
                }
                for (ext in arrayOf(".vtt", ".ai.vtt", ".en.vtt")) {
                    DownloadStorageHelper.getSubtitleFile(appContext, id, ext).takeIf { it.isFile }?.delete()
                }
                repo.deleteDownload(id)
                DownloadStorageHelper.invalidateUsedBytesCache()
            }
        }
    }

    private suspend fun syncDownloadToDb(d: Download) {
        val status = when (d.state) {
            Download.STATE_COMPLETED -> DownloadEntity.STATUS_COMPLETED
            Download.STATE_DOWNLOADING, Download.STATE_RESTARTING -> DownloadEntity.STATUS_DOWNLOADING
            Download.STATE_STOPPED -> DownloadEntity.STATUS_PAUSED
            Download.STATE_FAILED -> DownloadEntity.STATUS_FAILED
            Download.STATE_REMOVING -> return
            else -> DownloadEntity.STATUS_QUEUED
        }
        val pct = if (d.percentDownloaded >= 0) Math.round(d.percentDownloaded)
        else if (status == DownloadEntity.STATUS_COMPLETED) 100 else 0
        val bytes = d.bytesDownloaded
        val total = if (d.contentLength > 0) d.contentLength else bytes
        if (status == DownloadEntity.STATUS_COMPLETED) DownloadStorageHelper.invalidateUsedBytesCache()
        repo.updateDownloadState(d.request.id, status, pct, bytes, total)
    }

    private suspend fun syncAllExistingFromMedia3() {
        val dm = media3DownloadManager ?: return
        runCatching {
            dm.downloadIndex.getDownloads().use { cursor ->
                repo.runInTransaction {
                    while (cursor.moveToNext()) {
                        syncDownloadToDb(cursor.download)
                    }
                }
            }
        }
    }

    private suspend fun loadPersistedHeaders() {
        for (rec in repo.getAllDownloads()) {
            if (rec.streamUrl.isEmpty() || rec.headersJson.isEmpty()) continue
            runCatching {
                val host = Uri.parse(rec.streamUrl).host?.lowercase(Locale.US) ?: return@runCatching
                val obj = JSONObject(rec.headersJson)
                val map = HashMap<String, String>()
                obj.keys().forEach { k -> map[k] = obj.optString(k, "") }
                hostHeadersMap[host] = map
            }
        }
    }

    @Synchronized
    fun releaseForMigration() {
        if (!initialized) return
        mainHandler.removeCallbacks(progressPollRunnable)
        isPolling = false
        runCatching {
            media3DownloadManager?.pauseDownloads()
            media3DownloadManager?.release()
            media3DownloadManager = null
        }
        runCatching {
            downloadCache?.release()
            downloadCache = null
        }
        initialized = false
    }

    @Synchronized
    fun reinitAfterMigration(newStorageType: String) {
        runBlocking {
            val newSubDir = DownloadStorageHelper.getSubtitlesDir(appContext)
            for (rec in repo.getAllDownloads()) {
                var resolved: File? = null
                if (rec.subtitlePath.isNotEmpty()) {
                    val moved = File(newSubDir, File(rec.subtitlePath).name)
                    if (moved.isFile) resolved = moved
                }
                if (resolved == null) {
                    for (ext in arrayOf(".ai.vtt", ".vtt", ".en.vtt")) {
                        val cand = DownloadStorageHelper.getSubtitleFile(appContext, rec.id, ext)
                        if (cand.isFile) { resolved = cand; break }
                    }
                }
                if (resolved != null) repo.updateDownloadSubtitlePath(rec.id, resolved.absolutePath)
            }
            repo.updateAllDownloadsStorageType(newStorageType)
        }
        DownloadStorageHelper.invalidateUsedBytesCache()
        initLocked()
    }

    companion object {
        private const val TAG = "EpisodeDownloadManager"
        private const val STOP_REASON_PAUSED = 1

        @Volatile
        private var instance: EpisodeDownloadManager? = null

        fun getInstance(context: Context): EpisodeDownloadManager {
            return instance ?: synchronized(this) {
                instance ?: EpisodeDownloadManager(context.applicationContext).also { instance = it }
            }
        }

        fun serializeToVtt(cues: List<SubtitleCue>): String = buildString {
            append("WEBVTT\n\n")
            for (c in cues) {
                append(formatVttTime(c.startMs)).append(" --> ").append(formatVttTime(c.endMs)).append('\n')
                append(c.text.replace("\r\n", "\n").replace('\r', '\n').trim()).append("\n\n")
            }
        }

        private fun formatVttTime(ms: Long): String {
            val safe = maxOf(0L, ms)
            val h = safe / 3_600_000L
            val m = (safe % 3_600_000L) / 60_000L
            val s = (safe % 60_000L) / 1000L
            val millis = safe % 1000L
            return String.format(Locale.US, "%02d:%02d:%02d.%03d", h, m, s, millis)
        }
    }
}
