package id.shisen.app.ui.amv

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.delay
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import id.shisen.app.data.amv.AmvAspectRatio
import id.shisen.app.data.amv.AmvStylePreset
import id.shisen.app.ui.theme.LocalAnidesuColors
import id.shisen.app.ui.theme.ShinkansenDashedHorizontalLine
import id.shisen.app.ui.theme.ShinkansenTicketBadge
import java.io.File
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AmvStudioScreen(
    viewModel: AmvStudioViewModel,
    onBack: () -> Unit,
    onToast: (String) -> Unit,
    onOpenEssayStudio: (id.shisen.app.data.model.Anime?, List<id.shisen.app.data.model.Episode>) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val ext = LocalAnidesuColors.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    BackHandler { onBack() }

    LaunchedEffect(uiState.toastMessage) {
        val msg = uiState.toastMessage ?: return@LaunchedEffect
        onToast(msg)
        viewModel.consumeToast()
    }

    // Pemutar pratinjau audio lokal untuk mengecek kesesuaian rentang MP3 sebelum generate EDL
    var isPreviewPlaying by remember { mutableStateOf(false) }
    var previewPlayheadSec by remember { mutableStateOf<Double?>(null) }
    val activeAudioUri = uiState.audioBeatInfo?.uriString
    val previewPlayer = remember(activeAudioUri) {
        activeAudioUri?.let { uriStr ->
            runCatching {
                MediaPlayer().apply {
                    setDataSource(context, Uri.parse(uriStr))
                    prepare()
                }
            }.getOrNull()
        }
    }

    DisposableEffect(previewPlayer) {
        onDispose {
            isPreviewPlaying = false
            previewPlayheadSec = null
            runCatching {
                if (previewPlayer?.isPlaying == true) previewPlayer.stop()
            }
            runCatching { previewPlayer?.release() }
        }
    }

    LaunchedEffect(uiState.activeTab) {
        if (uiState.activeTab != AmvStudioTab.SOURCE && isPreviewPlaying) {
            runCatching { previewPlayer?.pause() }
            isPreviewPlaying = false
        }
    }

    LaunchedEffect(isPreviewPlaying, previewPlayer, uiState.audioTrimStartSec, uiState.audioTrimEndSec) {
        val player = previewPlayer ?: return@LaunchedEffect
        val trimStart = uiState.audioTrimStartSec.coerceAtLeast(0.0)
        val trimEnd = uiState.audioTrimEndSec.coerceAtLeast(trimStart + 1.0)
        if (!isPreviewPlaying) return@LaunchedEffect
        while (isPreviewPlaying) {
            val posSec = runCatching { player.currentPosition / 1000.0 }.getOrDefault(trimStart)
            if (posSec >= trimEnd || !runCatching { player.isPlaying }.getOrDefault(false)) {
                runCatching {
                    player.pause()
                    player.seekTo((trimStart * 1000.0).toInt())
                }
                previewPlayheadSec = trimStart
                isPreviewPlaying = false
                break
            }
            previewPlayheadSec = posSec
            delay(80L)
        }
    }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) viewModel.onLocalVideoPicked(uri)
    }

    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.onAudioTrackPicked(uri)
    }

    val saveMp4Launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("video/mp4")
    ) { uri ->
        if (uri != null) viewModel.saveMp4ToUri(uri)
    }

    var showRawJson by remember { mutableStateOf(false) }
    var showFfmpegScript by remember { mutableStateOf(false) }

    Surface(
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier
            .fillMaxSize()
            .testTag("amv_studio_screen")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars)
        ) {
            // Shinkansen Station Header
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(MaterialTheme.colorScheme.primary)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("amv_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Kembali"
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "新幹線 · AMV STUDIO",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = uiState.selectedAnime?.displayTitle() ?: "Editor AMV & EDL Otomatis",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = {
                        onOpenEssayStudio(uiState.selectedAnime, uiState.availableEpisodes)
                    },
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier
                        .padding(end = 6.dp)
                        .height(48.dp)
                        .testTag("amv_open_essay_button")
                ) {
                    Text(
                        text = "ESAI YT",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                ShinkansenTicketBadge(
                    text = uiState.aspectRatio.value,
                    filled = true,
                    modifier = Modifier.padding(end = 12.dp)
                )
            }
            ShinkansenDashedHorizontalLine(color = ext.cardBorder)

            AmvStudioTabStrip(
                activeTab = uiState.activeTab,
                hasResult = uiState.edl != null,
                onSelectTab = viewModel::selectTab
            )

            uiState.errorMessage?.let { err ->
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = viewModel::dismissError) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Tutup error",
                                tint = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (uiState.activeTab) {
                    AmvStudioTab.SOURCE -> {
                        item {
                            ShinkansenTicketCard(
                                headerTitle = "ANIME / FILM / EPISODE SUMBER",
                                badgeText = if (uiState.selectedAnime != null) "${uiState.selectedEpisodeNumbers.size} EP" else "OPSIONAL"
                            ) {
                                val selected = uiState.selectedAnime
                                if (selected != null) {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            AsyncImage(
                                                model = selected.poster,
                                                contentDescription = selected.displayTitle(),
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(56.dp, 76.dp)
                                                    .clip(RoundedCornerShape(6.dp))
                                            )
                                            Spacer(Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = selected.displayTitle(),
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${selected.format.ifBlank { "TV" }} · ${selected.studio.ifBlank { "-" }}",
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            IconButton(onClick = viewModel::clearSelectedAnime) {
                                                Icon(Icons.Rounded.Close, contentDescription = "Ganti anime")
                                            }
                                        }
                                        if (uiState.availableEpisodes.size > 1) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "PILIH EPISODE:",
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Text(
                                                    text = "PILIH 6 PERTAMA",
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier
                                                        .clickable { viewModel.selectFirstBatchEpisodes() }
                                                        .padding(vertical = 8.dp, horizontal = 4.dp)
                                                )
                                            }
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                uiState.availableEpisodes.take(18).forEach { ep ->
                                                    val isSel = ep.number in uiState.selectedEpisodeNumbers
                                                    FilterChip(
                                                        selected = isSel,
                                                        onClick = { viewModel.toggleEpisode(ep.number) },
                                                        label = {
                                                            Text(
                                                                text = "EP ${String.format(Locale.US, "%02d", ep.number)}",
                                                                fontFamily = FontFamily.Monospace,
                                                                fontSize = 11.sp
                                                            )
                                                        },
                                                        modifier = Modifier.testTag("amv_ep_chip_${ep.number}")
                                                    )
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = if (uiState.libraryAnimes.isEmpty()) {
                                                "Buka halaman Detail anime atau lampirkan klip video lokal di bawah untuk mulai membuat AMV."
                                            } else {
                                                "Pilih serial/film dari riwayat atau favorit Anda:"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (uiState.libraryAnimes.isNotEmpty()) {
                                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                items(uiState.libraryAnimes, key = { it.slug }) { anime ->
                                                    Surface(
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                                        border = BorderStroke(1.dp, ext.cardBorder),
                                                        modifier = Modifier
                                                            .width(104.dp)
                                                            .clip(RoundedCornerShape(6.dp))
                                                            .clickable { viewModel.selectAnime(anime) }
                                                    ) {
                                                        Column {
                                                            AsyncImage(
                                                                model = anime.poster,
                                                                contentDescription = anime.displayTitle(),
                                                                contentScale = ContentScale.Crop,
                                                                modifier = Modifier.fillMaxWidth().height(110.dp)
                                                            )
                                                            Text(
                                                                text = anime.displayTitle(),
                                                                style = MaterialTheme.typography.labelSmall,
                                                                maxLines = 2,
                                                                overflow = TextOverflow.Ellipsis,
                                                                modifier = Modifier.padding(6.dp)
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

                        item {
                            ShinkansenTicketCard(
                                headerTitle = "KLIP VIDEO LOKAL (MULTIMODAL & RENDER MP4)",
                                badgeText = if (uiState.localVideo != null) "${uiState.localVideo!!.sampledFrames.size} FRAME" else "OPSIONAL"
                            ) {
                                val video = uiState.localVideo
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "Lampiran video lokal memungkinkan AI melihat frame nyata dengan timestamp akurat dan merakit file .mp4 langsung di perangkat.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (uiState.isInspectingVideo) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                            Text("Mengekstrak metadata & sampel frame video...", style = MaterialTheme.typography.bodySmall)
                                        }
                                    } else if (video != null) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                                .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = video.displayName,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${String.format(Locale.US, "%.1f", video.durationSec)}s · ${video.width}x${video.height} · ${video.sampledFrames.size} frame dianalisis",
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            IconButton(onClick = viewModel::clearLocalVideo) {
                                                Icon(Icons.Rounded.Close, contentDescription = "Hapus video")
                                            }
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            videoPicker.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                            )
                                        },
                                        shape = RoundedCornerShape(6.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("amv_pick_video_button")
                                    ) {
                                        Icon(Icons.Rounded.VideoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = if (video == null) "PILIH KLIP VIDEO LOKAL" else "GANTI KLIP VIDEO",
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            ShinkansenTicketCard(
                                headerTitle = "TREK MUSIK & ANALISIS BEAT",
                                badgeText = uiState.audioBeatInfo?.let { "${it.estimatedBpm} BPM" } ?: "OPSIONAL",
                                badgeFilled = uiState.audioBeatInfo != null
                            ) {
                                val audio = uiState.audioBeatInfo
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "Menganalisis BPM, ketukan kuat (snare/downbeat), dan drop energi secara nyata di perangkat.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (uiState.isAnalyzingAudio) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                            Text("Menganalisis gelombang & beat musik...", style = MaterialTheme.typography.bodySmall)
                                        }
                                    } else if (audio != null) {
                                        val trimStart = uiState.audioTrimStartSec.coerceIn(0.0, audio.durationSec)
                                        val trimEnd = uiState.audioTrimEndSec.coerceIn(trimStart, audio.durationSec)
                                        val selectedLenSec = (trimEnd - trimStart).coerceAtLeast(0.0)
                                        BeatEnergyWaveform(
                                            beatInfo = audio,
                                            trimStartSec = trimStart,
                                            trimEndSec = trimEnd,
                                            playheadSec = previewPlayheadSec
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = audio.displayName,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${formatMmSs(audio.durationSec)} total · ${audio.strongBeatsSec.size} beat · ${audio.dropTimestampsSec.size} drop",
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            IconButton(onClick = viewModel::clearAudioTrack) {
                                                Icon(Icons.Rounded.Close, contentDescription = "Hapus musik")
                                            }
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "RENTANG: ${formatMmSs(trimStart)} → ${formatMmSs(trimEnd)}",
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = "AMBIL ${selectedLenSec.toInt()}d (${formatMmSs(selectedLenSec)})",
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                        RangeSlider(
                                            value = trimStart.toFloat()..trimEnd.toFloat(),
                                            onValueChange = { range ->
                                                viewModel.setAudioTrimRange(range.start.toDouble(), range.endInclusive.toDouble())
                                            },
                                            valueRange = 0f..audio.durationSec.toFloat().coerceAtLeast(10f),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("amv_audio_trim_slider")
                                        )
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            listOf(15, 30, 45, 60, 90, 120).forEach { sec ->
                                                if (audio.durationSec >= sec) {
                                                    val active = kotlin.math.abs(selectedLenSec - sec) < 1.2
                                                    FilterChip(
                                                        selected = active,
                                                        onClick = { viewModel.applyAudioTrimPreset(sec) },
                                                        label = {
                                                            Text(
                                                                text = if (sec >= 60 && sec % 60 == 0) "${sec / 60}m" else "${sec}d",
                                                                fontFamily = FontFamily.Monospace,
                                                                fontSize = 11.sp
                                                            )
                                                        },
                                                        modifier = Modifier.testTag("amv_audio_preset_${sec}s")
                                                    )
                                                }
                                            }
                                            FilterChip(
                                                selected = kotlin.math.abs(selectedLenSec - minOf(180.0, audio.durationSec)) < 1.5,
                                                onClick = { viewModel.applyAudioTrimPreset(null) },
                                                label = { Text("Penuh", fontFamily = FontFamily.Monospace, fontSize = 11.sp) },
                                                modifier = Modifier.testTag("amv_audio_preset_full")
                                            )
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = { viewModel.shiftAudioTrimWindow(-5.0) },
                                                shape = RoundedCornerShape(6.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                                    .testTag("amv_audio_shift_left_button")
                                            ) {
                                                Text("◀ GESER -5d", fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            }
                                            OutlinedButton(
                                                onClick = { viewModel.shiftAudioTrimWindow(5.0) },
                                                shape = RoundedCornerShape(6.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                                    .testTag("amv_audio_shift_right_button")
                                            ) {
                                                Text("GESER +5d ▶", fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = { audioPicker.launch(arrayOf("audio/*")) },
                                        shape = RoundedCornerShape(6.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("amv_pick_audio_button")
                                    ) {
                                        Icon(Icons.Rounded.MusicNote, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = if (audio == null) "PILIH TREK MUSIK (MP3/WAV/M4A)" else "GANTI TREK MUSIK",
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    if (audio != null && previewPlayer != null) {
                                        val trimStart = uiState.audioTrimStartSec.coerceIn(0.0, audio.durationSec)
                                        val trimEnd = uiState.audioTrimEndSec.coerceIn(trimStart + 1.0, audio.durationSec.coerceAtLeast(trimStart + 1.0))
                                        val shownPos = (previewPlayheadSec ?: trimStart).coerceIn(trimStart, trimEnd)
                                        Button(
                                            onClick = {
                                                if (isPreviewPlaying) {
                                                    runCatching { previewPlayer.pause() }
                                                    isPreviewPlaying = false
                                                } else {
                                                    runCatching {
                                                        val curSec = previewPlayer.currentPosition / 1000.0
                                                        if (curSec < trimStart || curSec >= trimEnd - 0.3) {
                                                            previewPlayer.seekTo((trimStart * 1000.0).toInt())
                                                            previewPlayheadSec = trimStart
                                                        }
                                                        previewPlayer.start()
                                                        isPreviewPlaying = true
                                                    }.onFailure {
                                                        onToast("Gagal memutar pratinjau trek musik.")
                                                    }
                                                }
                                            },
                                            shape = RoundedCornerShape(6.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(48.dp)
                                                .testTag("amv_audio_preview_button")
                                        ) {
                                            Icon(
                                                imageVector = if (isPreviewPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                                contentDescription = if (isPreviewPlaying) "Jeda pratinjau musik" else "Putar pratinjau musik",
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = if (isPreviewPlaying) {
                                                    "JEDA TREK · ${formatMmSs(shownPos)} / ${formatMmSs(trimEnd)}"
                                                } else {
                                                    "PUTAR CEK TREK · ${formatMmSs(trimStart)}–${formatMmSs(trimEnd)}"
                                                },
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            Button(
                                onClick = { viewModel.selectTab(AmvStudioTab.DIRECTION) },
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("amv_next_to_direction_button")
                            ) {
                                Text(
                                    text = "LANJUT KE ARAHAN SUTRADARA →",
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    AmvStudioTab.DIRECTION -> {
                        item {
                            ShinkansenTicketCard(headerTitle = "GAYA & ENERGI AMV") {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        AmvStylePreset.entries.forEach { preset ->
                                            FilterChip(
                                                selected = uiState.stylePreset == preset,
                                                onClick = { viewModel.setStylePreset(preset) },
                                                label = {
                                                    Text(
                                                        text = preset.label,
                                                        fontFamily = FontFamily.Monospace,
                                                        fontSize = 11.sp
                                                    )
                                                },
                                                modifier = Modifier.testTag("amv_style_${preset.id}")
                                            )
                                        }
                                    }
                                    val activePreset = uiState.stylePreset
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = activePreset.description,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "RITME ~${String.format(Locale.US, "%.2f", activePreset.avgCutSec)}d/cut · ${String.format(Locale.US, "%.1f", activePreset.speedMin)}–${String.format(Locale.US, "%.1f", activePreset.speedMax)}x · ${activePreset.preferredTransitions.joinToString("/")}",
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 10.sp,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            ShinkansenTicketCard(headerTitle = "FORMAT & DURASI TARGET") {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        AmvAspectRatio.entries.forEach { ratio ->
                                            val active = ratio == uiState.aspectRatio
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow,
                                                border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else ext.cardBorder),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .clickable { viewModel.setAspectRatio(ratio) }
                                                    .testTag("amv_ratio_${ratio.value.replace(':', '_')}")
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Text(
                                                        text = ratio.value,
                                                        fontFamily = FontFamily.Monospace,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "DURASI TARGET AMV",
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "${uiState.targetDurationSec} DETIK (${formatMmSs(uiState.targetDurationSec.toDouble())})",
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        Slider(
                                            value = uiState.targetDurationSec.toFloat().coerceIn(10f, 180f),
                                            onValueChange = { viewModel.setTargetDurationSec(it.toInt()) },
                                            valueRange = 10f..180f,
                                            modifier = Modifier.testTag("amv_target_duration_slider")
                                        )
                                        uiState.audioBeatInfo?.let {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "SINKRON MP3: ${formatMmSs(uiState.audioTrimStartSec)}–${formatMmSs(uiState.audioTrimEndSec)}",
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                OutlinedButton(
                                                    onClick = viewModel::syncTargetDurationToAudio,
                                                    modifier = Modifier.height(48.dp)
                                                ) {
                                                    Text("IKUTI MP3", fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                            Text(
                                                text = "Mode Bebas Spoiler (spoiler_free)",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "Hindari kematian besar, pengungkapan akhir, atau kredit penutup.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Switch(
                                            checked = uiState.spoilerFree,
                                            onCheckedChange = viewModel::setSpoilerFree,
                                            modifier = Modifier.testTag("amv_spoiler_free_switch")
                                        )
                                    }
                                    OutlinedTextField(
                                        value = uiState.directorNotes,
                                        onValueChange = viewModel::setDirectorNotes,
                                        label = { Text("Catatan sutradara tambahan (opsional)") },
                                        placeholder = { Text("Contoh: Fokus adegan pertarungan karakter utama di drop kedua") },
                                        minLines = 2,
                                        maxLines = 4,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("amv_director_notes_input")
                                    )
                                }
                            }
                        }

                        item {
                            if (uiState.isGeneratingEdl) {
                                ShinkansenTicketCard(headerTitle = "ANALISIS AI SEDANG BERJALAN") {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                        val aiMsg = uiState.aiStatusText.ifBlank {
                                            "Gemini menganalisis visual, beat, dan struktur arc..."
                                        }
                                        Text(
                                            text = if (uiState.generationCharsReceived > 0) {
                                                "$aiMsg (${uiState.generationCharsReceived} karakter JSON diterima)"
                                            } else {
                                                aiMsg
                                            },
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            Button(
                                onClick = viewModel::generateEdl,
                                enabled = uiState.canGenerate,
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("amv_generate_edl_button")
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (uiState.isGeneratingEdl) "MENYUSUN EDL..." else "ANALISIS & BUAT EDL OTOMATIS",
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    AmvStudioTab.RESULT -> {
                        val edl = uiState.edl
                        if (edl == null) {
                            item {
                                ShinkansenTicketCard(headerTitle = "BELUM ADA EDL") {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.MovieCreation,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(40.dp)
                                        )
                                        Text(
                                            text = "Pilih sumber anime/klip & arahan gaya, lalu tekan Analisis & Buat EDL Otomatis.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        OutlinedButton(
                                            onClick = { viewModel.selectTab(AmvStudioTab.DIRECTION) },
                                            modifier = Modifier.height(48.dp)
                                        ) {
                                            Text("BUKA ARAHAN", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        } else {
                            item {
                                ShinkansenTicketCard(
                                    headerTitle = edl.projectTitle.ifBlank { "AMV EDL SIAP RENDER" }.uppercase(Locale.US),
                                    badgeText = "${edl.bpm} BPM",
                                    badgeFilled = true
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text(
                                            text = edl.narrativeArc.ifBlank { "Hook → Buildup → Drop/Climax → Outro" },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        NarrativeArcTimeline(cuts = edl.cuts)
                                        if (uiState.resolvedHlsInfo.isNotBlank()) {
                                            Text(
                                                text = "STREAM BERSIH: ${uiState.resolvedHlsInfo}",
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        val totalEdlSec = edl.cuts.sumOf { it.durationSec }
                                        Row(
                                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            ShinkansenTicketBadge(text = "${edl.totalCuts} CUT")
                                            ShinkansenTicketBadge(text = "${totalEdlSec.toInt()}d (${formatMmSs(totalEdlSec)})", filled = true)
                                            ShinkansenTicketBadge(text = edl.aspectRatio)
                                            ShinkansenTicketBadge(text = if (edl.spoilerFree) "NO SPOILER" else "FULL ARC")
                                        }
                                        if (uiState.isDownloadingHls) {
                                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                LinearProgressIndicator(
                                                    progress = { uiState.hlsProgress.coerceIn(0f, 1f) },
                                                    modifier = Modifier.fillMaxWidth()
                                                )
                                                val mb = uiState.hlsDownloadedBytes / (1024.0 * 1024.0)
                                                Text(
                                                    text = "${uiState.hlsStatusText} · ${String.format(Locale.US, "%.1f", mb)} MB",
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 11.sp,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                OutlinedButton(
                                                    onClick = viewModel::cancelHlsRender,
                                                    shape = RoundedCornerShape(6.dp),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(48.dp)
                                                        .testTag("amv_cancel_hls_button")
                                                ) {
                                                    Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("BATAL UNDUH", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        } else if (uiState.isRenderingMp4) {
                                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                LinearProgressIndicator(
                                                    progress = { uiState.renderProgress.coerceIn(0f, 1f) },
                                                    modifier = Modifier.fillMaxWidth()
                                                )
                                                val statusLine = uiState.renderStatusText.ifBlank {
                                                    "Merakit potongan menjadi MP4 (${edl.aspectRatio})"
                                                }
                                                Text(
                                                    text = "$statusLine · ${(uiState.renderProgress * 100).toInt()}%",
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 11.sp,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                OutlinedButton(
                                                    onClick = viewModel::cancelHlsRender,
                                                    shape = RoundedCornerShape(6.dp),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(48.dp)
                                                        .testTag("amv_cancel_render_button")
                                                ) {
                                                    Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("BATAL RENDER", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        } else {
                                            if (uiState.selectedAnime != null) {
                                                Button(
                                                    onClick = viewModel::downloadHlsAndRenderMp4,
                                                    shape = RoundedCornerShape(6.dp),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(48.dp)
                                                        .testTag("amv_download_hls_render_button")
                                                ) {
                                                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                                    Spacer(Modifier.width(8.dp))
                                                    Text("UNDUH POTONGAN HLS & RENDER MP4", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                            if (uiState.localVideo != null) {
                                                OutlinedButton(
                                                    onClick = viewModel::renderLocalMp4,
                                                    shape = RoundedCornerShape(6.dp),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(48.dp)
                                                        .testTag("amv_render_mp4_button")
                                                ) {
                                                    Icon(Icons.Rounded.MovieCreation, contentDescription = null, modifier = Modifier.size(18.dp))
                                                    Spacer(Modifier.width(8.dp))
                                                    Text("RENDER DARI KLIP LOKAL (.MP4)", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }
                                        uiState.renderedMp4Path?.let { path ->
                                            val mp4File = File(path)
                                            val sizeMb = uiState.renderedMp4SizeBytes.takeIf { it > 0 } ?: mp4File.length()
                                            Text(
                                                text = "MP4 SIAP · ${String.format(Locale.US, "%.1f", sizeMb / (1024.0 * 1024.0))} MB · ${edl.aspectRatio}",
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Button(
                                                onClick = { openVideoFile(context, mp4File) },
                                                shape = RoundedCornerShape(6.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(48.dp)
                                                    .testTag("amv_play_mp4_button")
                                            ) {
                                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(8.dp))
                                                Text("PUTAR HASIL AMV (.MP4)", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                OutlinedButton(
                                                    onClick = {
                                                        val safeTitle = edl.projectTitle
                                                            .lowercase(Locale.US)
                                                            .replace(Regex("[^a-z0-9]+"), "_")
                                                            .trim('_')
                                                            .ifBlank { "anidesu_amv" }
                                                        saveMp4Launcher.launch("${safeTitle}.mp4")
                                                    },
                                                    shape = RoundedCornerShape(6.dp),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(48.dp)
                                                        .testTag("amv_save_mp4_button")
                                                ) {
                                                    Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("SIMPAN .MP4", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, maxLines = 1)
                                                }
                                                OutlinedButton(
                                                    onClick = { shareFile(context, mp4File, "video/mp4", "Bagikan Video AMV") },
                                                    shape = RoundedCornerShape(6.dp),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(48.dp)
                                                        .testTag("amv_share_mp4_button")
                                                ) {
                                                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("BAGIKAN", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, maxLines = 1)
                                                }
                                            }
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = {
                                                    copyText(context, "amv_edl_json", uiState.prettyEdlJson)
                                                    viewModel.showToast("EDL JSON disalin ke clipboard")
                                                },
                                                modifier = Modifier.height(48.dp).testTag("amv_copy_json_button")
                                            ) {
                                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("SALIN JSON", fontFamily = FontFamily.Monospace)
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    val f = viewModel.writeExportFile("amv_edl.json", uiState.prettyEdlJson)
                                                    shareFile(context, f, "application/json", "Ekspor EDL JSON")
                                                },
                                                modifier = Modifier.height(48.dp).testTag("amv_export_json_button")
                                            ) {
                                                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("EKSPOR .JSON", fontFamily = FontFamily.Monospace)
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    val f = viewModel.writeExportFile("render_amv.sh", uiState.ffmpegScript)
                                                    shareFile(context, f, "text/plain", "Ekspor Skrip FFmpeg")
                                                },
                                                modifier = Modifier.height(48.dp).testTag("amv_export_ffmpeg_button")
                                            ) {
                                                Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("SKRIP FFMPEG", fontFamily = FontFamily.Monospace)
                                            }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            FilterChip(
                                                selected = showRawJson,
                                                onClick = { showRawJson = !showRawJson; if (showRawJson) showFfmpegScript = false },
                                                label = { Text("LIHAT JSON", fontFamily = FontFamily.Monospace, fontSize = 11.sp) }
                                            )
                                            FilterChip(
                                                selected = showFfmpegScript,
                                                onClick = { showFfmpegScript = !showFfmpegScript; if (showFfmpegScript) showRawJson = false },
                                                label = { Text("LIHAT FFMPEG", fontFamily = FontFamily.Monospace, fontSize = 11.sp) }
                                            )
                                        }
                                        if (showRawJson || showFfmpegScript) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                                border = BorderStroke(1.dp, ext.cardBorder),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = if (showRawJson) uiState.prettyEdlJson else uiState.ffmpegScript,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .horizontalScroll(rememberScrollState())
                                                        .padding(10.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            items(edl.cuts, key = { it.index }) { cut ->
                                AmvCutTicketCard(cut = cut)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun copyText(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun shareFile(context: Context, file: File, mimeType: String, title: String) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, title))
    }
}

private fun openVideoFile(context: Context, file: File) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "video/mp4")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Putar Hasil AMV"))
    }
}

private fun formatMmSs(sec: Double): String {
    val total = sec.coerceAtLeast(0.0).toInt()
    return String.format(Locale.US, "%02d:%02d", total / 60, total % 60)
}
