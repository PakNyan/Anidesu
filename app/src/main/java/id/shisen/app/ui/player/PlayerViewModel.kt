package id.shisen.app.ui.player

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import id.shisen.app.data.db.PlaybackProgress
import id.shisen.app.data.db.AnidesuRepository
import id.shisen.app.data.download.EpisodeDownloadManager
import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.Episode
import id.shisen.app.data.model.SkipResult
import id.shisen.app.data.model.StreamServerOption
import id.shisen.app.data.model.StreamSource
import id.shisen.app.data.model.SubtitleCue
import id.shisen.app.data.model.SubtitleTrack
import id.shisen.app.data.network.HttpClientProvider
import id.shisen.app.data.service.AniListClient
import id.shisen.app.data.service.AniSkipClient
import id.shisen.app.data.service.StreamProviderFilter
import id.shisen.app.data.service.StreamResolver
import id.shisen.app.data.subtitle.AiSubtitleService
import id.shisen.app.data.subtitle.AnimeToshoClient
import id.shisen.app.data.subtitle.AudioAiSubMode
import id.shisen.app.data.subtitle.AudioSpeechSyncEngine
import id.shisen.app.data.subtitle.GeminiAudioSubtitleEngine
import id.shisen.app.data.subtitle.KitsunekkoClient
import id.shisen.app.data.subtitle.OpenSubtitlesClient
import id.shisen.app.data.subtitle.SubtitleManager
import id.shisen.app.data.subtitle.SubtitleParser
import id.shisen.app.util.AppSettings
import id.shisen.app.util.PlaybackDataHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicInteger

data class FansubSearchItem(
    val source: String, // "AnimeTosho", "OpenSubtitles", "Kitsunekko"
    val fileName: String,
    val detail: String,
    val downloadUrl: String
)

data class ResolutionChoice(
    val label: String,
    val heightPx: Int? = null,
    val serverOption: StreamServerOption? = null
)

internal fun parseResolutionHeight(raw: String): Int? {
    val clean = raw.trim().lowercase()
    if (clean.isBlank() || clean == "auto" || clean == "hls" || clean == "hd") return null
    val match = Regex("(\\d{3,4})p?").find(clean) ?: return null
    val h = match.groupValues[1].toIntOrNull() ?: return null
    return if (h in 144..4320) h else null
}

internal fun formatResolutionLabel(heightPx: Int): String = "${heightPx}p"

internal fun serverFamilyKey(serverName: String, tierLabel: String = ""): String {
    val raw = serverName.ifBlank { tierLabel }.trim()
    if (raw.isBlank()) return ""
    val beforeDot = raw.substringBefore("·").trim()
    val beforeDash = beforeDot.substringBefore(" - ").trim()
    val cleaned = beforeDash
        .replace(Regex("\\b(2160|1440|1080|720|540|480|360|240)p?\\b", RegexOption.IGNORE_CASE), "")
        .replace(Regex("\\s+"), " ")
        .trim()
    return cleaned.lowercase()
}

internal fun computeResolutionChoices(
    currentSource: StreamSource?,
    adaptiveHeights: List<Int>
): List<ResolutionChoice> {
    if (currentSource == null) return emptyList()

    // 1. Prioritaskan resolusi adaptif aktual dari stream HLS yang sedang aktif (>= 2 tinggi unik)
    val distinctHeights = adaptiveHeights
        .filter { it in 144..4320 }
        .distinct()
        .sortedDescending()

    if (distinctHeights.size >= 2) {
        return buildList {
            add(ResolutionChoice(label = "Auto", heightPx = null, serverOption = null))
            distinctHeights.forEach { h ->
                add(ResolutionChoice(label = formatResolutionLabel(h), heightPx = h, serverOption = null))
            }
        }
    }

    // 2. Jika bukan multi-rendisi adaptif, cek apakah server yang sama menyediakan link resolusi terpisah
    val familyKey = serverFamilyKey(currentSource.serverName, currentSource.tierLabel)
    if (familyKey.isNotBlank()) {
        val currentCategory = currentSource.alternateServers
            .firstOrNull { it.url == currentSource.url }
            ?.category
            ?.lowercase()
            ?.trim()

        val familyOptions = currentSource.alternateServers.filter { opt ->
            !opt.isWebEmbed &&
                serverFamilyKey(opt.name) == familyKey &&
                (currentCategory.isNullOrBlank() || opt.category.lowercase().trim() == currentCategory)
        }

        val byHeight = linkedMapOf<Int, StreamServerOption>()
        for (opt in familyOptions) {
            val h = parseResolutionHeight(opt.quality) ?: parseResolutionHeight(opt.name) ?: continue
            val existing = byHeight[h]
            if (existing == null || opt.url == currentSource.url || (!existing.isHls && opt.isHls)) {
                byHeight[h] = opt
            }
        }

        val curH = parseResolutionHeight(currentSource.quality) ?: parseResolutionHeight(currentSource.serverName)
        if (curH != null && curH !in byHeight) {
            val curOpt = currentSource.alternateServers.firstOrNull { it.url == currentSource.url }
                ?: StreamServerOption(
                    name = currentSource.serverName.ifBlank { currentSource.tierLabel },
                    url = currentSource.url,
                    quality = formatResolutionLabel(curH),
                    category = currentCategory.orEmpty().ifBlank { "sub" },
                    headers = currentSource.headers,
                    isHls = currentSource.isHls,
                    isWebEmbed = currentSource.isWebEmbed
                )
            byHeight[curH] = curOpt
        }

        if (byHeight.size >= 2) {
            return byHeight.entries
                .sortedByDescending { it.key }
                .map { (h, opt) ->
                    ResolutionChoice(
                        label = formatResolutionLabel(h),
                        heightPx = h,
                        serverOption = opt
                    )
                }
        }
    }

    // 3. Tidak ada pilihan resolusi ganda -> sembunyikan pemilih
    return emptyList()
}

data class PlayerUiState(
    val anime: Anime = Anime(),
    val episode: Episode = Episode(1),
    val episodes: List<Episode> = emptyList(),
    val isResolvingStream: Boolean = true,
    val streamError: String? = null,
    val streamSource: StreamSource? = null,
    val streamReloadToken: Int = 0,
    val isOfflinePlayback: Boolean = false,
    val resumePositionMs: Long = 0L,
    val currentSubtitleText: String = "",
    val subtitleStatusText: String? = null,
    val isSubtitleLoading: Boolean = false,
    val subtitleModeLabel: String = "ID (Smart)",
    val activeAudioAiMode: AudioAiSubMode? = null,
    val subtitleOffsetMs: Long = 0L,
    val subtitleSpeedRatio: Double = 1.0,
    val currentSpeed: Float = 1.0f,
    val selectedQuality: String = "Auto",
    val adaptiveVideoHeights: List<Int> = emptyList(),
    val selectedAdaptiveHeight: Int? = null,
    val selectedStreamProvider: StreamProviderFilter = StreamProviderFilter.AUTO,
    val isResolvingProvider: Boolean = false,
    val activeSkipType: String? = null, // "OP" or "ED"
    val activeSkipEndMs: Long = -1L,
    val canSkipIntro: Boolean = false,
    val canSkipOutro: Boolean = false,
    val isLocked: Boolean = false,
    val showControls: Boolean = true,
    val fansubResults: List<FansubSearchItem> = emptyList(),
    val isSearchingFansub: Boolean = false,
    val toastMessage: String? = null
) {
    fun allAvailableServers(): List<StreamServerOption> {
        return StreamResolver.sortServerOptions(streamSource?.alternateServers.orEmpty())
    }

    fun resolveAvailableResolutions(): List<ResolutionChoice> {
        return computeResolutionChoices(streamSource, adaptiveVideoHeights)
    }
}

class PlayerViewModel(application: Application) : AndroidViewModel(application) {
    private val appCtx = application.applicationContext
    private val repo = AnidesuRepository.getInstance(appCtx)
    val subtitleManager = SubtitleManager(appCtx)
    val audioSubtitleEngine = GeminiAudioSubtitleEngine(appCtx)

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val watchedEpisodesFlow: StateFlow<Set<Int>> = _uiState
        .map { it.anime.slug }
        .distinctUntilChanged()
        .flatMapLatest { slug ->
            if (slug.isBlank()) flowOf(emptySet())
            else repo.observeWatchedEpisodes(slug)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    @OptIn(ExperimentalCoroutinesApi::class)
    val progressMapFlow: StateFlow<Map<Int, PlaybackProgress>> = _uiState
        .map { it.anime.slug }
        .distinctUntilChanged()
        .flatMapLatest { slug ->
            if (slug.isBlank()) flowOf(emptyMap())
            else repo.observeProgressMap(slug)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    private val failedStreamUrls = HashSet<String>()
    private var enrichedAnimeSlug: String? = null
    private val episodeRequestSeq = AtomicInteger(0)
    private val autoSkippedSegments = HashSet<String>()
    private var prefetchedSkipResult = SkipResult()
    private var lastSkipActionWallMs: Long = 0L
    private var lastSkipOriginMs: Long = -1L
    private var lastSkipTargetMs: Long = -1L
    private var lastKnownPositionMs: Long = 0L
    private var lastKnownDurationMs: Long = 0L

    init {
        subtitleManager.onBeforeModeChange = {
            if (audioSubtitleEngine.isRunning()) {
                audioSubtitleEngine.stop()
                _uiState.update { it.copy(activeAudioAiMode = null) }
            }
        }
        subtitleManager.listener = object : SubtitleManager.Listener {
            override fun onSubtitleStatusChanged(statusText: String?, isLoading: Boolean) {
                _uiState.update { it.copy(subtitleStatusText = statusText, isSubtitleLoading = isLoading) }
            }

            override fun onCuesReady(cues: List<SubtitleCue>, modeLabel: String) {
                val stillTranslating = subtitleManager.isSyncingOrTranslating
                _uiState.update { st ->
                    st.copy(
                        subtitleModeLabel = modeLabel,
                        isSubtitleLoading = if (stillTranslating) st.isSubtitleLoading else false,
                        subtitleStatusText = if (stillTranslating) st.subtitleStatusText else null
                    )
                }
            }

            override fun onError(message: String) {
                _uiState.update { it.copy(toastMessage = message, isSubtitleLoading = false, subtitleStatusText = null) }
            }
        }
        audioSubtitleEngine.listener = object : GeminiAudioSubtitleEngine.Listener {
            override fun onStatus(statusText: String?, isLoading: Boolean) {
                _uiState.update { it.copy(subtitleStatusText = statusText, isSubtitleLoading = isLoading) }
            }

            override fun onCuesGenerated(cues: List<SubtitleCue>, modeLabel: String) {
                subtitleManager.mergeGeneratedCues(cues, modeLabel)
            }

            override fun onFallbackToRealtime(reason: String) {
                _uiState.update {
                    it.copy(
                        activeAudioAiMode = AudioAiSubMode.REALTIME_CHUNK,
                        subtitleModeLabel = AudioAiSubMode.REALTIME_CHUNK.label,
                        toastMessage = reason
                    )
                }
            }

            override fun onError(message: String) {
                _uiState.update {
                    it.copy(
                        activeAudioAiMode = null,
                        isSubtitleLoading = false,
                        subtitleStatusText = null,
                        toastMessage = message
                    )
                }
            }
        }
    }

    override fun onCleared() {
        audioSubtitleEngine.release()
        super.onCleared()
    }

    fun configureAudioFormat(sampleRateHz: Int, channelCount: Int, encoding: Int) {
        audioSubtitleEngine.configureAudioFormat(sampleRateHz, channelCount, encoding)
    }

    fun ingestAudioPcm(buffer: java.nio.ByteBuffer, posMs: Long) {
        audioSubtitleEngine.ingestPcm(buffer, posMs)
    }

    fun startGeminiAudioSubtitles(mode: AudioAiSubMode) {
        val st = _uiState.value
        val src = st.streamSource
        if (src == null || src.url.isBlank()) {
            _uiState.update { it.copy(toastMessage = "Stream video belum siap") }
            return
        }
        if (!GeminiAudioSubtitleEngine.hasGeminiKey(appCtx)) {
            _uiState.update { it.copy(toastMessage = "Masukkan API Key Google Gemini terlebih dahulu") }
            return
        }
        subtitleManager.prepareForAudioAiMode(mode.id, mode.label)
        _uiState.update {
            it.copy(
                activeAudioAiMode = mode,
                subtitleModeLabel = mode.label,
                currentSubtitleText = "",
                isSubtitleLoading = true,
                subtitleStatusText = "${mode.label}: memulai..."
            )
        }
        audioSubtitleEngine.start(
            mode = mode,
            animeTitle = st.anime.displayTitle(),
            streamUrl = src.url,
            headers = src.headers,
            isHls = src.isHls,
            startPosMs = lastKnownPositionMs
        )
    }

    fun saveGeminiApiKey(rawKey: String) {
        val clean = rawKey.trim()
        if (clean.isEmpty()) return
        AiSubtitleService.saveKey(appCtx, clean)
        AiSubtitleService.saveCustomBaseUrl(appCtx, "")
        _uiState.update { it.copy(toastMessage = "API Key Google Gemini disimpan") }
    }

    fun startFromHolder() {
        val anime = PlaybackDataHolder.currentAnime ?: return
        val ep = PlaybackDataHolder.currentEpisode ?: Episode(1)
        val list = PlaybackDataHolder.currentEpisodeList.ifEmpty { listOf(ep) }
        loadEpisode(anime, ep, list)
    }

    fun loadEpisode(
        anime: Anime,
        ep: Episode,
        episodeList: List<Episode> = _uiState.value.episodes,
        clearCaches: Boolean = false
    ) {
        val reqSeq = episodeRequestSeq.incrementAndGet()
        AudioSpeechSyncEngine.reset()
        failedStreamUrls.clear()
        autoSkippedSegments.clear()
        prefetchedSkipResult = SkipResult()
        lastSkipActionWallMs = 0L
        lastSkipOriginMs = -1L
        lastSkipTargetMs = -1L
        lastKnownPositionMs = 0L
        lastKnownDurationMs = 0L
        subtitleManager.resetEpisodeState()
        if (clearCaches) {
            StreamResolver.clearNegativeCache()
        }
        val isMovieInitial = anime.format.equals("MOVIE", true)
        val normalizedAnime = if (isMovieInitial) {
            anime.copy(totalEpisodes = 1, epsCounter = "1 Ep")
        } else {
            anime
        }
        val activeEp = if (isMovieInitial && ep.number != 1) {
            ep.copy(number = 1, title = normalizedAnime.displayTitle())
        } else if (isMovieInitial && ep.title.isBlank()) {
            ep.copy(title = normalizedAnime.displayTitle())
        } else {
            ep
        }
        val clampedEpisodeList = if (isMovieInitial) {
            listOf(
                episodeList.firstOrNull { it.number == 1 }?.copy(title = normalizedAnime.displayTitle())
                    ?: Episode(
                        number = 1,
                        title = normalizedAnime.displayTitle(),
                        thumbnail = normalizedAnime.bannerImage.ifBlank { normalizedAnime.poster }
                    )
            )
        } else {
            episodeList
        }

        PlaybackDataHolder.currentAnime = normalizedAnime
        PlaybackDataHolder.currentEpisode = activeEp
        if (clampedEpisodeList.isNotEmpty()) PlaybackDataHolder.currentEpisodeList = clampedEpisodeList

        _uiState.update {
            val resolvedEpisodes = when {
                clampedEpisodeList.isNotEmpty() -> clampedEpisodeList
                it.anime.slug == normalizedAnime.slug && it.episodes.isNotEmpty() -> it.episodes
                else -> {
                    val fallbackCount = if (isMovieInitial) 1 else normalizedAnime.inferReleasedEpisodeCount().coerceAtLeast(activeEp.number)
                    (1..fallbackCount).map { num ->
                        Episode(
                            number = num,
                            title = if (isMovieInitial) normalizedAnime.displayTitle() else "Episode $num",
                            thumbnail = normalizedAnime.bannerImage.ifBlank { normalizedAnime.poster }
                        )
                    }
                }
            }
            it.copy(
                anime = normalizedAnime,
                episode = activeEp,
                episodes = resolvedEpisodes,
                isResolvingStream = true,
                streamError = null,
                streamSource = null,
                isOfflinePlayback = false,
                streamReloadToken = it.streamReloadToken + 1,
                currentSubtitleText = "",
                subtitleStatusText = null,
                isSubtitleLoading = false,
                subtitleOffsetMs = 0L,
                subtitleSpeedRatio = 1.0,
                selectedQuality = "Auto",
                adaptiveVideoHeights = emptyList(),
                selectedAdaptiveHeight = null,
                activeSkipType = null,
                activeSkipEndMs = -1L,
                canSkipIntro = false,
                canSkipOutro = false
            )
        }

        val hasNetwork = HttpClientProvider.isNetworkAvailable(appCtx)

        // Ambil timestamp AniSkip lebih awal secara paralel agar skip intro/outro siap seketika saat video mulai
        if (normalizedAnime.idMal > 0 && hasNetwork) {
            fetchAndApplyAniSkip(normalizedAnime.idMal, activeEp.number, reqSeq)
        }

        // Jalankan pengayaan metadata AniList secara paralel agar tidak menunda pemuatan stream
        if (hasNetwork) {
            viewModelScope.launch(Dispatchers.IO) {
                enrichEpisodesIfSparse(normalizedAnime, activeEp, reqSeq)
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                if (reqSeq != episodeRequestSeq.get()) return@launch
                val savedProg: PlaybackProgress = runCatching {
                    repo.getEpisodeProgress(normalizedAnime.slug, activeEp.number)
                }.getOrDefault(PlaybackProgress())
                val resumeMs = if (savedProg.shouldResume()) savedProg.progressMs else 0L

                // Cek unduhan offline lebih dulu
                val dlRec = runCatching {
                    repo.getDownloadById(id.shisen.app.data.db.DownloadEntity.buildId(normalizedAnime.slug, activeEp.number))
                }.getOrNull()
                val completedMedia3 = runCatching {
                    EpisodeDownloadManager.getInstance(appCtx).getCompletedMedia3Download(normalizedAnime.slug, activeEp.number)
                }.getOrNull()
                if (reqSeq != episodeRequestSeq.get()) return@launch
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
                            resumePositionMs = resumeMs,
                            streamReloadToken = it.streamReloadToken + 1
                        )
                    }
                    if (dlRec.subtitlePath.isNotEmpty()) {
                        val f = File(dlRec.subtitlePath)
                        if (f.isFile) subtitleManager.loadLocalFile(f, "id", "offline")
                    }
                    return@launch
                }

                if (!HttpClientProvider.isNetworkAvailable(appCtx)) {
                    _uiState.update {
                        it.copy(
                            isResolvingStream = false,
                            isResolvingProvider = false,
                            streamError = "Tidak ada koneksi internet. Periksa jaringan atau putar dari daftar Unduhan offline."
                        )
                    }
                    return@launch
                }

                val activeProvider = _uiState.value.selectedStreamProvider
            StreamResolver.resolve(normalizedAnime, activeEp, activeProvider, object : StreamResolver.Callback {
                override fun onSuccess(source: StreamSource) {
                    if (reqSeq != episodeRequestSeq.get()) return
                    val mergedSource = applySanitizedSkip(source)
                    PlaybackDataHolder.currentStreamSource = mergedSource
                    _uiState.update {
                        it.copy(
                            isResolvingStream = false,
                            isResolvingProvider = false,
                            streamSource = mergedSource,
                            streamError = null,
                            isOfflinePlayback = false,
                            resumePositionMs = resumeMs,
                            streamReloadToken = it.streamReloadToken + 1
                        )
                    }
                    val activeAnime = _uiState.value.anime.takeIf { it.slug == normalizedAnime.slug } ?: normalizedAnime
                    subtitleManager.loadFromTracks(
                        tracks = mergedSource.subtitles,
                        anime = activeAnime,
                        epNumber = activeEp.number,
                        defaultSubLang = AppSettings.getDefaultSubLang(appCtx)
                    )
                }

                override fun onServersUpdated(updatedSource: StreamSource) {
                    if (reqSeq != episodeRequestSeq.get()) return
                    _uiState.update { st ->
                        if (reqSeq != episodeRequestSeq.get()) return@update st
                        val cur = st.streamSource
                        val nextSrc = if (cur != null) {
                            val combinedSkip = AniSkipClient.mergeValidatedSkip(
                                SkipResult(cur.introStartSec, cur.introEndSec, cur.outroStartSec, cur.outroEndSec),
                                SkipResult(updatedSource.introStartSec, updatedSource.introEndSec, updatedSource.outroStartSec, updatedSource.outroEndSec),
                                if (lastKnownDurationMs > 60_000L) lastKnownDurationMs / 1000.0 else 0.0
                            )
                            val finalSkip = AniSkipClient.mergeValidatedSkip(
                                combinedSkip,
                                prefetchedSkipResult,
                                if (lastKnownDurationMs > 60_000L) lastKnownDurationMs / 1000.0 else 0.0
                            )
                            cur.copy(
                                alternateServers = updatedSource.alternateServers,
                                introStartSec = finalSkip.introStartSec,
                                introEndSec = finalSkip.introEndSec,
                                outroStartSec = finalSkip.outroStartSec,
                                outroEndSec = finalSkip.outroEndSec
                            )
                        } else {
                            applySanitizedSkip(updatedSource)
                        }
                        PlaybackDataHolder.currentStreamSource = nextSrc
                        st.copy(streamSource = nextSrc)
                    }
                }

                override fun onError(t: Throwable) {
                    if (reqSeq != episodeRequestSeq.get()) return
                    _uiState.update {
                        it.copy(
                            isResolvingStream = false,
                            isResolvingProvider = false,
                            streamError = t.message ?: "Stream tidak tersedia"
                        )
                    }
                }
            })
            }.onFailure { err ->
                if (reqSeq == episodeRequestSeq.get()) {
                    _uiState.update {
                        it.copy(
                            isResolvingStream = false,
                            isResolvingProvider = false,
                            streamError = err.message ?: "Gagal memuat stream"
                        )
                    }
                }
            }
        }
    }

    private suspend fun enrichEpisodesIfSparse(anime: Anime, activeEp: Episode, reqSeq: Int): Anime {
        if (anime.slug.isBlank()) return anime
        val inferredAid = anime.anilistId.takeIf { it > 0 }
            ?: anime.id.takeIf { it > 0 }
            ?: anime.slug.substringAfterLast('-').toIntOrNull()
            ?: 0
        val existingCount = _uiState.value.episodes.size
        val needsMetadata = existingCount <= 1 ||
            anime.synopsis.isBlank() ||
            anime.totalEpisodes == 0 ||
            anime.anilistId <= 0 ||
            anime.idMal <= 0 ||
            (anime.romajiTitle.isBlank() && anime.englishTitle.isBlank()) ||
            anime.genres.isEmpty() ||
            anime.seasonYear <= 0
        if (!needsMetadata || enrichedAnimeSlug == anime.slug) {
            return if (inferredAid > 0 && anime.anilistId <= 0) anime.copy(anilistId = inferredAid, id = inferredAid) else anime
        }
        enrichedAnimeSlug = anime.slug
        var enrichedResult = anime
        runCatching {
            val safe = AppSettings.isSafeModeEnabled(appCtx)
            val aidForLookup = if (inferredAid > 0) inferredAid else 0
            val (detailed, _) = AniListClient.fetchRelationsAndDetails(
                anilistId = aidForLookup,
                fallbackTitle = anime.displayTitle(),
                safeMode = safe,
                preferredFormat = anime.format.takeIf { aidForLookup <= 0 && it.isNotBlank() }
            )
            if (reqSeq != episodeRequestSeq.get()) return enrichedResult
            val isInitialMovie = anime.format.equals("MOVIE", true)
            if (detailed != null && (!isInitialMovie || detailed.format.equals("MOVIE", true))) {
                detailed.slug = anime.slug
                val isMovie = detailed.format.equals("MOVIE", true) || isInitialMovie
                val normalizedDetailed = if (isMovie) {
                    detailed.copy(format = "MOVIE", totalEpisodes = 1, epsCounter = "1 Ep")
                } else {
                    detailed
                }
                val airedCount = if (isMovie) 1 else normalizedDetailed.inferReleasedEpisodeCount().coerceAtLeast(activeEp.number)
                val currentList = _uiState.value.episodes
                val nextEpisodes = when {
                    isMovie -> listOf(
                        currentList.firstOrNull { it.number == 1 }?.copy(title = normalizedDetailed.displayTitle())
                            ?: Episode(
                                number = 1,
                                title = normalizedDetailed.displayTitle(),
                                thumbnail = normalizedDetailed.bannerImage.ifBlank { normalizedDetailed.poster }
                            )
                    )
                    airedCount > currentList.size -> (1..airedCount).map { num ->
                        currentList.firstOrNull { it.number == num }
                            ?: Episode(number = num, thumbnail = normalizedDetailed.bannerImage.ifBlank { normalizedDetailed.poster })
                    }
                    else -> currentList
                }
                PlaybackDataHolder.currentAnime = normalizedDetailed
                PlaybackDataHolder.currentEpisodeList = nextEpisodes
                enrichedResult = normalizedDetailed
                _uiState.update { st ->
                    if (reqSeq != episodeRequestSeq.get() || st.anime.slug != anime.slug) st
                    else st.copy(anime = normalizedDetailed, episodes = nextEpisodes)
                }
                if (normalizedDetailed.idMal > 0 && normalizedDetailed.idMal != anime.idMal) {
                    fetchAndApplyAniSkip(normalizedDetailed.idMal, activeEp.number, reqSeq)
                }
            }
        }
        return enrichedResult
    }

    fun reportPlaybackError(errorMsg: String) {
        val st = _uiState.value
        val cur = st.streamSource
        if (cur != null && cur.url.isNotBlank()) {
            failedStreamUrls.add(cur.url)
        }

        if (!st.isOfflinePlayback && !HttpClientProvider.isNetworkAvailable(appCtx)) {
            _uiState.update {
                it.copy(
                    streamError = "Tidak ada koneksi internet. Sambungkan kembali jaringan lalu coba lagi."
                )
            }
            return
        }

        // Try next untried Media3 ExoPlayer server first
        val allServers = st.allAvailableServers()
        val nextNative = allServers.firstOrNull { !it.isWebEmbed && it.url !in failedStreamUrls }
        if (nextNative != null) {
            switchToStreamServer(nextNative)
            _uiState.update { it.copy(toastMessage = "Beralih ke server cadangan: ${nextNative.name}") }
            return
        }

        _uiState.update {
            it.copy(
                streamError = "Koneksi video terputus ($errorMsg). Silakan coba ulang atau ganti server."
            )
        }
    }

    fun switchToStreamServer(option: StreamServerOption) {
        val st = _uiState.value
        val existing = st.streamSource
        val updatedSource = if (existing != null) {
            existing.copy(
                url = option.url,
                headers = option.headers,
                isHls = option.isHls,
                quality = option.quality,
                serverName = option.name,
                tierLabel = option.name,
                isWebEmbed = false
            )
        } else {
            StreamSource(
                url = option.url,
                isHls = option.isHls,
                quality = option.quality,
                serverName = option.name,
                headers = option.headers,
                alternateServers = listOf(option),
                tierLabel = option.name,
                isWebEmbed = false
            )
        }
        _uiState.update {
            it.copy(
                isResolvingStream = false,
                streamError = null,
                streamSource = updatedSource,
                streamReloadToken = it.streamReloadToken + 1,
                selectedQuality = option.quality.ifBlank { "Auto" },
                adaptiveVideoHeights = emptyList(),
                selectedAdaptiveHeight = null
            )
        }
    }

    fun resolveFromProvider(provider: StreamProviderFilter) {
        if (!HttpClientProvider.isNetworkAvailable(appCtx)) {
            _uiState.update {
                it.copy(
                    isResolvingProvider = false,
                    toastMessage = "Tidak ada koneksi internet"
                )
            }
            return
        }
        val st = _uiState.value
        val reqSeq = episodeRequestSeq.get()
        _uiState.update {
            it.copy(
                selectedStreamProvider = provider,
                isResolvingProvider = true,
                streamError = null
            )
        }
        StreamResolver.resolve(st.anime, st.episode, provider, object : StreamResolver.Callback {
            override fun onSuccess(source: StreamSource) {
                if (reqSeq != episodeRequestSeq.get()) return
                val mergedSource = applySanitizedSkip(source)
                PlaybackDataHolder.currentStreamSource = mergedSource
                _uiState.update { cur ->
                    val mergedAlts = if (provider == StreamProviderFilter.AUTO) {
                        StreamResolver.sortServerOptions(mergedSource.alternateServers)
                    } else {
                        StreamResolver.sortServerOptions(mergedSource.alternateServers + cur.allAvailableServers())
                    }
                    val updated = mergedSource.copy(alternateServers = mergedAlts)
                    cur.copy(
                        isResolvingStream = false,
                        isResolvingProvider = false,
                        streamError = null,
                        streamSource = updated,
                        streamReloadToken = cur.streamReloadToken + 1,
                        selectedQuality = mergedSource.quality.ifBlank { "Auto" },
                        adaptiveVideoHeights = emptyList(),
                        selectedAdaptiveHeight = null,
                        toastMessage = "Sumber: ${mergedSource.tierLabel}"
                    )
                }
                if (source.subtitles.isNotEmpty() || subtitleManager.currentCues.isEmpty()) {
                    subtitleManager.loadFromTracks(
                        tracks = source.subtitles,
                        anime = st.anime,
                        epNumber = st.episode.number,
                        defaultSubLang = AppSettings.getDefaultSubLang(appCtx)
                    )
                }
            }

            override fun onServersUpdated(updatedSource: StreamSource) {
                if (reqSeq != episodeRequestSeq.get()) return
                _uiState.update { cur ->
                    val s = cur.streamSource ?: return@update cur
                    val combined = StreamResolver.sortServerOptions(updatedSource.alternateServers + s.alternateServers)
                    cur.copy(streamSource = s.copy(alternateServers = combined))
                }
            }

            override fun onError(t: Throwable) {
                if (reqSeq != episodeRequestSeq.get()) return
                _uiState.update {
                    val errText = t.message ?: "Provider ${provider.label} gagal dimuat"
                    it.copy(
                        isResolvingProvider = false,
                        streamError = if (it.streamSource == null) errText else it.streamError,
                        toastMessage = errText
                    )
                }
            }
        })
    }

    fun updateAdaptiveVideoHeights(heights: List<Int>) {
        val normalized = heights.filter { it in 144..4320 }.distinct().sortedDescending()
        _uiState.update { cur ->
            if (cur.adaptiveVideoHeights == normalized) cur
            else cur.copy(
                adaptiveVideoHeights = normalized,
                selectedAdaptiveHeight = cur.selectedAdaptiveHeight?.takeIf { it in normalized },
                selectedQuality = if (cur.selectedAdaptiveHeight != null && cur.selectedAdaptiveHeight !in normalized) {
                    "Auto"
                } else if (normalized.size >= 2 && cur.selectedAdaptiveHeight == null &&
                    parseResolutionHeight(cur.selectedQuality) != null &&
                    cur.streamSource?.isHls == true
                ) {
                    "Auto"
                } else {
                    cur.selectedQuality
                }
            )
        }
    }

    fun selectResolutionChoice(choice: ResolutionChoice) {
        val targetServer = choice.serverOption
        if (targetServer != null) {
            if (targetServer.url != _uiState.value.streamSource?.url) {
                switchToStreamServer(targetServer)
            }
            _uiState.update {
                it.copy(
                    selectedQuality = choice.label,
                    selectedAdaptiveHeight = null,
                    toastMessage = "Resolusi: ${choice.label}"
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                selectedQuality = choice.label,
                selectedAdaptiveHeight = choice.heightPx,
                toastMessage = if (choice.heightPx == null) "Resolusi: Auto" else "Resolusi: ${choice.label}"
            )
        }
    }

    fun selectQuality(quality: String) {
        val choice = _uiState.value.resolveAvailableResolutions()
            .firstOrNull { it.label.equals(quality, true) }
        if (choice != null) {
            selectResolutionChoice(choice)
            return
        }
        val match = _uiState.value.streamSource?.alternateServers?.firstOrNull {
            it.quality.equals(quality, true)
        }
        if (match != null) {
            switchToStreamServer(match)
        }
    }

    private fun fetchAndApplyAniSkip(malId: Int, epNumber: Int, reqSeq: Int) {
        if (malId <= 0 || epNumber <= 0) return
        viewModelScope.launch(Dispatchers.IO) {
            val skip = AniSkipClient.fetchSkipTimesSync(malId, epNumber)
            if (reqSeq != episodeRequestSeq.get()) return@launch
            if (skip.introStartSec < 0.0 && skip.outroStartSec < 0.0) return@launch

            val durSec = if (lastKnownDurationMs > 60_000L) lastKnownDurationMs / 1000.0 else 0.0
            prefetchedSkipResult = AniSkipClient.mergeValidatedSkip(prefetchedSkipResult, skip, durSec)
            _uiState.update { st ->
                if (reqSeq != episodeRequestSeq.get()) return@update st
                val cur = st.streamSource ?: return@update st
                val merged = AniSkipClient.mergeValidatedSkip(
                    SkipResult(cur.introStartSec, cur.introEndSec, cur.outroStartSec, cur.outroEndSec),
                    prefetchedSkipResult,
                    durSec
                )
                val updated = cur.copy(
                    introStartSec = merged.introStartSec,
                    introEndSec = merged.introEndSec,
                    outroStartSec = merged.outroStartSec,
                    outroEndSec = merged.outroEndSec
                )
                PlaybackDataHolder.currentStreamSource = updated
                st.copy(streamSource = updated)
            }
        }
    }

    private fun applySanitizedSkip(source: StreamSource): StreamSource {
        val durSec = if (lastKnownDurationMs > 60_000L) lastKnownDurationMs / 1000.0 else 0.0
        val merged = AniSkipClient.mergeValidatedSkip(
            SkipResult(source.introStartSec, source.introEndSec, source.outroStartSec, source.outroEndSec),
            prefetchedSkipResult,
            durSec
        )
        return source.copy(
            introStartSec = merged.introStartSec,
            introEndSec = merged.introEndSec,
            outroStartSec = merged.outroStartSec,
            outroEndSec = merged.outroEndSec
        )
    }

    fun updateStreamSkipForTesting(source: StreamSource) {
        val sanitized = applySanitizedSkip(source)
        _uiState.update { it.copy(streamSource = sanitized) }
    }

    fun skipIntro(seekAction: (Long) -> Unit) {
        val src = _uiState.value.streamSource ?: return
        val durSec = if (lastKnownDurationMs > 60_000L) lastKnownDurationMs / 1000.0 else 0.0
        val clean = AniSkipClient.sanitizeSkipResult(
            SkipResult(src.introStartSec, src.introEndSec, src.outroStartSec, src.outroEndSec),
            durSec
        )
        if (clean.introStartSec >= 0.0 && clean.introEndSec > clean.introStartSec) {
            val startMs = (clean.introStartSec * 1000.0).toLong()
            val endMs = (clean.introEndSec * 1000.0).toLong()
            if (lastKnownPositionMs >= endMs - 400L) {
                _uiState.update { it.copy(toastMessage = "Opening sudah dilewati", canSkipIntro = false) }
                return
            }

            val target = computeSkipTargetMs(startMs, endMs, lastKnownDurationMs, isOutro = false)
            autoSkippedSegments.add("OP")
            lastSkipActionWallMs = System.currentTimeMillis()
            lastSkipOriginMs = lastKnownPositionMs
            lastSkipTargetMs = target
            lastKnownPositionMs = target
            seekAction(target)
            _uiState.update {
                it.copy(
                    activeSkipType = if (it.activeSkipType == "OP") null else it.activeSkipType,
                    activeSkipEndMs = if (it.activeSkipType == "OP") -1L else it.activeSkipEndMs,
                    canSkipIntro = false,
                    toastMessage = "Skip Intro"
                )
            }
            return
        }

        // Fallback saat episode belum punya data AniSkip: lompat +85d hanya jika masih di area awal intro
        if (lastKnownPositionMs < FALLBACK_INTRO_WINDOW_MS &&
            (lastKnownDurationMs <= 0L || lastKnownPositionMs + FALLBACK_OP_ED_DURATION_MS < lastKnownDurationMs - 30_000L)
        ) {
            val target = lastKnownPositionMs + FALLBACK_OP_ED_DURATION_MS
            autoSkippedSegments.add("OP")
            lastSkipActionWallMs = System.currentTimeMillis()
            lastSkipOriginMs = lastKnownPositionMs
            lastSkipTargetMs = target
            lastKnownPositionMs = target
            seekAction(target)
            _uiState.update { it.copy(canSkipIntro = false, toastMessage = "Skip Intro (+85 detik)") }
        } else {
            _uiState.update { it.copy(toastMessage = "Opening sudah lewat atau timestamp belum tersedia") }
        }
    }

    fun skipOutro(seekAction: (Long) -> Unit) {
        val src = _uiState.value.streamSource ?: return
        val durSec = if (lastKnownDurationMs > 60_000L) lastKnownDurationMs / 1000.0 else 0.0
        val clean = AniSkipClient.sanitizeSkipResult(
            SkipResult(src.introStartSec, src.introEndSec, src.outroStartSec, src.outroEndSec),
            durSec
        )
        if (clean.outroStartSec >= 0.0 && clean.outroEndSec > clean.outroStartSec) {
            val startMs = (clean.outroStartSec * 1000.0).toLong()
            val endMs = (clean.outroEndSec * 1000.0).toLong()
            if (lastKnownPositionMs < startMs - 15_000L) {
                _uiState.update {
                    it.copy(toastMessage = "Ending dimulai di ${formatCompactSec(startMs / 1000L)}")
                }
                return
            }
            if (lastKnownPositionMs >= endMs - 400L) {
                _uiState.update { it.copy(toastMessage = "Ending sudah dilewati", canSkipOutro = false) }
                return
            }

            val target = computeSkipTargetMs(startMs, endMs, lastKnownDurationMs, isOutro = true)
            autoSkippedSegments.add("ED")
            lastSkipActionWallMs = System.currentTimeMillis()
            lastSkipOriginMs = lastKnownPositionMs
            lastSkipTargetMs = target
            lastKnownPositionMs = target
            seekAction(target)
            _uiState.update {
                it.copy(
                    activeSkipType = if (it.activeSkipType == "ED") null else it.activeSkipType,
                    activeSkipEndMs = if (it.activeSkipType == "ED") -1L else it.activeSkipEndMs,
                    canSkipOutro = false,
                    toastMessage = "Skip Outro"
                )
            }
            return
        }

        // Fallback saat episode belum punya data AniSkip: lompat +85d jika sudah berada di bagian akhir episode
        if (lastKnownDurationMs > 180_000L) {
            val tailWindowStart = (lastKnownDurationMs - FALLBACK_OUTRO_TAIL_MS).coerceAtLeast(0L)
            if (lastKnownPositionMs in tailWindowStart until (lastKnownDurationMs - 3_000L)) {
                val target = (lastKnownPositionMs + FALLBACK_OP_ED_DURATION_MS)
                    .coerceAtMost((lastKnownDurationMs - 1_500L).coerceAtLeast(lastKnownPositionMs))
                autoSkippedSegments.add("ED")
                lastSkipActionWallMs = System.currentTimeMillis()
                lastSkipOriginMs = lastKnownPositionMs
                lastSkipTargetMs = target
                lastKnownPositionMs = target
                seekAction(target)
                _uiState.update { it.copy(canSkipOutro = false, toastMessage = "Skip Outro (+85 detik)") }
            } else {
                _uiState.update { it.copy(toastMessage = "Belum masuk bagian Ending") }
            }
        } else {
            _uiState.update { it.copy(toastMessage = "Data timestamp ending belum tersedia") }
        }
    }

    fun skipActiveSegment(seekAction: (Long) -> Unit) {
        when (_uiState.value.activeSkipType) {
            "OP" -> skipIntro(seekAction)
            "ED" -> skipOutro(seekAction)
        }
    }

    fun updatePlaybackPosition(positionMs: Long, durationMs: Long, seekAction: (Long) -> Unit) {
        val prevPositionMs = lastKnownPositionMs
        lastKnownPositionMs = positionMs
        if (durationMs > 0L) lastKnownDurationMs = durationMs
        audioSubtitleEngine.updatePlaybackPosition(positionMs)

        val text = if (_uiState.value.isSubtitleLoading && subtitleManager.currentCues.isEmpty()) {
            ""
        } else {
            subtitleManager.getCurrentSubtitleText(positionMs)
        }

        val nowWall = System.currentTimeMillis()
        val inSeekCooldown = lastSkipTargetMs > 0L &&
            nowWall - lastSkipActionWallMs < SKIP_SEEK_COOLDOWN_MS &&
            positionMs in (lastSkipOriginMs - 1_000L)..(lastSkipTargetMs - 400L)

        val src = _uiState.value.streamSource
        val durSec = if (durationMs > 60_000L) durationMs / 1000.0 else 0.0
        var skipType: String? = null
        var skipStartMs = -1L
        var skipEndMs = -1L
        var skipTargetMs = -1L
        var canIntro = false
        var canOutro = false

        if (src != null && !inSeekCooldown) {
            val clean = AniSkipClient.sanitizeSkipResult(
                SkipResult(src.introStartSec, src.introEndSec, src.outroStartSec, src.outroEndSec),
                durSec
            )
            if (clean.introStartSec >= 0.0 && clean.introEndSec > clean.introStartSec) {
                val iStart = (clean.introStartSec * 1000.0).toLong()
                val iEnd = (clean.introEndSec * 1000.0).toLong()
                val entryMargin = (iStart - MANUAL_SKIP_PRE_WINDOW_MS).coerceAtLeast(0L)
                canIntro = positionMs in entryMargin until (iEnd - SKIP_END_MARGIN_MS)
                if (positionMs in iStart until (iEnd - SKIP_END_MARGIN_MS)) {
                    skipType = "OP"
                    skipStartMs = iStart
                    skipEndMs = iEnd
                    skipTargetMs = computeSkipTargetMs(iStart, iEnd, durationMs, isOutro = false)
                }
            }
            if (clean.outroStartSec >= 0.0 && clean.outroEndSec > clean.outroStartSec) {
                val oStart = (clean.outroStartSec * 1000.0).toLong()
                val oEnd = (clean.outroEndSec * 1000.0).toLong()
                val entryMargin = (oStart - MANUAL_SKIP_PRE_WINDOW_MS).coerceAtLeast(0L)
                canOutro = positionMs in entryMargin until (oEnd - SKIP_END_MARGIN_MS)
                if (skipType == null && positionMs in oStart until (oEnd - SKIP_END_MARGIN_MS)) {
                    skipType = "ED"
                    skipStartMs = oStart
                    skipEndMs = oEnd
                    skipTargetMs = computeSkipTargetMs(oStart, oEnd, durationMs, isOutro = true)
                }
            }
        }

        val autoSkipThisSegment = when (skipType) {
            "OP" -> AppSettings.isAutoSkipIntroEnabled(appCtx)
            "ED" -> AppSettings.isAutoSkipOutroEnabled(appCtx)
            else -> false
        }

        if (skipType != null &&
            skipTargetMs > positionMs &&
            skipType !in autoSkippedSegments &&
            positionMs >= skipStartMs + AUTO_SKIP_ENTRY_GRACE_MS &&
            positionMs < skipEndMs - AUTO_SKIP_REMAINING_MIN_MS &&
            autoSkipThisSegment
        ) {
            autoSkippedSegments.add(skipType)
            lastSkipActionWallMs = nowWall
            lastSkipOriginMs = prevPositionMs.coerceAtLeast(positionMs)
            lastSkipTargetMs = skipTargetMs
            lastKnownPositionMs = skipTargetMs
            seekAction(skipTargetMs)
            _uiState.update {
                it.copy(
                    currentSubtitleText = text,
                    toastMessage = "Auto-skip $skipType",
                    activeSkipType = null,
                    activeSkipEndMs = -1L,
                    canSkipIntro = if (skipType == "OP") false else canIntro,
                    canSkipOutro = if (skipType == "ED") false else canOutro
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                currentSubtitleText = text,
                activeSkipType = skipType,
                activeSkipEndMs = skipTargetMs,
                canSkipIntro = canIntro,
                canSkipOutro = canOutro
            )
        }
    }

    companion object {
        private const val AUTO_SKIP_ENTRY_GRACE_MS = 700L
        private const val AUTO_SKIP_REMAINING_MIN_MS = 1_500L
        private const val MANUAL_SKIP_PRE_WINDOW_MS = 1_000L
        private const val SKIP_END_MARGIN_MS = 400L
        private const val SKIP_TARGET_CUSHION_MS = 200L
        private const val SKIP_SEEK_COOLDOWN_MS = 1_500L
        private const val FALLBACK_OP_ED_DURATION_MS = 85_000L
        private const val FALLBACK_INTRO_WINDOW_MS = 480_000L
        private const val FALLBACK_OUTRO_TAIL_MS = 240_000L

        private fun formatCompactSec(totalSec: Long): String {
            val m = totalSec / 60L
            val s = totalSec % 60L
            return "%02d:%02d".format(m, s)
        }

        fun computeSkipTargetMs(startMs: Long, endMs: Long, durationMs: Long, isOutro: Boolean): Long {
            val rawTarget = (endMs - SKIP_TARGET_CUSHION_MS).coerceAtLeast(startMs)
            if (durationMs <= 0L) return rawTarget
            val endClamp = if (isOutro) durationMs - 500L else durationMs - 1_000L
            return minOf(rawTarget, endClamp.coerceAtLeast(startMs))
        }
    }

    fun saveProgress(positionMs: Long, durationMs: Long) {
        val st = _uiState.value
        if (st.anime.slug.isBlank() || positionMs <= 0L) return
        viewModelScope.launch {
            runCatching {
                repo.saveHistory(
                    slug = st.anime.slug,
                    title = st.anime.displayTitle(),
                    poster = st.anime.poster,
                    ep = st.episode.number,
                    progressMs = positionMs,
                    durationMs = durationMs,
                    anilistId = st.anime.anilistId.takeIf { it > 0 } ?: st.anime.id,
                    malId = st.anime.idMal,
                    genres = st.anime.genres,
                    seasonYear = st.anime.seasonYear,
                    studio = st.anime.studio,
                    format = st.anime.format
                )
            }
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
        val hasAiKey = AiSubtitleService.hasAiConfig(appCtx)
        _uiState.update {
            it.copy(
                subtitleModeLabel = if (hasAiKey) "AI Fansub ID" else "SmartFansub & Lexicon ID",
                isSubtitleLoading = true
            )
        }
        subtitleManager.loadFromEnglishSource(
            SubtitleTrack.findEnglishTrack(tracks),
            st.anime,
            st.episode.number,
            forceAiRefresh = true
        )
    }

    fun triggerDeepTranslate() {
        val st = _uiState.value
        val tracks = st.streamSource?.subtitles.orEmpty()
        val en = SubtitleTrack.findEnglishTrack(tracks)
        val hasAiKey = AiSubtitleService.hasAiConfig(appCtx)
        _uiState.update {
            it.copy(
                subtitleModeLabel = if (hasAiKey) "AI Scene ID" else "DeepTranslate AI ID",
                isSubtitleLoading = true
            )
        }
        subtitleManager.triggerAiOrDeepTranslate(en, st.anime, st.episode.number, forceRefresh = true)
    }

    fun clearSubtitleCache(context: Context) {
        viewModelScope.launch(Dispatchers.IO) {
            val count = runCatching { SubtitleManager.clearSubtitleCache(context) }.getOrDefault(0)
            val st = _uiState.value
            val src = st.streamSource
            if (src != null && !st.subtitleModeLabel.equals("Off", ignoreCase = true) &&
                subtitleManager.currentLanguage.equals("id", ignoreCase = true) &&
                !st.isOfflinePlayback &&
                HttpClientProvider.isNetworkAvailable(appCtx)
            ) {
                subtitleManager.loadFromTracks(src.subtitles, st.anime, st.episode.number, "id")
            }
            _uiState.update { it.copy(toastMessage = "Cache subtitle dibersihkan ($count file)") }
        }
    }

    fun searchFansubSubtitles(queryTitle: String, episode: Int) {
        if (!HttpClientProvider.isNetworkAvailable(appCtx)) {
            _uiState.update {
                it.copy(
                    isSearchingFansub = false,
                    fansubResults = emptyList(),
                    toastMessage = "Tidak ada koneksi internet"
                )
            }
            return
        }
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
