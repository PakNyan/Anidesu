package id.shisen.app.ui.player

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import id.shisen.app.data.db.PlaybackProgress
import id.shisen.app.data.db.ShisenRepository
import id.shisen.app.data.download.EpisodeDownloadManager
import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.Episode
import id.shisen.app.data.model.StreamSource
import id.shisen.app.data.model.SubtitleCue
import id.shisen.app.data.model.SubtitleTrack
import id.shisen.app.data.service.StreamResolver
import id.shisen.app.data.subtitle.AnimeToshoClient
import id.shisen.app.data.subtitle.AudioSpeechSyncEngine
import id.shisen.app.data.subtitle.KitsunekkoClient
import id.shisen.app.data.subtitle.OpenSubtitlesClient
import id.shisen.app.data.subtitle.SubtitleManager
import id.shisen.app.data.subtitle.SubtitleParser
import id.shisen.app.util.AppSettings
import id.shisen.app.util.PlaybackDataHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.nio.charset.StandardCharsets

data class FansubSearchItem(
    val source: String, // "AnimeTosho", "OpenSubtitles", "Kitsunekko"
    val fileName: String,
    val detail: String,
    val downloadUrl: String
)

data class PlayerUiState(
    val anime: Anime = Anime(),
    val episode: Episode = Episode(1),
    val episodes: List<Episode> = emptyList(),
    val isResolvingStream: Boolean = true,
    val streamError: String? = null,
    val streamSource: StreamSource? = null,
    val isOfflinePlayback: Boolean = false,
    val resumePositionMs: Long = 0L,
    val currentSubtitleText: String = "",
    val subtitleStatusText: String? = null,
    val isSubtitleLoading: Boolean = false,
    val subtitleModeLabel: String = "ID (Smart)",
    val subtitleOffsetMs: Long = 0L,
    val subtitleSpeedRatio: Double = 1.0,
    val currentSpeed: Float = 1.0f,
    val activeSkipType: String? = null, // "OP" or "ED"
    val activeSkipEndMs: Long = -1L,
    val isLocked: Boolean = false,
    val showControls: Boolean = true,
    val fansubResults: List<FansubSearchItem> = emptyList(),
    val isSearchingFansub: Boolean = false,
    val toastMessage: String? = null
)

class PlayerViewModel(application: Application) : AndroidViewModel(application) {
    private val appCtx = application.applicationContext
    private val repo = ShisenRepository.getInstance(appCtx)
    val subtitleManager = SubtitleManager(appCtx)

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    init {
        subtitleManager.listener = object : SubtitleManager.Listener {
            override fun onSubtitleStatusChanged(statusText: String?, isLoading: Boolean) {
                _uiState.update { it.copy(subtitleStatusText = statusText, isSubtitleLoading = isLoading) }
            }

            override fun onCuesReady(cues: List<SubtitleCue>, modeLabel: String) {
                _uiState.update { it.copy(subtitleModeLabel = modeLabel, isSubtitleLoading = false, subtitleStatusText = null) }
            }

            override fun onError(message: String) {
                _uiState.update { it.copy(toastMessage = message, isSubtitleLoading = false, subtitleStatusText = null) }
            }
        }
    }

    fun startFromHolder() {
        val anime = PlaybackDataHolder.currentAnime ?: return
        val ep = PlaybackDataHolder.currentEpisode ?: Episode(1)
        val list = PlaybackDataHolder.currentEpisodeList.ifEmpty { listOf(ep) }
        loadEpisode(anime, ep, list)
    }

    fun loadEpisode(anime: Anime, ep: Episode, episodeList: List<Episode> = _uiState.value.episodes) {
        AudioSpeechSyncEngine.reset()
        PlaybackDataHolder.currentAnime = anime
        PlaybackDataHolder.currentEpisode = ep
        if (episodeList.isNotEmpty()) PlaybackDataHolder.currentEpisodeList = episodeList

        _uiState.update {
            it.copy(
                anime = anime,
                episode = ep,
                episodes = episodeList.ifEmpty { it.episodes },
                isResolvingStream = true,
                streamError = null,
                streamSource = null,
                currentSubtitleText = "",
                subtitleOffsetMs = 0L,
                subtitleSpeedRatio = 1.0
            )
        }
        subtitleManager.currentOffsetMs = 0L
        subtitleManager.currentSpeedRatio = 1.0

        viewModelScope.launch(Dispatchers.IO) {
            val savedProg: PlaybackProgress = repo.getEpisodeProgress(anime.slug, ep.number)
            val resumeMs = if (savedProg.shouldResume()) savedProg.progressMs else 0L

            // Check offline download first
            val dlRec = repo.getDownloadById(id.shisen.app.data.db.DownloadEntity.buildId(anime.slug, ep.number))
            val completedMedia3 = EpisodeDownloadManager.getInstance(appCtx).getCompletedMedia3Download(anime.slug, ep.number)
            if (dlRec != null && completedMedia3 != null && dlRec.streamUrl.isNotBlank()) {
                val offSrc = StreamSource(
                    url = dlRec.streamUrl,
                    isHls = dlRec.isHls,
                    quality = "Offline",
                    serverName = "Offline Cache",
                    tierLabel = "Offline"
                )
                _uiState.update {
                    it.copy(
                        isResolvingStream = false,
                        streamSource = offSrc,
                        isOfflinePlayback = true,
                        resumePositionMs = resumeMs
                    )
                }
                if (dlRec.subtitlePath.isNotEmpty()) {
                    val f = File(dlRec.subtitlePath)
                    if (f.isFile) subtitleManager.loadLocalFile(f, "id", "offline")
                }
                return@launch
            }

            StreamResolver.resolve(anime, ep, object : StreamResolver.Callback {
                override fun onSuccess(source: StreamSource) {
                    PlaybackDataHolder.currentStreamSource = source
                    _uiState.update {
                        it.copy(
                            isResolvingStream = false,
                            streamSource = source,
                            isOfflinePlayback = false,
                            resumePositionMs = resumeMs
                        )
                    }
                    subtitleManager.loadFromTracks(
                        tracks = source.subtitles,
                        anime = anime,
                        epNumber = ep.number,
                        defaultSubLang = AppSettings.getDefaultSubLang(appCtx)
                    )
                }

                override fun onError(t: Throwable) {
                    _uiState.update {
                        it.copy(
                            isResolvingStream = false,
                            streamError = t.message ?: "Stream tidak tersedia"
                        )
                    }
                }
            })
        }
    }

    fun updatePlaybackPosition(positionMs: Long, durationMs: Long, seekAction: (Long) -> Unit) {
        val text = if (_uiState.value.isSubtitleLoading && subtitleManager.currentEngine == "smart_merge") {
            ""
        } else {
            subtitleManager.getCurrentSubtitleText(positionMs)
        }

        val src = _uiState.value.streamSource
        var skipType: String? = null
        var skipEndMs = -1L
        if (src != null) {
            val posSec = positionMs / 1000.0
            if (src.introStartSec >= 0.0 && src.introEndSec > src.introStartSec &&
                posSec in src.introStartSec..src.introEndSec
            ) {
                skipType = "OP"
                skipEndMs = (src.introEndSec * 1000.0).toLong()
            } else if (src.outroStartSec >= 0.0 && src.outroEndSec > src.outroStartSec &&
                posSec in src.outroStartSec..src.outroEndSec
            ) {
                skipType = "ED"
                skipEndMs = (src.outroEndSec * 1000.0).toLong()
            }
        }

        if (skipType != null && skipEndMs > positionMs && AppSettings.isAutoSkipEnabled(appCtx)) {
            seekAction(skipEndMs)
            _uiState.update { it.copy(toastMessage = "Auto-skip $skipType", activeSkipType = null) }
            return
        }

        _uiState.update {
            it.copy(
                currentSubtitleText = text,
                activeSkipType = skipType,
                activeSkipEndMs = skipEndMs
            )
        }
    }

    fun saveProgress(positionMs: Long, durationMs: Long) {
        val st = _uiState.value
        if (st.anime.slug.isBlank() || positionMs <= 0L) return
        viewModelScope.launch {
            repo.saveHistory(
                slug = st.anime.slug,
                title = st.anime.displayTitle(),
                poster = st.anime.poster,
                ep = st.episode.number,
                progressMs = positionMs,
                durationMs = durationMs
            )
        }
    }

    fun switchToTrack(track: SubtitleTrack) {
        val lang = when {
            track.isIndonesian() -> "id"
            track.isEnglish() -> "en"
            else -> track.lang.ifBlank { "other" }
        }
        subtitleManager.loadRawTrack(track, lang, "manual_track")
    }

    fun disableSubtitles() {
        subtitleManager.loadRawCues(emptyList(), "off", "off", "Off")
        _uiState.update { it.copy(currentSubtitleText = "") }
    }

    fun forceSmartMergeId() {
        val st = _uiState.value
        val tracks = st.streamSource?.subtitles.orEmpty()
        subtitleManager.loadFromEnglishSource(SubtitleTrack.findEnglishTrack(tracks), st.anime, st.episode.number, forceAiRefresh = true)
    }

    fun triggerDeepTranslate() {
        val st = _uiState.value
        val tracks = st.streamSource?.subtitles.orEmpty()
        val en = SubtitleTrack.findEnglishTrack(tracks)
        if (en == null) {
            _uiState.update { it.copy(toastMessage = "Track English tidak tersedia untuk DeepTranslate") }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val cues = subtitleManager.fetchTrackCues(en.url)
                subtitleManager.triggerDeepTranslate("${st.anime.slug}_ep${st.episode.number}", cues, forceRefresh = false)
            }
        }
    }

    fun searchFansubSubtitles(queryTitle: String, episode: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isSearchingFansub = true, fansubResults = emptyList()) }
            val isMovie = _uiState.value.anime.format.equals("MOVIE", true)
            val combined = ArrayList<FansubSearchItem>()

            runCatching {
                AnimeToshoClient.searchSync(queryTitle, episode, isMovie, "id").forEach { r ->
                    combined.add(FansubSearchItem("AnimeTosho", r.fileName, "${r.releaseGroup} • ${r.format}", r.downloadUrl))
                }
            }
            runCatching {
                OpenSubtitlesClient.searchSync(queryTitle, episode, isMovie, "id").forEach { r ->
                    combined.add(FansubSearchItem("OpenSubtitles", r.fileName, r.releaseName.ifBlank { "ID SRT" }, r.downloadUrl))
                }
            }
            runCatching {
                KitsunekkoClient.searchSync(queryTitle, episode).forEach { r ->
                    combined.add(FansubSearchItem("Kitsunekko", r.fileName, "日本語", r.downloadUrl))
                }
            }
            _uiState.update { it.copy(isSearchingFansub = false, fansubResults = combined) }
        }
    }

    fun applyFansubSearchItem(item: FansubSearchItem) {
        when (item.source) {
            "AnimeTosho" -> AnimeToshoClient.downloadAndParseAsync(item.downloadUrl, object : AnimeToshoClient.DownloadCallback {
                override fun onSuccess(cues: List<SubtitleCue>) {
                    subtitleManager.loadRawCues(cues, "id", "animetosho", item.fileName)
                }

                override fun onError(error: String) {
                    _uiState.update { it.copy(toastMessage = error) }
                }
            })
            "OpenSubtitles" -> OpenSubtitlesClient.downloadAndParseAsync(item.downloadUrl, object : OpenSubtitlesClient.DownloadCallback {
                override fun onSuccess(cues: List<SubtitleCue>) {
                    subtitleManager.loadRawCues(cues, "id", "opensubtitles", item.fileName)
                }

                override fun onError(error: String) {
                    _uiState.update { it.copy(toastMessage = error) }
                }
            })
            else -> KitsunekkoClient.downloadAndParseAsync(item.downloadUrl, object : KitsunekkoClient.DownloadCallback {
                override fun onSuccess(cues: List<SubtitleCue>) {
                    subtitleManager.loadRawCues(cues, "ja", "kitsunekko", item.fileName)
                }

                override fun onError(error: String) {
                    _uiState.update { it.copy(toastMessage = error) }
                }
            })
        }
    }

    fun loadLocalSubtitleUri(context: Context, uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val raw = context.contentResolver.openInputStream(uri)?.use {
                    it.readBytes().toString(StandardCharsets.UTF_8)
                } ?: return@launch
                val cues = SubtitleParser.parse(raw)
                if (cues.isEmpty()) {
                    _uiState.update { it.copy(toastMessage = "File subtitle kosong atau format tidak didukung") }
                } else {
                    subtitleManager.loadRawCues(cues, "local", "local_file", "Lokal (.srt/.ass/.vtt)")
                }
            }
        }
    }

    fun loadCustomSubtitleUrl(url: String) {
        val clean = url.trim()
        if (clean.isEmpty()) return
        subtitleManager.loadRawTrack(SubtitleTrack(url = clean, lang = "custom", label = "URL"), "custom", "custom_url")
    }

    fun adjustOffset(deltaMs: Long) {
        val next = (_uiState.value.subtitleOffsetMs + deltaMs).coerceIn(-60_000L, 60_000L)
        subtitleManager.currentOffsetMs = next
        _uiState.update { it.copy(subtitleOffsetMs = next) }
    }

    fun resetOffsetAndFps() {
        subtitleManager.currentOffsetMs = 0L
        subtitleManager.currentSpeedRatio = 1.0
        _uiState.update { it.copy(subtitleOffsetMs = 0L, subtitleSpeedRatio = 1.0) }
    }

    fun setFpsSpeedRatio(ratio: Double) {
        subtitleManager.currentSpeedRatio = ratio
        _uiState.update { it.copy(subtitleSpeedRatio = ratio) }
    }

    fun runVadAutoSync() {
        val cues = subtitleManager.currentCues
        if (cues.isEmpty()) {
            _uiState.update { it.copy(toastMessage = "Tidak ada subtitle untuk disinkronkan") }
            return
        }
        if (!AudioSpeechSyncEngine.hasEnoughTelemetry()) {
            _uiState.update { it.copy(toastMessage = "Putar video beberapa detik dengan suara dialog dulu") }
            return
        }
        val optimal = AudioSpeechSyncEngine.computeOptimalOffsetMs(cues)
        subtitleManager.currentOffsetMs = optimal
        _uiState.update {
            it.copy(
                subtitleOffsetMs = optimal,
                toastMessage = "Auto-Sync Audio diterapkan: ${optimal}ms"
            )
        }
    }

    fun switchToStreamServer(url: String, headers: Map<String, String>) {
        val cur = _uiState.value.streamSource ?: return
        _uiState.update {
            it.copy(streamSource = cur.copy(url = url, headers = headers, isHls = url.contains(".m3u8", true)))
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        _uiState.update { it.copy(currentSpeed = speed) }
    }

    fun toggleLock() {
        _uiState.update { it.copy(isLocked = !it.isLocked) }
    }

    fun setShowControls(show: Boolean) {
        _uiState.update { it.copy(showControls = show) }
    }

    fun toggleControls() {
        _uiState.update { it.copy(showControls = !it.showControls) }
    }

    fun playNextEpisode(): Boolean {
        val st = _uiState.value
        val idx = st.episodes.indexOfFirst { it.number == st.episode.number }
        val next = if (idx >= 0 && idx + 1 < st.episodes.size) st.episodes[idx + 1] else return false
        loadEpisode(st.anime, next, st.episodes)
        return true
    }

    fun playPreviousEpisode(): Boolean {
        val st = _uiState.value
        val idx = st.episodes.indexOfFirst { it.number == st.episode.number }
        val prev = if (idx > 0) st.episodes[idx - 1] else return false
        loadEpisode(st.anime, prev, st.episodes)
        return true
    }

    fun consumeToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }
}
