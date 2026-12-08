package id.shisen.app.ui.home

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import id.shisen.app.data.db.DownloadEntity
import id.shisen.app.data.db.FeedCache
import id.shisen.app.data.db.ShisenRepository
import id.shisen.app.data.model.Anime
import id.shisen.app.data.service.AniListClient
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
    val homeSections: Map<String, List<Anime>> = emptyMap(),
    val seasonLabel: String = AniListClient.getCurrentSeasonLabel(),
    // Ongoing 3-lane
    val isLoadingOngoing: Boolean = false,
    val ongoingLanes: Map<String, List<Anime>> = emptyMap(),
    val ongoingFilter: String = "ALL", // ALL, SEASONAL, LONG_RUNNING, UPCOMING
    // Schedule WIB
    val isLoadingSchedule: Boolean = false,
    val scheduleMap: Map<Int, List<Anime>> = emptyMap(),
    val selectedScheduleDay: Int = 1,
    // Catalog & Search
    val searchQuery: String = "",
    val selectedGenres: List<String> = emptyList(),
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
    private val repo = ShisenRepository.getInstance(appCtx)

    private val _uiState = MutableStateFlow(HomeUiState(selectedScheduleDay = currentWibDayOfWeek()))
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    val historyFlow: StateFlow<List<Anime>> = repo.observeHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val bookmarksFlow: StateFlow<List<Anime>> = repo.observeBookmarks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val downloadsFlow: StateFlow<List<DownloadEntity>> = repo.observeDownloads()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var searchJob: Job? = null

    init {
        loadHomeData()
        checkForUpdateSilently()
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
            _uiState.update { it.copy(isLoadingHome = it.homeSections.isEmpty()) }
            val safe = AppSettings.isSafeModeEnabled(appCtx)
            if (!forceRefresh) {
                val cachedTrending = FeedCache.get(appCtx, "trending_$safe")
                val cachedSeasonal = FeedCache.get(appCtx, "seasonal_$safe")
                val cachedPopular = FeedCache.get(appCtx, "popular_$safe")
                val cachedTop = FeedCache.get(appCtx, "topRated_$safe")
                val cachedMovies = FeedCache.get(appCtx, "movies_$safe")
                if (!cachedTrending.isNullOrEmpty() && !cachedSeasonal.isNullOrEmpty()) {
                    _uiState.update {
                        it.copy(
                            isLoadingHome = false,
                            homeSections = mapOf(
                                "trending" to cachedTrending,
                                "seasonal" to cachedSeasonal,
                                "popular" to cachedPopular.orEmpty(),
                                "topRated" to cachedTop.orEmpty(),
                                "movies" to cachedMovies.orEmpty()
                            )
                        )
                    }
                }
            }

            val fresh = withContext(Dispatchers.IO) { AniListClient.fetchHomeData(safe) }
            if (fresh.isNotEmpty()) {
                fresh.forEach { (k, v) -> FeedCache.put(appCtx, "${k}_$safe", v) }
                _uiState.update { it.copy(isLoadingHome = false, homeSections = fresh) }
            } else {
                _uiState.update { it.copy(isLoadingHome = false) }
            }
        }
    }

    fun loadOngoing(force: Boolean = false) {
        if (!force && _uiState.value.isLoadingOngoing) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingOngoing = true) }
            val safe = AppSettings.isSafeModeEnabled(appCtx)
            val lanes = withContext(Dispatchers.IO) { AniListClient.fetchOngoingThreeLane(safe) }
            _uiState.update { it.copy(isLoadingOngoing = false, ongoingLanes = lanes) }
        }
    }

    fun setOngoingFilter(filter: String) {
        _uiState.update { it.copy(ongoingFilter = filter) }
    }

    fun loadSchedule() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingSchedule = true) }
            val safe = AppSettings.isSafeModeEnabled(appCtx)
            val map = withContext(Dispatchers.IO) { AniListClient.fetchWeeklyScheduleWib(safe) }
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
                searchQuery = "",
                selectedTab = HomeTab.KATALOG
            )
        }
        loadCatalog(1)
    }

    fun updateCatalogFilters(
        format: String = _uiState.value.filterFormat,
        status: String = _uiState.value.filterStatus,
        season: String = _uiState.value.filterSeason,
        year: Int = _uiState.value.filterYear,
        sort: String = _uiState.value.filterSort
    ) {
        _uiState.update {
            it.copy(
                filterFormat = format,
                filterStatus = status,
                filterSeason = season,
                filterYear = year,
                filterSort = sort,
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
        val st = _uiState.value
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingCatalog = true) }
            val safe = AppSettings.isSafeModeEnabled(appCtx)
            val res = withContext(Dispatchers.IO) {
                AniListClient.fetchCatalog(
                    query = st.searchQuery,
                    genres = st.selectedGenres,
                    format = st.filterFormat,
                    status = st.filterStatus,
                    season = st.filterSeason,
                    year = st.filterYear.takeIf { it > 0 },
                    sort = st.filterSort,
                    page = page,
                    perPage = 24,
                    safeMode = safe
                )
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
            showToast("Memuat katalog untuk Kejutan...")
            viewModelScope.launch {
                val res = withContext(Dispatchers.IO) { AniListClient.fetchCatalog(page = 1, safeMode = safe) }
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

    fun clearAllHistory() {
        viewModelScope.launch {
            repo.clearAllHistory()
            showToast("Riwayat tontonan dibersihkan")
        }
    }

    fun toggleBookmark(anime: Anime) {
        viewModelScope.launch {
            val added = repo.toggleBookmark(anime)
            showToast(if (added) "Ditambahkan ke Favorit" else "Dihapus dari Favorit")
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
                            epsCounter = o.optString("epsCounter", "-")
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
                                durationMs = 0L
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
        viewModelScope.launch {
            _uiState.update { it.copy(isCheckingUpdate = true) }
            val info = AppUpdateManager.checkForUpdate(appCtx)
            _uiState.update { it.copy(isCheckingUpdate = false, pendingUpdate = info) }
            if (manual && info == null) {
                showToast("Aplikasi sudah versi terbaru")
            }
        }
    }

    private fun checkForUpdateSilently() {
        viewModelScope.launch {
            val info = AppUpdateManager.checkForUpdate(appCtx)
            if (info != null) _uiState.update { it.copy(pendingUpdate = info) }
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
