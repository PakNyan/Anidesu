package id.shisen.app.ui.home

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import id.shisen.app.data.db.DownloadEntity
import id.shisen.app.data.db.FeedCache
import id.shisen.app.data.db.AnidesuRepository
import id.shisen.app.data.model.Anime
import id.shisen.app.data.network.HttpClientProvider
import id.shisen.app.data.service.AniListClient
import id.shisen.app.util.AnimeRecommender
import id.shisen.app.util.AppSettings
import id.shisen.app.util.AppUpdateManager
import id.shisen.app.util.SurpriseAnimePicker
import id.shisen.app.util.UpdateReleaseInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets

enum class HomeTab {
    BERANDA, TAYANG, JADWAL, KATALOG, GENRE, FAVORIT
}

data class HomeUiState(
    val selectedTab: HomeTab = HomeTab.BERANDA,
    val isLoadingHome: Boolean = true,
    val homeError: Boolean = false,
    val homeSections: Map<String, List<Anime>> = emptyMap(),
    val recommendedAnime: List<Anime> = emptyList(),
    val isPersonalizedRecommendations: Boolean = false,
    val seasonLabel: String = AniListClient.getCurrentSeasonLabel(),
    val previousSeasonLabel: String = AniListClient.getPreviousSeasonLabel(),
    // Ongoing 3-lane
    val isLoadingOngoing: Boolean = false,
    val ongoingLanes: Map<String, List<Anime>> = emptyMap(),
    val ongoingFilter: String = "ALL", // ALL, SEASONAL, PREVIOUS, LONG
    // Schedule WIB
    val isLoadingSchedule: Boolean = false,
    val scheduleMap: Map<Int, List<Anime>> = emptyMap(),
    val selectedScheduleDay: Int = 1,
    // Catalog & Search
    val searchQuery: String = "",
    val selectedGenres: List<String> = emptyList(),
    val selectedStudio: String = "",
    val filterFormat: String = "ALL",
    val filterStatus: String = "ALL",
    val filterSeason: String = "ALL",
    val filterYear: Int = 0,
    val filterSort: String = "POPULARITY_DESC",
    val catalogItems: List<Anime> = emptyList(),
    val catalogPage: Int = 1,
    val catalogTotalPages: Int = 1,
    val catalogHasNext: Boolean = false,
    val isLoadingCatalog: Boolean = false,
    // Surprise Card
    val surpriseAnime: Anime? = null,
    // GitHub Update
    val pendingUpdate: UpdateReleaseInfo? = null,
    val isCheckingUpdate: Boolean = false,
    val toastMessage: String? = null
)

class HomeViewModel(application: Application) : AndroidViewModel(application) {
    private val appCtx = application.applicationContext
    private val repo = AnidesuRepository.getInstance(appCtx)

    private val _uiState = MutableStateFlow(HomeUiState(selectedScheduleDay = currentWibDayOfWeek()))
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    val historyFlow: StateFlow<List<Anime>> = repo.observeHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val bookmarksFlow: StateFlow<List<Anime>> = repo.observeBookmarks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val downloadsFlow: StateFlow<List<DownloadEntity>> = repo.observeDownloads()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var searchJob: Job? = null
    private var recommendationJob: Job? = null

    init {
        AppSettings.refresh(appCtx)
        loadHomeData()
        viewModelScope.launch {
            historyFlow.collect { history ->
                refreshRecommendations(history)
            }
        }
        viewModelScope.launch {
            AppSettings.state
                .map { it.safeMode }
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    loadHomeData(forceRefresh = false)
                    when (_uiState.value.selectedTab) {
                        HomeTab.KATALOG -> loadCatalog(1)
                        HomeTab.TAYANG -> loadOngoing(force = true)
                        HomeTab.JADWAL -> loadSchedule()
                        else -> _uiState.update { it.copy(ongoingLanes = emptyMap(), scheduleMap = emptyMap()) }
                    }
                }
        }
    }

    fun selectTab(tab: HomeTab) {
        _uiState.update { it.copy(selectedTab = tab) }
        when (tab) {
            HomeTab.TAYANG -> if (_uiState.value.ongoingLanes.isEmpty()) loadOngoing()
            HomeTab.JADWAL -> if (_uiState.value.scheduleMap.isEmpty()) loadSchedule()
            HomeTab.KATALOG -> if (_uiState.value.catalogItems.isEmpty()) loadCatalog(1)
            else -> Unit
        }
    }

    fun loadHomeData(forceRefresh: Boolean = false) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingHome = it.homeSections.isEmpty(), homeError = false) }
            val safe = AppSettings.isSafeModeEnabled(appCtx)
            if (!forceRefresh) {
                val cachedTrending = runCatching { FeedCache.get(appCtx, "trending_$safe") }.getOrNull()
                val cachedLatestAnime = runCatching { FeedCache.get(appCtx, "latestAnime_$safe") }.getOrNull()
                val cachedLatestMovies = runCatching { FeedCache.get(appCtx, "latestMovies_$safe") }.getOrNull()
                val cachedSeasonal = runCatching { FeedCache.get(appCtx, "seasonal_$safe") }.getOrNull()
                val cachedPopular = runCatching { FeedCache.get(appCtx, "popular_$safe") }.getOrNull()
                val cachedTop = runCatching { FeedCache.get(appCtx, "topRated_$safe") }.getOrNull()
                val cachedMovies = runCatching { FeedCache.get(appCtx, "movies_$safe") }.getOrNull()
                val cachedEcchi = if (!safe) runCatching { FeedCache.get(appCtx, "ecchi_$safe") }.getOrNull() else null
                val cachedHentai = if (!safe) runCatching { FeedCache.get(appCtx, "hentai_$safe") }.getOrNull() else null
                if (!cachedTrending.isNullOrEmpty() && !cachedSeasonal.isNullOrEmpty()) {
                    val resolvedMovies = cachedLatestMovies.orEmpty().ifEmpty { cachedMovies.orEmpty() }
                    val cachedMap = linkedMapOf(
                        "trending" to cachedTrending,
                        "latestAnime" to cachedLatestAnime.orEmpty(),
                        "latestMovies" to resolvedMovies,
                        "seasonal" to cachedSeasonal,
                        "popular" to cachedPopular.orEmpty(),
                        "topRated" to cachedTop.orEmpty(),
                        "movies" to resolvedMovies
                    )
                    if (!safe) {
                        cachedMap["ecchi"] = cachedEcchi.orEmpty()
                        cachedMap["hentai"] = cachedHentai.orEmpty()
                    }
                    _uiState.update {
                        it.copy(
                            isLoadingHome = false,
                            homeError = false,
                            homeSections = cachedMap
                        )
                    }
                }
            }

            val online = HttpClientProvider.isNetworkAvailable(appCtx)
            val fresh = if (online) {
                withContext(Dispatchers.IO) {
                    runCatching { AniListClient.fetchHomeData(safe) }.getOrDefault(emptyMap())
                }
            } else {
                emptyMap()
            }

            if (fresh.isNotEmpty()) {
                fresh.forEach { (k, v) -> runCatching { FeedCache.put(appCtx, "${k}_$safe", v) } }
                _uiState.update { it.copy(isLoadingHome = false, homeError = false, homeSections = fresh) }
                refreshRecommendations(historyFlow.value)
            } else {
                val currentEmpty = _uiState.value.homeSections.values.all { it.isEmpty() }
                if (currentEmpty) {
                    val staleMovies = runCatching { FeedCache.getStale(appCtx, "latestMovies_$safe") }.getOrNull().orEmpty()
                        .ifEmpty { runCatching { FeedCache.getStale(appCtx, "movies_$safe") }.getOrNull().orEmpty() }
                    val staleSections = linkedMapOf(
                        "trending" to runCatching { FeedCache.getStale(appCtx, "trending_$safe") }.getOrNull().orEmpty(),
                        "latestAnime" to runCatching { FeedCache.getStale(appCtx, "latestAnime_$safe") }.getOrNull().orEmpty(),
                        "latestMovies" to staleMovies,
                        "seasonal" to runCatching { FeedCache.getStale(appCtx, "seasonal_$safe") }.getOrNull().orEmpty(),
                        "popular" to runCatching { FeedCache.getStale(appCtx, "popular_$safe") }.getOrNull().orEmpty(),
                        "topRated" to runCatching { FeedCache.getStale(appCtx, "topRated_$safe") }.getOrNull().orEmpty(),
                        "movies" to staleMovies
                    )
                    if (!safe) {
                        staleSections["ecchi"] = runCatching { FeedCache.getStale(appCtx, "ecchi_$safe") }.getOrNull().orEmpty()
                        staleSections["hentai"] = runCatching { FeedCache.getStale(appCtx, "hentai_$safe") }.getOrNull().orEmpty()
                    }
                    if (staleSections.values.any { it.isNotEmpty() }) {
                        _uiState.update {
                            it.copy(
                                isLoadingHome = false,
                                homeError = false,
                                homeSections = staleSections,
                                toastMessage = if (!online) "Mode offline: menampilkan katalog tersimpan" else it.toastMessage
                            )
                        }
                        refreshRecommendations(historyFlow.value)
                        return@launch
                    }
                }
                _uiState.update { st ->
                    val emptyAfter = st.homeSections.values.all { it.isEmpty() }
                    st.copy(
                        isLoadingHome = false,
                        homeError = emptyAfter,
                        toastMessage = if (!online && forceRefresh) "Tidak ada koneksi internet" else st.toastMessage
                    )
                }
                refreshRecommendations(historyFlow.value)
            }
        }
    }

    private fun refreshRecommendations(history: List<Anime>) {
        recommendationJob?.cancel()
        if (history.isEmpty()) {
            _uiState.update {
                it.copy(
                    recommendedAnime = emptyList(),
                    isPersonalizedRecommendations = false
                )
            }
            return
        }

        recommendationJob = viewModelScope.launch {
            val safe = AppSettings.isSafeModeEnabled(appCtx)
            val localPool = _uiState.value.homeSections.values.flatten()
            var effectiveHistory = history
            var profile = AnimeRecommender.buildProfile(effectiveHistory, localPool)

            if (localPool.isNotEmpty() && profile.topGenres.isNotEmpty()) {
                val quickRanked = AnimeRecommender.rankRecommendations(localPool, profile, safe, limit = 8)
                if (quickRanked.isNotEmpty()) {
                    _uiState.update {
                        it.copy(
                            recommendedAnime = quickRanked,
                            isPersonalizedRecommendations = true
                        )
                    }
                }
            }

            // Enrich metadata for recent watched entries missing genres/year in local DB
            val missingMeta = effectiveHistory.take(4).filter { it.genres.isEmpty() || it.seasonYear <= 0 }
            if (missingMeta.isNotEmpty()) {
                val enrichedList = withContext(Dispatchers.IO) {
                    effectiveHistory.mapIndexed { index, item ->
                        if (index >= 4 || (item.genres.isNotEmpty() && item.seasonYear > 0)) {
                            item
                        } else {
                            val aid = item.anilistId.takeIf { it > 0 }
                                ?: item.slug.substringAfterLast('-').toIntOrNull()
                                ?: 0
                            val fetched = runCatching {
                                AniListClient.fetchRelationsAndDetails(aid, item.displayTitle(), safe).first
                            }.getOrNull()
                            if (fetched != null) {
                                repo.updateHistoryMetadata(
                                    slug = item.slug,
                                    anilistId = fetched.anilistId,
                                    malId = fetched.idMal,
                                    genres = fetched.genres,
                                    seasonYear = fetched.seasonYear,
                                    studio = fetched.studio
                                )
                                item.copy(
                                    anilistId = fetched.anilistId.takeIf { it > 0 } ?: item.anilistId,
                                    idMal = fetched.idMal.takeIf { it > 0 } ?: item.idMal,
                                    genres = fetched.genres.ifEmpty { item.genres },
                                    seasonYear = fetched.seasonYear.takeIf { it > 0 } ?: item.seasonYear,
                                    studio = fetched.studio.ifBlank { item.studio }
                                )
                            } else item
                        }
                    }
                }
                effectiveHistory = enrichedList
                profile = AnimeRecommender.buildProfile(effectiveHistory, localPool)
            }

            val remoteCandidates = withContext(Dispatchers.IO) {
                buildList {
                    if (profile.topGenres.isNotEmpty()) {
                        runCatching {
                            addAll(
                                AniListClient.fetchCatalog(
                                    genres = profile.topGenres.take(2),
                                    sort = "SCORE_DESC",
                                    perPage = 24,
                                    safeMode = safe
                                ).items
                            )
                        }
                    }
                    if (profile.targetYear > 0 && profile.topGenres.isNotEmpty()) {
                        runCatching {
                            addAll(
                                AniListClient.fetchCatalog(
                                    genres = profile.topGenres.take(1),
                                    year = profile.targetYear,
                                    sort = "POPULARITY_DESC",
                                    perPage = 12,
                                    safeMode = safe
                                ).items
                            )
                        }
                    } else if (profile.targetYear > 0) {
                        runCatching {
                            addAll(
                                AniListClient.fetchCatalog(
                                    year = profile.targetYear,
                                    sort = "SCORE_DESC",
                                    perPage = 16,
                                    safeMode = safe
                                ).items
                            )
                        }
                    }
                }
            }

            val combinedPool = remoteCandidates + localPool
            val ranked = AnimeRecommender.rankRecommendations(combinedPool, profile, safe, limit = 8)
            if (ranked.isNotEmpty()) {
                _uiState.update {
                    it.copy(
                        recommendedAnime = ranked,
                        isPersonalizedRecommendations = profile.topGenres.isNotEmpty() || profile.targetYear > 0
                    )
                }
            }
        }
    }

    fun loadOngoing(force: Boolean = false) {
        if (!force && _uiState.value.isLoadingOngoing) return
        if (!HttpClientProvider.isNetworkAvailable(appCtx)) {
            _uiState.update { it.copy(isLoadingOngoing = false) }
            showToast("Tidak ada koneksi internet")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingOngoing = true) }
            val safe = AppSettings.isSafeModeEnabled(appCtx)
            val lanes = withContext(Dispatchers.IO) {
                runCatching { AniListClient.fetchOngoingThreeLane(safe) }.getOrDefault(emptyMap())
            }
            _uiState.update { it.copy(isLoadingOngoing = false, ongoingLanes = lanes) }
        }
    }

    fun setOngoingFilter(filter: String) {
        _uiState.update { it.copy(ongoingFilter = filter) }
    }

    fun loadSchedule() {
        if (!HttpClientProvider.isNetworkAvailable(appCtx)) {
            _uiState.update { it.copy(isLoadingSchedule = false) }
            showToast("Tidak ada koneksi internet")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingSchedule = true) }
            val safe = AppSettings.isSafeModeEnabled(appCtx)
            val map = withContext(Dispatchers.IO) {
                runCatching { AniListClient.fetchWeeklyScheduleWib(safe) }.getOrDefault(emptyMap())
            }
            _uiState.update { it.copy(isLoadingSchedule = false, scheduleMap = map) }
        }
    }

    fun selectScheduleDay(day: Int) {
        _uiState.update { it.copy(selectedScheduleDay = day.coerceIn(1, 7)) }
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(400L)
            if (query.isNotBlank() && _uiState.value.selectedTab != HomeTab.KATALOG) {
                _uiState.update { it.copy(selectedTab = HomeTab.KATALOG) }
            }
            loadCatalog(1)
        }
    }

    fun toggleGenreFilter(genre: String) {
        val current = _uiState.value.selectedGenres.toMutableList()
        if (genre in current) current.remove(genre) else current.add(genre)
        _uiState.update { it.copy(selectedGenres = current, selectedTab = HomeTab.KATALOG) }
        loadCatalog(1)
    }

    fun applySingleGenreAndBrowse(genre: String) {
        _uiState.update {
            it.copy(
                selectedGenres = listOf(genre),
                selectedStudio = "",
                searchQuery = "",
                selectedTab = HomeTab.KATALOG
            )
        }
        loadCatalog(1)
    }

    fun applyStudioFilter(studio: String) {
        val clean = studio.trim()
        _uiState.update {
            it.copy(
                selectedStudio = clean,
                searchQuery = "",
                selectedTab = HomeTab.KATALOG
            )
        }
        loadCatalog(1)
    }

    fun clearStudioFilter() {
        _uiState.update { it.copy(selectedStudio = "") }
        loadCatalog(1)
    }

    fun updateCatalogFilters(
        format: String = _uiState.value.filterFormat,
        status: String = _uiState.value.filterStatus,
        season: String = _uiState.value.filterSeason,
        year: Int = _uiState.value.filterYear,
        sort: String = _uiState.value.filterSort,
        studio: String = _uiState.value.selectedStudio
    ) {
        _uiState.update {
            it.copy(
                filterFormat = format,
                filterStatus = status,
                filterSeason = season,
                filterYear = year,
                filterSort = sort,
                selectedStudio = studio.trim(),
                selectedTab = HomeTab.KATALOG
            )
        }
        loadCatalog(1)
    }

    fun browseLatestAnime() {
        _uiState.update {
            it.copy(
                searchQuery = "",
                selectedGenres = emptyList(),
                selectedStudio = "",
                filterFormat = "TV",
                filterStatus = "ALL",
                filterSeason = "ALL",
                filterYear = 0,
                filterSort = "START_DATE_DESC",
                selectedTab = HomeTab.KATALOG
            )
        }
        loadCatalog(1)
    }

    fun browseLatestMovies() {
        _uiState.update {
            it.copy(
                searchQuery = "",
                selectedGenres = emptyList(),
                selectedStudio = "",
                filterFormat = "MOVIE",
                filterStatus = "ALL",
                filterSeason = "ALL",
                filterYear = 0,
                filterSort = "START_DATE_DESC",
                selectedTab = HomeTab.KATALOG
            )
        }
        loadCatalog(1)
    }

    fun resetFilters() {
        _uiState.update {
            it.copy(
                searchQuery = "",
                selectedGenres = emptyList(),
                selectedStudio = "",
                filterFormat = "ALL",
                filterStatus = "ALL",
                filterSeason = "ALL",
                filterYear = 0,
                filterSort = "POPULARITY_DESC"
            )
        }
        loadCatalog(1)
    }

    fun loadCatalog(page: Int) {
        if (!HttpClientProvider.isNetworkAvailable(appCtx)) {
            _uiState.update { it.copy(isLoadingCatalog = false) }
            showToast("Tidak ada koneksi internet")
            return
        }
        val st = _uiState.value
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingCatalog = true) }
            val safe = AppSettings.isSafeModeEnabled(appCtx)
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    AniListClient.fetchCatalog(
                        query = st.searchQuery,
                        genres = st.selectedGenres,
                        studio = st.selectedStudio.takeIf { it.isNotBlank() },
                        format = st.filterFormat,
                        status = st.filterStatus,
                        season = st.filterSeason,
                        year = st.filterYear.takeIf { it > 0 },
                        sort = st.filterSort,
                        page = page,
                        perPage = 24,
                        safeMode = safe
                    )
                }.getOrDefault(id.shisen.app.data.model.CatalogResult())
            }
            _uiState.update {
                it.copy(
                    isLoadingCatalog = false,
                    catalogItems = res.items,
                    catalogPage = res.currentPage,
                    catalogTotalPages = res.totalPages,
                    catalogHasNext = res.hasNextPage
                )
            }
        }
    }

    fun openSurpriseCard() {
        val st = _uiState.value
        val pool = (st.homeSections.values.flatten() + st.catalogItems).distinctBy { it.slug }
        val safe = AppSettings.isSafeModeEnabled(appCtx)
        val picked = SurpriseAnimePicker.pick(pool, safe)
        if (picked != null) {
            _uiState.update { it.copy(surpriseAnime = picked) }
        } else {
            if (!HttpClientProvider.isNetworkAvailable(appCtx)) {
                showToast("Tidak ada koneksi internet")
                return
            }
            showToast("Memuat katalog untuk Kejutan...")
            viewModelScope.launch {
                val res = withContext(Dispatchers.IO) {
                    runCatching { AniListClient.fetchCatalog(page = 1, safeMode = safe) }
                        .getOrDefault(id.shisen.app.data.model.CatalogResult())
                }
                val alt = SurpriseAnimePicker.pick(res.items, safe)
                _uiState.update { it.copy(surpriseAnime = alt) }
            }
        }
    }

    fun dismissSurpriseCard() {
        _uiState.update { it.copy(surpriseAnime = null) }
    }

    fun rerollSurpriseCard() {
        val prev = _uiState.value.surpriseAnime?.slug
        val pool = (_uiState.value.homeSections.values.flatten() + _uiState.value.catalogItems).distinctBy { it.slug }
        val safe = AppSettings.isSafeModeEnabled(appCtx)
        val picked = SurpriseAnimePicker.pick(pool, safe, if (prev != null) setOf(prev) else emptySet())
        _uiState.update { it.copy(surpriseAnime = picked) }
    }

    fun deleteHistoryItem(anime: Anime) {
        viewModelScope.launch {
            runCatching { repo.deleteHistoryItem(anime.slug) }
            showToast("Dihapus dari riwayat: ${anime.displayTitle()}")
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            runCatching { repo.clearAllHistory() }
            showToast("Riwayat tontonan dibersihkan")
        }
    }

    fun toggleBookmark(anime: Anime) {
        viewModelScope.launch {
            runCatching { repo.toggleBookmark(anime) }.onSuccess { added ->
                showToast(if (added) "Ditambahkan ke Favorit" else "Dihapus dari Favorit")
            }
        }
    }

    fun exportBackupJson(context: Context, uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val bookmarks = repo.getBookmarksSnapshot()
                val history = repo.getHistorySnapshot()
                val root = JSONObject().apply {
                    put("app", "Anidesu")
                    put("exportedAt", System.currentTimeMillis())
                    put("bookmarks", JSONArray().apply {
                        bookmarks.forEach { b ->
                            put(JSONObject().apply {
                                put("slug", b.slug)
                                put("title", b.title)
                                put("poster", b.poster)
                                put("score", b.score)
                                put("format", b.format)
                                put("epsCounter", b.epsCounter)
                                put("anilistId", b.anilistId)
                                put("idMal", b.idMal)
                                put("studio", b.studio)
                            })
                        }
                    })
                    put("history", JSONArray().apply {
                        history.forEach { h ->
                            put(JSONObject().apply {
                                put("slug", h.slug)
                                put("title", h.title)
                                put("poster", h.poster)
                                put("lastEp", h.lastPlayedEp)
                                put("progressMs", h.lastPlayedProgressMs)
                                put("studio", h.studio)
                                put("format", h.format)
                            })
                        }
                    })
                }
                context.contentResolver.openOutputStream(uri)?.use { os ->
                    os.write(root.toString(2).toByteArray(StandardCharsets.UTF_8))
                }
                showToast("Backup Favorit & Riwayat berhasil diekspor")
            }.onFailure {
                showToast("Gagal mengekspor backup")
            }
        }
    }

    fun importBackupJson(context: Context, uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val text = context.contentResolver.openInputStream(uri)?.use {
                    it.readBytes().toString(StandardCharsets.UTF_8)
                } ?: return@launch
                val root = JSONObject(text)
                val bArr = root.optJSONArray("bookmarks")
                if (bArr != null) {
                    for (i in 0 until bArr.length()) {
                        val o = bArr.getJSONObject(i)
                        val a = Anime(
                            id = o.optInt("anilistId", 0),
                            anilistId = o.optInt("anilistId", 0),
                            idMal = o.optInt("idMal", 0),
                            slug = o.optString("slug", ""),
                            title = o.optString("title", ""),
                            poster = o.optString("poster", ""),
                            score = o.optDouble("score", 0.0),
                            format = o.optString("format", "TV"),
                            epsCounter = o.optString("epsCounter", "-"),
                            studio = o.optString("studio", "")
                        )
                        if (a.slug.isNotBlank() && a.title.isNotBlank()) repo.addBookmark(a)
                    }
                }
                val hArr = root.optJSONArray("history")
                if (hArr != null) {
                    for (i in 0 until hArr.length()) {
                        val o = hArr.getJSONObject(i)
                        val slug = o.optString("slug", "")
                        val title = o.optString("title", "")
                        if (slug.isNotBlank() && title.isNotBlank()) {
                            repo.saveHistory(
                                slug = slug,
                                title = title,
                                poster = o.optString("poster", ""),
                                ep = o.optInt("lastEp", 1),
                                progressMs = o.optLong("progressMs", 0L),
                                durationMs = 0L,
                                studio = o.optString("studio", ""),
                                format = o.optString("format", "")
                            )
                        }
                    }
                }
                showToast("Backup berhasil dipulihkan")
            }.onFailure {
                showToast("File backup tidak valid")
            }
        }
    }

    fun checkForUpdate(manual: Boolean = true) {
        if (!HttpClientProvider.isNetworkAvailable(appCtx)) {
            _uiState.update { it.copy(isCheckingUpdate = false) }
            if (manual) showToast("Tidak ada koneksi internet")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isCheckingUpdate = true) }
            val info = runCatching { AppUpdateManager.checkForUpdate(appCtx) }.getOrNull()
            _uiState.update { it.copy(isCheckingUpdate = false, pendingUpdate = info) }
            if (manual && info == null) {
                showToast("Aplikasi sudah versi terbaru")
            }
        }
    }

    fun dismissUpdateDialog() {
        _uiState.update { it.copy(pendingUpdate = null) }
    }

    fun showToast(msg: String) {
        _uiState.update { it.copy(toastMessage = msg) }
    }

    fun consumeToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    private fun currentWibDayOfWeek(): Int {
        val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Asia/Jakarta"))
        return when (cal.get(java.util.Calendar.DAY_OF_WEEK)) {
            java.util.Calendar.MONDAY -> 1
            java.util.Calendar.TUESDAY -> 2
            java.util.Calendar.WEDNESDAY -> 3
            java.util.Calendar.THURSDAY -> 4
            java.util.Calendar.FRIDAY -> 5
            java.util.Calendar.SATURDAY -> 6
            else -> 7
        }
    }
}
