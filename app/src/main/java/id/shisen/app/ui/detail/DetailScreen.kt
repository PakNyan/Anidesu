package id.shisen.app.ui.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Business
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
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
import id.shisen.app.data.db.PlaybackProgress
import id.shisen.app.data.download.EpisodeDownloadManager
import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.Episode
import id.shisen.app.ui.home.AnimePosterCard
import id.shisen.app.ui.theme.AnidesuUiArchetype
import id.shisen.app.ui.theme.LocalAnidesuColors
import id.shisen.app.ui.theme.ShinkansenDashedHorizontalLine
import id.shisen.app.ui.theme.ShinkansenPerforatedVerticalTear
import id.shisen.app.ui.theme.ShinkansenTicketBadge
import id.shisen.app.util.AppSettings
import java.util.Locale

@Composable
fun DetailScreen(
    initialAnime: Anime,
    viewModel: DetailViewModel,
    widthSizeClass: WindowWidthSizeClass,
    onBack: () -> Unit,
    onPlayEpisode: (Anime, Episode, List<Episode>) -> Unit,
    onSelectRelated: (Anime) -> Unit,
    onGenreSelected: (String) -> Unit,
    onStudioSelected: (String) -> Unit = {},
    onOpenAmvStudio: (Anime, List<Episode>) -> Unit = { _, _ -> },
    onOpenEssayStudio: (Anime, List<Episode>) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    LaunchedEffect(initialAnime.slug) {
        viewModel.bindAnime(initialAnime)
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isBookmarked by viewModel.isBookmarkedFlow.collectAsStateWithLifecycle()
    val watchedSet by viewModel.watchedEpisodesFlow.collectAsStateWithLifecycle()
    val progressMap by viewModel.progressMapFlow.collectAsStateWithLifecycle()
    val downloads by viewModel.animeDownloadsFlow.collectAsStateWithLifecycle()

    var showBatchDialog by remember { mutableStateOf(false) }
    var longPressedEpisode by remember { mutableStateOf<Episode?>(null) }

    val anime = uiState.anime
    val downloadsByEp = remember(downloads) { downloads.associateBy { it.epNumber } }

    Surface(
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.fillMaxSize()
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
        if (widthSizeClass == WindowWidthSizeClass.Expanded) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                LazyColumn(
                    modifier = Modifier.weight(0.42f),
                    contentPadding = PaddingValues(bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item {
                        DetailHeroAndInfo(
                            anime = anime,
                            uiState = uiState,
                            isBookmarked = isBookmarked,
                            applyTopStatusPadding = false,
                            onBack = onBack,
                            onPlayResume = {
                                val targetEp = if (uiState.lastWatchedEp > 0) {
                                    uiState.episodes.firstOrNull { it.number == uiState.lastWatchedEp } ?: uiState.episodes.firstOrNull()
                                } else uiState.episodes.firstOrNull()
                                if (targetEp != null) onPlayEpisode(anime, targetEp, uiState.episodes)
                            },
                            onToggleBookmark = viewModel::toggleBookmark,
                            onOpenBatchDownload = { showBatchDialog = true },
                            onOpenAmvStudio = { onOpenAmvStudio(anime, uiState.episodes) },
                            onOpenEssayStudio = { onOpenEssayStudio(anime, uiState.episodes) },
                            onToggleSynopsisLang = viewModel::toggleSynopsisLanguage,
                            onGenreClick = onGenreSelected,
                            onStudioClick = onStudioSelected
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier.weight(0.58f),
                    contentPadding = PaddingValues(bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    episodeAndRelationItems(
                        uiState = uiState,
                        watchedSet = watchedSet,
                        progressMap = progressMap,
                        downloadsByEp = downloadsByEp,
                        onSelectChunk = viewModel::selectChunk,
                        onPlayEpisode = { ep -> onPlayEpisode(anime, ep, uiState.episodes) },
                        onLongPressEpisode = { ep -> longPressedEpisode = ep },
                        onSelectRelated = onSelectRelated
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    DetailHeroAndInfo(
                        anime = anime,
                        uiState = uiState,
                        isBookmarked = isBookmarked,
                        onBack = onBack,
                        onPlayResume = {
                            val targetEp = if (uiState.lastWatchedEp > 0) {
                                uiState.episodes.firstOrNull { it.number == uiState.lastWatchedEp } ?: uiState.episodes.firstOrNull()
                            } else uiState.episodes.firstOrNull()
                            if (targetEp != null) onPlayEpisode(anime, targetEp, uiState.episodes)
                        },
                        onToggleBookmark = viewModel::toggleBookmark,
                        onOpenBatchDownload = { showBatchDialog = true },
                        onOpenAmvStudio = { onOpenAmvStudio(anime, uiState.episodes) },
                        onOpenEssayStudio = { onOpenEssayStudio(anime, uiState.episodes) },
                        onToggleSynopsisLang = viewModel::toggleSynopsisLanguage,
                        onGenreClick = onGenreSelected,
                        onStudioClick = onStudioSelected
                    )
                }

                episodeAndRelationItems(
                    uiState = uiState,
                    watchedSet = watchedSet,
                    progressMap = progressMap,
                    downloadsByEp = downloadsByEp,
                    onSelectChunk = viewModel::selectChunk,
                    onPlayEpisode = { ep -> onPlayEpisode(anime, ep, uiState.episodes) },
                    onLongPressEpisode = { ep -> longPressedEpisode = ep },
                    onSelectRelated = onSelectRelated
                )

                item {
                    Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars))
                }
            }
        }
        }
    }

    if (showBatchDialog) {
        BatchDownloadDialog(
            episodes = uiState.episodes,
            downloadsByEp = downloadsByEp,
            chunkIndex = uiState.selectedChunkIndex,
            defaultQuality = AppSettings.getPreferredDownloadQuality(context),
            onConfirm = { list, quality ->
                EpisodeDownloadManager.getInstance(context).enqueueBatchDownloads(anime, list, quality) { queued, _ ->
                    // Handled silently / via flow
                }
                showBatchDialog = false
            },
            onDismiss = { showBatchDialog = false }
        )
    }

    longPressedEpisode?.let { ep ->
        val dl = downloadsByEp[ep.number]
        EpisodeActionSheet(
            episode = ep,
            download = dl,
            onPlay = {
                longPressedEpisode = null
                onPlayEpisode(anime, ep, uiState.episodes)
            },
            onDownload = {
                longPressedEpisode = null
                EpisodeDownloadManager.getInstance(context).enqueueDownload(anime, ep)
            },
            onPauseResume = {
                longPressedEpisode = null
                if (dl != null) {
                    val dm = EpisodeDownloadManager.getInstance(context)
                    if (dl.status == DownloadEntity.STATUS_PAUSED) dm.resumeDownload(dl.id) else dm.pauseDownload(dl.id)
                }
            },
            onDeleteDownload = {
                longPressedEpisode = null
                if (dl != null) EpisodeDownloadManager.getInstance(context).removeDownload(dl.id)
            },
            onResetProgress = {
                longPressedEpisode = null
                viewModel.resetEpisodeProgress(ep.number)
            },
            onDismiss = { longPressedEpisode = null }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailHeroAndInfo(
    anime: Anime,
    uiState: DetailUiState,
    isBookmarked: Boolean,
    applyTopStatusPadding: Boolean = true,
    onBack: () -> Unit,
    onPlayResume: () -> Unit,
    onToggleBookmark: () -> Unit,
    onOpenBatchDownload: () -> Unit,
    onOpenAmvStudio: () -> Unit = {},
    onOpenEssayStudio: () -> Unit = {},
    onToggleSynopsisLang: () -> Unit,
    onGenreClick: (String) -> Unit,
    onStudioClick: (String) -> Unit = {}
) {
    val ext = LocalAnidesuColors.current
    val isShinkansen = ext.archetype == AnidesuUiArchetype.SHINKANSEN_RAIL
    var synopsisExpanded by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(modifier = Modifier.fillMaxWidth().height(276.dp)) {
            AsyncImage(
                model = anime.bestCoverOrBanner(),
                contentDescription = anime.displayTitle(),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        if (ext.isLight) {
                            Brush.verticalGradient(
                                0.0f to Color.Black.copy(alpha = 0.22f),
                                0.35f to MaterialTheme.colorScheme.background.copy(alpha = 0.65f),
                                0.62f to MaterialTheme.colorScheme.background.copy(alpha = 0.94f),
                                1.0f to MaterialTheme.colorScheme.background
                            )
                        } else {
                            Brush.verticalGradient(
                                0.0f to Color.Black.copy(alpha = 0.45f),
                                0.42f to MaterialTheme.colorScheme.background.copy(alpha = 0.55f),
                                1.0f to MaterialTheme.colorScheme.background
                            )
                        }
                    )
            )
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .then(if (applyTopStatusPadding) Modifier.windowInsetsPadding(WindowInsets.statusBars) else Modifier)
                    .padding(10.dp)
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(
                        if (ext.isLight) MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
                        else Color.Black.copy(alpha = 0.55f)
                    )
                    .align(Alignment.TopStart)
                    .testTag("detail_back_button")
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Kembali",
                    tint = if (ext.isLight) MaterialTheme.colorScheme.onSurface else Color.White
                )
            }

            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                Surface(
                    shape = RoundedCornerShape(if (isShinkansen) 10.dp else 14.dp),
                    border = if (isShinkansen) BorderStroke(1.dp, ext.cardBorder) else null
                ) {
                    AsyncImage(
                        model = anime.poster.ifBlank { anime.bannerImage },
                        contentDescription = anime.displayTitle(),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .width(104.dp)
                            .height(148.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = anime.displayTitle(),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (anime.nativeTitle.isNotBlank()) {
                        Text(
                            text = anime.nativeTitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (anime.score > 0.0) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                Icon(Icons.Rounded.Star, contentDescription = null, tint = ext.accentGold, modifier = Modifier.size(16.dp))
                                Text(
                                    text = String.format(Locale.US, "%.1f", anime.score),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                            }
                        }
                        Text(
                            text = listOfNotNull(
                                anime.format.takeIf { it.isNotBlank() },
                                anime.studio.takeIf { it.isNotBlank() },
                                anime.epsCounter.takeIf { it.isNotBlank() && it != "-" }
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (isShinkansen) {
            val statusBadge = when {
                anime.status.equals("RELEASING", ignoreCase = true) -> "TAYANG"
                anime.status.equals("FINISHED", ignoreCase = true) -> "SELESAI"
                anime.format.isNotBlank() -> anime.format.uppercase(Locale.US)
                else -> "JADWAL"
            }
            val playLabel = if (uiState.lastWatchedEp > 0) {
                "LANJUT EPISODE · EP ${String.format(Locale.US, "%02d", uiState.lastWatchedEp)}"
            } else {
                "TONTON EPISODE · EP 01"
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .testTag("detail_shinkansen_timetable_strip")
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Shinkansen nose cobalt livery stripe
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                    // Station header row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "新幹線 · JADWAL STASIUN",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        ShinkansenTicketBadge(
                            text = statusBadge,
                            filled = false,
                            borderColor = ext.cardBorder
                        )
                    }
                    ShinkansenDashedHorizontalLine(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                    )
                    // 4-column station timetable
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val yearLabel = if (anime.seasonYear > 0) "${anime.seasonYear}年" else anime.format.ifBlank { "TV" }
                        val epsLabel = if (anime.totalEpisodes > 0) {
                            "${uiState.episodes.size.coerceAtLeast(anime.totalEpisodes)} EP"
                        } else {
                            anime.epsCounter.ifBlank { "-" }
                        }
                        val studioLabel = anime.studio.ifBlank { "-" }.uppercase(Locale.US)

                        DetailTimetableCell(label = "TAHUN", value = yearLabel, modifier = Modifier.weight(0.85f))
                        VerticalDivider(modifier = Modifier.height(30.dp), color = ext.cardBorder)
                        DetailTimetableCell(label = "EPISODE", value = epsLabel, modifier = Modifier.weight(0.9f))
                        VerticalDivider(modifier = Modifier.height(30.dp), color = ext.cardBorder)
                        DetailTimetableCell(label = "STUDIO", value = studioLabel, modifier = Modifier.weight(1.35f))
                        VerticalDivider(modifier = Modifier.height(30.dp), color = ext.cardBorder)
                        DetailTimetableCell(label = "AUDIO", value = "JPN/SUB", modifier = Modifier.weight(0.9f))
                    }
                    ShinkansenDashedHorizontalLine(color = ext.cardBorder)
                    // Full-width uncut Cobalt Ticket CTA + secondary action strip
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onPlayResume,
                            enabled = uiState.episodes.isNotEmpty(),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("detail_play_button")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = playLabel,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onToggleBookmark,
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (isBookmarked) ext.accentGold.copy(alpha = 0.65f) else ext.cardBorder
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("detail_bookmark_button")
                            ) {
                                Icon(
                                    imageVector = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                    contentDescription = stringResource(R.string.detail_favorite),
                                    tint = if (isBookmarked) ext.accentGold else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (isBookmarked) "TERSIMPAN" else "SIMPAN",
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                            OutlinedButton(
                                onClick = onOpenBatchDownload,
                                enabled = uiState.episodes.isNotEmpty(),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, ext.cardBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("detail_batch_download_button")
                            ) {
                                Icon(
                                    Icons.Rounded.Download,
                                    contentDescription = stringResource(R.string.download_batch_button),
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "UNDUH BATCH",
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = onOpenAmvStudio,
                            enabled = uiState.episodes.isNotEmpty() || anime.format.equals("MOVIE", true),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("detail_amv_button")
                        ) {
                            Icon(
                                Icons.Rounded.MovieCreation,
                                contentDescription = "Buat AMV Otomatis",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "BUAT AMV OTOMATIS (AI EDL)",
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1
                            )
                        }
                        OutlinedButton(
                            onClick = onOpenEssayStudio,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, ext.cardBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("detail_essay_button")
                        ) {
                            Icon(
                                Icons.Rounded.AutoStories,
                                contentDescription = "Buat Esai YouTube",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "BUAT ESAI YOUTUBE (AI)",
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        } else {
            // Action CTA row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val ctaShape = RoundedCornerShape(ext.cornerRadiusDp.dp)
                Button(
                    onClick = onPlayResume,
                    enabled = uiState.episodes.isNotEmpty(),
                    shape = ctaShape,
                    modifier = Modifier.weight(1f).height(48.dp).testTag("detail_play_button")
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (uiState.lastWatchedEp > 0) "Lanjut Ep ${uiState.lastWatchedEp}" else "Putar Ep 1",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = onToggleBookmark,
                    shape = ctaShape,
                    modifier = Modifier.height(48.dp).testTag("detail_bookmark_button")
                ) {
                    Icon(
                        imageVector = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        contentDescription = stringResource(R.string.detail_favorite),
                        tint = if (isBookmarked) ext.accentGold else MaterialTheme.colorScheme.onSurface
                    )
                }
                OutlinedButton(
                    onClick = onOpenBatchDownload,
                    enabled = uiState.episodes.isNotEmpty(),
                    shape = ctaShape,
                    modifier = Modifier.height(48.dp).testTag("detail_batch_download_button")
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = stringResource(R.string.download_batch_button))
                }
            }
        }

        if (anime.airingScheduleTime.isNotBlank() && anime.nextAiringEpisode > 0) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Text(
                    text = stringResource(R.string.detail_airing_schedule_format, anime.nextAiringEpisode, anime.airingScheduleTime),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        // Synopsis
        val displayedSynopsis = if (uiState.showTranslatedSynopsis && !uiState.translatedSynopsis.isNullOrBlank()) {
            uiState.translatedSynopsis
        } else {
            anime.synopsis.ifBlank { stringResource(R.string.detail_synopsis_empty) }
        }
        Card(
            shape = RoundedCornerShape(ext.cornerRadiusDp.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = if (ext.isLight) BorderStroke(0.5.dp, ext.cardBorder) else null,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.detail_synopsis_title),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (!uiState.translatedSynopsis.isNullOrBlank()) {
                        FilterChip(
                            selected = uiState.showTranslatedSynopsis,
                            onClick = onToggleSynopsisLang,
                            label = { Text(if (uiState.showTranslatedSynopsis) "Terjemahan ID" else "Asli EN") }
                        )
                    }
                }
                Text(
                    text = displayedSynopsis,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = if (synopsisExpanded) Int.MAX_VALUE else 4,
                    overflow = TextOverflow.Ellipsis
                )
                if (displayedSynopsis.length > 160) {
                    TextButton(
                        onClick = { synopsisExpanded = !synopsisExpanded },
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Text(stringResource(if (synopsisExpanded) R.string.detail_hide else R.string.detail_read_more))
                    }
                }
            }
        }

        // Studio & Genres
        val studioTags = remember(anime.studio) {
            anime.studio.split(',').map { it.trim() }.filter { it.isNotBlank() }.distinct()
        }
        if (studioTags.isNotEmpty() || anime.genres.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                studioTags.forEachIndexed { idx, studioName ->
                    AssistChip(
                        onClick = { onStudioClick(studioName) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Business,
                                contentDescription = stringResource(R.string.detail_studio_label, studioName),
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text(studioName) },
                        modifier = Modifier.testTag(if (idx == 0) "detail_studio_chip" else "detail_studio_chip_$idx")
                    )
                }
                anime.genres.forEach { g ->
                    AssistChip(
                        onClick = { onGenreClick(g) },
                        label = { Text(g) },
                        modifier = Modifier.testTag("detail_genre_$g")
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun androidx.compose.foundation.lazy.LazyListScope.episodeAndRelationItems(
    uiState: DetailUiState,
    watchedSet: Set<Int>,
    progressMap: Map<Int, PlaybackProgress>,
    downloadsByEp: Map<Int, DownloadEntity>,
    onSelectChunk: (Int) -> Unit,
    onPlayEpisode: (Episode) -> Unit,
    onLongPressEpisode: (Episode) -> Unit,
    onSelectRelated: (Anime) -> Unit
) {
    val episodes = uiState.episodes
    val chunkSize = 50
    val chunkCount = ((episodes.size + chunkSize - 1) / chunkSize).coerceAtLeast(1)
    val safeChunkIdx = uiState.selectedChunkIndex.coerceIn(0, chunkCount - 1)
    val start = safeChunkIdx * chunkSize
    val end = minOf(start + chunkSize, episodes.size)
    val visibleEpisodes = if (episodes.isNotEmpty()) episodes.subList(start, end) else emptyList()

    item {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${stringResource(R.string.detail_episodes_title)} (${episodes.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Tahan ep untuk unduh",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    if (chunkCount > 1) {
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(chunkCount) { idx ->
                    val s = idx * chunkSize + 1
                    val e = minOf((idx + 1) * chunkSize, episodes.size)
                    FilterChip(
                        selected = idx == safeChunkIdx,
                        onClick = { onSelectChunk(idx) },
                        label = { Text("$s–$e") }
                    )
                }
            }
        }
    }

    // 2-column rows inside LazyColumn so wide & mobile work smoothly
    val rows = visibleEpisodes.chunked(2)
    items(rows, key = { r -> "eprow_${r.first().number}" }) { rowEps ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            rowEps.forEach { ep ->
                val isWatched = ep.number in watchedSet
                val prog = progressMap[ep.number]
                val dl = downloadsByEp[ep.number]
                EpisodeGridCard(
                    episode = ep,
                    isWatched = isWatched,
                    progress = prog,
                    download = dl,
                    onClick = { onPlayEpisode(ep) },
                    onLongClick = { onLongPressEpisode(ep) },
                    modifier = Modifier.weight(1f)
                )
            }
            if (rowEps.size == 1) {
                Spacer(Modifier.weight(1f))
            }
        }
    }

    if (uiState.relations.seasons.isNotEmpty()) {
        item {
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.detail_related_seasons_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            Spacer(Modifier.height(8.dp))
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(uiState.relations.seasons, key = { "rel_s_${it.slug}_${it.id}" }) { rel ->
                    AnimePosterCard(
                        anime = rel,
                        onClick = { onSelectRelated(rel) },
                        modifier = Modifier.width(120.dp)
                    )
                }
            }
        }
    }

    if (uiState.relations.movies.isNotEmpty()) {
        item {
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.detail_related_movies_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            Spacer(Modifier.height(8.dp))
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(uiState.relations.movies, key = { "rel_m_${it.slug}_${it.id}" }) { rel ->
                    AnimePosterCard(
                        anime = rel,
                        onClick = { onSelectRelated(rel) },
                        modifier = Modifier.width(120.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailTimetableCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            fontSize = 9.sp,
            letterSpacing = 0.7.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            lineHeight = 13.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EpisodeGridCard(
    episode: Episode,
    isWatched: Boolean,
    progress: PlaybackProgress?,
    download: DownloadEntity?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnidesuColors.current
    val isShinkansen = ext.archetype == AnidesuUiArchetype.SHINKANSEN_RAIL
    val frac = if (progress != null && progress.durationMs > 0L) {
        (progress.progressMs.toFloat() / progress.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    val cardShape = RoundedCornerShape(if (isShinkansen) 6.dp else ext.cornerRadiusDp.dp)
    Card(
        shape = cardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            if (isShinkansen) 1.dp else 0.5.dp,
            if (isWatched) MaterialTheme.colorScheme.primary.copy(alpha = 0.65f) else ext.cardBorder
        ),
        modifier = modifier
            .clip(cardShape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .testTag("episode_card_${episode.number}")
    ) {
        if (isShinkansen) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(48.dp)
                        .fillMaxHeight()
                        .background(
                            if (isWatched) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.primaryContainer
                        )
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "EP",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isWatched) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                            else MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = String.format(Locale.US, "%02d", episode.number),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isWatched) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                ShinkansenPerforatedVerticalTear(
                    lineColor = if (isWatched) MaterialTheme.colorScheme.primary.copy(alpha = 0.65f) else ext.cardBorder,
                    cutoutBackground = MaterialTheme.colorScheme.background,
                    notchRadius = 4.dp
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 6.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Episode ${episode.number}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (download?.status == DownloadEntity.STATUS_COMPLETED) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = "Offline Siap",
                                    tint = ext.badgeSuccess,
                                    modifier = Modifier.size(14.dp)
                                )
                            } else if (download?.status == DownloadEntity.STATUS_DOWNLOADING) {
                                Text(
                                    text = "${download.progress}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            if (isWatched) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = "Ditonton",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                    if (frac > 0.02f) {
                        LinearProgressIndicator(
                            progress = { frac },
                            modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                        )
                    }
                }
            }
        } else {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Episode ${episode.number}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (download?.status == DownloadEntity.STATUS_COMPLETED) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = "Offline Siap",
                                tint = ext.badgeSuccess,
                                modifier = Modifier.size(16.dp)
                            )
                        } else if (download?.status == DownloadEntity.STATUS_DOWNLOADING) {
                            Text(
                                text = "${download.progress}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (isWatched) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = "Ditonton",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
                if (frac > 0.02f) {
                    LinearProgressIndicator(
                        progress = { frac },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun BatchDownloadDialog(
    episodes: List<Episode>,
    downloadsByEp: Map<Int, DownloadEntity>,
    chunkIndex: Int,
    defaultQuality: String,
    onConfirm: (List<Episode>, String) -> Unit,
    onDismiss: () -> Unit
) {
    var scopeMode by remember { mutableIntStateOf(0) } // 0=next5, 1=next10, 2=tabRange, 3=all, 4=custom
    var customFrom by remember { mutableStateOf("1") }
    var customTo by remember { mutableStateOf(episodes.size.coerceAtMost(12).toString()) }
    var quality by remember { mutableStateOf(defaultQuality) }

    val selectedList = remember(scopeMode, customFrom, customTo, episodes, chunkIndex) {
        val undownloaded = episodes.filter { downloadsByEp[it.number]?.status != DownloadEntity.STATUS_COMPLETED }
        when (scopeMode) {
            0 -> undownloaded.take(5)
            1 -> undownloaded.take(10)
            2 -> {
                val start = chunkIndex * 50
                val end = minOf(start + 50, episodes.size)
                episodes.subList(start, end).filter { downloadsByEp[it.number]?.status != DownloadEntity.STATUS_COMPLETED }
            }
            3 -> undownloaded
            else -> {
                val f = customFrom.toIntOrNull() ?: 1
                val t = customTo.toIntOrNull() ?: f
                episodes.filter { it.number in minOf(f, t)..maxOf(f, t) }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.download_batch_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    0 to "5 Episode berikutnya",
                    1 to "10 Episode berikutnya",
                    2 to "Tab aktif saat ini",
                    3 to "Semua episode (${episodes.size})",
                    4 to "Rentang kustom"
                ).forEach { (idx, label) ->
                    FilterChip(
                        selected = scopeMode == idx,
                        onClick = { scopeMode = idx },
                        label = { Text(label) }
                    )
                }
                if (scopeMode == 4) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = customFrom,
                            onValueChange = { customFrom = it.filter(Char::isDigit) },
                            label = { Text(stringResource(R.string.download_batch_from_hint)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = customTo,
                            onValueChange = { customTo = it.filter(Char::isDigit) },
                            label = { Text(stringResource(R.string.download_batch_to_hint)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("auto", "1080", "720", "480", "360").forEach { q ->
                        FilterChip(
                            selected = quality == q,
                            onClick = { quality = q },
                            label = { Text(if (q == "auto") "Auto" else "${q}p") }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selectedList, quality) },
                enabled = selectedList.isNotEmpty()
            ) {
                Text(stringResource(R.string.download_batch_confirm_format, selectedList.size))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EpisodeActionSheet(
    episode: Episode,
    download: DownloadEntity?,
    onPlay: () -> Unit,
    onDownload: () -> Unit,
    onPauseResume: () -> Unit,
    onDeleteDownload: () -> Unit,
    onResetProgress: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Episode ${episode.number}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Button(onClick = onPlay, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                Text(if (download?.status == DownloadEntity.STATUS_COMPLETED) stringResource(R.string.download_action_play) else "Putar Episode")
            }
            if (download == null || download.status == DownloadEntity.STATUS_FAILED) {
                OutlinedButton(onClick = onDownload, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                    Text(stringResource(R.string.download_action_download))
                }
            } else if (download.status == DownloadEntity.STATUS_DOWNLOADING || download.status == DownloadEntity.STATUS_QUEUED || download.status == DownloadEntity.STATUS_PAUSED) {
                OutlinedButton(onClick = onPauseResume, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                    Text(stringResource(if (download.status == DownloadEntity.STATUS_PAUSED) R.string.download_action_resume else R.string.download_action_pause))
                }
            }
            if (download != null) {
                OutlinedButton(onClick = onDeleteDownload, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                    Text(stringResource(R.string.download_action_delete))
                }
            }
            TextButton(onClick = onResetProgress, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                Text("Reset Progres Tontonan")
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
