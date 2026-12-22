package id.shisen.app.ui.home

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.launch
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import id.shisen.app.util.ImageAmbientExtractor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import id.shisen.app.R
import id.shisen.app.data.db.DownloadEntity
import id.shisen.app.data.model.Anime
import id.shisen.app.data.service.AniListClient
import id.shisen.app.ui.theme.AnidesuUiArchetype
import id.shisen.app.ui.theme.LocalAnidesuColors
import id.shisen.app.ui.theme.ShinkansenDashedHorizontalLine
import id.shisen.app.ui.theme.ShinkansenPerforatedVerticalTear
import id.shisen.app.ui.theme.ShinkansenTicketBadge
import id.shisen.app.util.AppSettings
import java.util.Locale

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    widthSizeClass: WindowWidthSizeClass,
    onAnimeClick: (Anime) -> Unit,
    onWatchNow: (Anime) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenAmvStudio: () -> Unit = {}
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
    val ext = LocalAnidesuColors.current
    val isShinkansen = ext.archetype == AnidesuUiArchetype.SHINKANSEN_RAIL
    val toggleAppearance = { AppSettings.toggleLightDark(context, !ext.isLight) }
    val hasHeroItems = uiState.recommendedAnime.isNotEmpty() || uiState.homeSections["trending"].orEmpty().isNotEmpty()
    val bottomSpace = if (widthSizeClass == WindowWidthSizeClass.Compact && !isShinkansen) 96.dp else 20.dp

    var shinkansenSearchOpen by rememberSaveable { mutableStateOf(uiState.searchQuery.isNotEmpty()) }

    Surface(
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.fillMaxSize()
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            if (!isShinkansen && widthSizeClass != WindowWidthSizeClass.Compact) {
                AnidesuNavigationRail(
                    selectedTab = uiState.selectedTab,
                    onSelectTab = viewModel::selectTab
                )
            }

        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
            if (isShinkansen) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.statusBars)
                ) {
                    ShinkansenInlineSearchBar(
                        visible = shinkansenSearchOpen || uiState.searchQuery.isNotEmpty(),
                        searchQuery = uiState.searchQuery,
                        onSearchChanged = viewModel::onSearchQueryChanged,
                        onCloseSearch = {
                            if (uiState.searchQuery.isNotEmpty()) viewModel.onSearchQueryChanged("")
                            shinkansenSearchOpen = false
                        }
                    )
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        when (uiState.selectedTab) {
                            HomeTab.BERANDA -> BerandaContent(
                                uiState = uiState,
                                layoutMode = settings.layoutMode,
                                gridColumns = gridColumns,
                                safeModeEnabled = settings.safeMode,
                                history = history,
                                bottomSpacer = bottomSpace,
                                listState = berandaListState,
                                ambientColor = null,
                                addTopHeaderSpacer = false,
                                onAnimeClick = onAnimeClick,
                                onWatchNow = onWatchNow,
                                onSeeCatalog = { viewModel.selectTab(HomeTab.KATALOG) },
                                onBrowseLatestAnime = viewModel::browseLatestAnime,
                                onBrowseLatestMovies = viewModel::browseLatestMovies,
                                onBrowseGenre = viewModel::applySingleGenreAndBrowse,
                                onRefresh = { viewModel.loadHomeData(forceRefresh = true) },
                                onActiveAnimeChanged = null,
                                modifier = Modifier.fillMaxSize()
                            )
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
                                onDeleteHistoryItem = viewModel::deleteHistoryItem,
                                onClearHistory = viewModel::clearAllHistory,
                                onExportBackup = { uri -> viewModel.exportBackupJson(context, uri) },
                                onImportBackup = { uri -> viewModel.importBackupJson(context, uri) }
                            )
                        }
                    }
                }
            } else if (uiState.selectedTab == HomeTab.BERANDA) {
                BerandaContent(
                    uiState = uiState,
                    layoutMode = settings.layoutMode,
                    gridColumns = gridColumns,
                    safeModeEnabled = settings.safeMode,
                    history = history,
                    bottomSpacer = bottomSpace,
                    listState = berandaListState,
                    ambientColor = activeAmbientColor,
                    addTopHeaderSpacer = true,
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
                AnidesuHeaderBar(
                    searchQuery = uiState.searchQuery,
                    activeDownloadCount = activeDownloadCount,
                    themeId = settings.themeId,
                    ambientColor = activeAmbientColor,
                    overlayOnHero = !uiState.isLoadingHome && hasHeroItems,
                    isScrolled = isBerandaScrolled,
                    onSearchChanged = viewModel::onSearchQueryChanged,
                    onToggleAppearance = toggleAppearance,
                    onOpenSurprise = viewModel::openSurpriseCard,
                    onOpenDownloads = onOpenDownloads,
                    onOpenSettings = onOpenSettings,
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    AnidesuHeaderBar(
                        searchQuery = uiState.searchQuery,
                        activeDownloadCount = activeDownloadCount,
                        themeId = settings.themeId,
                        ambientColor = null,
                        overlayOnHero = false,
                        isScrolled = false,
                        onSearchChanged = viewModel::onSearchQueryChanged,
                        onToggleAppearance = toggleAppearance,
                        onOpenSurprise = viewModel::openSurpriseCard,
                        onOpenDownloads = onOpenDownloads,
                        onOpenSettings = onOpenSettings
                    )

                    when (uiState.selectedTab) {
                        HomeTab.BERANDA -> BerandaContent(
                            uiState = uiState,
                            layoutMode = settings.layoutMode,
                            gridColumns = gridColumns,
                            safeModeEnabled = settings.safeMode,
                            history = history,
                            bottomSpacer = bottomSpace,
                            listState = berandaListState,
                            ambientColor = null,
                            addTopHeaderSpacer = false,
                            onAnimeClick = onAnimeClick,
                            onWatchNow = onWatchNow,
                            onSeeCatalog = { viewModel.selectTab(HomeTab.KATALOG) },
                            onBrowseLatestAnime = viewModel::browseLatestAnime,
                            onBrowseLatestMovies = viewModel::browseLatestMovies,
                            onBrowseGenre = viewModel::applySingleGenreAndBrowse,
                            onRefresh = { viewModel.loadHomeData(forceRefresh = true) },
                            onActiveAnimeChanged = null,
                            modifier = Modifier.weight(1f)
                        )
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
                            onDeleteHistoryItem = viewModel::deleteHistoryItem,
                            onClearHistory = viewModel::clearAllHistory,
                            onExportBackup = { uri -> viewModel.exportBackupJson(context, uri) },
                            onImportBackup = { uri -> viewModel.importBackupJson(context, uri) }
                        )
                    }
                }
            }

            if (widthSizeClass == WindowWidthSizeClass.Compact && !isShinkansen) {
                AnidesuFloatingDock(
                    selectedTab = uiState.selectedTab,
                    onSelectTab = viewModel::selectTab,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }

            if (isShinkansen) {
                ShinkansenRightSpineRail(
                    selectedTab = uiState.selectedTab,
                    onSelectTab = viewModel::selectTab,
                    searchOpen = shinkansenSearchOpen || uiState.searchQuery.isNotEmpty(),
                    onToggleSearch = {
                        val nextOpen = !(shinkansenSearchOpen || uiState.searchQuery.isNotEmpty())
                        if (!nextOpen && uiState.searchQuery.isNotEmpty()) {
                            viewModel.onSearchQueryChanged("")
                        }
                        shinkansenSearchOpen = nextOpen
                    },
                    activeDownloadCount = activeDownloadCount,
                    onToggleAppearance = toggleAppearance,
                    onOpenDownloads = onOpenDownloads,
                    onOpenAmvStudio = onOpenAmvStudio,
                    onOpenSettings = onOpenSettings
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
    addTopHeaderSpacer: Boolean = true,
    onAnimeClick: (Anime) -> Unit,
    onWatchNow: (Anime) -> Unit,
    onSeeCatalog: () -> Unit,
    onBrowseLatestAnime: () -> Unit = {},
    onBrowseLatestMovies: () -> Unit = {},
    onBrowseGenre: (String) -> Unit = {},
    onRefresh: () -> Unit,
    onActiveAnimeChanged: ((Anime) -> Unit)? = null,
    modifier: Modifier = Modifier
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
            modifier = modifier.fillMaxSize().testTag("beranda_lazy_column"),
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
            } else if (addTopHeaderSpacer) {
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
                    AnidesuSectionHeader(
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
                    AnidesuSectionHeader(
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
                    AnidesuSectionHeader(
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
                    AnidesuSectionHeader(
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
                    AnidesuSectionHeader(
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
            modifier = modifier.fillMaxSize().testTag("beranda_lazy_column"),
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
            } else if (addTopHeaderSpacer) {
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
                        AnidesuSectionHeader(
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

    val ext = LocalAnidesuColors.current
    val useShinkansenEditorialRows = ext.archetype == AnidesuUiArchetype.SHINKANSEN_RAIL && layoutMode == "original"
    val feedCols = if (useShinkansenEditorialRows) {
        if (gridColumns >= 4) 2 else 1
    } else {
        gridColumns
    }

    // Default "original" and "compact" feeds (Shinkansen Edition uses wide horizontal editorial cards by default)
    val latestAnimeLimit = if (berandaFocus == "LATEST_ANIME") latestAnime.size else (if (useShinkansenEditorialRows) 6 * feedCols else gridColumns * 2)
    val latestMovieLimit = if (berandaFocus == "LATEST_MOVIES") latestMovies.size else (if (useShinkansenEditorialRows) 4 * feedCols else gridColumns * 2)
    val latestAnimeRows = latestAnime.take(latestAnimeLimit).chunked(feedCols)
    val latestMovieRows = latestMovies.take(latestMovieLimit).chunked(feedCols)
    val seasonalRows = seasonal.chunked(feedCols)
    val popularRows = popular.take(12).chunked(feedCols)
    val ecchiRows = ecchi.take(gridColumns * 2).chunked(feedCols)
    val hentaiRows = hentai.take(gridColumns * 2).chunked(feedCols)

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize().testTag("beranda_lazy_column"),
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
        } else if (addTopHeaderSpacer) {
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
                AnidesuSectionHeader(
                    title = stringResource(R.string.section_latest_anime),
                    actionLabel = stringResource(R.string.action_see_all),
                    onActionClick = onBrowseLatestAnime,
                    modifier = Modifier.testTag("section_header_latest_anime")
                )
            }
            items(latestAnimeRows, key = { row -> "la_${row.first().slug}" }) { row ->
                BerandaAnimeRow(
                    row = row,
                    cols = feedCols,
                    useShinkansenWide = useShinkansenEditorialRows,
                    showReleaseYear = true,
                    onAnimeClick = onAnimeClick
                )
            }
        }
        if ((berandaFocus == "ALL" || berandaFocus == "LATEST_MOVIES") && latestMovieRows.isNotEmpty()) {
            item {
                AnidesuSectionHeader(
                    title = stringResource(R.string.section_latest_movies),
                    actionLabel = stringResource(R.string.action_see_all),
                    onActionClick = onBrowseLatestMovies,
                    modifier = Modifier.padding(top = 6.dp).testTag("section_header_latest_movies")
                )
            }
            items(latestMovieRows, key = { row -> "lm_${row.first().slug}" }) { row ->
                BerandaAnimeRow(
                    row = row,
                    cols = feedCols,
                    useShinkansenWide = useShinkansenEditorialRows,
                    showReleaseYear = true,
                    onAnimeClick = onAnimeClick
                )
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
                BerandaAnimeRow(
                    row = row,
                    cols = feedCols,
                    useShinkansenWide = useShinkansenEditorialRows,
                    showReleaseYear = false,
                    onAnimeClick = onAnimeClick
                )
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
                BerandaAnimeRow(
                    row = row,
                    cols = feedCols,
                    useShinkansenWide = useShinkansenEditorialRows,
                    showReleaseYear = false,
                    onAnimeClick = onAnimeClick
                )
            }
        }
        if (berandaFocus == "ALL" && ecchiRows.isNotEmpty()) {
            item {
                AnidesuSectionHeader(
                    title = stringResource(R.string.section_ecchi),
                    actionLabel = stringResource(R.string.action_see_all),
                    onActionClick = { onBrowseGenre("Ecchi") },
                    modifier = Modifier.padding(top = 6.dp).testTag("section_header_ecchi")
                )
            }
            items(ecchiRows, key = { row -> "ec_${row.first().slug}" }) { row ->
                BerandaAnimeRow(
                    row = row,
                    cols = feedCols,
                    useShinkansenWide = useShinkansenEditorialRows,
                    showReleaseYear = false,
                    onAnimeClick = onAnimeClick
                )
            }
        }
        if (berandaFocus == "ALL" && hentaiRows.isNotEmpty()) {
            item {
                AnidesuSectionHeader(
                    title = stringResource(R.string.section_hentai),
                    actionLabel = stringResource(R.string.action_see_all),
                    onActionClick = { onBrowseGenre("Hentai") },
                    modifier = Modifier.padding(top = 6.dp).testTag("section_header_hentai")
                )
            }
            items(hentaiRows, key = { row -> "ht_${row.first().slug}" }) { row ->
                BerandaAnimeRow(
                    row = row,
                    cols = feedCols,
                    useShinkansenWide = useShinkansenEditorialRows,
                    showReleaseYear = false,
                    onAnimeClick = onAnimeClick
                )
            }
        }
    }
}

@Composable
private fun BerandaAnimeRow(
    row: List<Anime>,
    cols: Int,
    useShinkansenWide: Boolean,
    showReleaseYear: Boolean,
    onAnimeClick: (Anime) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        row.forEach { anime ->
            if (useShinkansenWide) {
                ShinkansenEditorialCard(
                    anime = anime,
                    showReleaseYear = showReleaseYear,
                    onClick = { onAnimeClick(anime) },
                    modifier = Modifier.weight(1f)
                )
            } else {
                AnimePosterCard(
                    anime = anime,
                    showReleaseYear = showReleaseYear,
                    onClick = { onAnimeClick(anime) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        repeat((cols - row.size).coerceAtLeast(0)) {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun BerandaFocusChipsRow(
    selectedFocus: String,
    onSelectFocus: (String) -> Unit
) {
    val ext = LocalAnidesuColors.current
    val isShinkansen = ext.archetype == AnidesuUiArchetype.SHINKANSEN_RAIL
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
            if (isShinkansen) {
                ShinkansenRouteChip(
                    label = label,
                    selected = selectedFocus == key,
                    onClick = { onSelectFocus(key) },
                    modifier = Modifier.testTag("beranda_chip_${key.lowercase()}")
                )
            } else {
                FilterChip(
                    selected = selectedFocus == key,
                    onClick = { onSelectFocus(key) },
                    label = { Text(label, fontWeight = FontWeight.SemiBold) },
                    modifier = Modifier.testTag("beranda_chip_${key.lowercase()}")
                )
            }
        }
    }
}

@Composable
private fun HistoryStripSection(
    history: List<Anime>,
    onAnimeClick: (Anime) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnidesuColors.current
    val isShinkansen = ext.archetype == AnidesuUiArchetype.SHINKANSEN_RAIL

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (isShinkansen) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(3.5.dp)
                        .height(18.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.primary)
                )
                Text(
                    text = "LANJUT NONTON · BOARDING PASS",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    letterSpacing = 0.6.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
        } else {
            Text(
                text = stringResource(R.string.badge_history),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(history.take(10), key = { "hist_${it.slug}" }) { anime ->
                if (isShinkansen) {
                    val epNum = anime.lastPlayedEp.coerceAtLeast(1)
                    val epTotal = anime.totalEpisodes.takeIf { it > 0 } ?: 12
                    val frac = (epNum.toFloat() / epTotal.toFloat()).coerceIn(0.12f, 1f)
                    Card(
                        onClick = { onAnimeClick(anime) },
                        shape = RoundedCornerShape(8.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, ext.cardBorder),
                        modifier = Modifier
                            .width(264.dp)
                            .height(102.dp)
                            .testTag("boarding_history_card_${anime.slug}")
                    ) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxSize()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AsyncImage(
                                        model = anime.poster.ifBlank { anime.bannerImage },
                                        contentDescription = anime.displayTitle(),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .width(46.dp)
                                            .height(66.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            text = "BOARDING PASS // SUB ID",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 8.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1
                                        )
                                        Text(
                                            text = anime.displayTitle(),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "TERAKHIR · EP $epNum",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 9.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                }
                                LinearProgressIndicator(
                                    progress = { frac },
                                    modifier = Modifier.fillMaxWidth().height(3.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = ext.cardBorder.copy(alpha = 0.5f)
                                )
                            }
                            ShinkansenPerforatedVerticalTear(
                                lineColor = ext.cardBorder,
                                cutoutBackground = MaterialTheme.colorScheme.background,
                                notchRadius = 5.dp,
                                modifier = Modifier.height(102.dp)
                            )
                            Column(
                                modifier = Modifier
                                    .width(56.dp)
                                    .height(102.dp)
                                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f))
                                    .padding(horizontal = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = "EP",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = String.format(Locale.US, "%02d", epNum),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Putar",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                } else {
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

    val ext = LocalAnidesuColors.current
    val isShinkansen = ext.archetype == AnidesuUiArchetype.SHINKANSEN_RAIL
    val showCur = (uiState.ongoingFilter == "ALL" || uiState.ongoingFilter == "SEASONAL") && cur.isNotEmpty()
    val showPrev = (uiState.ongoingFilter == "ALL" || uiState.ongoingFilter == "PREVIOUS") && prev.isNotEmpty()
    val showLong = (uiState.ongoingFilter == "ALL" || uiState.ongoingFilter == "LONG") && longRun.isNotEmpty()

    LazyVerticalGrid(
        columns = GridCells.Fixed(gridColumns),
        modifier = Modifier.fillMaxSize().testTag("tayang_lazy_grid"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = if (isShinkansen) 6.dp else 0.dp, bottom = bottomSpacer),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isShinkansen) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "新幹線 · JALUR PENYIARAN",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            letterSpacing = 0.8.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        ShinkansenTicketBadge(
                            text = "ON AIR",
                            filled = false,
                            borderColor = ext.cardBorder
                        )
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val filters = listOf(
                        "ALL" to "Semua Jalur",
                        "SEASONAL" to "Musim Ini",
                        "PREVIOUS" to "Musim Lalu",
                        "LONG" to "Serial Panjang"
                    )
                    items(filters) { (key, label) ->
                        if (isShinkansen) {
                            ShinkansenRouteChip(
                                label = label,
                                selected = uiState.ongoingFilter == key,
                                onClick = { onFilterChanged(key) },
                                modifier = Modifier.testTag("tayang_filter_$key")
                            )
                        } else {
                            FilterChip(
                                selected = uiState.ongoingFilter == key,
                                onClick = { onFilterChanged(key) },
                                label = { Text(label) },
                                modifier = Modifier.testTag("tayang_filter_$key")
                            )
                        }
                    }
                }
                if (isShinkansen) {
                    HorizontalDivider(thickness = 1.dp, color = ext.cardBorder.copy(alpha = 0.7f))
                }
            }
        }

        if (showCur) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                TayangLaneTitle(
                    title = "${stringResource(R.string.lane_cur)} · ${uiState.seasonLabel}",
                    isShinkansen = isShinkansen,
                    testTag = "tayang_header_current"
                )
            }
            itemsIndexed(cur, key = { _, it -> "cur_${it.slug}" }) { index, anime ->
                if (isShinkansen) {
                    ShinkansenCatalogPosterCard(
                        anime = anime,
                        slotNumber = index + 1,
                        onClick = { onAnimeClick(anime) }
                    )
                } else {
                    AnimePosterCard(anime = anime, onClick = { onAnimeClick(anime) })
                }
            }
        }

        if (showPrev) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                TayangLaneTitle(
                    title = "${stringResource(R.string.lane_prev)} · ${uiState.previousSeasonLabel}",
                    isShinkansen = isShinkansen,
                    testTag = "tayang_header_previous"
                )
            }
            itemsIndexed(prev, key = { _, it -> "prev_${it.slug}" }) { index, anime ->
                if (isShinkansen) {
                    ShinkansenCatalogPosterCard(
                        anime = anime,
                        slotNumber = index + 1,
                        onClick = { onAnimeClick(anime) }
                    )
                } else {
                    AnimePosterCard(anime = anime, onClick = { onAnimeClick(anime) })
                }
            }
        }

        if (showLong) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                TayangLaneTitle(
                    title = stringResource(R.string.lane_long),
                    isShinkansen = isShinkansen,
                    testTag = "tayang_header_long"
                )
            }
            itemsIndexed(longRun, key = { _, it -> "long_${it.slug}" }) { index, anime ->
                if (isShinkansen) {
                    ShinkansenCatalogPosterCard(
                        anime = anime,
                        slotNumber = index + 1,
                        onClick = { onAnimeClick(anime) }
                    )
                } else {
                    AnimePosterCard(anime = anime, onClick = { onAnimeClick(anime) })
                }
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
    val ext = LocalAnidesuColors.current
    val isShinkansen = ext.archetype == AnidesuUiArchetype.SHINKANSEN_RAIL
    var scheduleQuery by remember { mutableStateOf("") }

    val days = if (isShinkansen) {
        listOf(
            1 to "SEN",
            2 to "SEL",
            3 to "RAB",
            4 to "KAM",
            5 to "JUM",
            6 to "SAB",
            7 to "MIN"
        )
    } else {
        listOf(
            1 to stringResource(R.string.day_mon),
            2 to stringResource(R.string.day_tue),
            3 to stringResource(R.string.day_wed),
            4 to stringResource(R.string.day_thu),
            5 to stringResource(R.string.day_fri),
            6 to stringResource(R.string.day_sat),
            7 to stringResource(R.string.day_sun)
        )
    }

    val rawItems = uiState.scheduleMap[uiState.selectedScheduleDay].orEmpty()
    val items = remember(rawItems, scheduleQuery, isShinkansen) {
        val q = scheduleQuery.trim().lowercase(Locale.US)
        val filtered = if (q.isEmpty()) rawItems else {
            rawItems.filter { anime ->
                anime.displayTitle().lowercase(Locale.US).contains(q) ||
                    anime.studio.lowercase(Locale.US).contains(q) ||
                    anime.airingScheduleTime.lowercase(Locale.US).contains(q)
            }
        }
        if (isShinkansen) {
            filtered.sortedBy { it.airingScheduleTime.ifBlank { "99:99" } }
        } else {
            filtered
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (isShinkansen) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "PAPAN KEBERANGKATAN · 放送予定",
                    style = MaterialTheme.typography.labelLarge,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                ShinkansenTicketBadge(
                    text = "${items.size} RUTE",
                    filled = false
                )
            }
            OutlinedTextField(
                value = scheduleQuery,
                onValueChange = { scheduleQuery = it },
                placeholder = { Text("Cari jadwal anime atau jam tayang...", maxLines = 1) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (scheduleQuery.isNotEmpty()) {
                        IconButton(onClick = { scheduleQuery = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.dialog_close))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(8.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedBorderColor = ext.cardBorder,
                    focusedBorderColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("schedule_quick_search")
            )
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(if (isShinkansen) 6.dp else 8.dp)
        ) {
            items(days) { (dayNum, label) ->
                if (isShinkansen) {
                    val selected = uiState.selectedScheduleDay == dayNum
                    Surface(
                        onClick = { onDaySelected(dayNum) },
                        shape = RoundedCornerShape(6.dp),
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else ext.cardBorder),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("schedule_day_$dayNum")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 14.dp)
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                } else {
                    FilterChip(
                        selected = uiState.selectedScheduleDay == dayNum,
                        onClick = { onDaySelected(dayNum) },
                        label = { Text(label) },
                        modifier = Modifier.testTag("schedule_day_$dayNum")
                    )
                }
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
private fun TayangLaneTitle(
    title: String,
    isShinkansen: Boolean,
    testTag: String
) {
    if (isShinkansen) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.testTag(testTag)
        ) {
            Box(
                modifier = Modifier
                    .width(3.5.dp)
                    .height(18.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.primary)
            )
            Text(
                text = title.uppercase(Locale.US),
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                letterSpacing = 0.5.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    } else {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.testTag(testTag)
        )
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
    val ext = LocalAnidesuColors.current
    val isShinkansen = ext.archetype == AnidesuUiArchetype.SHINKANSEN_RAIL
    val activeCount = listOfNotNull(
        uiState.filterFormat.takeIf { it != "ALL" },
        uiState.filterStatus.takeIf { it != "ALL" },
        uiState.filterSeason.takeIf { it != "ALL" },
        uiState.filterYear.takeIf { it > 0 }?.toString(),
        uiState.filterSort.takeIf { it != "POPULARITY_DESC" },
        uiState.selectedStudio.takeIf { it.isNotBlank() }
    ).size + uiState.selectedGenres.size

    val activeSortLabel = when (uiState.filterSort) {
        "SCORE_DESC" -> stringResource(R.string.sort_score)
        "TRENDING_DESC" -> stringResource(R.string.sort_trending)
        "START_DATE_DESC" -> stringResource(R.string.sort_recent)
        "START_DATE" -> stringResource(R.string.sort_oldest)
        "FAVOURITES_DESC" -> stringResource(R.string.sort_favorites)
        "TITLE_ROMAJI" -> stringResource(R.string.sort_alpha)
        else -> null
    }

    val formatSummary = uiState.filterFormat.takeIf { it != "ALL" }?.uppercase(Locale.US) ?: "SEMUA"
    val statusSummary = when (uiState.filterStatus) {
        "RELEASING" -> "TAYANG"
        "FINISHED" -> "TAMAT"
        "NOT_YET_RELEASED" -> "SEGERA"
        else -> "SEMUA"
    }
    val pageText = String.format(Locale.US, "%02d", uiState.catalogPage)
    val totalPagesText = String.format(Locale.US, "%02d", uiState.catalogTotalPages.coerceAtLeast(1))

    Column(modifier = Modifier.fillMaxSize()) {
        if (isShinkansen) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Strip livery atas khas Shinkansen
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                    // Baris atas papan keberangkatan: identitas stasiun & kode halaman
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(12.dp)
                                    .clip(RoundedCornerShape(1.5.dp))
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                            Text(
                                text = "新幹線 · 検索 / KATALOG STASIUN",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                letterSpacing = 0.7.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        ShinkansenTicketBadge(
                            text = "HAL $pageText/$totalPagesText",
                            filled = false,
                            borderColor = ext.cardBorder
                        )
                    }
                    ShinkansenDashedHorizontalLine(
                        color = ext.cardBorder.copy(alpha = 0.85f),
                        modifier = Modifier.padding(horizontal = 10.dp)
                    )
                    // Baris bawah: telemetri jalur + tombol aksi filter/reset
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "${(activeSortLabel ?: "POPULER").uppercase(Locale.US)} · ${uiState.catalogItems.size} ARSIP",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                letterSpacing = 0.4.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "JALUR: $formatSummary · $statusSummary",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.5.sp,
                                letterSpacing = 0.3.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (activeCount > 0 || uiState.searchQuery.isNotBlank()) {
                            TextButton(
                                onClick = onResetFilters,
                                contentPadding = PaddingValues(horizontal = 8.dp),
                                modifier = Modifier.height(48.dp).testTag("catalog_reset_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.action_reset).uppercase(Locale.US),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = onOpenFilters,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            modifier = Modifier.height(48.dp).testTag("catalog_filter_button")
                        ) {
                            Icon(Icons.Rounded.FilterList, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = if (activeCount > 0) "FILTER ($activeCount)" else "FILTER",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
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
        }

        val hasActiveStrip = uiState.searchQuery.isNotBlank() ||
            activeSortLabel != null ||
            uiState.selectedStudio.isNotBlank() ||
            (isShinkansen && (uiState.filterYear > 0 || uiState.filterSeason != "ALL" || uiState.selectedGenres.isNotEmpty()))

        if (hasActiveStrip) {
            if (isShinkansen) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (uiState.searchQuery.isNotBlank()) {
                        item(key = "strip_search") {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, ext.cardBorder),
                                modifier = Modifier.testTag("catalog_search_label")
                            ) {
                                Text(
                                    text = stringResource(R.string.catalog_search_results_label, uiState.searchQuery),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                    if (activeSortLabel != null) {
                        item(key = "strip_sort") {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                                modifier = Modifier.testTag("catalog_active_sort_label")
                            ) {
                                Text(
                                    text = activeSortLabel,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                    if (uiState.selectedStudio.isNotBlank()) {
                        item(key = "strip_studio") {
                            Surface(
                                onClick = onClearStudio,
                                shape = RoundedCornerShape(4.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("catalog_studio_label")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.detail_studio_label, uiState.selectedStudio),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1
                                    )
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.action_reset),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                    if (uiState.filterYear > 0) {
                        item(key = "strip_year") {
                            ShinkansenTicketBadge(
                                text = "TAHUN ${uiState.filterYear}",
                                filled = false,
                                borderColor = ext.cardBorder
                            )
                        }
                    }
                    if (uiState.filterSeason != "ALL") {
                        item(key = "strip_season") {
                            ShinkansenTicketBadge(
                                text = uiState.filterSeason.uppercase(Locale.US),
                                filled = false,
                                borderColor = ext.cardBorder
                            )
                        }
                    }
                    if (uiState.selectedGenres.isNotEmpty()) {
                        item(key = "strip_genres") {
                            ShinkansenTicketBadge(
                                text = "${uiState.selectedGenres.size} GENRE",
                                filled = false,
                                borderColor = ext.cardBorder
                            )
                        }
                    }
                }
            } else {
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
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                itemsIndexed(uiState.catalogItems, key = { _, it -> "cat_${it.slug}_${it.id}" }) { index, anime ->
                    if (isShinkansen) {
                        ShinkansenCatalogPosterCard(
                            anime = anime,
                            slotNumber = index + 1,
                            showReleaseYear = true,
                            onClick = { onAnimeClick(anime) }
                        )
                    } else {
                        AnimePosterCard(
                            anime = anime,
                            showReleaseYear = true,
                            onClick = { onAnimeClick(anime) }
                        )
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    if (isShinkansen) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, ext.cardBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp, bottom = 8.dp)
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(2.dp)
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedButton(
                                        onClick = { onPageChange((uiState.catalogPage - 1).coerceAtLeast(1)) },
                                        enabled = uiState.catalogPage > 1,
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            if (uiState.catalogPage > 1) MaterialTheme.colorScheme.primary else ext.cardBorder
                                        ),
                                        contentPadding = PaddingValues(horizontal = 12.dp),
                                        modifier = Modifier.height(48.dp).testTag("catalog_prev_page")
                                    ) {
                                        Text(
                                            text = "◀ ${stringResource(R.string.page_prev).uppercase(Locale.US)}",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(1.dp)
                                    ) {
                                        Text(
                                            text = "HAL $pageText / $totalPagesText",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "PERON ARSIP",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 8.5.sp,
                                            letterSpacing = 0.6.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { onPageChange(uiState.catalogPage + 1) },
                                        enabled = uiState.catalogHasNext,
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            if (uiState.catalogHasNext) MaterialTheme.colorScheme.primary else ext.cardBorder
                                        ),
                                        contentPadding = PaddingValues(horizontal = 12.dp),
                                        modifier = Modifier.height(48.dp).testTag("catalog_next_page")
                                    ) {
                                        Text(
                                            text = "${stringResource(R.string.page_next).uppercase(Locale.US)} ▶",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    } else {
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
}

@Composable
private fun GenreSectionHeader(
    title: String,
    countBadge: String,
    isShinkansen: Boolean,
    cardBorder: Color
) {
    if (isShinkansen) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.5.dp)
                            .height(18.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(MaterialTheme.colorScheme.primary)
                    )
                    Text(
                        text = title.uppercase(Locale.US),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        letterSpacing = 0.6.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                ShinkansenTicketBadge(
                    text = countBadge,
                    filled = false,
                    borderColor = cardBorder
                )
            }
            HorizontalDivider(thickness = 1.dp, color = cardBorder.copy(alpha = 0.6f))
        }
    } else {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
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
    val ext = LocalAnidesuColors.current
    val isShinkansen = ext.archetype == AnidesuUiArchetype.SHINKANSEN_RAIL
    val officialGenres = remember(safeModeEnabled) { AniListClient.visibleOfficialGenres(safeModeEnabled) }
    val popularStudios = remember(safeModeEnabled) { AniListClient.visiblePopularStudios(safeModeEnabled) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomSpacer),
        verticalArrangement = Arrangement.spacedBy(if (isShinkansen) 16.dp else 14.dp)
    ) {
        if (isShinkansen) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "新幹線 · PETA RUTE & GENRE",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            letterSpacing = 0.6.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        ShinkansenTicketBadge(
                            text = "${officialGenres.size + popularStudios.size} JALUR",
                            filled = false,
                            borderColor = ext.cardBorder
                        )
                    }
                    HorizontalDivider(thickness = 1.dp, color = ext.cardBorder.copy(alpha = 0.7f))
                }
            }
        }

        item {
            GenreSectionHeader(
                title = "GENRE RESMI ANILIST",
                countBadge = "${officialGenres.size} GENRE",
                isShinkansen = isShinkansen,
                cardBorder = ext.cardBorder
            )
            Spacer(Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                officialGenres.forEach { genre ->
                    val tag = "genre_chip_${genre.lowercase().replace(" ", "_")}"
                    if (isShinkansen) {
                        ShinkansenRouteChip(
                            label = genre,
                            selected = genre in selectedGenres,
                            onClick = { onGenreClick(genre) },
                            modifier = Modifier.testTag(tag)
                        )
                    } else {
                        FilterChip(
                            selected = genre in selectedGenres,
                            onClick = { onGenreClick(genre) },
                            label = { Text(genre) },
                            modifier = Modifier.testTag(tag)
                        )
                    }
                }
            }
        }

        item {
            GenreSectionHeader(
                title = stringResource(R.string.genre_studios_header),
                countBadge = "${popularStudios.size} STUDIO",
                isShinkansen = isShinkansen,
                cardBorder = ext.cardBorder
            )
            Spacer(Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                popularStudios.forEach { studio ->
                    val tag = "studio_chip_${studio.lowercase().replace(" ", "_")}"
                    if (isShinkansen) {
                        ShinkansenRouteChip(
                            label = studio,
                            selected = selectedStudio.equals(studio, ignoreCase = true),
                            onClick = { onStudioClick(studio) },
                            modifier = Modifier.testTag(tag)
                        )
                    } else {
                        FilterChip(
                            selected = selectedStudio.equals(studio, ignoreCase = true),
                            onClick = { onStudioClick(studio) },
                            label = { Text(studio) },
                            modifier = Modifier.testTag(tag)
                        )
                    }
                }
            }
        }

        item {
            GenreSectionHeader(
                title = "TEMA & TAG POPULER",
                countBadge = "${AniListClient.POPULAR_TAGS.size} TAG",
                isShinkansen = isShinkansen,
                cardBorder = ext.cardBorder
            )
            Spacer(Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AniListClient.POPULAR_TAGS.forEach { tag ->
                    if (isShinkansen) {
                        ShinkansenRouteChip(
                            label = tag,
                            selected = tag in selectedGenres,
                            onClick = { onToggleGenre(tag) }
                        )
                    } else {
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
}

@Composable
private fun FavoritContent(
    bookmarks: List<Anime>,
    history: List<Anime>,
    gridColumns: Int,
    bottomSpacer: androidx.compose.ui.unit.Dp,
    onAnimeClick: (Anime) -> Unit,
    onDeleteHistoryItem: (Anime) -> Unit,
    onClearHistory: () -> Unit,
    onExportBackup: (Uri) -> Unit,
    onImportBackup: (Uri) -> Unit
) {
    val ext = LocalAnidesuColors.current
    val isShinkansen = ext.archetype == AnidesuUiArchetype.SHINKANSEN_RAIL
    var segment by remember { mutableIntStateOf(0) } // 0 = Favorit, 1 = Riwayat
    var showClearDialog by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> if (uri != null) onExportBackup(uri) }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onImportBackup(uri) }

    Column(modifier = Modifier.fillMaxSize()) {
        if (isShinkansen) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "新幹線 · LOKET ARSIP",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    letterSpacing = 0.6.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                ShinkansenTicketBadge(
                    text = if (segment == 0) "${bookmarks.size} FAVORIT" else "${history.size} RIWAYAT",
                    filled = false,
                    borderColor = ext.cardBorder
                )
            }

            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val favSelected = segment == 0
                    Surface(
                        onClick = { segment = 0 },
                        shape = RoundedCornerShape(4.dp),
                        color = if (favSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("tab_favorites_segment")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(12.dp)
                                    .clip(RoundedCornerShape(1.5.dp))
                                    .background(
                                        if (favSelected) MaterialTheme.colorScheme.onPrimary
                                        else MaterialTheme.colorScheme.primary
                                    )
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "${stringResource(R.string.menu_favorites).uppercase(Locale.US)} (${bookmarks.size})",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (favSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    val histSelected = segment == 1
                    Surface(
                        onClick = { segment = 1 },
                        shape = RoundedCornerShape(4.dp),
                        color = if (histSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("tab_history_segment")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(12.dp)
                                    .clip(RoundedCornerShape(1.5.dp))
                                    .background(
                                        if (histSelected) MaterialTheme.colorScheme.onPrimary
                                        else MaterialTheme.colorScheme.primary
                                    )
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "${stringResource(R.string.menu_history).uppercase(Locale.US)} (${history.size})",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (histSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = { exportLauncher.launch("anidesu-backup.json") },
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, ext.cardBorder),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("backup_export_button")
                ) {
                    Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "EKSPOR",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                OutlinedButton(
                    onClick = { importLauncher.launch(arrayOf("application/json")) },
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, ext.cardBorder),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("backup_import_button")
                ) {
                    Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "PULIHKAN",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                if (segment == 1 && history.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { showClearDialog = true },
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier.widthIn(min = 48.dp).height(48.dp).testTag("clear_history_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.action_clear_all),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            HorizontalDivider(
                thickness = 1.dp,
                color = ext.cardBorder.copy(alpha = 0.65f),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
            )
        } else {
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
                    onClick = { exportLauncher.launch("anidesu-backup.json") },
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("backup_export_button")
                ) {
                    Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Ekspor", maxLines = 1, softWrap = false)
                }
                OutlinedButton(
                    onClick = { importLauncher.launch(arrayOf("application/json")) },
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("backup_import_button")
                ) {
                    Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Pulihkan", maxLines = 1, softWrap = false)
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
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                itemsIndexed(list, key = { _, it -> "lib_${segment}_${it.slug}" }) { index, anime ->
                    if (isShinkansen) {
                        ShinkansenCatalogPosterCard(
                            anime = anime,
                            slotNumber = index + 1,
                            showLastPlayedBadge = segment == 1,
                            onRemoveClick = if (segment == 1) ({ onDeleteHistoryItem(anime) }) else null,
                            removeTestTag = "delete_history_${anime.slug}",
                            removeContentDescription = "Hapus ${anime.displayTitle()} dari riwayat",
                            onClick = { onAnimeClick(anime) }
                        )
                    } else {
                        Box {
                            AnimePosterCard(
                                anime = anime,
                                showLastPlayedBadge = segment == 1,
                                onClick = { onAnimeClick(anime) }
                            )
                            if (segment == 1) {
                                IconButton(
                                    onClick = { onDeleteHistoryItem(anime) },
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(48.dp)
                                        .testTag("delete_history_${anime.slug}")
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Hapus ${anime.displayTitle()} dari riwayat",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.padding(5.dp).size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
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
    val ext = LocalAnidesuColors.current
    val isShinkansen = ext.archetype == AnidesuUiArchetype.SHINKANSEN_RAIL

    if (isShinkansen) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ShinkansenTicketBadge(
                            text = "新幹線 · STASIUN KOSONG",
                            filled = false,
                            borderColor = ext.cardBorder
                        )
                        ShinkansenDashedHorizontalLine(
                            color = ext.cardBorder.copy(alpha = 0.8f),
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        if (actionLabel != null && onAction != null) {
                            Spacer(Modifier.height(4.dp))
                            Button(
                                onClick = onAction,
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text(
                                    text = actionLabel.uppercase(Locale.US),
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    } else {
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
}
