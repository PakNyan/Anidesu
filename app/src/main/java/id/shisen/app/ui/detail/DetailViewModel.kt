package id.shisen.app.ui.detail

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import id.shisen.app.data.db.DownloadEntity
import id.shisen.app.data.db.PlaybackProgress
import id.shisen.app.data.db.AnidesuRepository
import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.Episode
import id.shisen.app.data.model.RelationsResult
import id.shisen.app.data.network.HttpClientProvider
import id.shisen.app.data.service.AniListClient
import id.shisen.app.data.subtitle.GtxTranslator
import id.shisen.app.util.AppSettings
import id.shisen.app.util.LocaleHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DetailUiState(
    val anime: Anime = Anime(),
    val relations: RelationsResult = RelationsResult(),
    val isLoadingDetails: Boolean = true,
    val translatedSynopsis: String? = null,
    val showTranslatedSynopsis: Boolean = true,
    val episodes: List<Episode> = emptyList(),
    val selectedChunkIndex: Int = 0,
    val lastWatchedEp: Int = 0,
    val lastEpProgress: PlaybackProgress = PlaybackProgress(),
    val toastMessage: String? = null
)

class DetailViewModel(application: Application) : AndroidViewModel(application) {
    private val appCtx = application.applicationContext
    private val repo = AnidesuRepository.getInstance(appCtx)

    private val _uiState = MutableStateFlow(DetailUiState())
    val uiState: StateFlow<DetailUiState> = _uiState.asStateFlow()

    private val currentSlug = MutableStateFlow("")

    var isBookmarkedFlow: StateFlow<Boolean> = MutableStateFlow(false)
        private set

    var watchedEpisodesFlow: StateFlow<Set<Int>> = MutableStateFlow(emptySet())
        private set

    var progressMapFlow: StateFlow<Map<Int, PlaybackProgress>> = MutableStateFlow(emptyMap())
        private set

    var animeDownloadsFlow: StateFlow<List<DownloadEntity>> = MutableStateFlow(emptyList())
        private set

    fun bindAnime(initial: Anime) {
        if (currentSlug.value == initial.slug && _uiState.value.episodes.isNotEmpty()) return
        currentSlug.value = initial.slug

        isBookmarkedFlow = repo.observeIsBookmarked(initial.slug)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), initial.isFavorite)
        watchedEpisodesFlow = repo.observeWatchedEpisodes(initial.slug)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())
        progressMapFlow = repo.observeProgressMap(initial.slug)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())
        animeDownloadsFlow = repo.observeDownloadsByAnime(initial.slug)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

        val isInitialMovie = initial.format.equals("MOVIE", ignoreCase = true)
        val normalizedInitial = if (isInitialMovie) {
            initial.copy(totalEpisodes = 1, epsCounter = "1 Ep")
        } else {
            initial
        }

        _uiState.update {
            it.copy(
                anime = normalizedInitial,
                isLoadingDetails = true,
                translatedSynopsis = null,
                episodes = buildEpisodes(normalizedInitial)
            )
        }

        viewModelScope.launch {
            runCatching {
                val safe = AppSettings.isSafeModeEnabled(appCtx)
                val aid = if (initial.anilistId > 0) initial.anilistId else initial.id
                val (detailed, relations) = if (HttpClientProvider.isNetworkAvailable(appCtx)) {
                    withContext(Dispatchers.IO) {
                        runCatching {
                            AniListClient.fetchRelationsAndDetails(
                                anilistId = aid,
                                fallbackTitle = initial.displayTitle(),
                                safeMode = safe,
                                preferredFormat = initial.format.takeIf { aid <= 0 && it.isNotBlank() }
                            )
                        }.getOrDefault(null to RelationsResult())
                    }
                } else {
                    null to RelationsResult()
                }
                val canUseDetailed = detailed != null && (
                    !isInitialMovie || detailed.format.equals("MOVIE", ignoreCase = true)
                    )
                val mergedRaw = if (canUseDetailed && detailed != null) {
                    detailed.also { d ->
                        d.slug = normalizedInitial.slug.ifBlank { d.slug }
                        d.isFavorite = runCatching { repo.isBookmarked(d.slug) }.getOrDefault(normalizedInitial.isFavorite)
                    }
                } else {
                    normalizedInitial
                }
                val merged = if (mergedRaw.format.equals("MOVIE", ignoreCase = true)) {
                    mergedRaw.copy(totalEpisodes = 1, epsCounter = "1 Ep")
                } else {
                    mergedRaw
                }

                if (merged.anilistId > 0) {
                    runCatching { repo.saveAniListMapping(merged.slug, merged.anilistId, merged.idMal) }
                }
                val lastEp = runCatching { repo.getLastWatchedEpisode(merged.slug) }.getOrDefault(0)
                val lastProg = if (lastEp > 0) {
                    runCatching { repo.getEpisodeProgress(merged.slug, lastEp) }.getOrDefault(PlaybackProgress())
                } else PlaybackProgress()

                _uiState.update {
                    it.copy(
                        anime = merged,
                        relations = relations,
                        isLoadingDetails = false,
                        episodes = buildEpisodes(merged),
                        lastWatchedEp = lastEp,
                        lastEpProgress = lastProg
                    )
                }
                translateSynopsisIfNeeded(merged.synopsis)
            }.onFailure {
                _uiState.update { it.copy(isLoadingDetails = false) }
            }
        }
    }

    private fun translateSynopsisIfNeeded(synopsis: String) {
        if (synopsis.isBlank()) return
        val lang = LocaleHelper.getLanguage(appCtx)
        val target = GtxTranslator.toGtxTargetLang(lang)
        if (target == "en") return
        GtxTranslator.translateTextAsync(appCtx, synopsis, target, object : GtxTranslator.TextTranslateCallback {
            override fun onSuccess(translatedText: String) {
                _uiState.update { it.copy(translatedSynopsis = translatedText, showTranslatedSynopsis = true) }
            }

            override fun onError() = Unit
        })
    }

    fun toggleSynopsisLanguage() {
        _uiState.update { it.copy(showTranslatedSynopsis = !it.showTranslatedSynopsis) }
    }

    fun selectChunk(idx: Int) {
        _uiState.update { it.copy(selectedChunkIndex = idx.coerceAtLeast(0)) }
    }

    fun toggleBookmark() {
        val a = _uiState.value.anime
        viewModelScope.launch {
            runCatching { repo.toggleBookmark(a) }.onSuccess { added ->
                _uiState.update {
                    it.copy(toastMessage = if (added) "Disimpan ke Favorit" else "Dihapus dari Favorit")
                }
            }
        }
    }

    fun resetEpisodeProgress(epNumber: Int) {
        val slug = _uiState.value.anime.slug
        viewModelScope.launch {
            runCatching { repo.clearEpisodeProgress(slug, epNumber) }.onSuccess {
                _uiState.update { it.copy(toastMessage = "Progres Episode $epNumber direset") }
            }
        }
    }

    fun consumeToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    private fun buildEpisodes(anime: Anime): List<Episode> {
        val isMovie = anime.format.equals("MOVIE", ignoreCase = true)
        val count = if (isMovie) 1 else anime.inferReleasedEpisodeCount().coerceAtLeast(1)
        return (1..count).map { ep ->
            Episode(
                number = ep,
                title = if (isMovie) anime.displayTitle() else "Episode $ep",
                thumbnail = anime.bannerImage.ifBlank { anime.poster }
            )
        }
    }
}
