package id.shisen.app.ui.home

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import id.shisen.app.util.ImageAmbientExtractor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.shisen.app.R
import id.shisen.app.data.db.DownloadEntity
import id.shisen.app.data.model.Anime
import id.shisen.app.data.service.AniListClient
import id.shisen.app.util.AppSettings

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    widthSizeClass: WindowWidthSizeClass,
    onAnimeClick: (Anime) -> Unit,
    onWatchNow: (Anime) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDownloads: () -> Unit
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by AppSettings.state.collectAsStateWithLifecycle()
    val history by viewModel.historyFlow.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarksFlow.collectAsStateWithLifecycle()
    val downloads by viewModel.downloadsFlow.collectAsStateWithLifecycle()

    val activeDownloadCount = downloads.count {
        it.status == DownloadEntity.STATUS_DOWNLOADING || it.status == DownloadEntity.STATUS_QUEUED
    }

    var showFilterSheet by remember { mutableStateOf(false) }

    val gridColumns = when {
        widthSizeClass == WindowWidthSizeClass.Expanded -> 5
        widthSizeClass == WindowWidthSizeClass.Medium -> 4
        settings.layoutMode == "compact" -> 3
        else -> 2
    }

    var ambientHeaderColor by remember { mutableStateOf<Color?>(null) }
    val targetAmbient = if (uiState.selectedTab == HomeTab.BERANDA) ambientHeaderColor else null
    val animatedAmbient by androidx.compose.animation.animateColorAsState(
        targetValue = targetAmbient ?: MaterialTheme.colorScheme.background,
        animationSpec = androidx.compose.animation.core.tween(320),
        label = "ambientHeader"
    )
    val activeAmbientColor = if (targetAmbient != null) animatedAmbient else null
    val scope = rememberCoroutineScope()
    val berandaListState = androidx.compose.foundation.lazy.rememberLazyListState()
    val isBerandaScrolled by remember {
        androidx.compose.runtime.derivedStateOf {
            berandaListState.firstVisibleItemIndex > 0 || berandaListState.firstVisibleItemScrollOffset > 90
        }
    }
    val hasHeroItems = uiState.recommendedAnime.isNotEmpty() || uiState.homeSections["trending"].orEmpty().isNotEmpty()
    val bottomSpace = if (widthSizeClass == WindowWidthSizeClass.Compact) 96.dp else 20.dp

    Row(modifier = Modifier.fillMaxSize()) {
        if (widthSizeClass != WindowWidthSizeClass.Compact) {
            ShisenNavigationRail(
                selectedTab = uiState.selectedTab,
                onSelectTab = viewModel::selectTab
            )
        }

        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
            if (uiState.selectedTab == HomeTab.BERANDA) {
                BerandaContent(
                    uiState = uiState,
                    layoutMode = settings.layoutMode,
                    gridColumns = gridColumns,
                    safeModeEnabled = settings.safeMode,
                    history = history,
                    bottomSpacer = bottomSpace,
                    listState = berandaListState,
                    ambientColor = activeAmbientColor,
                    onAnimeClick = onAnimeClick,
                    onWatchNow = onWatchNow,
                    onSeeCatalog = { viewModel.selectTab(HomeTab.KATALOG) },
                    onBrowseLatestAnime = viewModel::browseLatestAnime,
                    onBrowseLatestMovies = viewModel::browseLatestMovies,
                    onBrowseGenre = viewModel::applySingleGenreAndBrowse,
                    onRefresh = { viewModel.loadHomeData(forceRefresh = true) },
                    onActiveAnimeChanged = { anime ->
                        scope.launch {
                            ImageAmbientExtractor.extractAmbientColor(context, anime.bestCoverOrBanner())?.let {
                                ambientHeaderColor = it
                            }
                        }
                    }
                )
                ShisenHeaderBar(
                    searchQuery = uiState.searchQuery,
                    activeDownloadCount = activeDownloadCount,
                    themeId = settings.themeId,
                    ambientColor = activeAmbientColor,
                    overlayOnHero = !uiState.isLoadingHome && hasHeroItems,
                    isScrolled = isBerandaScrolled,
                    onSearchChanged = viewModel::onSearchQueryChanged,
                    onOpenSurprise = viewModel::openSurpriseCard,
                    onOpenDownloads = onOpenDownloads,
                    onOpenSettings = onOpenSettings,
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    ShisenHeaderBar(
                        searchQuery = uiState.searchQuery,
                        activeDownloadCount = activeDownloadCount,
                        themeId = settings.themeId,
                        ambientColor = null,
                        overlayOnHero = false,
                        isScrolled = false,
                        onSearchChanged = viewModel::onSearchQueryChanged,
                        onOpenSurprise = viewModel::openSurpriseCard,
                        onOpenDownloads = onOpenDownloads,
                        onOpenSettings = onOpenSettings
                    )

                    when (uiState.selectedTab) {
                        HomeTab.TAYANG -> TayangContent(
                            uiState = uiState,
                            gridColumns = gridColumns,
                            bottomSpacer = bottomSpace,
                            onFilterChanged = viewModel::setOngoingFilter,
                            onAnimeClick = onAnimeClick,
                            onRefresh = { viewModel.loadOngoing(force = true) }
                        )
                        HomeTab.JADWAL -> JadwalContent(
                            uiState = uiState,
                            bottomSpacer = bottomSpace,
                            onDaySelected = viewModel::selectScheduleDay,
                            onAnimeClick = onAnimeClick,
                            onRefresh = viewModel::loadSchedule
                        )
                        HomeTab.KATALOG -> KatalogContent(
                            uiState = uiState,
                            gridColumns = gridColumns,
                            bottomSpacer = bottomSpace,
                            onOpenFilters = { showFilterSheet = true },
                            onResetFilters = viewModel::resetFilters,
                            onClearStudio = viewModel::clearStudioFilter,
                            onPageChange = viewModel::loadCatalog,
                            onAnimeClick = onAnimeClick
                        )
                        HomeTab.GENRE -> GenreContent(
                            selectedGenres = uiState.selectedGenres,
                            selectedStudio = uiState.selectedStudio,
                            safeModeEnabled = settings.safeMode,
                            bottomSpacer = bottomSpace,
                            onGenreClick = viewModel::applySingleGenreAndBrowse,
                            onToggleGenre = viewModel::toggleGenreFilter,
                            onStudioClick = viewModel::applyStudioFilter
                        )
                        HomeTab.FAVORIT -> FavoritContent(
                            bookmarks = bookmarks,
                            history = history,
                            gridColumns = gridColumns,
                            bottomSpacer = bottomSpace,
                            onAnimeClick = onAnimeClick,
                            onClearHistory = viewModel::clearAllHistory,
                            onExportBackup = { uri -> viewModel.exportBackupJson(context, uri) },
                            onImportBackup = { uri -> viewModel.importBackupJson(context, uri) }
                        )
                        HomeTab.BERANDA -> Unit
                    }
                }
            }

            if (widthSizeClass == WindowWidthSizeClass.Compact) {
                ShisenFloatingDock(
                    selectedTab = uiState.selectedTab,
                    onSelectTab = viewModel::selectTab,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }
    }

    if (showFilterSheet) {
        var studioDraft by remember(uiState.selectedStudio) { mutableStateOf(uiState.selectedStudio) }
        CatalogFilterBottomSheet(
            initialFormat = uiState.filterFormat,
            initialStatus = uiState.filterStatus,
            initialSeason = uiState.filterSeason,
            initialYear = uiState.filterYear,
            initialSort = uiState.filterSort,
            initialStudio = uiState.selectedStudio,
            safeModeEnabled = settings.safeMode,
            onApplyStudio = { studioDraft = it },
            onApply = { f, st, se, y, so -> viewModel.updateCatalogFilters(f, st, se, y, so, studioDraft) },
            onReset = viewModel::resetFilters,
            onDismiss = { showFilterSheet = false }
        )
    }

    uiState.surpriseAnime?.let { picked ->
        SurpriseCardDialog(
            anime = picked,
            onDismiss = viewModel::dismissSurpriseCard,
            onReroll = viewModel::rerollSurpriseCard,
            onOpenAnime = {
                viewModel.dismissSurpriseCard()
                onAnimeClick(picked)
            }
        )
    }
}

@Composable
internal fun BerandaContent(
    uiState: HomeUiState,
    layoutMode: String,
    gridColumns: Int,
    safeModeEnabled: Boolean = true,
    history: List<Anime>,
    bottomSpacer: androidx.compose.ui.unit.Dp,
    listState: androidx.compose.foundation.lazy.LazyListState,
    ambientColor: Color? = null,
    onAnimeClick: (Anime) -> Unit,
    onWatchNow: (Anime) -> Unit,
    onSeeCatalog: () -> Unit,
    onBrowseLatestAnime: () -> Unit = {},
    onBrowseLatestMovies: () -> Unit = {},
    onBrowseGenre: (String) -> Unit = {},
    onRefresh: () -> Unit,
    onActiveAnimeChanged: ((Anime) -> Unit)? = null
) {
    val trending = uiState.homeSections["trending"].orEmpty()
    val heroItems = uiState.recommendedAnime.ifEmpty { trending }
    val seasonal = uiState.homeSections["seasonal"].orEmpty()
    val latestAnime = uiState.homeSections["latestAnime"].orEmpty()
        .filterNot { it.format.equals("MOVIE", true) }
        .ifEmpty { seasonal.filterNot { it.format.equals("MOVIE", true) } }
    val popular = uiState.homeSections["popular"].orEmpty()
    val topRated = uiState.homeSections["topRated"].orEmpty()
    val latestMovies = (uiState.homeSections["latestMovies"] ?: uiState.homeSections["movies"])
        .orEmpty()
        .filter { it.format.equals("MOVIE", true) }
        .ifEmpty {
            (trending + seasonal + popular + topRated)
                .filter { it.format.equals("MOVIE", true) }
                .distinctBy { it.slug }
        }
    val ecchi = if (!safeModeEnabled) uiState.homeSections["ecchi"].orEmpty() else emptyList()
    val hentai = if (!safeModeEnabled) uiState.homeSections["hentai"].orEmpty() else emptyList()
    var berandaFocus by remember { mutableStateOf("ALL") }

    if (uiState.isLoadingHome && heroItems.isEmpty() && seasonal.isEmpty() && latestAnime.isEmpty() && latestMovies.isEmpty()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            CircularProgressIndicator()
            Spacer(Modifier.height(14.dp))
            Text(
                text = "Memuat katalog Anidesu...",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    if (heroItems.isEmpty() && latestAnime.isEmpty() && latestMovies.isEmpty() && seasonal.isEmpty() && popular.isEmpty() && history.isEmpty()) {
        EmptyCenterNotice(
            title = if (uiState.homeError) "Katalog Tidak Terhubung" else stringResource(R.string.empty_state_title),
            subtitle = "Periksa koneksi internet Anda lalu ketuk Muat Ulang untuk mengambil daftar anime terbaru.",
            actionLabel = "Muat Ulang",
            onAction = onRefresh
        )
        return
    }

    if (layoutMode == "editorial") {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().testTag("beranda_lazy_column"),
            contentPadding = PaddingValues(bottom = bottomSpacer),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (heroItems.isNotEmpty()) {
                item {
                    HeroSpotlightCarousel(
                        items = heroItems,
                        isPersonalized = uiState.isPersonalizedRecommendations,
                        ambientColor = ambientColor,
                        onAnimeClick = onAnimeClick,
                        onWatchNow = onWatchNow,
                        onActiveAnimeChanged = onActiveAnimeChanged
                    )
                }
            } else {
                item { Spacer(Modifier.height(92.dp)) }
            }
            item {
                BerandaFocusChipsRow(
                    selectedFocus = berandaFocus,
                    onSelectFocus = { berandaFocus = it }
                )
            }
            if (berandaFocus == "ALL" && history.isNotEmpty()) {
                item {
                    HistoryStripSection(
                        history = history,
                        onAnimeClick = onAnimeClick,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }
            if ((berandaFocus == "ALL" || berandaFocus == "LATEST_ANIME") && latestAnime.isNotEmpty()) {
                item {
                    ShisenSectionHeader(
                        title = stringResource(R.string.section_latest_anime),
                        actionLabel = stringResource(R.string.action_see_all),
                        onActionClick = onBrowseLatestAnime,
                        modifier = Modifier.testTag("section_header_latest_anime")
                    )
                }
                val edAnimeList = if (berandaFocus == "LATEST_ANIME") latestAnime else latestAnime.take(6)
                items(edAnimeList, key = { "ed_latest_${it.slug}" }) { anime ->
                    AnimeEditorialWideCard(
                        anime = anime,
                        onClick = { onAnimeClick(anime) },
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }
            if ((berandaFocus == "ALL" || berandaFocus == "LATEST_MOVIES") && latestMovies.isNotEmpty()) {
                item {
                    ShisenSectionHeader(
                        title = stringResource(R.string.section_latest_movies),
                        actionLabel = stringResource(R.string.action_see_all),
                        onActionClick = onBrowseLatestMovies,
                        modifier = Modifier.testTag("section_header_latest_movies")
                    )
                }
                val edMovieList = if (berandaFocus == "LATEST_MOVIES") latestMovies else latestMovies.take(6)
                items(edMovieList, key = { "ed_movie_${it.slug}" }) { anime ->
                    AnimeEditorialWideCard(
                        anime = anime,
                        onClick = { onAnimeClick(anime) },
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }
            if (berandaFocus == "LATEST_MOVIES" && latestMovies.isEmpty()) {
                item {
                    EmptyCenterNotice(
                        title = stringResource(R.string.section_latest_movies),
                        subtitle = stringResource(R.string.empty_no_data_desc),
                        actionLabel = "Muat Ulang",
                        onAction = onRefresh
                    )
                }
            }
            if (berandaFocus == "ALL" && seasonal.isNotEmpty()) {
                item {
                    ShisenSectionHeader(
                        title = "${stringResource(R.string.badge_this_season)} · ${uiState.seasonLabel}",
                        actionLabel = stringResource(R.string.action_see_all),
                        onActionClick = onSeeCatalog
                    )
                }
                items(seasonal, key = { "ed_${it.slug}" }) { anime ->
                    AnimeEditorialWideCard(
                        anime = anime,
                        onClick = { onAnimeClick(anime) },
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }
            if (berandaFocus == "ALL" && ecchi.isNotEmpty()) {
                item {
                    ShisenSectionHeader(
                        title = stringResource(R.string.section_ecchi),
                        actionLabel = stringResource(R.string.action_see_all),
                        onActionClick = { onBrowseGenre("Ecchi") },
                        modifier = Modifier.testTag("section_header_ecchi")
                    )
                }
                items(ecchi.take(6), key = { "ed_ecchi_${it.slug}" }) { anime ->
                    AnimeEditorialWideCard(
                        anime = anime,
                        onClick = { onAnimeClick(anime) },
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }
            if (berandaFocus == "ALL" && hentai.isNotEmpty()) {
                item {
                    ShisenSectionHeader(
                        title = stringResource(R.string.section_hentai),
                        actionLabel = stringResource(R.string.action_see_all),
                        onActionClick = { onBrowseGenre("Hentai") },
                        modifier = Modifier.testTag("section_header_hentai")
                    )
                }
                items(hentai.take(6), key = { "ed_hentai_${it.slug}" }) { anime ->
                    AnimeEditorialWideCard(
                        anime = anime,
                        onClick = { onAnimeClick(anime) },
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }
        }
        return
    }

    if (layoutMode == "shelf") {
        val shelfLanes = buildList {
            if ((berandaFocus == "ALL" || berandaFocus == "LATEST_ANIME") && latestAnime.isNotEmpty()) {
                add(Triple(stringResource(R.string.section_latest_anime) to "section_header_latest_anime", latestAnime, onBrowseLatestAnime))
            }
            if ((berandaFocus == "ALL" || berandaFocus == "LATEST_MOVIES") && latestMovies.isNotEmpty()) {
                add(Triple(stringResource(R.string.section_latest_movies) to "section_header_latest_movies", latestMovies, onBrowseLatestMovies))
            }
            if (berandaFocus == "ALL" && seasonal.isNotEmpty()) {
                add(Triple("${stringResource(R.string.swimlane_highlights)} (${uiState.seasonLabel})" to "section_header_seasonal", seasonal, onSeeCatalog))
            }
            if (berandaFocus == "ALL" && popular.isNotEmpty()) {
                add(Triple(stringResource(R.string.sort_popular) to "section_header_popular", popular, onSeeCatalog))
            }
            if (berandaFocus == "ALL" && topRated.isNotEmpty()) {
                add(Triple(stringResource(R.string.swimlane_top_rated) to "section_header_top_rated", topRated, onSeeCatalog))
            }
            if (berandaFocus == "ALL" && ecchi.isNotEmpty()) {
                add(Triple(stringResource(R.string.section_ecchi) to "section_header_ecchi", ecchi) { onBrowseGenre("Ecchi") })
            }
            if (berandaFocus == "ALL" && hentai.isNotEmpty()) {
                add(Triple(stringResource(R.string.section_hentai) to "section_header_hentai", hentai) { onBrowseGenre("Hentai") })
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().testTag("beranda_lazy_column"),
            contentPadding = PaddingValues(bottom = bottomSpacer),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (heroItems.isNotEmpty()) {
                item {
                    HeroSpotlightCarousel(
                        items = heroItems,
                        isPersonalized = uiState.isPersonalizedRecommendations,
                        ambientColor = ambientColor,
                        onAnimeClick = onAnimeClick,
                        onWatchNow = onWatchNow,
                        onActiveAnimeChanged = onActiveAnimeChanged
                    )
                }
            } else {
                item { Spacer(Modifier.height(92.dp)) }
            }
            item {
                BerandaFocusChipsRow(
                    selectedFocus = berandaFocus,
                    onSelectFocus = { berandaFocus = it }
                )
            }
            if (berandaFocus == "ALL" && history.isNotEmpty()) {
                item {
                    HistoryStripSection(
                        history = history,
                        onAnimeClick = onAnimeClick,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }
            shelfLanes.forEach { (titleAndTag, list, laneAction) ->
                val (title, tag) = titleAndTag
                if (list.isNotEmpty()) {
                    item {
                        ShisenSectionHeader(
                            title = title,
                            actionLabel = stringResource(R.string.action_see_all),
                            onActionClick = laneAction,
                            modifier = Modifier.testTag(tag)
                        )
                        Spacer(Modifier.height(8.dp))
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(list, key = { "${title}_${it.slug}" }) { anime ->
                                AnimePosterCard(
                                    anime = anime,
                                    onClick = { onAnimeClick(anime) },
                                    modifier = Modifier.width(126.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
        return
    }

    // Default "original" and "compact" feeds with full-bleed frameless recommendation hero on top
    val latestAnimeLimit = if (berandaFocus == "LATEST_ANIME") latestAnime.size else gridColumns * 2
    val latestMovieLimit = if (berandaFocus == "LATEST_MOVIES") latestMovies.size else gridColumns * 2
    val latestAnimeRows = latestAnime.take(latestAnimeLimit).chunked(gridColumns)
    val latestMovieRows = latestMovies.take(latestMovieLimit).chunked(gridColumns)
    val seasonalRows = seasonal.chunked(gridColumns)
    val popularRows = popular.take(12).chunked(gridColumns)
    val ecchiRows = ecchi.take(gridColumns * 2).chunked(gridColumns)
    val hentaiRows = hentai.take(gridColumns * 2).chunked(gridColumns)

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().testTag("beranda_lazy_column"),
        contentPadding = PaddingValues(bottom = bottomSpacer),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (heroItems.isNotEmpty()) {
            item {
                HeroSpotlightCarousel(
                    items = heroItems,
                    isPersonalized = uiState.isPersonalizedRecommendations,
                    ambientColor = ambientColor,
                    onAnimeClick = onAnimeClick,
                    onWatchNow = onWatchNow,
                    onActiveAnimeChanged = onActiveAnimeChanged
                )
            }
        } else {
            item { Spacer(Modifier.height(92.dp)) }
        }
        item {
            BerandaFocusChipsRow(
                selectedFocus = berandaFocus,
                onSelectFocus = { berandaFocus = it }
            )
        }
        if (berandaFocus == "ALL" && history.isNotEmpty()) {
            item {
                HistoryStripSection(
                    history = history,
                    onAnimeClick = onAnimeClick,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }
        if ((berandaFocus == "ALL" || berandaFocus == "LATEST_ANIME") && latestAnimeRows.isNotEmpty()) {
            item {
                ShisenSectionHeader(
                    title = stringResource(R.string.section_latest_anime),
                    actionLabel = stringResource(R.string.action_see_all),
                    onActionClick = onBrowseLatestAnime,
                    modifier = Modifier.testTag("section_header_latest_anime")
                )
            }
            items(latestAnimeRows, key = { row -> "la_${row.first().slug}" }) { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    row.forEach { anime ->
                        AnimePosterCard(
                            anime = anime,
                            showReleaseYear = true,
                            onClick = { onAnimeClick(anime) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    repeat((gridColumns - row.size).coerceAtLeast(0)) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        if ((berandaFocus == "ALL" || berandaFocus == "LATEST_MOVIES") && latestMovieRows.isNotEmpty()) {
            item {
                ShisenSectionHeader(
                    title = stringResource(R.string.section_latest_movies),
                    actionLabel = stringResource(R.string.action_see_all),
                    onActionClick = onBrowseLatestMovies,
                    modifier = Modifier.padding(top = 6.dp).testTag("section_header_latest_movies")
                )
            }
            items(latestMovieRows, key = { row -> "lm_${row.first().slug}" }) { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    row.forEach { anime ->
                        AnimePosterCard(
                            anime = anime,
                            showReleaseYear = true,
                            onClick = { onAnimeClick(anime) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    repeat((gridColumns - row.size).coerceAtLeast(0)) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        if (berandaFocus == "LATEST_MOVIES" && latestMovieRows.isEmpty()) {
            item {
                EmptyCenterNotice(
                    title = stringResource(R.string.section_latest_movies),
                    subtitle = stringResource(R.string.empty_no_data_desc),
                    actionLabel = "Muat Ulang",
                    onAction = onRefresh
                )
            }
        }
        if (berandaFocus == "ALL" && seasonalRows.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${stringResource(R.string.badge_this_season)} · ${uiState.seasonLabel}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(onClick = onRefresh) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.action_see_all).replace(" ›", ""))
                    }
                }
            }
            items(seasonalRows, key = { row -> "sr_${row.first().slug}" }) { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    row.forEach { anime ->
                        AnimePosterCard(
                            anime = anime,
                            onClick = { onAnimeClick(anime) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    repeat((gridColumns - row.size).coerceAtLeast(0)) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        if (berandaFocus == "ALL" && popularRows.isNotEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.sort_popular),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp)
                )
            }
            items(popularRows, key = { row -> "pr_${row.first().slug}" }) { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    row.forEach { anime ->
                        AnimePosterCard(
                            anime = anime,
                            onClick = { onAnimeClick(anime) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    repeat((gridColumns - row.size).coerceAtLeast(0)) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        if (berandaFocus == "ALL" && ecchiRows.isNotEmpty()) {
            item {
                ShisenSectionHeader(
                    title = stringResource(R.string.section_ecchi),
                    actionLabel = stringResource(R.string.action_see_all),
                    onActionClick = { onBrowseGenre("Ecchi") },
                    modifier = Modifier.padding(top = 6.dp).testTag("section_header_ecchi")
                )
            }
            items(ecchiRows, key = { row -> "ec_${row.first().slug}" }) { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    row.forEach { anime ->
                        AnimePosterCard(
                            anime = anime,
                            onClick = { onAnimeClick(anime) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    repeat((gridColumns - row.size).coerceAtLeast(0)) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        if (berandaFocus == "ALL" && hentaiRows.isNotEmpty()) {
            item {
                ShisenSectionHeader(
                    title = stringResource(R.string.section_hentai),
                    actionLabel = stringResource(R.string.action_see_all),
                    onActionClick = { onBrowseGenre("Hentai") },
                    modifier = Modifier.padding(top = 6.dp).testTag("section_header_hentai")
                )
            }
            items(hentaiRows, key = { row -> "ht_${row.first().slug}" }) { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    row.forEach { anime ->
                        AnimePosterCard(
                            anime = anime,
                            onClick = { onAnimeClick(anime) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    repeat((gridColumns - row.size).coerceAtLeast(0)) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun BerandaFocusChipsRow(
    selectedFocus: String,
    onSelectFocus: (String) -> Unit
) {
    val options = listOf(
        "ALL" to stringResource(R.string.beranda_focus_all),
        "LATEST_ANIME" to stringResource(R.string.section_latest_anime),
        "LATEST_MOVIES" to stringResource(R.string.section_latest_movies)
    )
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(options) { (key, label) ->
            FilterChip(
                selected = selectedFocus == key,
                onClick = { onSelectFocus(key) },
                label = { Text(label, fontWeight = FontWeight.SemiBold) },
                modifier = Modifier.testTag("beranda_chip_${key.lowercase()}")
            )
        }
    }
}

@Composable
private fun HistoryStripSection(
    history: List<Anime>,
    onAnimeClick: (Anime) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.badge_history),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(history.take(10), key = { "hist_${it.slug}" }) { anime ->
                AnimePosterCard(
                    anime = anime,
                    showLastPlayedBadge = true,
                    onClick = { onAnimeClick(anime) },
                    modifier = Modifier.width(114.dp)
                )
            }
        }
    }
}

@Composable
internal fun TayangContent(
    uiState: HomeUiState,
    gridColumns: Int,
    bottomSpacer: androidx.compose.ui.unit.Dp,
    onFilterChanged: (String) -> Unit,
    onAnimeClick: (Anime) -> Unit,
    onRefresh: () -> Unit
) {
    val cur = uiState.ongoingLanes["currentSeason"].orEmpty()
    val prev = uiState.ongoingLanes["previousSeason"].orEmpty()
    val longRun = uiState.ongoingLanes["longRunning"].orEmpty()

    if (uiState.isLoadingOngoing && uiState.ongoingLanes.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val showCur = (uiState.ongoingFilter == "ALL" || uiState.ongoingFilter == "SEASONAL") && cur.isNotEmpty()
    val showPrev = (uiState.ongoingFilter == "ALL" || uiState.ongoingFilter == "PREVIOUS") && prev.isNotEmpty()
    val showLong = (uiState.ongoingFilter == "ALL" || uiState.ongoingFilter == "LONG") && longRun.isNotEmpty()

    LazyVerticalGrid(
        columns = GridCells.Fixed(gridColumns),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomSpacer),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val filters = listOf(
                    "ALL" to "Semua Jalur",
                    "SEASONAL" to "Musim Ini",
                    "PREVIOUS" to "Musim Lalu",
                    "LONG" to "Serial Panjang"
                )
                items(filters) { (key, label) ->
                    FilterChip(
                        selected = uiState.ongoingFilter == key,
                        onClick = { onFilterChanged(key) },
                        label = { Text(label) },
                        modifier = Modifier.testTag("tayang_filter_$key")
                    )
                }
            }
        }

        if (showCur) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    text = "${stringResource(R.string.lane_cur)} · ${uiState.seasonLabel}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.testTag("tayang_header_current")
                )
            }
            items(cur, key = { "cur_${it.slug}" }) { anime ->
                AnimePosterCard(anime = anime, onClick = { onAnimeClick(anime) })
            }
        }

        if (showPrev) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    text = "${stringResource(R.string.lane_prev)} · ${uiState.previousSeasonLabel}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.testTag("tayang_header_previous")
                )
            }
            items(prev, key = { "prev_${it.slug}" }) { anime ->
                AnimePosterCard(anime = anime, onClick = { onAnimeClick(anime) })
            }
        }

        if (showLong) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    text = stringResource(R.string.lane_long),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.testTag("tayang_header_long")
                )
            }
            items(longRun, key = { "long_${it.slug}" }) { anime ->
                AnimePosterCard(anime = anime, onClick = { onAnimeClick(anime) })
            }
        }

        if (!showCur && !showPrev && !showLong && !uiState.isLoadingOngoing) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyCenterNotice(
                    title = stringResource(R.string.empty_state_title),
                    subtitle = stringResource(R.string.error_load_airing),
                    actionLabel = "Muat Ulang",
                    onAction = onRefresh
                )
            }
        }
    }
}

@Composable
private fun JadwalContent(
    uiState: HomeUiState,
    bottomSpacer: androidx.compose.ui.unit.Dp,
    onDaySelected: (Int) -> Unit,
    onAnimeClick: (Anime) -> Unit,
    onRefresh: () -> Unit
) {
    val days = listOf(
        1 to stringResource(R.string.day_mon),
        2 to stringResource(R.string.day_tue),
        3 to stringResource(R.string.day_wed),
        4 to stringResource(R.string.day_thu),
        5 to stringResource(R.string.day_fri),
        6 to stringResource(R.string.day_sat),
        7 to stringResource(R.string.day_sun)
    )
    val items = uiState.scheduleMap[uiState.selectedScheduleDay].orEmpty()

    Column(modifier = Modifier.fillMaxSize()) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(days) { (dayNum, label) ->
                FilterChip(
                    selected = uiState.selectedScheduleDay == dayNum,
                    onClick = { onDaySelected(dayNum) },
                    label = { Text(label) },
                    modifier = Modifier.testTag("schedule_day_$dayNum")
                )
            }
        }

        if (uiState.isLoadingSchedule && uiState.scheduleMap.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (items.isEmpty()) {
            EmptyCenterNotice(
                title = stringResource(R.string.empty_no_data_title),
                subtitle = stringResource(R.string.empty_no_data_desc),
                actionLabel = "Muat Ulang",
                onAction = onRefresh
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottomSpacer),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(items, key = { "sched_${uiState.selectedScheduleDay}_${it.slug}" }) { anime ->
                    ScheduleRowCard(anime = anime, onClick = { onAnimeClick(anime) })
                }
            }
        }
    }
}

@Composable
internal fun KatalogContent(
    uiState: HomeUiState,
    gridColumns: Int,
    bottomSpacer: androidx.compose.ui.unit.Dp,
    onOpenFilters: () -> Unit,
    onResetFilters: () -> Unit,
    onPageChange: (Int) -> Unit,
    onAnimeClick: (Anime) -> Unit,
    onClearStudio: () -> Unit = {}
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val activeCount = listOfNotNull(
                uiState.filterFormat.takeIf { it != "ALL" },
                uiState.filterStatus.takeIf { it != "ALL" },
                uiState.filterSeason.takeIf { it != "ALL" },
                uiState.filterYear.takeIf { it > 0 }?.toString(),
                uiState.filterSort.takeIf { it != "POPULARITY_DESC" },
                uiState.selectedStudio.takeIf { it.isNotBlank() }
            ).size + uiState.selectedGenres.size

            OutlinedButton(
                onClick = onOpenFilters,
                modifier = Modifier.height(48.dp).testTag("catalog_filter_button")
            ) {
                Icon(Icons.Rounded.FilterList, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (activeCount > 0) "Filter ($activeCount)" else stringResource(R.string.action_filter))
            }

            if (activeCount > 0 || uiState.searchQuery.isNotBlank()) {
                TextButton(
                    onClick = onResetFilters,
                    modifier = Modifier.height(48.dp).testTag("catalog_reset_button")
                ) {
                    Text(stringResource(R.string.action_reset))
                }
            }
        }

        val activeSortLabel = when (uiState.filterSort) {
            "SCORE_DESC" -> stringResource(R.string.sort_score)
            "TRENDING_DESC" -> stringResource(R.string.sort_trending)
            "START_DATE_DESC" -> stringResource(R.string.sort_recent)
            "START_DATE" -> stringResource(R.string.sort_oldest)
            "FAVOURITES_DESC" -> stringResource(R.string.sort_favorites)
            "TITLE_ROMAJI" -> stringResource(R.string.sort_alpha)
            else -> null
        }

        if (uiState.searchQuery.isNotBlank() || activeSortLabel != null || uiState.selectedStudio.isNotBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (uiState.searchQuery.isNotBlank()) {
                    Text(
                        text = stringResource(R.string.catalog_search_results_label, uiState.searchQuery),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f, fill = false).testTag("catalog_search_label")
                    )
                }
                if (uiState.selectedStudio.isNotBlank()) {
                    FilterChip(
                        selected = true,
                        onClick = onClearStudio,
                        label = { Text(stringResource(R.string.detail_studio_label, uiState.selectedStudio)) },
                        modifier = Modifier.testTag("catalog_studio_label")
                    )
                }
                if (activeSortLabel != null) {
                    Text(
                        text = activeSortLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("catalog_active_sort_label")
                    )
                }
            }
        }

        if (uiState.isLoadingCatalog) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (uiState.catalogItems.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                EmptyCenterNotice(
                    title = stringResource(R.string.empty_no_data_title),
                    subtitle = stringResource(R.string.empty_no_data_desc),
                    actionLabel = stringResource(R.string.action_reset),
                    onAction = onResetFilters
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(gridColumns),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomSpacer),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(uiState.catalogItems, key = { "cat_${it.slug}_${it.id}" }) { anime ->
                    AnimePosterCard(
                        anime = anime,
                        showReleaseYear = true,
                        onClick = { onAnimeClick(anime) }
                    )
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { onPageChange((uiState.catalogPage - 1).coerceAtLeast(1)) },
                            enabled = uiState.catalogPage > 1,
                            modifier = Modifier.height(48.dp).testTag("catalog_prev_page")
                        ) {
                            Text(stringResource(R.string.page_prev))
                        }
                        Text(
                            text = "Hal ${uiState.catalogPage} / ${uiState.catalogTotalPages}",
                            style = MaterialTheme.typography.labelLarge
                        )
                        OutlinedButton(
                            onClick = { onPageChange(uiState.catalogPage + 1) },
                            enabled = uiState.catalogHasNext,
                            modifier = Modifier.height(48.dp).testTag("catalog_next_page")
                        ) {
                            Text(stringResource(R.string.page_next))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GenreContent(
    selectedGenres: List<String>,
    selectedStudio: String = "",
    safeModeEnabled: Boolean = true,
    bottomSpacer: androidx.compose.ui.unit.Dp,
    onGenreClick: (String) -> Unit,
    onToggleGenre: (String) -> Unit,
    onStudioClick: (String) -> Unit = {}
) {
    val officialGenres = remember(safeModeEnabled) { AniListClient.visibleOfficialGenres(safeModeEnabled) }
    val popularStudios = remember(safeModeEnabled) { AniListClient.visiblePopularStudios(safeModeEnabled) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomSpacer),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = "GENRE RESMI ANILIST",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                officialGenres.forEach { genre ->
                    FilterChip(
                        selected = genre in selectedGenres,
                        onClick = { onGenreClick(genre) },
                        label = { Text(genre) },
                        modifier = Modifier.testTag("genre_chip_${genre.lowercase().replace(" ", "_")}")
                    )
                }
            }
        }

        item {
            Text(
                text = stringResource(R.string.genre_studios_header),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                popularStudios.forEach { studio ->
                    FilterChip(
                        selected = selectedStudio.equals(studio, ignoreCase = true),
                        onClick = { onStudioClick(studio) },
                        label = { Text(studio) },
                        modifier = Modifier.testTag("studio_chip_${studio.lowercase().replace(" ", "_")}")
                    )
                }
            }
        }

        item {
            Text(
                text = "TEMA & TAG POPULER (${AniListClient.POPULAR_TAGS.size})",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AniListClient.POPULAR_TAGS.forEach { tag ->
                    FilterChip(
                        selected = tag in selectedGenres,
                        onClick = { onToggleGenre(tag) },
                        label = { Text(tag) }
                    )
                }
            }
        }
    }
}

@Composable
private fun FavoritContent(
    bookmarks: List<Anime>,
    history: List<Anime>,
    gridColumns: Int,
    bottomSpacer: androidx.compose.ui.unit.Dp,
    onAnimeClick: (Anime) -> Unit,
    onClearHistory: () -> Unit,
    onExportBackup: (Uri) -> Unit,
    onImportBackup: (Uri) -> Unit
) {
    var segment by remember { mutableIntStateOf(0) } // 0 = Favorit, 1 = Riwayat
    var showClearDialog by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> if (uri != null) onExportBackup(uri) }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onImportBackup(uri) }

    Column(modifier = Modifier.fillMaxSize()) {
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            SegmentedButton(
                selected = segment == 0,
                onClick = { segment = 0 },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                modifier = Modifier.testTag("tab_favorites_segment")
            ) {
                Text("${stringResource(R.string.menu_favorites)} (${bookmarks.size})")
            }
            SegmentedButton(
                selected = segment == 1,
                onClick = { segment = 1 },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                modifier = Modifier.testTag("tab_history_segment")
            ) {
                Text("${stringResource(R.string.menu_history)} (${history.size})")
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { exportLauncher.launch("shisen-backup.json") },
                modifier = Modifier.weight(1f).height(48.dp).testTag("backup_export_button")
            ) {
                Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Ekspor")
            }
            OutlinedButton(
                onClick = { importLauncher.launch(arrayOf("application/json")) },
                modifier = Modifier.weight(1f).height(48.dp).testTag("backup_import_button")
            ) {
                Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Pulihkan")
            }
            if (segment == 1 && history.isNotEmpty()) {
                OutlinedButton(
                    onClick = { showClearDialog = true },
                    modifier = Modifier.height(48.dp).testTag("clear_history_button")
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.action_clear_all))
                }
            }
        }

        val list = if (segment == 0) bookmarks else history
        if (list.isEmpty()) {
            EmptyCenterNotice(
                title = stringResource(if (segment == 0) R.string.label_empty_favorites_title else R.string.label_empty_history_title),
                subtitle = stringResource(if (segment == 0) R.string.label_empty_favorites_desc else R.string.label_empty_history_desc)
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(gridColumns),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomSpacer),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(list, key = { "lib_${segment}_${it.slug}" }) { anime ->
                    AnimePosterCard(
                        anime = anime,
                        showLastPlayedBadge = segment == 1,
                        onClick = { onAnimeClick(anime) }
                    )
                }
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(stringResource(R.string.dialog_clear_history_title)) },
            text = { Text(stringResource(R.string.dialog_clear_history_msg)) },
            confirmButton = {
                Button(onClick = {
                    onClearHistory()
                    showClearDialog = false
                }) { Text(stringResource(R.string.action_clear_all)) }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text(stringResource(R.string.dialog_cancel)) }
            }
        )
    }
}

@Composable
private fun EmptyCenterNotice(
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(
            subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(14.dp))
            Button(onClick = onAction, modifier = Modifier.height(48.dp)) {
                Text(actionLabel)
            }
        }
    }
}
