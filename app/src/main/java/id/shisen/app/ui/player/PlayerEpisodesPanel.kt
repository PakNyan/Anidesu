package id.shisen.app.ui.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.shisen.app.R
import id.shisen.app.data.db.PlaybackProgress
import id.shisen.app.data.model.Episode
import id.shisen.app.ui.theme.AnidesuUiArchetype
import id.shisen.app.ui.theme.LocalAnidesuColors
import id.shisen.app.ui.theme.ShinkansenPerforatedVerticalTear
import id.shisen.app.ui.theme.ShinkansenTicketBadge
import id.shisen.app.util.SleepTimerState
import java.util.Locale

@Composable
fun PortraitWatchContent(
    uiState: PlayerUiState,
    watchedEpisodes: Set<Int>,
    progressMap: Map<Int, PlaybackProgress>,
    sleepState: SleepTimerState = SleepTimerState(),
    onSelectEpisode: (Episode) -> Unit,
    onPreviousEpisode: () -> Unit,
    onNextEpisode: () -> Unit,
    onOpenSubtitleSheet: () -> Unit,
    onOpenServerSpeedSheet: () -> Unit,
    onOpenQualitySheet: () -> Unit,
    onSelectResolution: (ResolutionChoice) -> Unit = {},
    onOpenSleepSheet: () -> Unit = {},
    onOpenAmvStudio: () -> Unit = {},
    onEnterFullscreen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnidesuColors.current
    val isShinkansen = ext.archetype == AnidesuUiArchetype.SHINKANSEN_RAIL
    val episodes = uiState.episodes
    val resolutionChoices = remember(uiState.streamSource, uiState.adaptiveVideoHeights) {
        uiState.resolveAvailableResolutions()
    }
    var sortDescending by rememberSaveable { mutableStateOf(false) }

    val sortedEpisodes = remember(episodes, sortDescending) {
        if (sortDescending) episodes.sortedByDescending { it.number }
        else episodes.sortedBy { it.number }
    }

    val chunkSize = 50
    val chunkCount = ((sortedEpisodes.size + chunkSize - 1) / chunkSize).coerceAtLeast(1)
    var selectedChunk by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(uiState.episode.number, sortedEpisodes.size, sortDescending) {
        val idx = sortedEpisodes.indexOfFirst { it.number == uiState.episode.number }
        if (idx >= 0) {
            selectedChunk = (idx / chunkSize).coerceIn(0, chunkCount - 1)
        } else {
            selectedChunk = 0
        }
    }

    val safeChunk = selectedChunk.coerceIn(0, chunkCount - 1)
    val visibleEpisodes = remember(sortedEpisodes, safeChunk) {
        if (sortedEpisodes.isEmpty()) emptyList()
        else {
            val start = safeChunk * chunkSize
            val end = minOf(start + chunkSize, sortedEpisodes.size)
            sortedEpisodes.subList(start, end)
        }
    }

    val currentIdx = episodes.indexOfFirst { it.number == uiState.episode.number }
    val hasPrev = currentIdx > 0
    val hasNext = currentIdx >= 0 && currentIdx + 1 < episodes.size

    Surface(
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        modifier = modifier.fillMaxWidth()
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .testTag("portrait_watch_panel"),
            contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
        // Now playing summary header
        item(key = "now_playing_header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isShinkansen) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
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
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "新幹線 · KABIN PEMUTARAN",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        letterSpacing = 0.7.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1
                                    )
                                    ShinkansenTicketBadge(
                                        text = "EPISODE ${uiState.episode.number}",
                                        filled = true
                                    )
                                }
                                Text(
                                    text = uiState.anime.displayTitle(),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("portrait_anime_title")
                                )
                                val sourceMeta = listOfNotNull(
                                    uiState.streamSource?.tierLabel?.takeIf { it.isNotBlank() },
                                    uiState.streamSource?.quality?.takeIf { it.isNotBlank() },
                                    uiState.subtitleModeLabel.takeIf { it.isNotBlank() }
                                ).joinToString(" · ")
                                if (sourceMeta.isNotBlank()) {
                                    Text(
                                        text = sourceMeta.uppercase(Locale.US),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // Single-row 4-button railway control strip (Prev | Next | Subtitle | Server)
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, ext.cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(if (isShinkansen) "shinkansen_player_control_strip" else "player_control_strip")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isShinkansen) {
                            ShinkansenPlayerStripButton(
                                icon = Icons.Rounded.SkipPrevious,
                                label = "Prev",
                                enabled = hasPrev,
                                onClick = onPreviousEpisode,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("portrait_prev_ep_button")
                            )
                            VerticalDivider(modifier = Modifier.height(26.dp), color = ext.cardBorder)
                            ShinkansenPlayerStripButton(
                                icon = Icons.Rounded.SkipNext,
                                label = "Next",
                                enabled = hasNext,
                                onClick = onNextEpisode,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("portrait_next_ep_button")
                            )
                            VerticalDivider(modifier = Modifier.height(26.dp), color = ext.cardBorder)
                            ShinkansenPlayerStripButton(
                                icon = Icons.Rounded.Subtitles,
                                label = "Subtitle",
                                enabled = true,
                                onClick = onOpenSubtitleSheet,
                                modifier = Modifier
                                    .weight(1.1f)
                                    .testTag("portrait_subtitle_button")
                            )
                            VerticalDivider(modifier = Modifier.height(26.dp), color = ext.cardBorder)
                            ShinkansenPlayerStripButton(
                                icon = Icons.Rounded.Tune,
                                label = "Server",
                                enabled = true,
                                onClick = onOpenServerSpeedSheet,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("portrait_server_button")
                            )
                        } else {
                            ShinkansenPlayerStripButton(
                                icon = Icons.Rounded.SkipPrevious,
                                label = "Prev",
                                enabled = hasPrev,
                                onClick = onPreviousEpisode,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("portrait_prev_ep_button")
                            )
                            VerticalDivider(modifier = Modifier.height(26.dp), color = ext.cardBorder)
                            ShinkansenPlayerStripButton(
                                icon = Icons.Rounded.SkipNext,
                                label = "Next",
                                enabled = hasNext,
                                onClick = onNextEpisode,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("portrait_next_ep_button")
                            )
                            VerticalDivider(modifier = Modifier.height(26.dp), color = ext.cardBorder)
                            ShinkansenPlayerStripButton(
                                icon = Icons.Rounded.Subtitles,
                                label = "Subtitle",
                                enabled = true,
                                onClick = onOpenSubtitleSheet,
                                modifier = Modifier
                                    .weight(1.1f)
                                    .testTag("portrait_subtitle_button")
                            )
                            VerticalDivider(modifier = Modifier.height(26.dp), color = ext.cardBorder)
                            ShinkansenPlayerStripButton(
                                icon = Icons.Rounded.Tune,
                                label = "Server",
                                enabled = true,
                                onClick = onOpenServerSpeedSheet,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("portrait_server_button")
                            )
                        }
                    }
                }

                if (isShinkansen) {
                    // Compact secondary utility row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {


                        OutlinedButton(
                            onClick = onOpenSleepSheet,
                            shape = RoundedCornerShape(6.dp),
                            colors = if (sleepState.isActive) {
                                ButtonDefaults.outlinedButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            } else {
                                ButtonDefaults.outlinedButtonColors()
                            },
                            border = BorderStroke(
                                1.dp,
                                if (sleepState.isActive) MaterialTheme.colorScheme.primary else ext.cardBorder
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("portrait_sleep_button")
                        ) {
                            Icon(Icons.Rounded.Bedtime, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            val sleepBadge = sleepState.compactBadgeText()
                            Text(
                                text = if (sleepBadge != null) "SLEEP · $sleepBadge"
                                else stringResource(R.string.player_sleep_timer).uppercase(Locale.US),
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }

                        OutlinedButton(
                            onClick = onEnterFullscreen,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, ext.cardBorder),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("portrait_fullscreen_button")
                        ) {
                            Icon(Icons.Rounded.Fullscreen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.player_fullscreen).uppercase(Locale.US),
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }

                        OutlinedButton(
                            onClick = onOpenAmvStudio,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("portrait_amv_button")
                        ) {
                            Icon(Icons.Rounded.MovieCreation, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "BUAT AMV",
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                } else {
                    // Quick action pills (48dp touch height)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onPreviousEpisode,
                            enabled = hasPrev,
                            shape = RoundedCornerShape(ext.cornerRadiusDp.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("portrait_prev_ep_button")
                        ) {
                            Icon(Icons.Rounded.SkipPrevious, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Prev", maxLines = 1)
                        }

                        OutlinedButton(
                            onClick = onNextEpisode,
                            enabled = hasNext,
                            shape = RoundedCornerShape(ext.cornerRadiusDp.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("portrait_next_ep_button")
                        ) {
                            Text("Next", maxLines = 1)
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Rounded.SkipNext, contentDescription = null, modifier = Modifier.size(18.dp))
                        }

                        OutlinedButton(
                            onClick = onOpenSubtitleSheet,
                            shape = RoundedCornerShape(ext.cornerRadiusDp.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("portrait_subtitle_button")
                        ) {
                            Icon(Icons.Rounded.Subtitles, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Subtitle", maxLines = 1)
                        }

                        OutlinedButton(
                            onClick = onOpenServerSpeedSheet,
                            shape = RoundedCornerShape(ext.cornerRadiusDp.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("portrait_server_button")
                        ) {
                            Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Server & Speed", maxLines = 1)
                        }

                

                        OutlinedButton(
                            onClick = onOpenSleepSheet,
                            shape = RoundedCornerShape(ext.cornerRadiusDp.dp),
                            colors = if (sleepState.isActive) {
                                ButtonDefaults.outlinedButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            } else {
                                ButtonDefaults.outlinedButtonColors()
                            },
                            border = if (sleepState.isActive) {
                                BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                            } else {
                                ButtonDefaults.outlinedButtonBorder(enabled = true)
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("portrait_sleep_button")
                        ) {
                            Icon(Icons.Rounded.Bedtime, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            val sleepBadge = sleepState.compactBadgeText()
                            Text(
                                text = if (sleepBadge != null) "Sleep · $sleepBadge"
                                else stringResource(R.string.player_sleep_timer),
                                maxLines = 1
                            )
                        }

                        OutlinedButton(
                            onClick = onEnterFullscreen,
                            shape = RoundedCornerShape(ext.cornerRadiusDp.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("portrait_fullscreen_button")
                        ) {
                            Icon(Icons.Rounded.Fullscreen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.player_fullscreen), maxLines = 1)
                        }
                    }
                }
            }
        }

        item(key = "section_divider") {
            HorizontalDivider(
                color = ext.cardBorder.copy(alpha = 0.6f),
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }

        // Episodes section header
        item(key = "episodes_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.player_episodes_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "${episodes.size} Episode tersedia",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (episodes.size > 1) {
                    TextButton(
                        onClick = { sortDescending = !sortDescending },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("player_episode_sort_button")
                    ) {
                        Icon(
                            Icons.Rounded.SwapVert,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (sortDescending) stringResource(R.string.player_order_desc)
                            else stringResource(R.string.player_order_asc),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }

        // Chunk range chips for long series (> 50 eps)
        if (chunkCount > 1) {
            item(key = "episode_chunks") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(chunkCount) { idx ->
                        val firstEp = sortedEpisodes.getOrNull(idx * chunkSize)?.number ?: 1
                        val lastEp = sortedEpisodes.getOrNull(minOf((idx + 1) * chunkSize, sortedEpisodes.size) - 1)?.number ?: firstEp
                        val label = if (firstEp <= lastEp) "$firstEp–$lastEp" else "$firstEp–$lastEp"
                        FilterChip(
                            selected = idx == safeChunk,
                            onClick = { selectedChunk = idx },
                            label = { Text(label) },
                            modifier = Modifier.testTag("player_episode_chunk_$idx")
                        )
                    }
                }
            }
        }

        // 2-column minimalist grid of available episodes
        val rows = visibleEpisodes.chunked(2)
        items(rows, key = { row -> "player_ep_row_${row.first().number}" }) { rowEps ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                rowEps.forEach { ep ->
                    val isPlayingEp = ep.number == uiState.episode.number
                    val isWatched = ep.number in watchedEpisodes
                    val progress = progressMap[ep.number]
                    PortraitEpisodeCard(
                        episode = ep,
                        isPlaying = isPlayingEp,
                        isWatched = isWatched,
                        progress = progress,
                        onClick = { onSelectEpisode(ep) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (rowEps.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }

        item(key = "bottom_nav_insets") {
            Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars))
        }
        }
    }
}

@Composable
private fun ShinkansenPlayerStripButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val contentColor = if (enabled) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
    }
    Row(
        modifier = modifier
            .height(48.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier.size(17.dp)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = label.uppercase(Locale.US),
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PortraitEpisodeCard(
    episode: Episode,
    isPlaying: Boolean,
    isWatched: Boolean,
    progress: PlaybackProgress?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnidesuColors.current
    val isShinkansen = ext.archetype == AnidesuUiArchetype.SHINKANSEN_RAIL
    val frac = if (progress != null && progress.durationMs > 0L) {
        (progress.progressMs.toFloat() / progress.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    val shape = RoundedCornerShape(if (isShinkansen) 6.dp else ext.cornerRadiusDp.dp)
    val containerColor = if (!isShinkansen && isPlaying) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val border = when {
        isPlaying -> BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary)
        isWatched -> BorderStroke(if (isShinkansen) 1.dp else 0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
        else -> BorderStroke(if (isShinkansen) 1.dp else 0.5.dp, ext.cardBorder)
    }

    Card(
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = border,
        modifier = modifier
            .heightIn(min = 56.dp)
            .clip(shape)
            .clickable(onClick = onClick)
            .testTag("player_episode_item_${episode.number}")
    ) {
        if (isShinkansen) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val stubBg = when {
                    isPlaying -> MaterialTheme.colorScheme.primary
                    isWatched -> MaterialTheme.colorScheme.primaryContainer
                    else -> MaterialTheme.colorScheme.surfaceContainerLow
                }
                val stubLabelColor = when {
                    isPlaying -> MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                    isWatched -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                val stubNumColor = when {
                    isPlaying -> MaterialTheme.colorScheme.onPrimary
                    isWatched -> MaterialTheme.colorScheme.onPrimaryContainer
                    else -> MaterialTheme.colorScheme.onSurface
                }
                Box(
                    modifier = Modifier
                        .width(44.dp)
                        .fillMaxHeight()
                        .background(stubBg)
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "EP",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            color = stubLabelColor
                        )
                        Text(
                            text = String.format(Locale.US, "%02d", episode.number),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = stubNumColor
                        )
                    }
                }
                ShinkansenPerforatedVerticalTear(
                    lineColor = if (isPlaying) MaterialTheme.colorScheme.primary else ext.cardBorder,
                    cutoutBackground = MaterialTheme.colorScheme.background,
                    notchRadius = 3.5.dp
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 4.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Ep ${episode.number}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.SemiBold,
                            color = if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        when {
                            isPlaying -> {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = stringResource(R.string.episode_now_playing),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            isWatched -> {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = stringResource(R.string.episode_watched),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            episode.isFiller -> {
                                Text(
                                    text = "FILLER",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ext.accentGold
                                )
                            }
                        }
                    }
                    if (episode.title.isNotBlank() && !episode.title.equals("Episode ${episode.number}", ignoreCase = true)) {
                        Text(
                            text = episode.title,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (frac > 0.02f) {
                        LinearProgressIndicator(
                            progress = { frac },
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp))
                        )
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.GraphicEq else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Ep ${episode.number}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.Medium,
                            color = if (isPlaying) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    when {
                        isPlaying -> {
                            Text(
                                text = stringResource(R.string.episode_now_playing),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        isWatched -> {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = stringResource(R.string.episode_watched),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        episode.isFiller -> {
                            Text(
                                text = "Filler",
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.accentGold
                            )
                        }
                    }
                }

                if (episode.title.isNotBlank() && !episode.title.equals("Episode ${episode.number}", ignoreCase = true)) {
                    Text(
                        text = episode.title,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isPlaying) {
                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (frac > 0.02f) {
                    LinearProgressIndicator(
                        progress = { frac },
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(CircleShape)
                    )
                }
            }
        }
    }
}
