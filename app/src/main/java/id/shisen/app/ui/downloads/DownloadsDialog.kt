package id.shisen.app.ui.downloads

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import id.shisen.app.R
import id.shisen.app.data.db.DownloadEntity
import id.shisen.app.data.download.EpisodeDownloadManager
import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.Episode
import id.shisen.app.util.DownloadStorageHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsBottomSheet(
    downloads: List<DownloadEntity>,
    onDismiss: () -> Unit,
    onPlayOffline: (Anime, Episode) -> Unit
) {
    val context = LocalContext.current
    val dlManager = remember { EpisodeDownloadManager.getInstance(context) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.downloads_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${downloads.size} episode • ${DownloadStorageHelper.formatBytes(DownloadStorageHelper.getUsedBytes(context))}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("downloads_close_button")
                ) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.btn_close))
                }
            }

            Spacer(Modifier.height(12.dp))

            if (downloads.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Filled.DownloadDone,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.downloads_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(downloads, key = { it.id }) { item ->
                        DownloadItemCard(
                            item = item,
                            onPlay = {
                                val anime = Anime(
                                    slug = item.slug,
                                    title = item.animeTitle,
                                    poster = item.poster
                                )
                                val ep = Episode(number = item.epNumber, title = item.epTitle)
                                onPlayOffline(anime, ep)
                                onDismiss()
                            },
                            onPause = { dlManager.pauseDownload(item.id) },
                            onResume = { dlManager.resumeDownload(item.id) },
                            onDelete = { dlManager.removeDownload(item.id) }
                        )
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun DownloadItemCard(
    item: DownloadEntity,
    onPlay: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onDelete: () -> Unit
) {
    val isDone = item.status == DownloadEntity.STATUS_COMPLETED
    val isDownloading = item.status == DownloadEntity.STATUS_DOWNLOADING
    val isPaused = item.status == DownloadEntity.STATUS_PAUSED
    val isFailed = item.status == DownloadEntity.STATUS_FAILED

    val statusText = when (item.status) {
        DownloadEntity.STATUS_COMPLETED -> "${stringResource(R.string.downloads_status_completed)} • ${DownloadStorageHelper.formatBytes(item.bytesDownloaded)}"
        DownloadEntity.STATUS_DOWNLOADING -> "${item.progress}% • ${DownloadStorageHelper.formatBytes(item.bytesDownloaded)}"
        DownloadEntity.STATUS_PAUSED -> "${stringResource(R.string.downloads_status_paused)} (${item.progress}%)"
        DownloadEntity.STATUS_FAILED -> stringResource(R.string.downloads_status_failed)
        else -> stringResource(R.string.downloads_status_queued)
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("download_item_${item.id}")
            .clickable(enabled = isDone) { onPlay() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = item.poster,
                contentDescription = item.animeTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(56.dp, 76.dp)
                    .clip(RoundedCornerShape(8.dp))
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.animeTitle,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Ep ${item.epNumber} • ${item.epTitle}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
                if (!isDone) {
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { (item.progress / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            if (isDone) {
                IconButton(
                    onClick = onPlay,
                    modifier = Modifier.testTag("download_play_${item.id}")
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = stringResource(R.string.downloads_action_play))
                }
            } else if (isDownloading) {
                IconButton(
                    onClick = onPause,
                    modifier = Modifier.testTag("download_pause_${item.id}")
                ) {
                    Icon(Icons.Filled.Pause, contentDescription = stringResource(R.string.downloads_action_pause))
                }
            } else if (isPaused || isFailed) {
                IconButton(
                    onClick = onResume,
                    modifier = Modifier.testTag("download_resume_${item.id}")
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = stringResource(R.string.downloads_action_resume))
                }
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("download_delete_${item.id}")
            ) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = stringResource(R.string.downloads_action_delete),
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}
